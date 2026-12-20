package com.fsrecomp.forgottensands;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Rect;

import java.io.File;
import java.util.Arrays;
import java.util.Locale;

/** The settings a phone starts with, so that nobody has to look for them before playing. */
final class FirstSetup {
    private static final int VULKAN_1_3 = 0x403000;
    private static final int LIGHT_LINES = 480;

    /** The console's number for each language of the disc, with its own name: what the Language setting offers. */
    static final String ENGLISH = "1";
    static final String[] LANGUAGES = { ENGLISH, "English", "5", "Español", "4", "Français", "3", "Deutsch", "6", "Italiano", "16", "Nederlands" };
    private static final String[] PHONE_LANGUAGES = { "en", "es", "fr", "de", "it", "nl" }; // in the same order

    private FirstSetup() {}

    private static String gameLanguage(String phoneLanguage) {
        int i = Arrays.asList(PHONE_LANGUAGES).indexOf(phoneLanguage);
        return i < 0 ? ENGLISH : LANGUAGES[2 * i];
    }

    /** The size in the screen's own shape whose picture has this many lines. The picture is never narrower than 16:9. */
    static String sizeWithLines(int lines, int width, int height) {
        if (9 * width >= 16 * height) return (Math.round((float) lines * width / height) & ~1) + "x" + lines;
        int columns = Math.round(lines * 16 / 9f) & ~1;
        return columns + "x" + (Math.round((float) columns * height / width) & ~1);
    }

    /** What a two-core Mali-G57 plays well with. */
    static String lightResolution(int width, int height) {
        return sizeWithLines(Math.min(height, LIGHT_LINES), width, height);
    }

    /** A driver without Vulkan 1.3 means an older or budget GPU: it starts with the light resolution. */
    static void chooseSettings(Activity activity, File file) {
        if (file.exists()) return; // the player's own choices
        GameSettings settings = new GameSettings(file);
        settings.set("language", gameLanguage(Locale.getDefault().getLanguage()));
        settings.set("button_style", "\"auto\"");
        if (activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_3)) return;
        Rect screen = activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        int width = Math.max(screen.width(), screen.height()), height = Math.min(screen.width(), screen.height());
        settings.set("resolution", "\"" + lightResolution(width, height) + "\"");
    }
}
