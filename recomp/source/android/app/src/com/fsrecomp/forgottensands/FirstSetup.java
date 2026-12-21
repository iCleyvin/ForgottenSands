package com.fsrecomp.forgottensands;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Rect;

import java.io.File;

/** The settings a phone starts with, so that nobody has to look for them before playing. */
final class FirstSetup {
    private static final int VULKAN_1_3 = 0x403000;
    private static final int LIGHT_LINES = 480;

    private FirstSetup() {}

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

    /**
     * A driver without Vulkan 1.3 means an older or budget GPU: it starts with the light resolution. Returns why the
     * settings file could not be written ("path: why"), or null.
     */
    static String chooseSettings(Activity activity, File file, GameFiles.Language language) {
        if (file.exists()) return null; // the player's own choices
        GameSettings settings = new GameSettings(file);
        boolean saved = settings.set("language", language.number) && settings.set("button_style", "\"auto\"");
        if (!saved || activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_3))
            return settings.problem();
        Rect screen = activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        int width = Math.max(screen.width(), screen.height()), height = Math.min(screen.width(), screen.height());
        settings.set("resolution", "\"" + lightResolution(width, height) + "\"");
        return settings.problem();
    }
}
