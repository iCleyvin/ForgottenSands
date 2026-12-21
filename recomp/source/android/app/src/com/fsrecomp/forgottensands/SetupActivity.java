package com.fsrecomp.forgottensands;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.widget.ImageView;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.text.format.Formatter;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Step 37: the app's start screen. With the game files there (files/game/default.xex) it shows Play / Settings / Quit
 * (controller: D-pad or stick + A, B = back). Otherwise it asks for the player's own disc image of the game (.iso,
 * picked with Android's file picker) and unpacks it into files/game - the same XDVDFS reading as the PC version's
 * iso_extract.cpp. No game files come with the app. Settings go to files/settings.toml (GameSettings).
 * Tests: "am start -n <pkg>/.SetupActivity --ez play true" starts the game straight away.
 */
public class SetupActivity extends Activity {
    /** Sizes between the screen's own and the light one, by the lines of their picture. */
    private static final int[] LIGHTER_LINES = { 1080, 900, 720, 600 };
    private static final int PICK_ISO = 1;
    private static final int PICK_GPU_DRIVER = 2; // Step 38d
    private static final int PICK_ISO_FOR_LANGUAGE = 3;
    private static final int ALLOW_INSTALLS = 4; // Step 39: Android's "install unknown apps" switch for this app
    // Step 39 (the tester: "redesign it so it looks good, I don't like the badly fitted buttons"): one palette, and every
    // size in dp, so that the screens keep their proportions from a 480-line screen to a 2712x1220 one.
    private static final int NIGHT = 0xFF0D0B09, PANEL = 0xFF1A1511, LINE = 0xFF3B3127, SAND = 0xFFD8B060, INK = 0xFF140F08,
        TEXT = 0xFFEDE4D3, MUTED = 0xFF9C8F7C;
    /** A button in a row side by side: left / right moves between them. */
    private static final Object SIDE_BY_SIDE = new Object();

    private TextView text;
    private ProgressBar bar;
    private File files, gameDir;
    private boolean inSettings;
    private volatile int lastPermille = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        files = getExternalFilesDir(null);
        gameDir = new File(files, "game");
        language = savedLanguage(savedInstanceState);
        // Step 38: an unpack that was cut off (app closed, phone asleep) leaves this marker: the half-made game folder
        // is not used (it gave a black screen); the player is asked for the disc image again.
        final File unpackMarker = new File(files, "unpack_incomplete");
        if (unpackMarker.isFile()) {
            deleteTree(gameDir);
            unpackMarker.delete();
        }
        final boolean haveGame = new File(gameDir, "default.xex").isFile();
        if (haveGame) chooseFirstSettings(); // a game folder copied over USB never went through unpackNow
        // the game already running (the player came back from the home screen): go straight back to it
        if (haveGame && (GameActivity.running || getIntent().getBooleanExtra("play", false))) {
            startGame();
            return;
        }
        if (haveGame) {
            showStart();
            return;
        }
        askForIso();
    }

    // ---------------------------------------------------------------- start screen and settings

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(NIGHT);
        layout.setPadding(dp(24), dp(20), dp(24), dp(20));
        return layout;
    }

    private TextView label(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /** Titles: a serif, the one classical touch of these screens. */
    private TextView title(String s, float size) {
        TextView t = label(s, size, SAND);
        t.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
        t.setLetterSpacing(0.02f);
        return t;
    }

    private GradientDrawable box(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(10));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    /** Sand when chosen (controller) or pressed (finger), a dark panel otherwise. */
    private StateListDrawable choice() {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] { android.R.attr.state_selected }, box(SAND, 0));
        bg.addState(new int[] { android.R.attr.state_pressed }, box(SAND, 0));
        bg.addState(new int[] {}, box(PANEL, LINE));
        return bg;
    }

    private static ColorStateList onChoice(int normal) {
        return new ColorStateList(new int[][] { { android.R.attr.state_selected }, { android.R.attr.state_pressed }, {} },
            new int[] { INK, INK, normal });
    }

    private Button button(String s, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setMinHeight(dp(50));
        b.setMinimumHeight(dp(50));
        b.setPadding(dp(20), dp(10), dp(20), dp(10));
        b.setBackground(choice());
        b.setTextColor(onChoice(TEXT));
        b.setStateListAnimator(null);
        // the controller's choice is drawn as "selected" (Android's focus is not shown in touch mode, which is how the
        // app starts), moved by dispatchKeyEvent; a tap still clicks right away
        b.setFocusable(false);
        b.setOnClickListener(click);
        menu.add(b);
        return b;
    }

    /** A setting: its name on the left, its value on the right, both in one row the controller chooses as a whole. */
    private TextView settingRow(LinearLayout to, String name, String value, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(50));
        row.setPadding(dp(20), dp(8), dp(20), dp(8));
        row.setBackground(choice());
        row.setOnClickListener(click);
        TextView n = new TextView(this), v = new TextView(this);
        n.setText(name);
        n.setTextSize(16);
        n.setTextColor(onChoice(TEXT));
        v.setText(value);
        v.setTextSize(15);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setTextColor(onChoice(SAND));
        v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        n.setDuplicateParentStateEnabled(true);
        v.setDuplicateParentStateEnabled(true);
        row.addView(n, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f);
        vp.leftMargin = dp(12);
        row.addView(v, vp);
        menu.add(row);
        addButton(to, row, menuWidth());
        return v;
    }

    /** The heading of a group of settings. */
    private void section(LinearLayout to, String name) {
        TextView t = label(name, 14, MUTED);
        t.setGravity(Gravity.START);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(4), dp(18), dp(4), dp(4));
        to.addView(t, new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private final List<View> menu = new ArrayList<>();
    private int sel;

    private void select(int i) {
        if (menu.isEmpty()) return;
        sel = (i + menu.size()) % menu.size();
        for (int j = 0; j < menu.size(); j++) menu.get(j).setSelected(j == sel);
        // Step 37v: keep the controller's choice in view when the list scrolls (Settings on a phone)
        final View b = menu.get(sel);
        b.post(() -> b.requestRectangleOnScreen(new Rect(0, -dp(24), b.getWidth(), b.getHeight() + dp(24)), false));
    }

    private void newScreen() {
        menu.clear();
        sel = 0;
        padScroll = null;
        onStartScreen = false;
    }

    /** Nine tenths of a small screen; on a large one, no wider than a line that is easy to read. */
    private int menuWidth() {
        android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
        return Math.min(screen.widthPixels * 9 / 10, dp(620));
    }

    private void addButton(LinearLayout to, View b, int width) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, dp(5));
        to.addView(b, lp);
    }

    private void showStart() {
        inSettings = false;
        newScreen();
        onStartScreen = true;
        android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
        // the game on the left, what to do on the right: both halves centred, the buttons all of one width
        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(NIGHT);
        root.setGravity(Gravity.CENTER);
        LinearLayout name = column(), buttons = column();
        // The game's own title image, read from the player's disc by the game at its first start (title_icon.png,
        // see XexWriteTitleImage) - nothing of the game ships with the app.
        Bitmap gameIcon = loadGameIcon();
        if (gameIcon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(gameIcon);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(104), dp(104));
            ip.bottomMargin = dp(14);
            name.addView(iv, ip);
            offerHomeScreenIcon(gameIcon);
        }
        name.addView(title(getString(R.string.app_title), 28));
        TextView sub = label(getString(R.string.tagline), 14, MUTED);
        sub.setPadding(0, dp(8), 0, 0);
        name.addView(sub);
        TextView version = label(getString(R.string.version_line, Updater.ownVersion(this)), 12, 0xFF6F6558);
        version.setPadding(0, dp(10), 0, 0);
        name.addView(version);
        int half = Math.min(screen.widthPixels * 9 / 20, dp(400));
        Button play = button(getString(R.string.play), v -> startGame());
        addButton(buttons, play, half - dp(48));
        if (pendingUpdate != null)
            addButton(buttons, button(getString(R.string.update_button, pendingUpdate.version), v -> showUpdate(pendingUpdate)), half - dp(48));
        addButton(buttons, button(getString(R.string.achievements), v -> showAchievements()), half - dp(48));
        addButton(buttons, button(getString(R.string.settings), v -> showSettings()), half - dp(48));
        addButton(buttons, button(getString(R.string.quit), v -> finish()), half - dp(48));
        root.addView(name, new LinearLayout.LayoutParams(half, LinearLayout.LayoutParams.MATCH_PARENT));
        root.addView(buttons, new LinearLayout.LayoutParams(half, LinearLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        select(menu.indexOf(play));
        checkForUpdate(false);
    }

    private Bitmap loadGameIcon() {
        File f = new File(files, "title_icon.png");
        if (!f.isFile()) return null;
        Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
        return b == null ? null : Bitmap.createScaledBitmap(b, 192, 192, true);
    }

    /** The game's picture on a dark sand-coloured plate, sized for an adaptive launcher icon (the launcher crops the
     *  outer third into its own shape). */
    private static Bitmap adaptiveIcon(Bitmap icon) {
        Bitmap out = Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(out);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        p.setShader(new android.graphics.RadialGradient(144, 130, 190, 0xFF4A3524, 0xFF120E14, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 288, 288, p);
        p.setShader(null);
        c.drawBitmap(icon, null, new android.graphics.RectF(54, 54, 234, 234), p);
        return out;
    }

    /** Once: asks the launcher to add a home-screen icon with the game's own picture (the app's built-in icon cannot
     *  carry the game's art). The launcher shows its own "add to home screen" question. */
    private void offerHomeScreenIcon(Bitmap icon) {
        File asked = new File(files, "home_icon_offered");
        if (asked.exists()) return;
        // a personal build already has the game's icon as its own (assets/personal_build): nothing to offer
        try { getAssets().open("personal_build").close(); return; } catch (Exception ignored) { }
        try {
            asked.createNewFile();
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            if (sm == null || !sm.isRequestPinShortcutSupported()) return;
            Intent launch = new Intent(this, SetupActivity.class).setAction(Intent.ACTION_MAIN);
            ShortcutInfo info = new ShortcutInfo.Builder(this, "play_game")
                .setShortLabel("Forgotten Sands")
                .setIcon(Icon.createWithAdaptiveBitmap(adaptiveIcon(icon)))
                .setIntent(launch)
                .build();
            sm.requestPinShortcut(info, null);
        } catch (Exception ignored) {
        }
    }

    /** One setting: its toml key, the values the screen offers and how they are shown. */
    private final class Option {
        final String key, title;
        final boolean quoted;
        final List<String> values = new ArrayList<>(), names = new ArrayList<>();
        int index;
        TextView value;

        Option(String key, String title, boolean quoted, String fallback, String... valueNamePairs) {
            this.key = key; this.title = title; this.quoted = quoted;
            for (int i = 0; i + 1 < valueNamePairs.length; i += 2) { values.add(valueNamePairs[i]); names.add(valueNamePairs[i + 1]); }
            String now = settings.get(key, fallback);
            index = values.indexOf(now);
            if (index < 0) { values.add(0, now); names.add(0, now + getString(R.string.from_file)); index = 0; }
        }

        void step(int d) { set((index + d + values.size()) % values.size()); }

        /** A tap: two values swap, more are offered as a list. */
        void choose() {
            if (values.size() <= 2) { step(1); return; }
            new AlertDialog.Builder(SetupActivity.this)
                .setTitle(title)
                .setSingleChoiceItems(names.toArray(new String[0]), index, (dialog, chosen) -> { set(chosen); dialog.dismiss(); })
                .show();
        }

        private void set(int chosen) {
            index = chosen;
            String v = values.get(index);
            settings.set(key, quoted ? "\"" + v + "\"" : v);
            value.setText(names.get(index));
            if (settingsHelp != null) settingsHelp.setText(settingsHelpText());
        }
    }

    private GameSettings settings;
    private TextView settingsHelp;

    private void optionRow(LinearLayout layout, Option o) {
        o.value = settingRow(layout, o.title, o.names.get(o.index), v -> o.choose());
        menu.get(menu.size() - 1).setTag(o);
    }

    private String customDriverName() {
        GpuDriver.Info d = GpuDriver.installed(this);
        return d == null ? getString(R.string.driver_custom_missing) : getString(R.string.driver_custom, d.name);
    }

    // The button that changes a setting (Android's BUTTON_A, the bottom face button), named as the chosen button
    // pictures name it: B on an Odin, A on an Xbox pad, Cross on a PlayStation pad.
    private String settingsHelpText() {
        String style = settings.get("button_style", "odin");
        String name = style.equals("xbox") || style.equals("auto") ? "A" : style.equals("playstation") ? getString(R.string.cross) : "B";
        return getString(R.string.settings_help, name);
    }

    /** What the Resolution setting offers, as value and name pairs: every size the phone's screen has, then lighter ones. */
    private String[] resolutions(int width, int height) {
        Map<String, String> sizes = new LinkedHashMap<>();
        sizes.put("auto", getString(R.string.resolution_auto));
        String light = FirstSetup.lightResolution(width, height);
        TreeMap<Integer, String> screen = new TreeMap<>(Collections.reverseOrder());
        screen.put(width * height, width + "x" + height);
        for (Display.Mode mode : getWindowManager().getDefaultDisplay().getSupportedModes()) {
            int w = Math.max(mode.getPhysicalWidth(), mode.getPhysicalHeight()), h = Math.min(mode.getPhysicalWidth(), mode.getPhysicalHeight());
            screen.put(w * h, w + "x" + h);
        }
        for (String size : screen.values()) sizes.put(size, getString(R.string.resolution_native, size));
        for (int lines : LIGHTER_LINES)
            if (lines < height) sizes.put(FirstSetup.sizeWithLines(lines, width, height), FirstSetup.sizeWithLines(lines, width, height));
        sizes.put(light, getString(R.string.resolution_light, light));
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<String, String> size : sizes.entrySet()) { pairs.add(size.getKey()); pairs.add(size.getValue()); }
        return pairs.toArray(new String[0]);
    }

    private void showSettings() {
        inSettings = true;
        padScroll = null;
        newScreen();
        settings = new GameSettings(new File(files, "settings.toml"));
        Rect screen = getWindowManager().getCurrentWindowMetrics().getBounds();
        int sw = Math.max(screen.width(), screen.height()), sh = Math.min(screen.width(), screen.height());
        Option[] options = {
            new Option("language", getString(R.string.game_language), false, GameFiles.ENGLISH.number, installedLanguages()),
            new Option("resolution", getString(R.string.resolution), true, "auto", resolutions(sw, sh)),
            new Option("fill_screen", getString(R.string.picture_shape), false, "true",
                "true", getString(R.string.picture_fills),
                "false", getString(R.string.picture_original)),
            new Option("fps_limit", getString(R.string.frame_rate), false, "0",
                "60", getString(R.string.fps_60),
                "30", getString(R.string.fps_30),
                "120", getString(R.string.fps_120),
                "0", getString(R.string.fps_free)),
            new Option("antialiasing", getString(R.string.smooth_edges), true, "fxaa_extreme",
                "fxaa_extreme", getString(R.string.best),
                "fxaa", getString(R.string.fast_option),
                "off", getString(R.string.off)),
            new Option("button_style", getString(R.string.button_pictures), true, "odin",
                "auto", getString(R.string.buttons_auto),
                "odin", getString(R.string.buttons_odin),
                "xbox", getString(R.string.buttons_xbox),
                "playstation", getString(R.string.buttons_playstation)),
            new Option("touch_controls", getString(R.string.touch_controls), true, "auto",
                "auto", getString(R.string.touch_auto),
                "on", getString(R.string.always),
                "off", getString(R.string.off)),
            new Option("touch_camera_speed", getString(R.string.touch_speed), true, "normal",
                "normal", getString(R.string.normal),
                "slow", getString(R.string.slow),
                "fast", getString(R.string.fast_camera)),
            new Option("touch_camera_invert", getString(R.string.touch_invert), true, "off",
                "off", getString(R.string.off),
                "vertical", getString(R.string.invert_vertical),
                "horizontal", getString(R.string.invert_horizontal),
                "both", getString(R.string.both)),
            new Option("vibration", getString(R.string.vibration), false, "true",
                "true", getString(R.string.on),
                "false", getString(R.string.off)),
            new Option("meter", getString(R.string.meter), true, MeterView.OFF,
                MeterView.OFF, getString(R.string.off),
                MeterView.SMALL, getString(R.string.meter_small),
                MeterView.LINE, getString(R.string.meter_line),
                MeterView.BOX, getString(R.string.meter_box)),
            new Option("check_updates", getString(R.string.check_updates), false, "true",
                "true", getString(R.string.updates_on_start),
                "false", getString(R.string.updates_never)),
            // Step 38d: a custom Vulkan driver (Mesa Turnip) for Adreno 6xx devices, see GpuDriver
            new Option("gpu_driver", getString(R.string.gpu_driver), true, "system",
                "system", getString(R.string.driver_system),
                "custom", customDriverName()),
        };
        Map<String, Option> byKey = new LinkedHashMap<>();
        for (Option o : options) byKey.put(o.key, o);
        LinearLayout layout = column();
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(0, dp(24), 0, dp(24));
        TextView head = title(getString(R.string.settings), 26);
        head.setPadding(0, 0, 0, dp(4));
        layout.addView(head);
        section(layout, getString(R.string.section_picture));
        for (String k : new String[] { "resolution", "fill_screen", "fps_limit", "antialiasing", "meter" }) optionRow(layout, byKey.get(k));
        section(layout, getString(R.string.section_controls));
        for (String k : new String[] { "button_style", "touch_controls", "touch_camera_speed", "touch_camera_invert", "vibration" }) optionRow(layout, byKey.get(k));
        section(layout, getString(R.string.section_game));
        optionRow(layout, byKey.get("language"));
        addLanguageButton(layout);
        optionRow(layout, byKey.get("gpu_driver"));
        settingRow(layout, GpuDriver.installed(this) == null ? getString(R.string.driver_choose) : getString(R.string.driver_replace), "", v -> pickFile(PICK_GPU_DRIVER));
        // Step 38f (the tester): clears only the achievements' unlock file (user/achievements/unlocked.txt), never a save
        settingRow(layout, getString(R.string.reset_achievements), "", v -> new AlertDialog.Builder(this)
            .setTitle(getString(R.string.reset_title))
            .setMessage(getString(R.string.reset_message))
            .setPositiveButton(getString(R.string.reset_confirm), (d, w) -> {
                File dir = achievementsDir();
                new File(dir, "unlocked.txt").delete();
                new File(dir, "unlocked.txt.new").delete();
                android.widget.Toast.makeText(this, getString(R.string.reset_done), android.widget.Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton(getString(R.string.cancel), null)
            .show());
        section(layout, getString(R.string.section_updates));
        optionRow(layout, byKey.get("check_updates"));
        final TextView[] status = new TextView[1];
        status[0] = settingRow(layout, getString(R.string.check_now), "", v -> {
            status[0].setText(getString(R.string.update_looking));
            checkNow(status[0]);
        });
        Button back = button(getString(R.string.back), v -> showStart());
        back.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT);
        bp.setMargins(0, dp(22), 0, dp(5));
        layout.addView(back, bp);
        settingsHelp = label(settingsHelpText(), 13, MUTED);
        settingsHelp.setPadding(dp(8), dp(12), dp(8), 0);
        layout.addView(settingsHelp, new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
        // Step 37v (the tester, S26: "why no fps option"): the list is taller than a phone screen in landscape; centred and
        // not scrollable, its first and last options (Resolution, Frame rate ... Show frame rate) were cut off.
        setContentView(scrolling(layout));
        select(0);
    }

    // ---------------------------------------------------------------- Step 38f: achievements

    private ScrollView padScroll; // a list the D-pad / stick up-down scrolls (achievements, what a new version brings)
    private boolean onStartScreen;

    /** user/achievements: list.json + icons/ (written by the game at every start from the player's own default.xex)
     *  and unlocked.txt ("id TAB unix time" lines, written by the game when one is unlocked). */
    private File achievementsDir() {
        return new File(new File(files, "user"), "achievements");
    }

    private void showAchievements() {
        inSettings = true; // B / back returns to the start screen
        newScreen();
        File dir = achievementsDir();
        java.util.Map<Integer, Long> unlocked = new java.util.HashMap<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new File(dir, "unlocked.txt")))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.trim().split("\\s+");
                if (p.length >= 2) unlocked.put(Integer.parseInt(p[0]), Long.parseLong(p[1]));
            }
        } catch (Exception ignored) {
        }
        org.json.JSONArray list = null;
        try (FileInputStream in = new FileInputStream(new File(dir, "list.json"))) {
            byte[] data = new byte[(int) new File(dir, "list.json").length()];
            int n = 0;
            while (n < data.length) { int r = in.read(data, n, data.length - n); if (r < 0) break; n += r; }
            list = new org.json.JSONArray(new String(data, 0, n, java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }

        LinearLayout layout = column();
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView head = title(getString(R.string.achievements), 26);
        layout.addView(head);
        Button back = button(getString(R.string.back), v -> showStart());
        if (list == null || list.length() == 0) {
            TextView t = label(getString(R.string.achievements_empty), 16, TEXT);
            t.setPadding(0, dp(24), 0, dp(24));
            layout.addView(t);
            back.setGravity(Gravity.CENTER);
            addButton(layout, back, dp(280));
            setContentView(layout);
            select(0);
            return;
        }
        int total = 0, got = 0, gs = 0, gsGot = 0;
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        java.text.DateFormat date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM);
        for (int pass = 0; pass < 2; pass++) // unlocked ones first, then the rest, each in the game's order
            for (int i = 0; i < list.length(); i++) {
                org.json.JSONObject a = list.optJSONObject(i);
                if (a == null) continue;
                int id = a.optInt("id");
                Long when = unlocked.get(id);
                if ((pass == 0) != (when != null)) continue;
                int g = a.optInt("gamerscore");
                total++; gs += g;
                if (when != null) { got++; gsGot += g; }
                rows.addView(achievementRow(dir, a, when, g, date));
            }
        TextView sum = label(getString(R.string.achievements_total, got, total, gsGot, gs), 15, MUTED);
        sum.setPadding(0, dp(4), 0, dp(10));
        layout.addView(sum);
        back.setGravity(Gravity.CENTER);
        addButton(layout, back, dp(280));
        Rect screen = getWindowManager().getCurrentWindowMetrics().getBounds();
        int width = Math.min(dp(720), Math.max(screen.width(), screen.height()) - dp(48));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        layout.addView(rows, rlp);
        padScroll = new ScrollView(this);
        padScroll.setFillViewport(true);
        padScroll.setBackgroundColor(NIGHT);
        padScroll.addView(layout, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(padScroll);
        menu.get(0).setSelected(true);
    }

    private View achievementRow(File dir, org.json.JSONObject a, Long when, int g, java.text.DateFormat date) {
        boolean open = when != null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(box(open ? 0xFF2B2217 : PANEL, open ? 0xFF8A6A30 : LINE));
        row.setPadding(dp(12), dp(10), dp(16), dp(10));
        ImageView iv = new ImageView(this);
        String icon = a.optString("icon", "");
        Bitmap b = icon.isEmpty() || "null".equals(icon) ? null : BitmapFactory.decodeFile(new File(dir, icon).getAbsolutePath());
        if (b != null) iv.setImageBitmap(b);
        if (!open) {
            android.graphics.ColorMatrix m = new android.graphics.ColorMatrix();
            m.setSaturation(0);
            iv.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));
            iv.setImageAlpha(110);
        }
        row.addView(iv, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, dp(10), 0);
        boolean secret = a.optBoolean("secret") && !open;
        TextView name = new TextView(this);
        name.setText(secret ? getString(R.string.secret) : a.optString("name"));
        name.setTextColor(open ? SAND : TEXT);
        name.setTextSize(16);
        TextView desc = new TextView(this);
        String d = secret ? getString(R.string.secret_hint) : a.optString("description");
        if (open) d += "\n" + getString(R.string.unlocked_on, date.format(new java.util.Date(when * 1000)));
        desc.setText(d);
        desc.setTextColor(open ? 0xFFD8D0C4 : 0xFF8A847C);
        desc.setTextSize(14);
        texts.addView(name);
        texts.addView(desc);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView gt = new TextView(this);
        gt.setText(g + " G");
        gt.setTextColor(open ? SAND : 0xFF8A847C);
        gt.setTextSize(15);
        row.addView(gt);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        row.setLayoutParams(lp);
        return row;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        View f = menu.isEmpty() ? null : menu.get(sel);
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // the achievements list: up / down scrolls it (A = Back, B = back)
        if (padScroll != null && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (down) padScroll.smoothScrollBy(0, k == KeyEvent.KEYCODE_DPAD_DOWN ? 260 : -260);
            return true;
        }
        if (k == KeyEvent.KEYCODE_BUTTON_A) {
            if (down && e.getRepeatCount() == 0 && f != null) f.performClick();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BUTTON_B) {
            if (!down || e.getRepeatCount() != 0) return true;
            onBackPressed();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (down && f != null) select(sel + (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1));
            if (f != null) return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (down && e.getRepeatCount() == 0 && f != null) f.performClick();
            if (f != null) return true;
        }
        if ((k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) && f != null && f.getTag() == SIDE_BY_SIDE) {
            if (down) select(sel + (k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1));
            return true;
        }
        if ((k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) && f != null && f.getTag() instanceof Option) {
            if (down) ((Option) f.getTag()).step(k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (unpacking) return; // leaving would cut the installation off
        if (updating != null) { updating.set(true); return; } // B while downloading: cancel, the screen goes back by itself
        if (inSettings) showStart();
        else finish();
    }

    // ---------------------------------------------------------------- first start: the player's disc image

    private static final String LANGUAGE_STATE = "language";
    /** Where a file copied by cable or downloaded usually is: the picker opens there. */
    private static final Uri DOWNLOADS = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download");

    /** The language being installed. */
    private GameFiles.Language language;

    private static String phoneLanguage() {
        return Locale.getDefault().getLanguage();
    }

    /** The first screen a player sees: what the game needs, its language and one button to give the disc image. */
    private void askForIso() {
        newScreen();
        LinearLayout layout = column();
        layout.setPadding(0, dp(16), 0, dp(16));
        layout.addView(title(getString(R.string.setup_title), 26));
        TextView steps = label(getString(R.string.setup_text), 16, TEXT);
        steps.setPadding(dp(4), dp(12), dp(4), dp(12));
        steps.setGravity(Gravity.START);
        layout.addView(steps, new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
        addButton(layout, button(languageText(), v -> chooseLanguage(GameFiles.LANGUAGES, chosen -> {
            language = chosen;
            ((Button) v).setText(languageText());
        })), menuWidth());
        Button choose = button(getString(R.string.setup_choose), v -> giveDisc());
        Button quit = button(getString(R.string.quit), v -> finish());
        layout.addView(sideBySide(menuWidth(), choose, quit), new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(scrolling(layout));
        select(menu.indexOf(choose));
    }

    private String languageText() {
        return getString(R.string.game_language) + ":   " + language.name;
    }

    private void chooseLanguage(List<GameFiles.Language> among, Consumer<GameFiles.Language> chosen) {
        String[] names = new String[among.size()];
        for (int i = 0; i < names.length; i++) names[i] = among.get(i).name;
        new AlertDialog.Builder(this)
            .setTitle(R.string.game_language)
            .setSingleChoiceItems(names, among.indexOf(language), (dialog, i) -> { chosen.accept(among.get(i)); dialog.dismiss(); })
            .show();
    }

    /** A disc image already copied into the app's own folder (with a PC over USB) is used as it is. */
    private void giveDisc() {
        File[] list = files.listFiles();
        if (list != null)
            for (File f : list)
                if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".iso")) {
                    install(Uri.fromFile(f));
                    return;
                }
        pickFile(PICK_ISO);
    }

    /** What the Language setting offers, as value and name pairs. */
    private String[] installedLanguages() {
        List<String> pairs = new ArrayList<>();
        for (GameFiles.Language installed : GameFiles.installed(gameDir)) { pairs.add(installed.number); pairs.add(installed.name); }
        return pairs.toArray(new String[0]);
    }

    /** Only one language was installed: another one comes from the same disc image. */
    private void addLanguageButton(LinearLayout layout) {
        List<GameFiles.Language> missing = new ArrayList<>(GameFiles.LANGUAGES);
        missing.removeAll(GameFiles.installed(gameDir));
        if (missing.isEmpty()) return;
        Button add = button(getString(R.string.language_add), v -> chooseLanguage(missing, chosen -> {
            language = chosen;
            new AlertDialog.Builder(this)
                .setTitle(chosen.name)
                .setMessage(R.string.language_add_text)
                .setPositiveButton(R.string.setup_choose, (d, w) -> pickFile(PICK_ISO_FOR_LANGUAGE))
                .setNegativeButton(R.string.cancel, null)
                .show();
        }));
        menu.remove(add);
        settingRow(layout, getString(R.string.language_add), "", v -> add.performClick());
    }

    /** Android may close this screen while the player looks for the file. */
    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (language != null) state.putString(LANGUAGE_STATE, language.number);
    }

    private static GameFiles.Language savedLanguage(Bundle state) {
        String number = state == null ? null : state.getString(LANGUAGE_STATE);
        for (GameFiles.Language saved : GameFiles.LANGUAGES)
            if (saved.number.equals(number)) return saved;
        return GameFiles.bestFor(phoneLanguage(), GameFiles.LANGUAGES);
    }

    private ScrollView scrolling(LinearLayout layout) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(NIGHT);
        scroll.addView(layout, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void pickFile(int request) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        if (request != PICK_GPU_DRIVER) i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DOWNLOADS);
        try {
            startActivityForResult(i, request);
        } catch (ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, R.string.no_file_picker, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ALLOW_INSTALLS) {
            if (pendingUpdate != null && getPackageManager().canRequestPackageInstalls()) download(pendingUpdate);
            else if (pendingUpdate != null) showUpdate(pendingUpdate);
            return;
        }
        if (requestCode == PICK_GPU_DRIVER) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) { showSettings(); return; }
            final Uri uri = data.getData();
            new Thread(() -> {
                String name = null, error = null;
                try { name = GpuDriver.install(this, uri); } catch (Exception e) { error = e.getMessage(); }
                final String n = name, err = error;
                runOnUiThread(() -> {
                    if (err == null) {
                        new GameSettings(new File(files, "settings.toml")).set("gpu_driver", "\"custom\"");
                        new AlertDialog.Builder(this).setTitle(getString(R.string.driver_installed))
                            .setMessage(getString(R.string.driver_installed_text, n))
                            .setPositiveButton(getString(R.string.ok), (d, w) -> showSettings()).show();
                    } else {
                        new AlertDialog.Builder(this).setTitle(getString(R.string.driver_bad))
                            .setMessage(err).setPositiveButton(getString(R.string.ok), (d, w) -> showSettings()).show();
                    }
                });
            }).start();
            return;
        }
        boolean picked = resultCode == RESULT_OK && data != null && data.getData() != null;
        if (requestCode == PICK_ISO) {
            if (picked) install(data.getData());
            else askForIso();
        } else if (requestCode == PICK_ISO_FOR_LANGUAGE) {
            if (picked) addLanguage(data.getData());
            else showSettings();
        }
    }

    private static void deleteTree(File f) {
        File[] children = f.listFiles();
        if (children != null)
            for (File c : children)
                deleteTree(c);
        f.delete();
    }

    private void showProgress() {
        newScreen();
        LinearLayout layout = column();
        text = label(getString(R.string.checking), 18, TEXT);
        text.setPadding(0, 0, 0, dp(14));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(SAND));
        layout.addView(text);
        layout.addView(bar, new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(layout);
    }

    private void onUnpacked(long done, long total) {
        final int permille = total > 0 ? (int) (done * 1000 / total) : 0;
        if (permille == lastPermille) return;
        lastPermille = permille;
        runOnUiThread(() -> {
            bar.setProgress(permille);
            text.setText(getString(R.string.unpacking, permille / 10));
        });
    }

    private boolean unpacking;

    /** Work with the player's disc image. Returns what went wrong, in the player's language, or null. */
    private interface DiscWork { String run() throws Exception; }

    /** Runs it away from the screen, which shows the progress and stays on. */
    private void workWithDisc(DiscWork work, Runnable done, Consumer<String> failed) {
        showProgress();
        unpacking = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); // Step 38: the screen stays on while unpacking
        new Thread(() -> {
            final String error = errorOf(work);
            runOnUiThread(() -> {
                unpacking = false;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (error == null) done.run();
                else failed.accept(error);
            });
        }).start();
    }

    private String errorOf(DiscWork work) {
        try {
            return work.run();
        } catch (IsoUnpacker.DiscException e) {
            return getString(messageFor(e.problem));
        } catch (Exception e) {
            android.util.Log.e("FSRecomp", "disc image failed", e);
            return getString(R.string.error_other, e.getMessage());
        }
    }

    private void install(Uri disc) {
        workWithDisc(() -> installNow(disc), this::showUnpacked, error -> showDiscError(error, PICK_ISO));
    }

    private void addLanguage(Uri disc) {
        workWithDisc(() -> addLanguageNow(disc), this::showLanguageAdded, error -> showDiscError(error, PICK_ISO_FOR_LANGUAGE));
    }

    private File settingsFile() {
        return new File(files, "settings.toml");
    }

    private void chooseFirstSettings() {
        FirstSetup.chooseSettings(this, settingsFile(), GameFiles.bestFor(phoneLanguage(), GameFiles.installed(gameDir)));
    }

    private String installNow(Uri disc) throws Exception {
        final File marker = new File(files, "unpack_incomplete");
        marker.createNewFile();
        boolean whole = false;
        try {
            String error = copyFromDisc(disc, GameFiles.toPlayIn(language));
            whole = error == null;
            if (!whole) return error;
            chooseFirstSettings();
            playIn(language);
            return null;
        } finally {
            if (!whole) deleteTree(gameDir); // a second try needs the space
            marker.delete();
        }
    }

    private String addLanguageNow(Uri disc) throws Exception {
        String error = copyFromDisc(disc, GameFiles.toAdd(language));
        if (error == null) playIn(language);
        return error;
    }

    private void playIn(GameFiles.Language chosen) {
        new GameSettings(settingsFile()).set("language", chosen.number);
    }

    /** Checks the disc image and copies those files of it. */
    private String copyFromDisc(Uri disc, Predicate<String> wanted) throws Exception {
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(disc, "r");
             FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            IsoUnpacker iso = new IsoUnpacker(in.getChannel(), wanted);
            if (!iso.isSupportedGame()) return getString(R.string.error_other_game);
            long free = new StatFs(files.getPath()).getAvailableBytes();
            if (free < iso.size())
                return getString(R.string.error_space, Formatter.formatFileSize(this, iso.size()), Formatter.formatFileSize(this, free));
            iso.unpack(gameDir, this::onUnpacked);
            return null;
        }
    }

    private static int messageFor(IsoUnpacker.Problem problem) {
        switch (problem) {
            case NOT_A_DISC: return R.string.error_not_a_disc;
            case COMPRESSED: return R.string.error_compressed;
            case TRUNCATED: return R.string.error_truncated;
            default: return R.string.error_damaged;
        }
    }

    private void showUnpacked() {
        showStart();
        new AlertDialog.Builder(this)
            .setTitle(R.string.setup_done)
            .setMessage(R.string.setup_done_text)
            .setPositiveButton(R.string.ok, null)
            .show();
    }

    /** A saved game keeps the voices it began with; only the game's own menu changes them. */
    private void showLanguageAdded() {
        showSettings();
        new AlertDialog.Builder(this)
            .setTitle(language.name)
            .setMessage(R.string.language_added_text)
            .setPositiveButton(R.string.ok, null)
            .show();
    }

    private void showDiscError(String error, int request) {
        if (request == PICK_ISO) askForIso();
        else showSettings();
        new AlertDialog.Builder(this)
            .setTitle(R.string.setup_failed)
            .setMessage(error)
            .setPositiveButton(R.string.choose_another, (d, w) -> pickFile(request))
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private void startGame() {
        startActivity(new Intent(this, GameActivity.class));
        finish();
    }

    // ---------------------------------------------------------------- Step 39: a newer version, from the app itself

    private Updater.Release pendingUpdate; // found and not installed: the start screen offers it
    private AtomicBoolean updating;        // set while downloading; true = the player cancelled
    private BroadcastReceiver installResult;

    /** Buttons in one row, sharing its width (left / right moves between them). */
    private LinearLayout sideBySide(int width, Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        int gap = dp(10), each = (width - gap * (buttons.length - 1)) / buttons.length;
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setTag(SIDE_BY_SIDE);
            buttons[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(each, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(i == 0 ? 0 : gap, dp(5), 0, dp(5));
            row.addView(buttons[i], lp);
        }
        return row;
    }

    /** At most once a day, on the start screen only (never while playing), unless the player turned it off. */
    private void checkForUpdate(boolean anyway) {
        if (!anyway && (pendingUpdate != null || !Updater.due(this, new GameSettings(settingsFile())))) return;
        new Thread(() -> {
            Updater.Release found = null;
            try { found = Updater.newer(this, anyway); } catch (Exception e) { android.util.Log.i("FSRecomp", "update check: " + e); }
            final Updater.Release r = found;
            runOnUiThread(() -> {
                if (r == null || isFinishing() || !onStartScreen) return;
                pendingUpdate = r;
                showUpdate(r);
            });
        }).start();
    }

    /** Settings, "Look for updates now": the answer is written in the row itself. */
    private void checkNow(TextView status) {
        new Thread(() -> {
            String says;
            Updater.Release found = null;
            try {
                found = Updater.newer(this, true);
                says = found == null ? getString(R.string.update_none) : found.version;
            } catch (Exception e) {
                says = getString(R.string.update_offline);
            }
            final String text = says;
            final Updater.Release r = found;
            runOnUiThread(() -> {
                status.setText(text);
                if (r != null && inSettings && !isFinishing()) { pendingUpdate = r; showUpdate(r); }
            });
        }).start();
    }

    /** What the new version brings, and the choice: update now, later, or not about this one. */
    private void showUpdate(Updater.Release r) {
        inSettings = true; // B / back returns to the start screen
        newScreen();
        LinearLayout layout = column();
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(dp(24), dp(16), dp(24), dp(12));
        layout.addView(title(getString(R.string.update_title, r.version), 24));
        TextView now = label(getString(R.string.update_from, Updater.ownVersion(this)), 13, MUTED);
        now.setPadding(0, dp(4), 0, dp(10));
        layout.addView(now);
        TextView notes = label(r.notes.isEmpty() ? getString(R.string.update_no_notes) : r.notes, 15, TEXT);
        notes.setGravity(Gravity.START);
        notes.setPadding(dp(18), dp(14), dp(18), dp(14));
        padScroll = new ScrollView(this);
        padScroll.setBackground(box(PANEL, LINE));
        padScroll.addView(notes);
        layout.addView(padScroll, new LinearLayout.LayoutParams(menuWidth(), 0, 1));
        TextView size = label(getString(R.string.update_size, Formatter.formatFileSize(this, r.size)), 13, MUTED);
        size.setPadding(0, dp(8), 0, dp(2));
        layout.addView(size);
        Button go = button(getString(R.string.update_now), v -> startUpdate(r));
        Button later = button(getString(R.string.update_later), v -> showStart());
        Button skip = button(getString(R.string.update_skip), v -> { Updater.skip(this, r); pendingUpdate = null; showStart(); });
        layout.addView(sideBySide(menuWidth(), go, later, skip), new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(layout);
        select(0);
    }

    /** Android asks once whether this app may install apps; then the download. */
    private void startUpdate(Updater.Release r) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.update_allow_title)
                .setMessage(R.string.update_allow_text)
                .setPositiveButton(R.string.update_allow_open, (d, w) -> {
                    try {
                        startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())), ALLOW_INSTALLS);
                    } catch (ActivityNotFoundException e) {
                        android.widget.Toast.makeText(this, R.string.update_allow_text, android.widget.Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
            return;
        }
        download(r);
    }

    private void download(Updater.Release r) {
        showProgress();
        text.setText(getString(R.string.update_downloading, r.version, 0));
        Button cancel = button(getString(R.string.cancel), v -> { if (updating != null) updating.set(true); });
        cancel.setGravity(Gravity.CENTER);
        LinearLayout layout = (LinearLayout) text.getParent();
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(220), LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(20);
        layout.addView(cancel, cp);
        select(0);
        listenForInstall();
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        updating = cancelled;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            String error = Updater.downloadAndInstall(this, r, (done, total) -> {
                final int permille = total > 0 ? (int) (done * 1000 / total) : 0;
                if (permille == lastPermille) return;
                lastPermille = permille;
                runOnUiThread(() -> {
                    bar.setProgress(permille);
                    text.setText(getString(R.string.update_downloading, r.version, permille / 10));
                });
            }, cancelled);
            runOnUiThread(() -> {
                updating = null;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (cancelled.get()) { showUpdate(r); return; }
                if (error != null) { showUpdate(r); message(getString(R.string.update_failed_title), error); return; }
                text.setText(getString(R.string.update_confirm));
                bar.setProgress(1000);
            });
        }).start();
    }

    /** Android's answer to the install: its confirmation screen, or why it did not install. */
    private void listenForInstall() {
        if (installResult != null) return;
        installResult = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) startActivity(confirm);
                    return;
                }
                if (status == PackageInstaller.STATUS_SUCCESS) return; // Android closes the app to update it
                Updater.Release r = pendingUpdate;
                if (r != null) showUpdate(r); else showStart();
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED)
                    message(getString(R.string.update_failed_title), getString(R.string.update_failed, String.valueOf(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))));
            }
        };
        IntentFilter filter = new IntentFilter(Updater.INSTALL_RESULT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(installResult, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(installResult, filter);
    }

    private void message(String title, String text) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton(R.string.ok, null).show();
    }

    @Override
    protected void onDestroy() {
        if (installResult != null) unregisterReceiver(installResult);
        super.onDestroy();
    }
}
