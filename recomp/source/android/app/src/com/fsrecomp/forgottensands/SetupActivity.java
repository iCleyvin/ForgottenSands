package com.fsrecomp.forgottensands;

import android.app.Activity;
import android.app.AlertDialog;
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
    private static final int SAND = 0xFFD8B060, PANEL = 0xFF2A2622;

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

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(Color.BLACK);
        layout.setPadding(96, 48, 96, 48);
        return layout;
    }

    private TextView label(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private static GradientDrawable box(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(14);
        if (stroke != 0) d.setStroke(4, stroke);
        return d;
    }

    private Button button(String s, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(19);
        b.setPadding(40, 22, 40, 22);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] { android.R.attr.state_selected }, box(SAND, 0));
        bg.addState(new int[] { android.R.attr.state_pressed }, box(SAND, 0));
        bg.addState(new int[] {}, box(PANEL, 0xFF4A443C));
        b.setBackground(bg);
        b.setTextColor(new ColorStateList(new int[][] { { android.R.attr.state_selected }, { android.R.attr.state_pressed }, {} },
            new int[] { Color.BLACK, Color.BLACK, Color.WHITE }));
        b.setStateListAnimator(null);
        // the controller's choice is drawn as "selected" (Android's focus is not shown in touch mode, which is how the
        // app starts), moved by dispatchKeyEvent; a tap still clicks right away
        b.setFocusable(false);
        b.setOnClickListener(click);
        menu.add(b);
        return b;
    }

    private final List<Button> menu = new ArrayList<>();
    private int sel;

    private void select(int i) {
        if (menu.isEmpty()) return;
        sel = (i + menu.size()) % menu.size();
        for (int j = 0; j < menu.size(); j++) menu.get(j).setSelected(j == sel);
        // Step 37v: keep the controller's choice in view when the list scrolls (Settings on a phone)
        final Button b = menu.get(sel);
        b.post(() -> b.requestRectangleOnScreen(new Rect(0, -40, b.getWidth(), b.getHeight() + 40), false));
    }

    private void newScreen() {
        menu.clear();
        sel = 0;
    }

    /** Nine tenths of a small screen; on a large one, no wider than a line that is easy to read. */
    private int menuWidth() {
        android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
        return Math.min(screen.widthPixels * 9 / 10, Math.round(640 * screen.density));
    }

    private void addButton(LinearLayout to, Button b, int width) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 10, 0, 10);
        to.addView(b, lp);
    }

    private void showStart() {
        inSettings = false;
        achScroll = null;
        newScreen();
        LinearLayout layout = column(), buttons = layout, root = layout;
        // Screens with few lines (480): the title on the left and the buttons on the right, so all of them fit
        if (getResources().getDisplayMetrics().heightPixels < 720) {
            root = new LinearLayout(this);
            root.setBackgroundColor(Color.BLACK);
            layout.setPadding(24, 16, 12, 16);
            buttons = column();
            buttons.setPadding(12, 16, 24, 16);
            root.addView(layout, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
            root.addView(buttons, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        final int width = root == layout ? 560 : LinearLayout.LayoutParams.MATCH_PARENT;
        // The game's own title image, read from the player's disc by the game at its first start (title_icon.png,
        // see XexWriteTitleImage) - nothing of the game ships with the app.
        Bitmap gameIcon = loadGameIcon();
        if (gameIcon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(gameIcon);
            iv.setPadding(0, 0, 0, 20);
            layout.addView(iv, new LinearLayout.LayoutParams(220, 240));
            offerHomeScreenIcon(gameIcon);
        }
        layout.addView(label(getString(R.string.app_title), 30, SAND));
        TextView sub = label(getString(R.string.tagline), 15, 0xFF9A9288);
        sub.setPadding(0, 6, 0, 36);
        layout.addView(sub);
        Button play = button(getString(R.string.play), v -> startGame());
        addButton(buttons, play, width);
        addButton(buttons, button(getString(R.string.achievements), v -> showAchievements()), width);
        addButton(buttons, button(getString(R.string.settings), v -> showSettings()), width);
        addButton(buttons, button(getString(R.string.quit), v -> finish()), width);
        setContentView(root);
        select(menu.indexOf(play));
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
        Button button;

        Option(String key, String title, boolean quoted, String fallback, String... valueNamePairs) {
            this.key = key; this.title = title; this.quoted = quoted;
            for (int i = 0; i + 1 < valueNamePairs.length; i += 2) { values.add(valueNamePairs[i]); names.add(valueNamePairs[i + 1]); }
            String now = settings.get(key, fallback);
            index = values.indexOf(now);
            if (index < 0) { values.add(0, now); names.add(0, now + getString(R.string.from_file)); index = 0; }
        }

        String text() { return title + ":   " + names.get(index); }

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
            button.setText(text());
            if (settingsHelp != null) settingsHelp.setText(settingsHelpText());
        }
    }

    private GameSettings settings;
    private TextView settingsHelp;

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
        achScroll = null;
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
            // Step 38d: a custom Vulkan driver (Mesa Turnip) for Adreno 6xx devices, see GpuDriver
            new Option("gpu_driver", getString(R.string.gpu_driver), true, "system",
                "system", getString(R.string.driver_system),
                "custom", customDriverName()),
        };
        LinearLayout layout = column();
        TextView head = label(getString(R.string.settings), 28, SAND);
        head.setPadding(0, 0, 0, 24);
        layout.setPadding(0, 48, 0, 48);
        layout.addView(head);
        for (Option o : options) {
            final Option opt = o;
            o.button = button(o.text(), v -> opt.choose());
            o.button.setTag(o);
            o.button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            addButton(layout, o.button, menuWidth());
            if (o.key.equals("language")) addLanguageButton(layout);
        }
        Button pick = button(GpuDriver.installed(this) == null ? getString(R.string.driver_choose) : getString(R.string.driver_replace), v -> {
            pickFile(PICK_GPU_DRIVER);
        });
        pick.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        addButton(layout, pick, menuWidth());
        // Step 38f (the tester): clears only the achievements' unlock file (user/achievements/unlocked.txt), never a save
        Button reset = button(getString(R.string.reset_achievements), v -> new AlertDialog.Builder(this)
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
        reset.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        addButton(layout, reset, menuWidth());
        addButton(layout, button(getString(R.string.back), v -> showStart()), menuWidth());
        settingsHelp = label(settingsHelpText(), 14, 0xFF9A9288);
        settingsHelp.setPadding(0, 24, 0, 0);
        layout.addView(settingsHelp);
        // Step 37v (the tester, S26: "why no fps option"): the list is taller than a phone screen in landscape; centred and
        // not scrollable, its first and last options (Resolution, Frame rate ... Show frame rate) were cut off.
        setContentView(scrolling(layout));
        select(0);
    }

    // ---------------------------------------------------------------- Step 38f: achievements

    private ScrollView achScroll; // the achievements list while it is shown (D-pad / stick up-down scrolls it)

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
        TextView head = label(getString(R.string.achievements), 28, SAND);
        layout.addView(head);
        Button back = button(getString(R.string.back), v -> showStart());
        if (list == null || list.length() == 0) {
            TextView t = label(getString(R.string.achievements_empty), 17, Color.WHITE);
            t.setPadding(0, 40, 0, 40);
            layout.addView(t);
            addButton(layout, back, 560);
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
        TextView sum = label(getString(R.string.achievements_total, got, total, gsGot, gs), 16, 0xFFB8B0A4);
        sum.setPadding(0, 6, 0, 14);
        layout.addView(sum);
        addButton(layout, back, 560);
        Rect screen = getWindowManager().getCurrentWindowMetrics().getBounds();
        int width = Math.min(1200, Math.max(screen.width(), screen.height()) - 2 * 96);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = 14;
        layout.addView(rows, rlp);
        achScroll = new ScrollView(this);
        achScroll.setFillViewport(true);
        achScroll.setBackgroundColor(Color.BLACK);
        achScroll.addView(layout, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(achScroll);
        menu.get(0).setSelected(true);
    }

    private View achievementRow(File dir, org.json.JSONObject a, Long when, int g, java.text.DateFormat date) {
        boolean open = when != null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(box(open ? 0xFF33291C : 0xFF1A1816, open ? 0xFF8A6A30 : 0));
        row.setPadding(16, 12, 24, 12);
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
        row.addView(iv, new LinearLayout.LayoutParams(96, 96));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(24, 0, 16, 0);
        boolean secret = a.optBoolean("secret") && !open;
        TextView name = new TextView(this);
        name.setText(secret ? getString(R.string.secret) : a.optString("name"));
        name.setTextColor(open ? SAND : 0xFFE0DAD0);
        name.setTextSize(17);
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
        gt.setTextSize(17);
        row.addView(gt);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 6, 0, 6);
        row.setLayoutParams(lp);
        return row;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        View f = menu.isEmpty() ? null : menu.get(sel);
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // the achievements list: up / down scrolls it (A = Back, B = back)
        if (achScroll != null && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (down) achScroll.smoothScrollBy(0, k == KeyEvent.KEYCODE_DPAD_DOWN ? 260 : -260);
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
        if ((k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) && f != null && f.getTag() instanceof Option) {
            if (down) ((Option) f.getTag()).step(k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (unpacking) return; // leaving would cut the installation off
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
        layout.setPadding(0, 16, 0, 16);
        layout.addView(label(getString(R.string.setup_title), 26, SAND));
        TextView steps = label(getString(R.string.setup_text), 17, Color.WHITE);
        steps.setPadding(0, 16, 0, 16);
        steps.setGravity(Gravity.START);
        layout.addView(steps, new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
        addButton(layout, button(languageText(), v -> chooseLanguage(GameFiles.LANGUAGES, chosen -> {
            language = chosen;
            ((Button) v).setText(languageText());
        })), menuWidth());
        Button choose = button(getString(R.string.setup_choose), v -> giveDisc());
        LinearLayout row = new LinearLayout(this); // side by side, so that everything fits in 480 lines
        addButton(row, choose, menuWidth() * 3 / 5);
        addButton(row, button(getString(R.string.quit), v -> finish()), menuWidth() * 2 / 5);
        layout.addView(row, new LinearLayout.LayoutParams(menuWidth(), LinearLayout.LayoutParams.WRAP_CONTENT));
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
        add.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        addButton(layout, add, menuWidth());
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
        scroll.setBackgroundColor(Color.BLACK);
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
        text = label(getString(R.string.checking), 20, Color.WHITE);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        layout.addView(text);
        layout.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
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
}
