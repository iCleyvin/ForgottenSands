package com.fsrecomp.forgottensands;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipException;

/**
 * What a ZIP holds, read from its central directory (ZIP64 too: a disc image is larger than 4 GB), and its files.
 * Only what the copy of a game needs: stored and Deflate files, in one part. java.util.zip.ZipFile needs a path, and
 * the file the player chooses is a content URI. Plain Java (tested on the PC too).
 */
final class ZipArchive {
    static final int STORED = 0, DEFLATE = 8;
    private static final int LOCAL = 0x04034B50, CENTRAL = 0x02014B50, END = 0x06054B50, END64 = 0x06064B50, END64_WHERE = 0x07064B50;
    private static final int END_SIZE = 22, MAX_COMMENT = 0xFFFF;
    /** More than any copy of a game: the list itself is read into memory. */
    private static final long MAX_DIRECTORY = 64 << 20;

    static final class Entry {
        final String name;
        final int method, flags;
        final long packedSize, size, crc, header;

        Entry(String name, int method, int flags, long packedSize, long size, long crc, long header) {
            this.name = name; this.method = method; this.flags = flags; this.packedSize = packedSize; this.size = size; this.crc = crc; this.header = header;
        }

        boolean isFolder() { return name.endsWith("/"); }
    }

    private final FileChannel file;
    final List<Entry> entries;

    private ZipArchive(FileChannel file, List<Entry> entries) { this.file = file; this.entries = entries; }

    /** Whether the file starts like a ZIP (a file, or an empty one). */
    static boolean looksLikeZip(FileChannel file) throws IOException {
        if (file.size() < 4) return false;
        int start = read(file, 0, 4).getInt(0);
        return start == LOCAL || start == END;
    }

    static ZipArchive open(FileChannel file) throws IOException {
        long end = findEnd(file);
        ByteBuffer e = read(file, end, END_SIZE);
        long count = e.getShort(10) & 0xFFFF, size = e.getInt(12) & 0xFFFFFFFFL, at = e.getInt(16) & 0xFFFFFFFFL;
        int disk = e.getShort(4) & 0xFFFF;
        if (count == 0xFFFF || size == 0xFFFFFFFFL || at == 0xFFFFFFFFL) {
            ByteBuffer where = end >= 20 ? read(file, end - 20, 20) : null;
            if (where == null || where.getInt(0) != END64_WHERE) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
            long end64 = where.getLong(8);
            ByteBuffer e64 = read(file, end64, 56);
            if (e64.getInt(0) != END64) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
            disk = e64.getInt(16);
            count = e64.getLong(32); size = e64.getLong(40); at = e64.getLong(48);
        }
        // one part of a ZIP split in several files (.z01, .z02...): the rest of it is in the others
        if (disk != 0) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE, "split ZIP");
        if (size > MAX_DIRECTORY || at + size > file.size()) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
        return new ZipArchive(file, Collections.unmodifiableList(entries(read(file, at, (int) size), count)));
    }

    /** The end record: at the very end, or before a comment of at most 64 KB. None: the ZIP was cut short. */
    private static long findEnd(FileChannel file) throws IOException {
        long tail = Math.min(file.size(), END_SIZE + MAX_COMMENT);
        ByteBuffer b = read(file, file.size() - tail, (int) tail);
        for (int i = (int) tail - END_SIZE; i >= 0; i--)
            if (b.getInt(i) == END) return file.size() - tail + i;
        throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
    }

    private static List<Entry> entries(ByteBuffer d, long count) throws IOException {
        List<Entry> out = new ArrayList<>();
        int p = 0;
        for (long i = 0; i < count; i++) {
            if (p + 46 > d.limit() || d.getInt(p) != CENTRAL) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
            int flags = d.getShort(p + 8) & 0xFFFF, method = d.getShort(p + 10) & 0xFFFF;
            long crc = d.getInt(p + 16) & 0xFFFFFFFFL, packed = d.getInt(p + 20) & 0xFFFFFFFFL, size = d.getInt(p + 24) & 0xFFFFFFFFL;
            int nameLength = d.getShort(p + 28) & 0xFFFF, extraLength = d.getShort(p + 30) & 0xFFFF, commentLength = d.getShort(p + 32) & 0xFFFF;
            long header = d.getInt(p + 42) & 0xFFFFFFFFL;
            if (p + 46 + nameLength + extraLength > d.limit()) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
            // bit 11: the name is UTF-8; otherwise the old DOS letters, the same for the plain names of a disc
            String name = new String(d.array(), p + 46, nameLength, (flags & 0x800) != 0 ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1)
                .replace('\\', '/');
            // ZIP64: the sizes and the position that did not fit in 32 bits follow, in this order, in the extra field 1
            for (int x = p + 46 + nameLength; x + 4 <= p + 46 + nameLength + extraLength; ) {
                int id = d.getShort(x) & 0xFFFF, length = d.getShort(x + 2) & 0xFFFF, v = x + 4;
                if (id == 1) {
                    if (size == 0xFFFFFFFFL && v + 8 <= x + 4 + length) { size = d.getLong(v); v += 8; }
                    if (packed == 0xFFFFFFFFL && v + 8 <= x + 4 + length) { packed = d.getLong(v); v += 8; }
                    if (header == 0xFFFFFFFFL && v + 8 <= x + 4 + length) header = d.getLong(v);
                }
                x += 4 + length;
            }
            out.add(new Entry(name, method, flags, packed, size, crc, header));
            p += 46 + nameLength + extraLength + commentLength;
        }
        return out;
    }

    /** Can this entry be unpacked here? */
    static void checkMethod(Entry e) throws DiscException {
        if ((e.flags & 1) != 0) throw new DiscException(DiscException.Problem.ZIP_ENCRYPTED, e.name);
        if (e.method != STORED && e.method != DEFLATE) throw new DiscException(DiscException.Problem.ZIP_METHOD, methodName(e.method) + " (" + e.name + ")");
    }

    /** The methods a player may meet: Windows packs large files with Deflate64, 7-Zip offers the others. */
    static String methodName(int method) {
        switch (method) {
            case 9: return "Deflate64";
            case 12: return "BZip2";
            case 14: return "LZMA";
            case 93: return "Zstandard";
            case 95: return "XZ";
            case 98: return "PPMd";
            case 99: return "AES";
            default: return "#" + method;
        }
    }

    /** Where the entry's packed bytes begin: after its local header, whose name and extra field may differ in length. */
    private long dataStart(Entry e) throws IOException {
        ByteBuffer h = read(file, e.header, 30);
        if (h.getInt(0) != LOCAL) throw new DiscException(DiscException.Problem.ZIP_DAMAGED, e.name);
        long start = e.header + 30 + (h.getShort(26) & 0xFFFF) + (h.getShort(28) & 0xFFFF);
        if (start + e.packedSize > file.size()) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE, e.name);
        return start;
    }

    /** A disc image inside the ZIP. */
    DiscImage image(Entry e, DiscImage.Progress reading) throws IOException {
        checkMethod(e);
        long start = dataStart(e);
        return e.method == STORED ? DiscImage.of(file, start, e.size) : DiscImage.inflated(file, start, e.size, e.name, reading);
    }

    /** One file of the ZIP, unpacked; its checksum is compared at the end, so damaged data is never taken as good. */
    InputStream open(Entry e) throws IOException {
        checkMethod(e);
        long start = dataStart(e);
        InputStream raw = new DiscImage.FileStream(file, start);
        InputStream data = e.method == STORED ? new Limited(raw, e.size) : new InflaterInputStream(raw, new Inflater(true), 1 << 16);
        return new Checked(data, e);
    }

    private static ByteBuffer read(FileChannel file, long pos, int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);
        while (b.hasRemaining())
            if (file.read(b, pos + b.position()) < 0) throw new DiscException(DiscException.Problem.ZIP_INCOMPLETE);
        b.flip();
        return b;
    }

    private static final class Limited extends InputStream {
        private final InputStream in;
        private long left;

        Limited(InputStream in, long left) { this.in = in; this.left = left; }

        @Override public int read() throws IOException { throw new UnsupportedOperationException(); }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }

        @Override public void close() throws IOException { in.close(); }
    }

    /** Counts and checks what comes out: as many bytes as the ZIP says, with its CRC-32. */
    private static final class Checked extends InputStream {
        private final InputStream in;
        private final Entry entry;
        private final CRC32 crc = new CRC32();
        private long count;

        Checked(InputStream in, Entry entry) { this.in = in; this.entry = entry; }

        @Override public int read() throws IOException { throw new UnsupportedOperationException(); }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n;
            try {
                n = in.read(b, off, (int) Math.min(len, Math.max(1, entry.size - count)));
            } catch (ZipException | java.io.EOFException e) {
                throw new DiscException(DiscException.Problem.ZIP_DAMAGED, DiscException.about(entry.name, e));
            }
            if (n > 0) {
                crc.update(b, off, n);
                count += n;
                if (count > entry.size) throw new DiscException(DiscException.Problem.ZIP_DAMAGED, entry.name);
                return n;
            }
            if (count != entry.size || crc.getValue() != entry.crc)
                throw new DiscException(DiscException.Problem.ZIP_DAMAGED, entry.name + ": " + count + " of " + entry.size + " bytes, CRC "
                    + Long.toHexString(crc.getValue()) + " instead of " + Long.toHexString(entry.crc));
            return -1;
        }

        @Override public void close() throws IOException { in.close(); }
    }
}
