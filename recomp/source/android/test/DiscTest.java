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
        check("something else is not a disc", () -> expect(IsoUnpacker.Problem.NOT_A_DISC, new byte[300000]));
        check("an image cut short is rejected", DiscTest::truncated);
        check("folders that contain themselves are rejected", DiscTest::endless);
        check("names cannot leave the folder", DiscTest::unsafeNames);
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
        expect(IsoUnpacker.Problem.COMPRESSED, new byte[] { 'P', 'K', 3, 4, 0, 0 });
        expect(IsoUnpacker.Problem.COMPRESSED, new byte[] { '7', 'z', (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C });
        expect(IsoUnpacker.Problem.COMPRESSED, new byte[] { 'R', 'a', 'r', '!', 0x1A, 7 });
    }

    private static void truncated() throws Exception {
        byte[] disc = gameDisc();
        expect(IsoUnpacker.Problem.TRUNCATED, Arrays.copyOf(disc, disc.length - SECTOR));
    }

    private static void endless() throws Exception {
        Disc disc = new Disc();
        byte[] table = new byte[SECTOR];
        Arrays.fill(table, (byte) 0xFF);
        for (int i = 0; i < 60; i++) Disc.entry(table, 20 * i, "d" + i % 10, Disc.ROOT, SECTOR, true);
        expect(IsoUnpacker.Problem.DAMAGED, disc.bytes(table));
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

    private static void expect(IsoUnpacker.Problem problem, byte[] disc) throws IOException {
        try (FileChannel image = open(disc)) {
            new IsoUnpacker(image, path -> true);
        } catch (IsoUnpacker.DiscException e) {
            same(problem, e.problem);
            return;
        }
        throw new AssertionError("accepted");
    }
}
