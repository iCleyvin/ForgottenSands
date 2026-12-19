#!/usr/bin/env python3
"""local_registers.py <folder with ppc_recomp.*.cpp> <output folder>

Keeps the guest's registers in C++ locals inside each translated function.

Every guest load and store is atomic on ARM (fs_ppc_overrides.h), and the compiler may not keep a value of `ctx` in a
host register across an atomic access: each one wrote back and read again every guest register in use. Here a function
copies the registers it uses from ctx at its start, writes the changed ones back before every call and return, and reads
the ones it still needs again after every call. Nothing is guessed about what a callee uses, so callers, callees and the
runtime see the same ctx as before. Functions with setjmp / longjmp or nested blocks are left alone.

The register save / restore helpers (__savegprlr_N ...) are placed inline; their stack area is private to the thread, so
it needs no ordering. Other accesses relative to r1 keep their ordering but not the alignment test (r1 is aligned).
"""
import concurrent.futures, glob, os, re, shutil, sys

REG = re.compile(r'ctx\.([rfv]\d+)\b')
ASSIGNED = re.compile(r'\bctx\.([rf]\d+)\.(\w+)(?:\[\w+\])?\s*((?:[-+*/|&^]|<<|>>)?)=(?!=)')
VECTOR_SET = re.compile(r'^\s*simde_mm_store_(?:si128|ps|pd)\((?:\(simde__m128i\*\))?ctx\.(v\d+)\.')
CALL = re.compile(r'^\s*(?:\w+\(ctx, base\)|PPC_CALL_INDIRECT_FUNC\(.*\));$')
LABEL = re.compile(r'^(loc_\w+):')
GOTO = re.compile(r'\bgoto (loc_\w+);')
HELPER = re.compile(r'^\s*(__(?:save|rest)(?:gprlr|fpr|vmx)_\d+)\(ctx, base\);$')
STACK = re.compile(r'PPC_(LOAD|STORE)_U(8|16|32|64)\((ctx\.r1\.u32 \+ (-?\d+))([,)])')
FRAME = re.compile(r'^\s*ea = (-?\d+) \+ ctx\.r1\.u32;$')
EA_STORE = re.compile(r'PPC_STORE_U(8|16|32|64)\(ea,')
TYPE = {'r': 'PPCRegister', 'f': 'PPCRegister', 'v': 'PPCVRegister'}


def functions(text):
    """Yields (start, end) of each function body: the lines between 'PPC_FUNC_IMPL(..) {' and '}'."""
    for m in re.finditer(r'^PPC_FUNC_IMPL\(\w+\) \{\n', text, re.M):
        yield m.end(), text.index('\n}\n', m.end() - 1) + 1


def load_helpers(texts):
    helpers = {}
    for text in texts:
        for m in re.finditer(r'^PPC_FUNC_IMPL\(__imp__(__(?:save|rest)(?:gprlr|fpr|vmx)_\d+)\) \{\n', text, re.M):
            body = text[m.end():text.index('\n}\n', m.end() - 1) + 1].split('\n')
            lines = [l for l in body if l.strip() and 'PPC_FUNC_PROLOGUE' not in l and not l.strip().startswith('//')]
            if lines and lines[-1].strip() == 'return;':
                lines.pop()
            if any('goto' in l or 'return' in l or 'loc_' in l or 'base)' in l or re.match(r'\s*\w+ \w+\{\};', l) for l in lines):
                # (a local `ea` or a call: only inline what is straight-line code on ctx)
                if not all(re.match(r'\s*uint32_t ea\{\};|\s*ea = |\s*ctx\.|\s*PPC_|\s*simde', l) for l in lines):
                    continue
            helpers[m[1]] = [re.sub(r'PPC_(LOAD|STORE)_U', r'PPC_PRIVATE_\1_U', l) for l in lines]
    return helpers


def stack_access(m):
    return f'PPC_ALIGNED_{m[1]}_U{m[2]}({m[3]}{m[5]}' if int(m[4]) % (int(m[2]) // 8) == 0 else m[0]


class Line:
    """What one line does: registers read, (maybe) changed and completely overwritten, as bit masks, and where it leads."""
    __slots__ = ('text', 'reads', 'sets', 'kills', 'call', 'ret', 'targets', 'falls', 'dirty', 'live')

    def __init__(self, text, bits, inside_loop):
        s = text.strip()
        self.text, self.reads, self.sets, self.kills, self.dirty, self.live = text, 0, 0, 0, 0, 0
        self.call = self.ret = False
        self.targets, self.falls = [], True
        if not s or s.startswith('//'):
            return
        self.call = CALL.match(text) is not None
        if not self.call and '(ctx, base)' in text:
            raise ValueError('call form not known: ' + text)
        self.ret = re.search(r'\breturn;', s) is not None
        self.targets = GOTO.findall(s)
        self.falls = not (s.startswith('goto ') or s == 'return;' or s.startswith('__builtin_unreachable') or s.startswith('__builtin_trap'))
        regs = REG.findall(text)
        if not regs:
            return
        for r in regs:
            self.reads |= bits[r]
        for r, field, operation in ASSIGNED.findall(text):
            self.sets |= bits[r]
            if not operation and field in ('u64', 's64', 'f64') and regs.count(r) == 1 and s.startswith('ctx.') and not inside_loop:
                self.kills |= bits[r]
        v = VECTOR_SET.match(text)
        if v:
            self.sets |= bits[v[1]]
            if regs.count(v[1]) == 1 and not inside_loop:
                self.kills |= bits[v[1]]
        elif not s.startswith(('ctx.r', 'ctx.f', 'PPC_', 'ea = ')):
            for r in regs: # (a loop, memcpy ...: a vector register here may be changed)
                if r[0] == 'v':
                    self.sets |= bits[r]
        self.reads &= ~self.kills


def analyse(lines):
    """Fills `dirty` (registers changed since the last write-back, before the line) and `live` (read later, after the line)."""
    at = {m[1]: i for i, l in enumerate(lines) if (m := LABEL.match(l.text))}
    after = [[] for _ in lines]
    switch = None
    for i, l in enumerate(lines):
        s = l.text.strip()
        after[i] = [at[t] for t in l.targets]
        if l.falls and i + 1 < len(lines):
            after[i].append(i + 1)
        if s.startswith('switch '):
            switch = i
        elif s.startswith(('case ', 'default:')):
            after[switch].append(i)
    work = [0]
    seen = [False] * len(lines)
    while work:
        i = work.pop()
        while True:
            l = lines[i]
            seen[i] = True
            dirty = 0 if l.call else l.dirty | l.sets
            nexts = [n for n in after[i] if not seen[n] or dirty & ~lines[n].dirty]
            for n in nexts:
                lines[n].dirty |= dirty
            if not nexts:
                break
            work += nexts[1:]
            i = nexts[0]
    before = [[] for _ in lines]
    for i, t in enumerate(after):
        for n in t:
            before[n].append(i)
    live_in = [0] * len(lines)
    work = list(range(len(lines)))
    while work:
        i = work.pop()
        l = lines[i]
        value = l.dirty | l.reads if l.call else (l.live & ~l.kills) | l.reads | (l.dirty if l.ret or (l.falls and i + 1 == len(lines)) else 0)
        if l.falls and i + 1 == len(lines):
            value |= l.sets & ~l.kills
        if value & ~live_in[i]:
            live_in[i] |= value
            for p in before[i]:
                lines[p].live |= live_in[i]
                work.append(p)
    return live_in[0]


def convert(body, helpers, stats):
    if 'SETJMP' in body or 'LONGJMP' in body or 'ctx.' not in body or re.search(r'^\s*(?:if \(.*\) |else )\{$', body, re.M):
        stats['left'] += 1
        return body
    prologue = '\tPPC_FUNC_PROLOGUE();\n'
    if not body.startswith(prologue):
        raise ValueError('no prologue')
    texts = []
    for text in body[len(prologue):].rstrip('\n').split('\n'):
        if text.strip().startswith('//'):
            continue
        h = HELPER.match(text)
        texts += helpers[h[1]] if h and h[1] in helpers else [text]
    for i, text in enumerate(texts):
        text = STACK.sub(stack_access, text)
        f = FRAME.match(texts[i - 1]) if i else None
        if f and (e := EA_STORE.search(text)) and int(f[1]) % (int(e[1]) // 8) == 0:
            text = EA_STORE.sub(lambda m: f'PPC_ALIGNED_STORE_U{m[1]}(ea,', text)
        texts[i] = text
    names = sorted(set(REG.findall('\n'.join(texts))), key=lambda r: (r[0], int(r[1:])))
    bits = {r: 1 << i for i, r in enumerate(names)}
    lines = [Line(t, bits, i > 0 and texts[i - 1].strip().startswith('for ')) for i, t in enumerate(texts)]
    entry = analyse(lines)

    def write_back(mask):
        return ''.join(f' ctx.{r} = L_{r};' for r in names if mask & bits[r])

    out = [f'\t{TYPE[r[0]]} L_{r}' + (f' = ctx.{r};' if entry & bits[r] else ';') for r in names]
    for l in lines:
        text = REG.sub(r'L_\1', l.text)
        if l.call:
            out += ['\t' + write_back(l.dirty), text, '\t' + ''.join(f' L_{r} = ctx.{r};' for r in names if l.live & bits[r])]
        elif l.ret:
            out.append(re.sub(r'\breturn;', '{' + write_back(l.dirty) + ' return; }', text))
        else:
            out.append(text)
    if lines[-1].falls:
        out.append('\t' + write_back(0 if lines[-1].call else lines[-1].dirty | lines[-1].sets))
    stats['done'] += 1
    return prologue + '\n'.join(out) + '\n'


def convert_file(args):
    path, out, helpers = args
    text, stats, parts, at = open(path).read(), {'done': 0, 'left': 0}, [], 0
    for start, end in functions(text):
        parts += [text[at:start], convert(text[start:end], helpers, stats)]
        at = end
    result = ''.join(parts) + text[at:]
    target = os.path.join(out, os.path.basename(path))
    if not os.path.exists(target) or open(target).read() != result:
        open(target, 'w').write(result)
    return stats


def main():
    source, out = sys.argv[1:3]
    os.makedirs(out, exist_ok=True)
    files = sorted(glob.glob(os.path.join(source, 'ppc_recomp.*.cpp')))
    helpers = load_helpers(open(f).read() for f in files)
    for f in glob.glob(os.path.join(source, '*')):
        if f not in files:
            shutil.copy2(f, out)
    with concurrent.futures.ProcessPoolExecutor() as pool:
        stats = list(pool.map(convert_file, [(f, out, helpers) for f in files]))
    print(f"{sum(s['done'] for s in stats)} functions with local registers, {sum(s['left'] for s in stats)} unchanged, {len(helpers)} helpers inline")


if __name__ == '__main__':
    main()
