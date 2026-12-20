package com.fsrecomp.forgottensands;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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

    private GameFiles() {}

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
