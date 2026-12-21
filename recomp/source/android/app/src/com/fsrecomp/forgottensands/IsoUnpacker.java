package com.fsrecomp.forgottensands;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Step 37: unpacks the wanted files of an Xbox 360 game disc image (XDVDFS, at 0 / 0x2080000 / 0xFD90000 / 0x18300000)
 * into a folder.
 * The same reading as the PC version's src/runtime/kernel/io/iso_extract.cpp. Plain Java (tested on the PC too).
 * The image may be packed in a ZIP (DiscImage), which is read from its start onwards: the folder tables and the files
 * are therefore read in the order they lie on the disc.
 */
public final class IsoUnpacker implements GameCopy {
    public interface Progress extends GameCopy.Progress { }

    private static final long SECTOR = 2048;
    private static final long[] PARTITIONS = { 0L, 0x2080000L, 0xFD90000L, 0x18300000L };
    private static final int MAX_DEPTH = 32;
    /** What all the folder tables of a disc may take together. Real ones take a few hundred KB. */
    private static final long MAX_TABLES = 16 << 20;
    private static final int HASH_STEP = 1 << 20;

    /** How ZIP, 7z and RAR files start. */
    private static final int[] COMPRESSED_STARTS = { 0x04034B50, 0xAFBC7A37, 0x21726152 };
    /** A file being copied: it gets its own name once it is whole. */
    static final String UNFINISHED = ".part";

    private final DiscImage image;
    private final Predicate<String> wanted;
    private final long base;
    /** Every file of the disc whose name is safe, in the order of the disc. */
    private final List<Entry> files = new ArrayList<>();
    private final long total;
    private long tables;

    /** {@code wanted} is asked about every file by its path on the disc, such as "Videos/Intro.bik". */
    public IsoUnpacker(FileChannel ch, Predicate<String> wanted) throws IOException {
        this(DiscImage.of(ch, 0, ch.size()), wanted);
    }

    IsoUnpacker(DiscImage image, Predicate<String> wanted) throws IOException {
        this.image = image;
        this.wanted = wanted;
        base = findPartition();
        ByteBuffer volume = read(base + 0x10000, 28);
        readTables(volume.getInt(20) & 0xFFFFFFFFL, volume.getInt(24) & 0xFFFFFFFFL);
        long t = 0;
        for (Entry e : files) if (wanted.test(e.path)) t += e.size;
        total = t;
    }

    /** The bytes the wanted files take. */
    @Override public long size() { return total; }

    /** Whether it is the game, in the release this app was made from. */
    public boolean isSupportedGame() throws IOException {
        for (Entry e : files)
            if (e.path.equalsIgnoreCase(GameFiles.EXECUTABLE)) return GameFiles.SUPPORTED.equals(sha256(e));
        return false;
    }

    @Override public void check() throws IOException {
        if (!isSupportedGame()) throw new DiscException(DiscException.Problem.OTHER_GAME);
        Map<String, Long> sizes = new HashMap<>();
        for (Entry e : files) sizes.put(e.path.toLowerCase(Locale.ROOT), e.size);
        GameFiles.checkNeeded(wanted, path -> sizes.getOrDefault(path.toLowerCase(Locale.ROOT), -1L));
    }

    /** Copies the wanted files into {@code to}, in the order they lie on the disc. */
    @Override public void unpack(File to, GameCopy.Progress progress) throws IOException {
        long[] done = { 0 };
        for (Entry e : files)
            if (wanted.test(e.path)) copyFile(e, new File(to, e.path), n -> {
                done[0] += n;
                if (progress != null) progress.update(done[0], total);
            });
    }

    private static final class Entry { String name, path; long sector, size; boolean dir; int depth; }

    private ByteBuffer read(long pos, int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);
        image.read(b, pos);
        b.flip();
        return b;
    }

    private long findPartition() throws IOException {
        for (long p : PARTITIONS) {
            if (p + 0x10000 + 28 > image.size()) continue;
            if (new String(read(p + 0x10000, 28).array(), 0, 20, "US-ASCII").equals("MICROSOFT*XBOX*MEDIA")) return p;
        }
        throw new DiscException(isCompressed() ? DiscException.Problem.COMPRESSED : DiscException.Problem.NOT_A_DISC);
    }

    private boolean isCompressed() throws IOException {
        if (image.size() < 4) return false;
        int start = read(0, 4).getInt(0);
        for (int known : COMPRESSED_STARTS)
            if (start == known) return true;
        return false;
    }

    private String sha256(Entry e) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (long at = 0; at < e.size; at += HASH_STEP)
                digest.update(read(base + e.sector * SECTOR + at, (int) Math.min(HASH_STEP, e.size - at)));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) { // every Android has it
            throw new IllegalStateException(impossible);
        }
    }

    private List<Entry> dir(Entry table) throws IOException {
        List<Entry> out = new ArrayList<>();
        long size = table.size;
        if (size == 0) return out;
        ByteBuffer d = read(base + table.sector * SECTOR, (int) size);
        int p = 0;
        while (p + 14 <= size) {
            if ((d.get(p) & 0xFF) == 0xFF && (d.get(p + 1) & 0xFF) == 0xFF) { p = (int) ((p / SECTOR + 1) * SECTOR); continue; }
            Entry e = new Entry();
            e.sector = d.getInt(p + 4) & 0xFFFFFFFFL;
            e.size = d.getInt(p + 8) & 0xFFFFFFFFL;
            int attr = d.get(p + 12) & 0xFF, len = d.get(p + 13) & 0xFF;
            if (len == 0 || p + 14 + len > size) break;
            e.name = new String(d.array(), p + 14, len, "ISO-8859-1");
            e.path = table.path + e.name;
            e.dir = (attr & 0x10) != 0;
            e.depth = table.depth + 1;
            out.add(e);
            p = (p + 14 + len + 3) & ~3;
        }
        return out;
    }

    private static boolean safe(String n) {
        return !n.isEmpty() && !n.equals(".") && !n.equals("..") && n.indexOf('/') < 0 && n.indexOf('\\') < 0 && n.indexOf(':') < 0;
    }

    /**
     * Reads every folder table, the next one always the nearest ahead of where the image stands (for a packed image,
     * stepping back starts it over), and makes sure that no file of the disc ends past the image: better to know before
     * copying 5 GB.
     */
    private void readTables(long rootSector, long rootSize) throws IOException {
        Comparator<Entry> byPlace = Comparator.<Entry>comparingLong(e -> e.sector).thenComparing(e -> e.path);
        TreeSet<Entry> pending = new TreeSet<>(byPlace);
        Entry root = new Entry();
        root.path = ""; root.sector = rootSector; root.size = rootSize;
        pending.add(root);
        while (!pending.isEmpty()) {
            Entry probe = new Entry();
            probe.path = "";
            probe.sector = Math.max(0, (image.position() - base) / SECTOR);
            Entry next = pending.ceiling(probe);
            if (next == null) next = pending.first();
            pending.remove(next);
            // Whole sectors: folders that contain each other many times run out too, however small they are.
            tables += (next.size + SECTOR - 1) / SECTOR * SECTOR;
            if (next.depth > MAX_DEPTH || tables > MAX_TABLES) throw new DiscException(DiscException.Problem.DAMAGED);
            for (Entry e : dir(next)) {
                if (!safe(e.name)) continue;
                if (e.dir) {
                    e.path += "/";
                    pending.add(e);
                    continue;
                }
                if (base + e.sector * SECTOR + e.size > image.size()) throw new DiscException(DiscException.Problem.TRUNCATED, e.path);
                files.add(e);
            }
        }
        files.sort(byPlace);
    }

    private void copyFile(Entry e, File to, DiscImage.Copied copied) throws IOException {
        File folder = to.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs())
            throw new DiscException(DiscException.Problem.WRITE_FAILED, e.path + ": the folder " + folder + " could not be made");
        File unfinished = new File(to.getPath() + UNFINISHED);
        try {
            try (FileOutputStream out = create(unfinished, e.path); FileChannel oc = out.getChannel()) {
                image.copy(base + e.sector * SECTOR, e.size, oc, copied);
            } catch (DiscException problem) {
                throw problem.detail.isEmpty() ? new DiscException(problem.problem, e.path) : problem;
            } catch (IOException copying) {
                throw new DiscException(DiscException.Problem.COPY_FAILED, DiscException.about(e.path, copying));
            }
            if (!unfinished.renameTo(to)) throw new DiscException(DiscException.Problem.WRITE_FAILED, e.path + ": rename failed");
        } finally {
            unfinished.delete(); // still there only if something failed
        }
    }

    private static FileOutputStream create(File file, String path) throws DiscException {
        try {
            return new FileOutputStream(file);
        } catch (java.io.FileNotFoundException e) {
            throw new DiscException(DiscException.Problem.WRITE_FAILED, DiscException.about(path, e));
        }
    }

    /** PC test: java IsoUnpacker <disc.iso or .zip> <out folder> [language of the phone, such as es] */
    public static void main(String[] args) throws IOException {
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(args[0], "r")) {
            GameFiles.Language language = GameFiles.bestFor(args.length > 2 ? args[2] : "en", GameFiles.LANGUAGES);
            GameCopy copy = GameCopy.open(f.getChannel(), GameFiles.toPlayIn(language), null);
            System.out.println(copy.size() + " bytes");
            copy.check();
            final long[] last = { -1 };
            copy.unpack(new File(args[1]), (d, t) -> {
                long pct = t > 0 ? d * 100 / t : 0;
                if (pct / 10 != last[0] / 10) { last[0] = pct; System.out.println(pct + "%"); }
            });
        }
    }
}
