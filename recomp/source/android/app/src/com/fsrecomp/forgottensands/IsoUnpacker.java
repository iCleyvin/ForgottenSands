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
import java.util.List;
import java.util.function.Predicate;

/**
 * Step 37: unpacks the wanted files of an Xbox 360 game disc image (XDVDFS, at 0 / 0x2080000 / 0xFD90000 / 0x18300000)
 * into a folder.
 * The same reading as the PC version's src/runtime/kernel/io/iso_extract.cpp. Plain Java (tested on the PC too).
 */
public final class IsoUnpacker {
    public interface Progress { void update(long done, long total); }

    /** What is wrong with a disc image. */
    public enum Problem { NOT_A_DISC, COMPRESSED, TRUNCATED, DAMAGED }

    public static final class DiscException extends IOException {
        public final Problem problem;
        DiscException(Problem problem) { super(problem.name()); this.problem = problem; }
    }

    private static final long SECTOR = 2048;
    private static final long[] PARTITIONS = { 0L, 0x2080000L, 0xFD90000L, 0x18300000L };
    private static final int MAX_DEPTH = 32;
    /** What all the folder tables of a disc may take together. Real ones take a few hundred KB. */
    private static final long MAX_TABLES = 16 << 20;
    private static final long HASH_STEP = 1 << 20;
    private static final String EXECUTABLE = "default.xex";
    /** SHA-256 of the executable the game's code was translated from (main.cpp checks the same file by its XXH3). */
    private static final String SUPPORTED = "b2b1593e27b99bae4974e084fefcb069e9436d017144e6268e102e3163c806ac";

    /** How ZIP, 7z and RAR files start. */
    private static final int[] COMPRESSED_STARTS = { 0x04034B50, 0xAFBC7A37, 0x21726152 };
    /** A file being copied: it gets its own name once it is whole. */
    private static final String UNFINISHED = ".part";

    private final FileChannel ch;
    private final Predicate<String> wanted;
    private final long base, root, rootSize, total;
    private Progress progress;
    private long done;
    private long tables;

    /** {@code wanted} is asked about every file by its path on the disc, such as "Videos/Intro.bik". */
    public IsoUnpacker(FileChannel ch, Predicate<String> wanted) throws IOException {
        this.ch = ch;
        this.wanted = wanted;
        base = findPartition();
        ByteBuffer volume = read(base + 0x10000, 28);
        root = volume.getInt(20) & 0xFFFFFFFFL;
        rootSize = volume.getInt(24) & 0xFFFFFFFFL;
        total = measure(root, rootSize, "", 0);
    }

    /** The bytes the wanted files take. */
    public long size() { return total; }

    /** Whether it is the game, in the release this app was made from. */
    public boolean isSupportedGame() throws IOException {
        for (Entry e : dir(root, rootSize))
            if (!e.dir && e.name.equalsIgnoreCase(EXECUTABLE)) return SUPPORTED.equals(sha256(e));
        return false;
    }

    /** Copies the wanted files into {@code to}. */
    public void unpack(File to, Progress progress) throws IOException {
        this.progress = progress;
        done = 0;
        copyDir(root, rootSize, "", to, 0);
    }

    private static final class Entry { String name; long sector, size; boolean dir; }

    private ByteBuffer read(long pos, int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);
        while (b.hasRemaining()) {
            int r = ch.read(b, pos + b.position());
            if (r < 0) throw new DiscException(Problem.TRUNCATED);
        }
        b.flip();
        return b;
    }

    private long findPartition() throws IOException {
        for (long p : PARTITIONS) {
            if (p + 0x10000 + 28 > ch.size()) continue;
            if (new String(read(p + 0x10000, 28).array(), 0, 20, "US-ASCII").equals("MICROSOFT*XBOX*MEDIA")) return p;
        }
        throw new DiscException(isCompressed() ? Problem.COMPRESSED : Problem.NOT_A_DISC);
    }

    private boolean isCompressed() throws IOException {
        if (ch.size() < 4) return false;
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
            for (byte b : digest.digest()) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) { // every Android has it
            throw new IllegalStateException(impossible);
        }
    }

    private List<Entry> dir(long sector, long size) throws IOException {
        List<Entry> out = new ArrayList<>();
        if (size == 0) return out;
        ByteBuffer d = read(base + sector * SECTOR, (int) size);
        int p = 0;
        while (p + 14 <= size) {
            if ((d.get(p) & 0xFF) == 0xFF && (d.get(p + 1) & 0xFF) == 0xFF) { p = (int) ((p / SECTOR + 1) * SECTOR); continue; }
            Entry e = new Entry();
            e.sector = d.getInt(p + 4) & 0xFFFFFFFFL;
            e.size = d.getInt(p + 8) & 0xFFFFFFFFL;
            int attr = d.get(p + 12) & 0xFF, len = d.get(p + 13) & 0xFF;
            if (len == 0 || p + 14 + len > size) break;
            e.name = new String(d.array(), p + 14, len, "ISO-8859-1");
            e.dir = (attr & 0x10) != 0;
            out.add(e);
            p = (p + 14 + len + 3) & ~3;
        }
        return out;
    }

    private static boolean safe(String n) {
        return !n.isEmpty() && !n.equals(".") && !n.equals("..") && n.indexOf('/') < 0 && n.indexOf('\\') < 0 && n.indexOf(':') < 0;
    }

    /** Adds up the wanted files, and makes sure that no file of the disc ends past the image: better to know before copying 5 GB. */
    private long measure(long sector, long size, String path, int depth) throws IOException {
        // Whole sectors: folders that contain each other many times run out too, however small they are.
        tables += (size + SECTOR - 1) / SECTOR * SECTOR;
        if (depth > MAX_DEPTH || tables > MAX_TABLES) throw new DiscException(Problem.DAMAGED);
        long t = 0;
        for (Entry e : dir(sector, size)) {
            if (!e.dir && base + e.sector * SECTOR + e.size > ch.size()) throw new DiscException(Problem.TRUNCATED);
            if (e.dir) t += measure(e.sector, e.size, path + e.name + "/", depth + 1);
            else if (wanted.test(path + e.name)) t += e.size;
        }
        return t;
    }

    private void copyDir(long sector, long size, String path, File to, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new DiscException(Problem.DAMAGED);
        for (Entry e : dir(sector, size)) {
            if (!safe(e.name)) continue;
            File f = new File(to, e.name);
            if (e.dir) copyDir(e.sector, e.size, path + e.name + "/", f, depth + 1);
            else if (wanted.test(path + e.name)) copyFile(e, f);
        }
    }

    private void copyFile(Entry e, File to) throws IOException {
        to.getParentFile().mkdirs();
        File unfinished = new File(to.getPath() + UNFINISHED);
        try {
            copyBytes(e, unfinished);
            if (!unfinished.renameTo(to)) throw new IOException("cannot write " + to.getName());
        } finally {
            unfinished.delete(); // still there only if something failed
        }
    }

    private void copyBytes(Entry e, File to) throws IOException {
        try (FileOutputStream out = new FileOutputStream(to); FileChannel oc = out.getChannel()) {
            long pos = base + e.sector * SECTOR, left = e.size;
            while (left > 0) {
                long n = ch.transferTo(pos, Math.min(left, 8L << 20), oc);
                if (n <= 0) throw new DiscException(Problem.TRUNCATED);
                pos += n; left -= n; done += n;
                if (progress != null) progress.update(done, total);
            }
        }
    }

    /** PC test: java IsoUnpacker <disc.iso> <out folder> [language of the phone, such as es] */
    public static void main(String[] args) throws IOException {
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(args[0], "r")) {
            GameFiles.Language language = GameFiles.bestFor(args.length > 2 ? args[2] : "en", GameFiles.LANGUAGES);
            IsoUnpacker iso = new IsoUnpacker(f.getChannel(), GameFiles.toPlayIn(language));
            System.out.println(iso.size() + " bytes, supported: " + iso.isSupportedGame());
            final long[] last = { -1 };
            iso.unpack(new File(args[1]), (d, t) -> {
                long pct = t > 0 ? d * 100 / t : 0;
                if (pct / 10 != last[0] / 10) { last[0] = pct; System.out.println(pct + "%"); }
            });
        }
    }
}
