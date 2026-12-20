#include <atomic>
#include <vector>
#include <mutex>
#include <deque>
#include <string>
#include <unordered_set>
#include <unordered_map>
#include <thread>
#include <chrono>
#include <stdafx.h>
#include <ankerl/unordered_dense.h>
#include <os/logger.h>

// Step 40 (GitHub Android #6, "No Upgrade Points Accumulating"): hand-written versions of guest functions that
// XenonRecomp translated wrongly. In each case a function shares code with a piece that the recompiler made into a
// separate function, and the branch into that shared code was dropped (the generated C++ has "// ERROR <address>"
// there and just returns). Each version below does exactly what the PowerPC code does.

// ---------------------------------------------------------------------------------------------------------------
// sub_8229B568(player r3, upgrade slot r4) -> r3 = the level bought in that upgrade slot (0..3), 4 = not bought.
// It jumps through a byte table to one small piece per slot. Slots that are a yes/no upgrade (a power, a bonus)
// load one byte of the player object and then all branch to a shared tail at 0x8229B594:
//     addic r11,r11,-1 / li r10,4 / subfe r11,r11,r11 / and r3,r11,r10 / blr      -> r3 = byte ? 0 : 4
// The recompiler gave each piece its own function (sub_8229B5A8 ... sub_8229B5F8), but the "b 0x8229B594" into
// the middle of sub_8229B590 was lost, so 11 of the slots returned with r3 still holding the player pointer.
// The upgrade menu counts spent points as the sum of (level + 1) over all slots (sub_8228B8F8), so those 11 slots
// counted as hundreds of millions of spent points: available = levels earned - spent was always shown as 0, and
// the game said "new upgrade points" while none could be spent. Same bug on PC and Android (shared code).
static inline void UpgradeSlotBoughtTail(PPCContext& __restrict ctx, uint32_t byteOffset, uint8_t* base)
{
    const uint8_t bought = PPC_LOAD_U8(ctx.r3.u32 + byteOffset);
    // r11 = bought ? 0 : 0xFFFFFFFF (subfe of itself with the carry of "byte - 1"), r10 = 4, r3 = r11 & r10
    ctx.r11.u64 = bought ? 0 : 0xFFFFFFFFFFFFFFFFull;
    ctx.r10.s64 = 4;
    ctx.r3.u64 = ctx.r11.u64 & ctx.r10.u64;
}

#define FS_UPGRADE_SLOT_PIECE(addr, offset) \
    PPC_FUNC(sub_##addr) { UpgradeSlotBoughtTail(ctx, offset, base); }

FS_UPGRADE_SLOT_PIECE(8229B5A8, 663)
FS_UPGRADE_SLOT_PIECE(8229B5B0, 660)
FS_UPGRADE_SLOT_PIECE(8229B5B8, 664)
FS_UPGRADE_SLOT_PIECE(8229B5C0, 673)
FS_UPGRADE_SLOT_PIECE(8229B5C8, 674)
FS_UPGRADE_SLOT_PIECE(8229B5D0, 667)
FS_UPGRADE_SLOT_PIECE(8229B5D8, 672)
FS_UPGRADE_SLOT_PIECE(8229B5E0, 668)
FS_UPGRADE_SLOT_PIECE(8229B5E8, 671)
FS_UPGRADE_SLOT_PIECE(8229B5F0, 666)
FS_UPGRADE_SLOT_PIECE(8229B5F8, 670)

#undef FS_UPGRADE_SLOT_PIECE

// Test switch FS_TEST_XP=<amount>: the first time the upgrade menu fills in its numbers (sub_822808A0, on the game's
// own thread), the player first gets <amount> XP through the game's own "add XP" function sub_8228B968(xp object,
// amount) - the one kills call (callers 0x822821B8 / 0x824F8E28); it levels up and grants points as usual. The XP
// object is the global at 0x82F68C6C (fields: +36 XP into the current level, +40 level, +44 bonus points).
// Used to check the fix without fighting first. Never set in normal play.
PPC_FUNC_IMPL(__imp__sub_822808A0);
PPC_FUNC(sub_822808A0)
{
    static const uint32_t s_testXp = [] { const char* e = getenv("FS_TEST_XP"); return e ? uint32_t(strtoul(e, nullptr, 10)) : 0u; }();
    static std::atomic<bool> s_done{false};
    if (s_testXp != 0 && !s_done.exchange(true))
    {
        const uint32_t xpObject = PPC_LOAD_U32(0x82F68C6C);
        if (xpObject != 0)
        {
            const uint32_t before = PPC_LOAD_U32(xpObject + 40);
            const auto r3 = ctx.r3, r4 = ctx.r4;
            ctx.r3.u64 = xpObject;
            ctx.r4.u64 = s_testXp;
            sub_8228B968(ctx, base);
            ctx.r3 = r3;
            ctx.r4 = r4;
            LOGFN("[test] FS_TEST_XP: +{} XP, level {} -> {}, XP now {}", s_testXp, before, PPC_LOAD_U32(xpObject + 40), PPC_LOAD_U32(xpObject + 36));
        }
        // FS_TEST_MENU_ENABLED=1: also allow buying before the story enables it. The menu is greyed out (Flash
        // "menuEnableState") until byte 864 or byte 661 of the player's upgrade object (global 0x82F68C80) is set;
        // the game's script command sub_82301C30 sets byte 864. Early saves (before that) can then test buying.
        const uint32_t upgrades = PPC_LOAD_U32(0x82F68C80);
        if (upgrades != 0 && getenv("FS_TEST_MENU_ENABLED") != nullptr)
        {
            PPC_STORE_U8(upgrades + 864, 1);
            LOGN("[test] FS_TEST_MENU_ENABLED: upgrade menu enabled");
        }
    }
    __imp__sub_822808A0(ctx, base);
}

// Test switch FS_LOG_UPGRADE_MENU=1: logs the commands the upgrade menu's Flash UI sends to the game
// (sub_82280C58 compares the command name with sub_8265C7B0 against UTF-16 names such as ActivatePower,
// ConfirmUpgrades, ShowMissingPointsError).
static thread_local bool t_inUpgradeMenuCommand = false;
static const bool s_logUpgradeMenu = getenv("FS_LOG_UPGRADE_MENU") != nullptr;

PPC_FUNC_IMPL(__imp__sub_82280C58);
PPC_FUNC(sub_82280C58)
{
    if (!s_logUpgradeMenu)
    {
        __imp__sub_82280C58(ctx, base);
        return;
    }
    t_inUpgradeMenuCommand = true;
    __imp__sub_82280C58(ctx, base);
    t_inUpgradeMenuCommand = false;
    const uint32_t xpObject = PPC_LOAD_U32(0x82F68C6C);
    if (xpObject != 0)
    {
        const auto r3 = ctx.r3;
        sub_8228B8F8(ctx, base); // points spent (sum over the upgrade slots)
        const uint32_t spent = ctx.r3.u32;
        ctx.r3 = r3;
        LOGFN("[upgrade menu] after command: level {} (+{} bonus), XP {}, points spent {}", PPC_LOAD_U32(xpObject + 40),
            PPC_LOAD_U32(xpObject + 44), PPC_LOAD_U32(xpObject + 36), spent);
    }
}

PPC_FUNC_IMPL(__imp__sub_8265C7B0);
PPC_FUNC(sub_8265C7B0)
{
    const uint32_t literal = ctx.r4.u32;
    __imp__sub_8265C7B0(ctx, base);
    if (s_logUpgradeMenu && t_inUpgradeMenuCommand && (ctx.r3.u32 & 0xFF) != 0 && literal != 0)
    {
        std::string name;
        for (uint32_t i = 0; i < 64; i++)
        {
            const uint16_t c = PPC_LOAD_U16(literal + i * 2);
            if (c == 0) break;
            name += char(c < 128 ? c : '?');
        }
        LOGFN("[upgrade menu] Flash command: {}", name);
    }
}

// ---------------------------------------------------------------------------------------------------------------
// sub_82CC1EA8(r3, status r4, record r5) -> r3: maps a status 0..3 to fields of a record (callers 0x82CC2368 and
// 0x82CC24CC, after a virtual read/write call). Found by the same check (the other "// ERROR" in the generated code).
// The translation returned without setting r3 for status > 3 (should be 0) and did nothing for status 3 (the
// PowerPC code falls through into the status 2 piece at 0x82CC1EC4, which the recompiler made a separate function).
PPC_FUNC(sub_82CC1EA8)
{
    const uint32_t status = ctx.r4.u32;
    const uint32_t rec = ctx.r5.u32;
    switch (status)
    {
    case 0: // 0x82CC1EF4
        ctx.r11.s64 = 0;
        ctx.r10.s64 = 2;
        PPC_STORE_U32(rec + 12, 0);
        ctx.r3.s64 = 1;
        PPC_STORE_U8(rec + 20, 2);
        PPC_STORE_U8(rec + 21, 0);
        break;
    case 1: // 0x82CC1ED4, falls into 0x82CC1EEC
        ctx.r11.s64 = -1;
        ctx.r10.s64 = 2;
        ctx.r9.s64 = 0;
        PPC_STORE_U32(rec + 12, 0xFFFFFFFFu);
        PPC_STORE_U8(rec + 20, 2);
        PPC_STORE_U8(rec + 21, 0);
        ctx.r3.s64 = 0;
        break;
    case 2: // 0x82CC1EC4
    case 3: // second bdz not taken: falls through to 0x82CC1EC4
        ctx.r11.s64 = 1;
        ctx.r3.s64 = 1;
        PPC_STORE_U8(rec + 20, 1);
        break;
    default: // 0x82CC1EEC
    {
        static std::atomic<uint32_t> s_count{0};
        if (s_count++ < 3)
            LOGFN("[recomp fix] sub_82CC1EA8 status {} -> 0", status);
        ctx.r3.s64 = 0;
        break;
    }
    }
}

// =============================================================================================
// The game's own heap (RtlFreeHeap, sub_8299C8D0). After 37 minutes of play the game stopped inside it: a D3D resource was
// released whose block header no longer was one (it claimed to be a big block with memory of its own, and the list links
// of that were garbage). A block whose header cannot be right, or that waits to be freed already, is now logged and left
// alone (a few bytes lost instead of a crash). Freed blocks now wait in a queue before they go back to the heap. A late write
// lands in memory nobody else uses yet, is logged (block, offset, what was there), and the block's header is put
// back. The contents are left as they are: the console's heap does not touch them either. FS_NO_HEAP_QUEUE=1: off.
// =============================================================================================
extern std::string CurrentGuestCallChain(int maxFrames);
namespace
{
    constexpr uint32_t HEAP_HEADER = 16, HEAP_WATCHED = 64; // bytes: entry header, and header + first contents compared
    constexpr size_t HEAP_QUEUE_BLOCKS = 4096, HEAP_QUEUE_BYTES = 4u << 20;
    struct FreedBlock { uint32_t heap, flags, address, size; uint8_t before[HEAP_WATCHED]; };
    std::mutex g_freedMutex;
    struct FreedQueue { std::deque<FreedBlock> blocks; size_t bytes = 0; };
    std::unordered_map<uint32_t, FreedQueue> g_freed; // one per heap: a free never takes the lock of another heap
    std::unordered_set<uint32_t> g_freedAddresses;
    uint64_t g_freedReleased = 0, g_freedLastMoved = 0; // blocks given back; of those, no longer the last one of the heap

    std::string HexBytes(const uint8_t* p, size_t n)
    {
        std::string s;
        for (size_t i = 0; i < n; i++) s += fmt::format("{}{:02X}", i && i % 4 == 0 ? " " : "", p[i]);
        return s;
    }

    uint32_t Word(const uint8_t* p) { return uint32_t(p[0]) << 24 | uint32_t(p[1]) << 16 | uint32_t(p[2]) << 8 | p[3]; }

    // A big block is in a list: both neighbours must point back at it.
    bool IsBigBlock(uint32_t address, const uint8_t* base)
    {
        const uint32_t entry = address - 48;
        auto usable = [](uint32_t a) { return a >= 0x10000 && a < 0x80000000 && (a & 3) == 0; };
        // (another thread may be changing the list this very moment: look again before calling it damaged)
        for (int i = 0; i < 5; i++)
        {
            const uint32_t next = Word(base + entry), last = Word(base + entry + 4);
            if (usable(next) && usable(last) && Word(base + next + 4) == entry && Word(base + last) == entry)
                return true;
            std::this_thread::sleep_for(std::chrono::microseconds(200));
        }
        return false;
    }

    void LogBadFree(const char* what, uint32_t heap, uint32_t address, const uint8_t* base)
    {
        static std::atomic<int> s_n{0};
        const int n = s_n++;
        if (n >= 60 && (n & 255) != 0)
            return;
        LOGFN_WARNING("[heap] free of 0x{:08X} (heap 0x{:08X}) left out, {} ({} so far): in front {} | header {} | contents {} |{}", address, heap, what, n + 1,
            HexBytes(base + address - 48, 32), HexBytes(base + address - HEAP_HEADER, HEAP_HEADER), HexBytes(base + address, 48), ::CurrentGuestCallChain(8));
    }

    // While a block waits the heap itself may change two things in its header, and they must stay as they are now: bytes
    // 2-3 (size of the block in front) and bit 4 of byte 5 (last block; cleared when the heap grows behind it).
    void CheckFreedBlock(const FreedBlock& b, uint8_t* base)
    {
        uint8_t* now = base + b.address - HEAP_HEADER;
        const uint32_t watched = std::min(b.size, HEAP_WATCHED);
        constexpr uint8_t LAST = 0x10;
        if (((now[5] ^ b.before[5]) & LAST) != 0)
        {
            std::lock_guard lock(g_freedMutex);
            g_freedLastMoved++;
        }
        uint32_t first = watched;
        for (uint32_t i = 0; i < watched && first == watched; i++)
            if (i != 2 && i != 3 && ((now[i] ^ b.before[i]) & (i == 5 ? uint8_t(~LAST) : 0xFF)) != 0) first = i;
        if (first == watched)
            return;
        static std::atomic<int> s_n{0};
        const int n = s_n++;
        if (n < 60 || (n & 255) == 0)
            LOGFN_WARNING("[heap] block 0x{:08X} ({} bytes) was written after it was freed, from byte {} on ({} so far): was {} | now {}", b.address, b.size - HEAP_HEADER,
                int(first) - int(HEAP_HEADER), n + 1, HexBytes(b.before, watched), HexBytes(now, watched));
        memcpy(now, b.before, 2);
        now[4] = b.before[4];
        now[5] = uint8_t((b.before[5] & ~LAST) | (now[5] & LAST));
        memcpy(now + 6, b.before + 6, HEAP_HEADER - 6);
    }
}

// Which blocks the heap has given out (RtlAllocateHeap sub_8299C008, RtlReAllocateHeap sub_8299CBC8). A free of a block
// that was freed already and not given out again, or of one the heap never gave out, would damage the heap (the crashes
// after 22, 37 and 54 minutes): it is logged with who freed it and left out (a few bytes lost instead of a damaged heap).
// FS_NO_HEAP_TRACK=1: off.
namespace
{
    std::mutex g_liveMutex;
    ankerl::unordered_dense::map<uint32_t, bool> g_blocks; // true: given out now; false: freed and not given out again

    bool HeapTracking() { static const bool s_on = getenv("FS_NO_HEAP_TRACK") == nullptr; return s_on; }

    void NoteGivenOut(uint32_t address)
    {
        if (address == 0 || !HeapTracking())
            return;
        std::lock_guard lock(g_liveMutex);
        g_blocks[address] = true;
    }

    enum class FreeKind { Known, Twice, Unknown };

    FreeKind NoteFreed(uint32_t address)
    {
        if (!HeapTracking())
            return FreeKind::Known;
        std::lock_guard lock(g_liveMutex);
        auto it = g_blocks.find(address);
        if (it == g_blocks.end())
            return FreeKind::Unknown;
        if (!it->second)
            return FreeKind::Twice;
        it->second = false;
        return FreeKind::Known;
    }

    std::pair<size_t, size_t> BlockCounts()
    {
        std::lock_guard lock(g_liveMutex);
        size_t live = 0;
        for (const auto& [address, given] : g_blocks) live += given;
        return { live, g_blocks.size() - live };
    }
}

PPC_FUNC_IMPL(__imp__sub_8299C008);
PPC_FUNC(sub_8299C008)
{
    __imp__sub_8299C008(ctx, base);
    NoteGivenOut(ctx.r3.u32);
}

PPC_FUNC_IMPL(__imp__sub_8299CBC8);
PPC_FUNC(sub_8299CBC8)
{
    __imp__sub_8299CBC8(ctx, base);
    NoteGivenOut(ctx.r3.u32);
}

PPC_FUNC_IMPL(__imp__sub_8299C8D0);
PPC_FUNC(sub_8299C8D0)
{
    static const bool s_off = getenv("FS_NO_HEAP_QUEUE") != nullptr;
    const uint32_t heap = ctx.r3.u32, flags = ctx.r4.u32, address = ctx.r5.u32;
    if (s_off || address == 0)
    {
        __imp__sub_8299C8D0(ctx, base);
        return;
    }
    {
        std::lock_guard lock(g_freedMutex);
        if (g_freedAddresses.count(address) != 0)
        {
            LogBadFree("it was freed already", heap, address, base);
            ctx.r3.u64 = 1;
            return;
        }
    }
    switch (NoteFreed(address))
    {
    case FreeKind::Twice:
        LogBadFree("it was freed before and not given out again", heap, address, base);
        ctx.r3.u64 = 1;
        return;
    case FreeKind::Unknown:
        {
            static std::atomic<int> s_n{0};
            const int n = s_n++;
            if (n < 60 || (n & 255) == 0)
                LOGFN_WARNING("[heap] free of 0x{:08X} (heap 0x{:08X}) left out, a block the heap did not give out ({} so far): header {} |{}", address, heap, n + 1,
                    HexBytes(base + address - HEAP_HEADER, HEAP_HEADER), ::CurrentGuestCallChain(10));
        }
        ctx.r3.u64 = 1;
        return;
    case FreeKind::Known:
        break;
    }
    const uint8_t* header = base + address - HEAP_HEADER;
    if ((header[5] & 0x08) != 0 && !IsBigBlock(address, base))
    {
        LogBadFree("its header is damaged", heap, address, base);
        ctx.r3.u64 = 1;
        return;
    }
    const uint32_t size = (uint32_t(header[0]) << 8 | header[1]) * 16;
    // (bit 3 of byte 5: a big block with memory of its own)
    // (bit 0 of the flags: the caller does the locking, so the free cannot be moved to another moment)
    const bool unlocked = ((flags | Word(base + heap + 24)) & 1) != 0;
    if ((header[5] & 0x08) != 0 || unlocked || size < HEAP_HEADER || size > 0x10000)
    {
        __imp__sub_8299C8D0(ctx, base);
        return;
    }
    if ((header[5] & 0x10) == 0) // not the last one: the next header knows this block's size
    {
        const uint8_t* next = header + size;
        const uint32_t back = (uint32_t(next[2]) << 8 | next[3]) * 16;
        static std::atomic<int> s_n{0};
        if (back != size && s_n++ < 40)
            LOGFN_WARNING("[heap] the header behind block 0x{:08X} ({} bytes) is damaged: {} | end of the block {} |{}", address, size - HEAP_HEADER, HexBytes(next, 32), HexBytes(next - 32, 32),
                ::CurrentGuestCallChain(10));
    }
    std::vector<FreedBlock> leaving;
    {
        std::lock_guard lock(g_freedMutex);
        FreedBlock b{ heap, flags, address, size, {} };
        memcpy(b.before, header, std::min(size, HEAP_WATCHED));
        FreedQueue& q = g_freed[heap];
        q.blocks.push_back(b);
        g_freedAddresses.insert(address);
        q.bytes += size;
        while (q.blocks.size() > HEAP_QUEUE_BLOCKS || q.bytes > HEAP_QUEUE_BYTES)
        {
            leaving.push_back(q.blocks.front());
            g_freedAddresses.erase(q.blocks.front().address);
            q.bytes -= q.blocks.front().size;
            q.blocks.pop_front();
            if (++g_freedReleased == 1000 || g_freedReleased % 50000 == 0)
            {
                const auto [live, dead] = BlockCounts();
                LOGFN("[heap] {} blocks given back so far, {} of them no longer the last one; {} heaps; {} blocks given out now, {} freed", g_freedReleased,
                    g_freedLastMoved, g_freed.size(), live, dead);
            }
        }
    }
    // FS_TEST_HEAP_TWICE=n: every nth block is freed a second time on purpose, to test the check above.
    static const int s_twice = getenv("FS_TEST_HEAP_TWICE") ? atoi(getenv("FS_TEST_HEAP_TWICE")) : 0;
    static std::atomic<int> s_frees{0};
    for (const FreedBlock& b : leaving)
    {
        CheckFreedBlock(b, base);
        ctx.r3.u64 = b.heap; ctx.r4.u64 = b.flags; ctx.r5.u64 = b.address;
        __imp__sub_8299C8D0(ctx, base);
        if (s_twice != 0 && ++s_frees % s_twice == 0)
        {
            ctx.r3.u64 = b.heap; ctx.r4.u64 = b.flags; ctx.r5.u64 = b.address;
            sub_8299C8D0(ctx, base);
        }
    }
    ctx.r3.u64 = 1;
}

// =============================================================================================
// Joining free blocks (RtlpCoalesceFreeBlocks, sub_8299A7C0) and giving big ones back (sub_8299B6D0). The game stopped twice in
// here (after 37 and 22 minutes, same caller): the free neighbour a block was joined with no longer had a header, so the
// heap looked up a segment that does not exist. A neighbour is joined only if it really is a free block of the same segment: sizes
// that agree and list links that point back. Otherwise it is logged and stays where it is (a few bytes lost). The heap holds
// its lock all along. FS_NO_HEAP_JOIN_CHECK=1: off.
// FS_TEST_HEAP_DAMAGE=n damages every nth neighbour on purpose, to test this.
// =============================================================================================
namespace
{
    constexpr uint32_t HEAP_SEGMENTS = 64, SEGMENT_FIRST = 40, SEGMENT_END = 44; // table at heap + 96; first entry and end of a segment
    constexpr uint8_t ENTRY_BUSY = 0x01, ENTRY_LAST = 0x10;

    uint32_t Half(const uint8_t* p) { return uint32_t(p[0]) << 8 | p[1]; }

    uint32_t SegmentAt(uint32_t heap, uint32_t index, const uint8_t* base)
    {
        return index < HEAP_SEGMENTS ? Word(base + heap + 96 + index * 4) : 0;
    }

    bool InSegment(uint32_t segment, uint32_t entry, const uint8_t* base)
    {
        return segment != 0 && entry >= Word(base + segment + SEGMENT_FIRST) && entry < Word(base + segment + SEGMENT_END);
    }

    // The header says which segment a block is in. The address says it as well: if they disagree the header is put right.
    bool RepairSegment(uint32_t heap, uint32_t entry, uint8_t* base)
    {
        if (InSegment(SegmentAt(heap, base[entry + 4], base), entry, base))
            return true;
        for (uint32_t i = 0; i < HEAP_SEGMENTS; i++)
        {
            if (!InSegment(SegmentAt(heap, i, base), entry, base))
                continue;
            static std::atomic<int> s_n{0};
            if (s_n++ < 60)
                LOGFN_WARNING("[heap] block 0x{:08X}: segment {} in its header, {} by its address; put right: {}", entry + HEAP_HEADER, base[entry + 4], i, HexBytes(base + entry, 48));
            base[entry + 4] = uint8_t(i);
            return true;
        }
        return false;
    }

    bool IsFreeBlock(uint32_t heap, uint32_t entry, uint32_t segmentIndex, const uint8_t* base)
    {
        if (base[entry + 4] != segmentIndex || !InSegment(SegmentAt(heap, segmentIndex, base), entry, base) || Half(base + entry) == 0)
            return false;
        auto usable = [](uint32_t a) { return a >= 0x10000 && a < 0x80000000 && (a & 3) == 0; };
        const uint32_t links = entry + 8, next = Word(base + links), last = Word(base + links + 4);
        return usable(next) && usable(last) && Word(base + next + 4) == links && Word(base + last) == links;
    }

    void LogBadNeighbour(const char* which, uint32_t entry, uint32_t units, uint32_t neighbour, const uint8_t* base)
    {
        static std::atomic<int> s_n{0};
        const int n = s_n++;
        if (n >= 60 && (n & 255) != 0)
            return;
        LOGFN_WARNING("[heap] block 0x{:08X} ({} bytes) not joined with the one {} it (0x{:08X}), which is no free block ({} so far): own header {} | in front of it {} | its header {} |{}",
            entry + HEAP_HEADER, units * 16, which, neighbour + HEAP_HEADER, n + 1, HexBytes(base + entry, HEAP_HEADER), HexBytes(base + neighbour - 32, 32), HexBytes(base + neighbour, 64),
            ::CurrentGuestCallChain(10));
    }
}

PPC_FUNC_IMPL(__imp__sub_8299A7C0);
PPC_FUNC(sub_8299A7C0)
{
    static const bool s_off = getenv("FS_NO_HEAP_JOIN_CHECK") != nullptr;
    static const int s_damage = getenv("FS_TEST_HEAP_DAMAGE") ? atoi(getenv("FS_TEST_HEAP_DAMAGE")) : 0; // every nth one: the damage that closed the game
    static std::atomic<int> s_joins{0};
    const uint32_t heap = ctx.r3.u32, entry = ctx.r4.u32, units = PPC_LOAD_U32(ctx.r5.u32);
    if (s_off || !RepairSegment(heap, entry, base))
    {
        __imp__sub_8299A7C0(ctx, base);
        return;
    }
    const uint8_t segment = base[entry + 4];
    const uint32_t unitsInFront = Half(base + entry + 2);
    // (the first one of a segment has the segment's own header in front: never joined)
    if (unitsInFront != 0 && entry != Word(base + SegmentAt(heap, segment, base) + SEGMENT_FIRST))
    {
        const uint32_t front = entry - unitsInFront * 16;
        const bool inside = InSegment(SegmentAt(heap, segment, base), front, base);
        const bool joins = inside && (base[front + 5] & ENTRY_BUSY) == 0;
        if (s_damage != 0 && joins && ++s_joins % s_damage == 0)
            base[front + 4] = 0x3F;
        if (joins)
            RepairSegment(heap, front, base);
        if (!inside || (joins && (Half(base + front) != unitsInFront || !IsFreeBlock(heap, front, segment, base))))
        {
            LogBadNeighbour("in front of", entry, units, inside ? front : entry, base);
            PPC_STORE_U16(entry + 2, 0); // as if it were the first one: never joined with what is in front
        }
    }
    uint32_t hidden = 0;
    if ((base[entry + 5] & ENTRY_LAST) == 0)
    {
        const uint32_t behind = entry + units * 16;
        const bool joins = InSegment(SegmentAt(heap, segment, base), behind, base) && (base[behind + 5] & ENTRY_BUSY) == 0;
        if (joins && RepairSegment(heap, behind, base) && !IsFreeBlock(heap, behind, segment, base))
        {
            LogBadNeighbour("behind", entry, units, behind, base);
            base[behind + 5] |= ENTRY_BUSY; // only while the heap looks at it
            hidden = behind;
        }
    }
    __imp__sub_8299A7C0(ctx, base);
    if (hidden != 0)
        base[hidden + 5] &= uint8_t(~ENTRY_BUSY);
}

PPC_FUNC_IMPL(__imp__sub_8299B6D0);
PPC_FUNC(sub_8299B6D0)
{
    const uint32_t heap = ctx.r3.u32, entry = ctx.r4.u32;
    if (!RepairSegment(heap, entry, base))
    {
        LogBadNeighbour("at", entry, ctx.r5.u32, entry, base);
        return; // in no segment of this heap: left alone
    }
    __imp__sub_8299B6D0(ctx, base);
}
