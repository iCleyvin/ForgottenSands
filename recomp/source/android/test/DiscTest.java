package com.fsrecomp.forgottensands;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Installing from a disc image, with small made-up images. Run it with linux/test.sh. */
public final class DiscTest {
    private static final int SECTOR = 2048;
    private static final String[] VOICES = { "Eng", "Spa", "Fre", "Ger", "Ita", "Dut" };
    private static int failures;

    private interface Check { void run() throws Exception; }

    public static void main(String[] args) {
        check("only the chosen language is installed", DiscTest::onlyTheChosenLanguage);
        check("a language is added without touching the rest", DiscTest::addsALanguage);
        check("the size is that of the wanted files", DiscTest::sizeOfTheWanted);
        check("the phone's language is the first choice", DiscTest::phoneLanguage);
        check("a compressed file is told apart", DiscTest::compressed);
        check("something else is not a disc", () -> expect(DiscException.Problem.NOT_A_DISC, new byte[300000]));
        check("an image cut short is rejected", DiscTest::truncated);
        check("folders that contain themselves are rejected", DiscTest::endless);
        check("names cannot leave the folder", DiscTest::unsafeNames);
        check("a ZIP with the disc image, stored or packed", DiscTest::zipWithImage);
        check("a ZIP with the files of the disc, inside a folder", DiscTest::zipWithFiles);
        check("a ZIP with neither is told apart", DiscTest::zipWithNothing);
        check("a ZIP cut short is told apart", DiscTest::zipCutShort);
        check("a ZIP method the app cannot read is named", DiscTest::zipMethod);
        check("a ZIP with a password is told apart", DiscTest::zipPassword);
        check("damaged packed data is never taken as good", DiscTest::zipDamaged);
        check("a ZIP64 file past 4 GB is found", DiscTest::zip64);
        check("loose files: names cannot leave the folder", DiscTest::looseUnsafe);
        check("loose files: a missing or cut file is named", DiscTest::looseChecks);
        check("an installed game lacking a file is named", DiscTest::installedChecks);
        if (failures > 0) System.exit(1);
    }

    private static void check(String what, Check check) {
        try {
            check.run();
            System.out.println("ok    " + what);
        } catch (Throwable e) {
            failures++;
            System.out.println("FAIL  " + what + ": " + e);
        }
    }

    private static void same(Object expected, Object found) {
        if (!expected.equals(found)) throw new AssertionError("expected " + expected + ", found " + found);
    }

    // ---------------------------------------------------------------- the checks

    private static void onlyTheChosenLanguage() throws Exception {
        for (GameFiles.Language language : GameFiles.LANGUAGES) {
            Path game = install(gameDisc(), language);
            same(Collections.singletonList(language), GameFiles.installed(game.toFile()));
            same(8, filesIn(game).size());
            for (String file : new String[] { "default.xex", "Data360.forge", "Data360_StreamedSounds.forge", "dlc/extra.forge", "Videos/Intro.bik" })
                same(true, filesIn(game).contains(file));
            same("Data360.forge", new String(Files.readAllBytes(game.resolve("Data360.forge")), StandardCharsets.UTF_8));
        }
    }

    private static void addsALanguage() throws Exception {
        GameFiles.Language spanish = language("es"), french = language("fr");
        Path game = install(gameDisc(), spanish);
        Files.write(game.resolve("default.xex"), new byte[0]);
        try (FileChannel disc = open(gameDisc())) {
            new IsoUnpacker(disc, GameFiles.toAdd(french)).unpack(game.toFile(), null);
        }
        same(Arrays.asList(spanish, french), GameFiles.installed(game.toFile()));
        same(0L, Files.size(game.resolve("default.xex")));
        same(9, filesIn(game).size());
    }

    private static void sizeOfTheWanted() throws Exception {
        try (FileChannel disc = open(gameDisc())) {
            same((long) "Data360_StreamedSoundsSpa.forge".length(), new IsoUnpacker(disc, GameFiles.toAdd(language("es"))).size());
        }
    }

    private static void phoneLanguage() {
        same("5", GameFiles.bestFor("es", GameFiles.LANGUAGES).number);
        same(GameFiles.ENGLISH, GameFiles.bestFor("pt", GameFiles.LANGUAGES));
        same("6", GameFiles.bestFor("es", Collections.singletonList(language("it"))).number);
        same(GameFiles.ENGLISH, GameFiles.bestFor("es", Collections.emptyList()));
    }

    private static void compressed() throws Exception {
        expect(DiscException.Problem.COMPRESSED, new byte[] { '7', 'z', (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C });
        expect(DiscException.Problem.COMPRESSED, new byte[] { 'R', 'a', 'r', '!', 0x1A, 7 });
    }

    // ---------------------------------------------------------------- ZIP and loose files

    private static void zipWithImage() throws Exception {
        for (boolean packed : new boolean[] { false, true }) {
            Zip zip = new Zip().add("readme.txt", "hello".getBytes(StandardCharsets.UTF_8), packed).add("My Game/disc.ISO", gameDisc(), packed);
            Path game = Files.createTempDirectory("game");
            try (FileChannel file = open(zip.bytes())) {
                GameCopy copy = GameCopy.open(file, GameFiles.toPlayIn(language("es")), null);
                same(IsoUnpacker.class, copy.getClass());
                copy.unpack(game.toFile(), null);
            }
            same(8, filesIn(game).size());
            same("Intro.bik", new String(Files.readAllBytes(game.resolve("Videos/Intro.bik")), StandardCharsets.UTF_8));
            same(Collections.singletonList(language("es")), GameFiles.installed(game.toFile()));
        }
    }

    private static void zipWithFiles() throws Exception {
        for (boolean packed : new boolean[] { false, true }) {
            Zip zip = new Zip().add("notes.txt", new byte[3], packed);
            for (String file : new String[] { "default.xex", "Data360.forge", "Videos/Intro.bik", "nxeart", "Data360_StreamedSoundsSpa.forge",
                    "Data360_StreamedSoundsFre.forge", "$SystemUpdate/system.manifest" })
                zip.add("PoP\\" + file, file.getBytes(StandardCharsets.UTF_8), packed); // Windows writes \\ in some ZIPs
            Path game = Files.createTempDirectory("game");
            try (FileChannel file = open(zip.bytes())) {
                GameCopy copy = GameCopy.open(file, GameFiles.toPlayIn(language("fr")), null);
                same(LooseFiles.class, copy.getClass());
                same((long) ("default.xex" + "Data360.forge" + "Videos/Intro.bik" + "Data360_StreamedSoundsFre.forge").length(), copy.size());
                copy.unpack(game.toFile(), null);
            }
            same(new TreeSet<>(Arrays.asList("default.xex", "Data360.forge", "Videos/Intro.bik", "Data360_StreamedSoundsFre.forge")), filesIn(game));
            same("Videos/Intro.bik", new String(Files.readAllBytes(game.resolve("Videos/Intro.bik")), StandardCharsets.UTF_8));
        }
    }

    private static void zipWithNothing() throws Exception {
        expectCopy(DiscException.Problem.ZIP_NOTHING, new Zip().add("a.txt", new byte[10], true).bytes());
        expectCopy(DiscException.Problem.ZIP_NOTHING, new Zip().bytes());
        expectCopy(DiscException.Problem.NOT_A_DISC, new Zip().add("x.iso", new byte[100000], false).bytes());
    }

    private static void zipCutShort() throws Exception {
        byte[] zip = new Zip().add("disc.iso", gameDisc(), true).bytes();
        expectCopy(DiscException.Problem.ZIP_INCOMPLETE, Arrays.copyOf(zip, zip.length - 30));
    }

    private static void zipMethod() throws Exception {
        Zip zip = new Zip().add("disc.iso", gameDisc(), false);
        zip.method = 9;
        DiscException e = expectCopy(DiscException.Problem.ZIP_METHOD, zip.bytes());
        same(true, e.detail.startsWith("Deflate64"));
    }

    private static void zipPassword() throws Exception {
        Zip zip = new Zip().add("disc.iso", gameDisc(), true);
        zip.flags = 1;
        expectCopy(DiscException.Problem.ZIP_ENCRYPTED, zip.bytes());
    }

    private static void zipDamaged() throws Exception {
        for (boolean packed : new boolean[] { false, true }) {
            byte[] good = new byte[200000];
            new java.util.Random(1).nextBytes(good);
            Zip zip = new Zip().add("g/default.xex", good, packed);
            byte[] bytes = zip.bytes();
            bytes[zip.dataAt.get(0) + 1000] ^= 0x55; // one byte of the packed data
            try (FileChannel file = open(bytes)) {
                GameCopy copy = GameCopy.open(file, path -> true, null);
                copy.unpack(Files.createTempDirectory("game").toFile(), null);
            } catch (DiscException e) {
                same(DiscException.Problem.ZIP_DAMAGED, e.problem);
                continue;
            }
            throw new AssertionError("accepted, packed " + packed);
        }
    }

    /** A stored disc image that starts past 4 GB, in a sparse file: its place is only in the ZIP64 field. */
    private static void zip64() throws Exception {
        File f = File.createTempFile("big", ".zip");
        f.deleteOnExit();
        byte[] disc = gameDisc();
        long skip = 5L << 30;
        try (RandomAccessFile out = new RandomAccessFile(f, "rw")) {
            Zip zip = new Zip();
            ByteArrayOutputStream central = new ByteArrayOutputStream();
            zip.central(central, "filler.bin", 0, skip, skip, 0, 0, true);
            long header = 30 + "filler.bin".length() + 20 + skip;
            out.seek(0);
            out.write(zip.local("filler.bin", 0, 0, 0xFFFFFFFFL, 0xFFFFFFFFL));
            out.seek(header);
            byte[] local = zip.local("disc.iso", 0, crc(disc), disc.length, disc.length);
            out.write(local);
            out.write(disc);
            zip.central(central, "disc.iso", crc(disc), disc.length, disc.length, header, 0, true);
            long at = out.getFilePointer();
            out.write(central.toByteArray());
            out.write(Zip.end64(2, central.size(), at, out.getFilePointer()));
        }
        Path game = Files.createTempDirectory("game");
        try (FileChannel file = new RandomAccessFile(f, "r").getChannel()) {
            GameCopy.open(file, GameFiles.toPlayIn(language("it")), null).unpack(game.toFile(), null);
        }
        same(Collections.singletonList(language("it")), GameFiles.installed(game.toFile()));
        f.delete();
    }

    private static void looseUnsafe() throws Exception {
        List<LooseFiles.Item> items = new ArrayList<>();
        for (String path : new String[] { "default.xex", "../evil", "a/../../evil2", "ok/fine" })
            items.add(new LooseFiles.Item(path, path.length(), () -> new java.io.ByteArrayInputStream(path.getBytes(StandardCharsets.UTF_8))));
        Path folder = Files.createTempDirectory("out");
        new LooseFiles(items, path -> true).unpack(folder.resolve("game").toFile(), null);
        same(new TreeSet<>(Arrays.asList("game/default.xex", "game/ok/fine")), filesIn(folder));
    }

    /** Sizes only: the real checks need the real executable (HollowTest). */
    private static void looseChecks() throws Exception {
        java.util.Map<String, Long> needed = GameFiles.needed(GameFiles.toPlayIn(language("es")));
        same(true, needed.containsKey("Data360_StreamedSoundsSpa.forge") && !needed.containsKey("Data360_StreamedSoundsFre.forge"));
        same(false, needed.containsKey("UPlayBrowser.xex") || needed.containsKey("Media/theme/PoPTheme"));
        same(23, needed.size());
        java.util.Map<String, Long> have = new java.util.HashMap<>(needed);
        have.remove("Videos/Intro.bik");
        DiscException missing = expectThrown(() -> GameFiles.checkNeeded(GameFiles.toPlayIn(language("es")), p -> have.getOrDefault(p, -1L)));
        same(DiscException.Problem.MISSING_FILE, missing.problem);
        same("Videos/Intro.bik", missing.detail);
        have.put("Videos/Intro.bik", 10L);
        DiscException cut = expectThrown(() -> GameFiles.checkNeeded(GameFiles.toPlayIn(language("es")), p -> have.getOrDefault(p, -1L)));
        same(DiscException.Problem.WRONG_SIZE, cut.problem);
        same("Videos/Intro.bik: 10 / 381915548", cut.detail);
    }

    private static void installedChecks() throws Exception {
        Path game = Files.createTempDirectory("game");
        java.util.Map<String, Long> needed = GameFiles.needed(GameFiles.toPlayIn(language("de")));
        for (java.util.Map.Entry<String, Long> file : needed.entrySet()) {
            Path p = game.resolve(file.getKey().toLowerCase(java.util.Locale.ROOT)); // a copy from a PC, in other letters
            Files.createDirectories(p.getParent());
            try (RandomAccessFile f = new RandomAccessFile(p.toFile(), "rw")) { f.setLength(file.getValue()); } // sparse
        }
        GameFiles.checkInstalled(game.toFile());
        Files.delete(game.resolve("dlc/data36090bab215.forge"));
        same("dlc/Data36090bab215.forge", expectThrown(() -> GameFiles.checkInstalled(game.toFile())).detail);
    }

    private static void truncated() throws Exception {
        byte[] disc = gameDisc();
        expect(DiscException.Problem.TRUNCATED, Arrays.copyOf(disc, disc.length - SECTOR));
    }

    private static void endless() throws Exception {
        Disc disc = new Disc();
        byte[] table = new byte[SECTOR];
        Arrays.fill(table, (byte) 0xFF);
        for (int i = 0; i < 60; i++) Disc.entry(table, 20 * i, "d" + i % 10, Disc.ROOT, SECTOR, true);
        expect(DiscException.Problem.DAMAGED, disc.bytes(table));
    }

    private static void unsafeNames() throws Exception {
        Path folder = Files.createTempDirectory("disc");
        Disc disc = new Disc();
        disc.add("..\\out").add("a:b").add("good");
        try (FileChannel image = open(disc.bytes())) {
            new IsoUnpacker(image, path -> true).unpack(folder.resolve("game").toFile(), null);
        }
        same(new TreeSet<>(Collections.singleton("game/good")), filesIn(folder));
    }

    // ---------------------------------------------------------------- made-up discs

    private static GameFiles.Language language(String phoneCode) {
        return GameFiles.bestFor(phoneCode, GameFiles.LANGUAGES);
    }

    /** Every file holds its own name. */
    private static byte[] gameDisc() throws IOException {
        Disc disc = new Disc();
        for (String file : new String[] { "default.xex", "Data360.forge", "Data360_StreamedSounds.forge", "ekshadersxenoncompress.bin",
                "AvatarAssetPack", "nxeart", "UPlayBrowser.xex", "UPlayBrowserMedia.ubf" }) disc.add(file);
        for (String voices : VOICES) disc.add("Data360_StreamedSounds" + voices + ".forge");
        disc.folder("$SystemUpdate").add("system.manifest");
        disc.folder("Media").folder("theme").add("PoPTheme");
        disc.folder("dlc").add("extra.forge");
        disc.folder("Videos").add("Intro.bik").add("epilogue.bik");
        return disc.bytes();
    }

    private static final class Disc {
        static final int ROOT = 33;
        private final List<String> names = new ArrayList<>();
        private final List<Disc> folders = new ArrayList<>(); // null for a file

        Disc add(String file) { names.add(file); folders.add(null); return this; }

        Disc folder(String name) {
            Disc inside = new Disc();
            names.add(name);
            folders.add(inside);
            return inside;
        }

        byte[] bytes() throws IOException {
            List<byte[]> sectors = new ArrayList<>();
            sectors.add(null); // the root table, written last
            sectors.set(0, table(sectors));
            return image(sectors);
        }

        byte[] bytes(byte[] rootTable) throws IOException { return image(Collections.singletonList(rootTable)); }

        private static byte[] image(List<byte[]> sectors) throws IOException {
            ByteBuffer volume = ByteBuffer.allocate(SECTOR).order(ByteOrder.LITTLE_ENDIAN);
            volume.put("MICROSOFT*XBOX*MEDIA".getBytes(StandardCharsets.US_ASCII)).putInt(ROOT).putInt(SECTOR);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(new byte[32 * SECTOR]);
            out.write(volume.array());
            for (byte[] sector : sectors) out.write(Arrays.copyOf(sector, SECTOR));
            return out.toByteArray();
        }

        private byte[] table(List<byte[]> sectors) {
            byte[] table = new byte[SECTOR];
            Arrays.fill(table, (byte) 0xFF);
            int at = 0;
            for (int i = 0; i < names.size(); i++) {
                int sector = sectors.size();
                Disc inside = folders.get(i);
                sectors.add(names.get(i).getBytes(StandardCharsets.UTF_8));
                if (inside != null) sectors.set(sector, inside.table(sectors));
                entry(table, at, names.get(i), ROOT + sector, inside != null ? SECTOR : names.get(i).length(), inside != null);
                at = (at + 14 + names.get(i).length() + 3) & ~3;
            }
            return table;
        }

        static void entry(byte[] table, int at, String name, int sector, int size, boolean folder) {
            ByteBuffer b = ByteBuffer.wrap(table, at, 14 + name.length()).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(0).putInt(sector).putInt(size).put((byte) (folder ? 0x10 : 0x80)).put((byte) name.length());
            b.put(name.getBytes(StandardCharsets.US_ASCII));
        }
    }

    private static FileChannel open(byte[] disc) throws IOException {
        File file = File.createTempFile("disc", ".iso");
        file.deleteOnExit();
        Files.write(file.toPath(), disc);
        return new RandomAccessFile(file, "r").getChannel();
    }

    private static Path install(byte[] disc, GameFiles.Language language) throws IOException {
        Path game = Files.createTempDirectory("game");
        try (FileChannel image = open(disc)) {
            new IsoUnpacker(image, GameFiles.toPlayIn(language)).unpack(game.toFile(), null);
        }
        return game;
    }

    private static TreeSet<String> filesIn(Path folder) throws IOException {
        try (Stream<Path> all = Files.walk(folder)) {
            return all.filter(Files::isRegularFile).map(f -> folder.relativize(f).toString()).collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private interface Throwing { void run() throws Exception; }

    private static DiscException expectThrown(Throwing what) throws Exception {
        try {
            what.run();
        } catch (DiscException e) {
            return e;
        }
        throw new AssertionError("accepted");
    }

    private static DiscException expectCopy(DiscException.Problem problem, byte[] file) throws Exception {
        DiscException e = expectThrown(() -> {
            try (FileChannel f = open(file)) { GameCopy.open(f, path -> true, null); }
        });
        same(problem, e.problem);
        return e;
    }

    private static long crc(byte[] b) {
        java.util.zip.CRC32 c = new java.util.zip.CRC32();
        c.update(b);
        return c.getValue();
    }

    /** ZIPs made here, field by field, so that the tests can break them on purpose. */
    private static final class Zip {
        int method = -1, flags;
        final List<Integer> dataAt = new ArrayList<>();
        private final ByteArrayOutputStream body = new ByteArrayOutputStream(), central = new ByteArrayOutputStream();
        private int count;

        Zip add(String name, byte[] data, boolean packed) throws IOException {
            byte[] stored = data;
            if (packed) {
                java.util.zip.Deflater d = new java.util.zip.Deflater(6, true);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (java.util.zip.DeflaterOutputStream z = new java.util.zip.DeflaterOutputStream(out, d)) { z.write(data); }
                stored = out.toByteArray();
            }
            pending.add(new Object[] { name, data, stored, packed });
            return this;
        }

        private final List<Object[]> pending = new ArrayList<>();

        byte[] bytes() throws IOException {
            for (Object[] p : pending) {
                String name = (String) p[0];
                byte[] data = (byte[]) p[1], stored = (byte[]) p[2];
                int m = method >= 0 ? method : (Boolean) p[3] ? 8 : 0;
                long header = body.size();
                body.write(local(name, m, crc(data), stored.length, data.length));
                dataAt.add(body.size());
                body.write(stored);
                central(central, name, crc(data), stored.length, data.length, header, m, false);
                count++;
            }
            pending.clear();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(body.toByteArray());
            int at = out.size();
            out.write(central.toByteArray());
            ByteBuffer end = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
            end.putInt(0x06054B50).putShort((short) 0).putShort((short) 0).putShort((short) count).putShort((short) count)
                .putInt(central.size()).putInt(at).putShort((short) 0);
            out.write(end.array());
            return out.toByteArray();
        }

        byte[] local(String name, int m, long crc, long packed, long size) {
            boolean big = packed >= 0xFFFFFFFFL || size >= 0xFFFFFFFFL;
            ByteBuffer b = ByteBuffer.allocate(30 + name.length() + (big ? 20 : 0)).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(0x04034B50).putShort((short) 45).putShort((short) flags).putShort((short) m).putInt(0).putInt((int) crc)
                .putInt(big ? -1 : (int) packed).putInt(big ? -1 : (int) size).putShort((short) name.length()).putShort((short) (big ? 20 : 0))
                .put(name.getBytes(StandardCharsets.ISO_8859_1));
            if (big) b.putShort((short) 1).putShort((short) 16).putLong(size).putLong(packed);
            return b.array();
        }

        void central(ByteArrayOutputStream to, String name, long crc, long packed, long size, long header, int m, boolean zip64) {
            ByteBuffer b = ByteBuffer.allocate(46 + name.length() + (zip64 ? 28 : 0)).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(0x02014B50).putShort((short) 45).putShort((short) 45).putShort((short) flags).putShort((short) m).putInt(0)
                .putInt((int) crc).putInt(zip64 ? -1 : (int) packed).putInt(zip64 ? -1 : (int) size).putShort((short) name.length())
                .putShort((short) (zip64 ? 28 : 0)).putShort((short) 0).putShort((short) 0).putShort((short) 0).putInt(0)
                .putInt(zip64 ? -1 : (int) header).put(name.getBytes(StandardCharsets.ISO_8859_1));
            if (zip64) b.putShort((short) 1).putShort((short) 24).putLong(size).putLong(packed).putLong(header);
            to.write(b.array(), 0, b.capacity());
        }

        static byte[] end64(int count, long size, long at, long here) {
            ByteBuffer b = ByteBuffer.allocate(56 + 20 + 22).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(0x06064B50).putLong(44).putShort((short) 45).putShort((short) 45).putInt(0).putInt(0)
                .putLong(count).putLong(count).putLong(size).putLong(at);
            b.putInt(0x07064B50).putInt(0).putLong(here).putInt(1);
            b.putInt(0x06054B50).putShort((short) 0).putShort((short) 0).putShort((short) -1).putShort((short) -1)
                .putInt(-1).putInt(-1).putShort((short) 0);
            return b.array();
        }
    }

    private static void expect(DiscException.Problem problem, byte[] disc) throws IOException {
        try (FileChannel image = open(disc)) {
            new IsoUnpacker(image, path -> true);
        } catch (DiscException e) {
            same(problem, e.problem);
            return;
        }
        throw new AssertionError("accepted");
    }
}
