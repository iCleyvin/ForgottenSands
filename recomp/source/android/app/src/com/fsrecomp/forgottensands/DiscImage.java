package com.fsrecomp.forgottensands;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.WritableByteChannel;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipException;

/**
 * The bytes of a disc image: a file of its own, a stored (not packed) file inside a ZIP, or a packed one, which can
 * only be read from its start onwards. Plain Java (tested on the PC too).
 */
abstract class DiscImage {
    /** How far reading has got, for the screen. */
    interface Progress { void update(long done, long total); }

    abstract long size();

    /** Fills {@code b} with the bytes at {@code pos}. */
    abstract void read(ByteBuffer b, long pos) throws IOException;

    /** Writes {@code n} bytes from {@code pos} into {@code to}, telling {@code copied} every piece. */
    abstract void copy(long pos, long n, WritableByteChannel to, Copied copied) throws IOException;

    interface Copied { void bytes(long n); }

    /** Where reading costs least: for a packed image, where it stands; reading further back starts it over. */
    long position() { return 0; }

    /** The image is a file of its own, or this part of one. */
    static DiscImage of(FileChannel file, long offset, long length) { return new Part(file, offset, length); }

    /** The image is packed with Deflate (a ZIP's usual method), {@code length} bytes once unpacked. */
    static DiscImage inflated(FileChannel file, long offset, long length, String name, Progress reading) {
        return new Packed(file, offset, length, name, reading);
    }

    private static final class Part extends DiscImage {
        private final FileChannel file;
        private final long offset, length;

        Part(FileChannel file, long offset, long length) { this.file = file; this.offset = offset; this.length = length; }

        @Override long size() { return length; }

        @Override void read(ByteBuffer b, long pos) throws IOException {
            if (pos + b.remaining() > length) throw new DiscException(DiscException.Problem.TRUNCATED);
            while (b.hasRemaining())
                if (file.read(b, offset + pos + b.position()) < 0) throw new DiscException(DiscException.Problem.TRUNCATED);
        }

        @Override void copy(long pos, long n, WritableByteChannel to, Copied copied) throws IOException {
            if (pos + n > length) throw new DiscException(DiscException.Problem.TRUNCATED);
            while (n > 0) {
                long done = file.transferTo(offset + pos, Math.min(n, 8L << 20), to);
                if (done <= 0) throw new DiscException(DiscException.Problem.TRUNCATED);
                pos += done; n -= done;
                copied.bytes(done);
            }
        }
    }

    /**
     * Unpacked as it is read. The last {@link #LOOK_BACK} bytes are kept, because the folder tables of a real disc lie
     * together a few MB after its executable (default.xex, which is checked first); anything further back starts the
     * unpacking over from the beginning.
     */
    private static final class Packed extends DiscImage {
        private static final int LOOK_BACK = 32 << 20;
        private static final int STEP = 1 << 20;

        private final FileChannel file;
        private final long offset, length;
        private final String name;
        private final Progress reading;
        private final byte[] kept = new byte[LOOK_BACK];
        private InflaterInputStream in;
        private Inflater inflater;
        /** The position of the next unpacked byte; the {@code min(at, LOOK_BACK)} before it are in {@link #kept}. */
        private long at;

        Packed(FileChannel file, long offset, long length, String name, Progress reading) {
            this.file = file; this.offset = offset; this.length = length; this.name = name; this.reading = reading;
        }

        @Override long size() { return length; }

        @Override long position() { return at; }

        @Override void read(ByteBuffer b, long pos) throws IOException {
            while (b.hasRemaining()) {
                int n = (int) Math.min(b.remaining(), reach(pos + b.position(), b.remaining()));
                put(pos + b.position(), n, b);
            }
        }

        @Override void copy(long pos, long n, WritableByteChannel to, Copied copied) throws IOException {
            ByteBuffer piece = ByteBuffer.allocate(STEP);
            while (n > 0) {
                piece.clear();
                int step = (int) Math.min(n, reach(pos, (int) Math.min(n, STEP)));
                piece.limit(step);
                put(pos, step, piece);
                piece.flip();
                while (piece.hasRemaining()) to.write(piece);
                pos += step; n -= step;
                copied.bytes(step);
            }
        }

        /** Unpacks up to {@code pos} and returns how many bytes from it are now kept (at least 1, at most {@code want}). */
        private long reach(long pos, int want) throws IOException {
            if (pos + 1 > length) throw new DiscException(DiscException.Problem.TRUNCATED);
            if (pos < at - Math.min(at, LOOK_BACK) || in == null) restart();
            while (at <= pos) unpack((int) Math.min(Math.max(pos - at + 1, want), STEP));
            return Math.min(want, at - pos);
        }

        private void put(long pos, int n, ByteBuffer to) {
            while (n > 0) {
                int i = (int) (pos % LOOK_BACK), run = Math.min(n, LOOK_BACK - i);
                to.put(kept, i, run);
                pos += run; n -= run;
            }
        }

        private void restart() throws IOException {
            if (inflater != null) inflater.end();
            inflater = new Inflater(true);
            in = new InflaterInputStream(new FileStream(file, offset), inflater, 1 << 16);
            at = 0;
        }

        /** Unpacks about {@code n} more bytes into {@link #kept}. */
        private void unpack(int n) throws IOException {
            n = (int) Math.min(n, length - at);
            while (n > 0) {
                int i = (int) (at % LOOK_BACK);
                int got;
                try {
                    got = in.read(kept, i, Math.min(n, LOOK_BACK - i));
                } catch (ZipException | EOFException e) {
                    throw new DiscException(DiscException.Problem.ZIP_DAMAGED, DiscException.about(name, e));
                }
                // the ZIP says how big it is unpacked: ending sooner means damaged packed data
                if (got < 0) throw new DiscException(DiscException.Problem.ZIP_DAMAGED, name + ": ends at " + at + " of " + length + " bytes");
                at += got; n -= got;
                if (reading != null) reading.update(at, length);
            }
        }
    }

    /** A file read from a position onwards. */
    static final class FileStream extends InputStream {
        private final FileChannel file;
        private long pos;

        FileStream(FileChannel file, long pos) { this.file = file; this.pos = pos; }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = file.read(ByteBuffer.wrap(b, off, len), pos);
            if (n > 0) pos += n;
            return n;
        }
    }
}
