package com.fsrecomp.forgottensands;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * The player's copy of the game, in whatever form they give it: the disc image (.iso), a ZIP with the image or with the
 * files of the disc, or a folder with those files (DocumentFolder). The same checks and the same copying for all.
 * Plain Java (tested on the PC too).
 */
interface GameCopy {
    interface Progress { void update(long done, long total); }

    /** The bytes the wanted files take. */
    long size();

    /** Throws if it is another game or release, or if a file the game needs is missing or of another size. */
    void check() throws IOException;

    /** Copies the wanted files into {@code to}. */
    void unpack(File to, Progress progress) throws IOException;

    /** How ZIP, 7z and RAR files start. */
    int SEVEN_ZIP = 0xAFBC7A37, RAR = 0x21726152;

    /**
     * Opens a file the player chose. {@code reading}: how far a packed disc image has been read, which takes a while
     * before anything is copied.
     */
    static GameCopy open(FileChannel file, Predicate<String> wanted, DiscImage.Progress reading) throws IOException {
        if (ZipArchive.looksLikeZip(file)) return fromZip(ZipArchive.open(file), wanted, reading);
        if (file.size() >= 4) {
            ByteBuffer start = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            file.read(start, 0);
            int kind = start.getInt(0);
            if (kind == SEVEN_ZIP || kind == RAR) throw new DiscException(DiscException.Problem.COMPRESSED);
        }
        return new IsoUnpacker(DiscImage.of(file, 0, file.size()), wanted);
    }

    /** The files of the disc if the ZIP has them (its default.xex), otherwise the first disc image in it. */
    static GameCopy fromZip(ZipArchive zip, Predicate<String> wanted, DiscImage.Progress reading) throws IOException {
        java.util.List<LooseFiles.Item> items = new java.util.ArrayList<>();
        for (ZipArchive.Entry e : zip.entries)
            if (!e.isFolder()) items.add(new LooseFiles.Item(e.name, e.size, () -> zip.open(e)));
        if (LooseFiles.findRoot(items) != null) return new LooseFiles(items, wanted);
        DiscException notADisc = null;
        for (ZipArchive.Entry e : zip.entries) {
            if (e.isFolder() || !e.name.toLowerCase(Locale.ROOT).endsWith(".iso")) continue;
            try {
                return new IsoUnpacker(zip.image(e, reading), wanted);
            } catch (DiscException tryTheNext) {
                if (tryTheNext.problem != DiscException.Problem.NOT_A_DISC) throw tryTheNext;
                notADisc = new DiscException(DiscException.Problem.NOT_A_DISC, e.name);
            }
        }
        throw notADisc != null ? notADisc : new DiscException(DiscException.Problem.ZIP_NOTHING);
    }
}
