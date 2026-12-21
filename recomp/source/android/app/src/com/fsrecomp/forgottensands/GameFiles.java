package com.fsrecomp.forgottensands;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** Which files of the disc the phone needs. Plain Java (tested on the PC too). */
final class GameFiles {
    /** A language of the disc. Its voices are a file of their own; the texts of all of them are in the shared files. */
    static final class Language {
        /** The console's number for it, as settings.toml keeps it. */
        final String number;
        final String name, phoneCode;
        private final String voices;

        private Language(String number, String name, String phoneCode, String voices) {
            this.number = number;
            this.name = name;
            this.phoneCode = phoneCode;
            this.voices = "data360_streamedsounds" + voices + ".forge";
        }
    }

    static final Language ENGLISH = new Language("1", "English", "en", "eng");
    static final List<Language> LANGUAGES = Collections.unmodifiableList(Arrays.asList(
        ENGLISH,
        new Language("5", "Español", "es", "spa"),
        new Language("4", "Français", "fr", "fre"),
        new Language("3", "Deutsch", "de", "ger"),
        new Language("6", "Italiano", "it", "ita"),
        new Language("16", "Nederlands", "nl", "dut")));

    /** Only the console uses these: its own update, avatars, a theme for its menu, its art and the Uplay browser,
     *  which is another program and never runs here. */
    private static final List<String> CONSOLE_ONLY = Arrays.asList(
        "$systemupdate/", "avatarassetpack", "media/theme/", "nxeart", "uplaybrowser.xex", "uplaybrowsermedia.ubf");

    static final String EXECUTABLE = "default.xex";
    /** SHA-256 of the executable the game's code was translated from (main.cpp checks the same file by its XXH3). */
    static final String SUPPORTED = "b2b1593e27b99bae4974e084fefcb069e9436d017144e6268e102e3163c806ac";

    /**
     * Every file of that release's disc and its size in bytes (the console's own ones too, which are never copied).
     * With them a copy that lost a file, or whose file was cut short on its way to the phone, is told apart from a good one
     * before playing, and the player hears which file it is.
     */
    private static final Object[] DISC = {
        "$SystemUpdate/su20076000_00000000", 7983104L, "$SystemUpdate/system.manifest", 2372L,
        "AvatarAssetPack", 14450688L, "Data360.forge", 18874368L,
        "Data360_01-03.forge", 445153280L, "Data360_04-07.forge", 429195264L, "Data360_08-12.forge", 636354560L,
        "Data360_13-18.forge", 675282944L, "Data360_19-22.forge", 384401408L, "Data360_24-28.forge", 533561344L,
        "Data360_actors.forge", 134119424L, "Data360_boot.forge", 1998848L, "Data360_FOUNTAIN.forge", 42926080L,
        "Data360_interface.forge", 35618816L, "Data360_LOD.forge", 4358144L, "Data360_POPTM_WORLD.forge", 11567104L,
        "Data360_StreamedSounds.forge", 735313920L,
        "Data360_StreamedSoundsDut.forge", 20381696L, "Data360_StreamedSoundsEng.forge", 20250624L,
        "Data360_StreamedSoundsFre.forge", 18219008L, "Data360_StreamedSoundsGer.forge", 19464192L,
        "Data360_StreamedSoundsIta.forge", 19660800L, "Data360_StreamedSoundsSpa.forge", 20480000L,
        "default.xex", 6205440L, "dlc/Data36090bab215.forge", 200638464L,
        "ekshadersxenon_gameCompress.bin", 8927649L, "ekshadersxenoncompress.bin", 190477L,
        "Media/theme/PoPTheme", 4116480L, "nxeart", 1073152L, "UPlayBrowser.xex", 2531328L, "UPlayBrowserMedia.ubf", 8911406L,
        "Videos/epilogue.bik", 49686556L, "Videos/Intro.bik", 381915548L, "Videos/TAGLogo.bik", 905752L, "Videos/Ubi_new_logo.bik", 5165324L,
    };

    private GameFiles() {}

    /** The files of the disc that {@code wanted} takes, by their path on the disc, with their sizes. */
    static Map<String, Long> needed(Predicate<String> wanted) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (int i = 0; i < DISC.length; i += 2)
            if (wanted.test((String) DISC[i])) out.put((String) DISC[i], (Long) DISC[i + 1]);
        return out;
    }

    /**
     * Checks a copy against the release: {@code found} gives the size of a file by its path on the disc (any case), or
     * -1 if it is not there. Throws for the first file the copy lacks or has in another size.
     */
    static void checkNeeded(Predicate<String> wanted, java.util.function.ToLongFunction<String> found) throws DiscException {
        for (Map.Entry<String, Long> file : needed(wanted).entrySet()) {
            long size = found.applyAsLong(file.getKey());
            if (size < 0) throw new DiscException(DiscException.Problem.MISSING_FILE, file.getKey());
            if (size != file.getValue())
                throw new DiscException(DiscException.Problem.WRONG_SIZE, file.getKey() + ": " + size + " / " + file.getValue());
        }
    }

    /**
     * Whether an installed game folder has everything to be played: every shared file, and the voices of each language
     * there (at least one). Throws for the first file missing or of another size.
     */
    static void checkInstalled(File gameDir) throws DiscException {
        List<Language> languages = installed(gameDir);
        Predicate<String> wanted = toPlayIn(languages.isEmpty() ? bestFor("en", LANGUAGES) : languages.get(0));
        for (Language more : languages) wanted = wanted.or(toAdd(more));
        Map<String, Long> sizes = new java.util.HashMap<>();
        sizesIn(gameDir, "", 0, sizes);
        checkNeeded(wanted, path -> sizes.getOrDefault(path.toLowerCase(Locale.ROOT), -1L));
    }

    /** The sizes of the files in a folder, by their path in lower case (a folder copied from a PC may differ in case). */
    private static void sizesIn(File dir, String path, int depth, Map<String, Long> out) {
        File[] files = dir.listFiles();
        if (files == null || depth > 3) return;
        for (File f : files)
            if (f.isDirectory()) sizesIn(f, path + f.getName() + "/", depth + 1, out);
            else out.put((path + f.getName()).toLowerCase(Locale.ROOT), f.length());
    }

    /** Everything the game needs to be played in one language. */
    static Predicate<String> toPlayIn(Language language) {
        return path -> !isConsoleOnly(path) && (!isVoices(path) || isVoicesOf(language, path));
    }

    /** What an installed game lacks to be played in one more language. */
    static Predicate<String> toAdd(Language language) {
        return path -> isVoicesOf(language, path);
    }

    static List<Language> installed(File gameDir) {
        String[] files = gameDir.list();
        List<Language> found = new ArrayList<>();
        for (Language language : LANGUAGES)
            for (String file : files == null ? new String[0] : files)
                if (isVoicesOf(language, file)) found.add(language);
        return found;
    }

    /** The phone's own language if it is among these; otherwise English, or the first one. */
    static Language bestFor(String phoneCode, List<Language> among) {
        for (Language language : among)
            if (language.phoneCode.equals(phoneCode)) return language;
        return among.isEmpty() || among.contains(ENGLISH) ? ENGLISH : among.get(0);
    }

    private static boolean isConsoleOnly(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        for (String entry : CONSOLE_ONLY)
            if (entry.endsWith("/") ? lower.startsWith(entry) : lower.equals(entry)) return true;
        return false;
    }

    private static boolean isVoices(String path) {
        for (Language language : LANGUAGES)
            if (isVoicesOf(language, path)) return true;
        return false;
    }

    private static boolean isVoicesOf(Language language, String path) {
        return path.toLowerCase(Locale.ROOT).equals(language.voices);
    }
}
