package com.fsrecomp.forgottensands;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import org.libsdl.app.SDLActivity;
import org.libsdl.app.SDLControllerManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Collections;
import java.util.List;

/** Step 37: the game's activity. SDL is linked into libmain.so; the shader compiler is its own library. */
public class GameActivity extends SDLActivity {
    /** true while the game's activity exists (SetupActivity then goes straight back to it). */
    static volatile boolean running;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Test runs: Android/data/<package>/files/env.txt holds KEY=VALUE lines (FS_MUTE=1, FS_FPS=60, ...) that the
        // game reads as environment variables, like the PC version's test scripts. Absent for players.
        File dir = getExternalFilesDir(null);
        File env = dir != null ? new File(dir, "env.txt") : null;
        if (env != null && env.isFile()) {
            try (BufferedReader r = new BufferedReader(new FileReader(env))) {
                String line;
                while ((line = r.readLine()) != null) {
                    int eq = line.indexOf('=');
                    if (eq > 0 && !line.startsWith("#"))
                        Os.setenv(line.substring(0, eq).trim(), line.substring(eq + 1).trim(), true);
                }
            } catch (Exception e) { // only test runs have this file: the log is enough
                android.util.Log.w("FSRecomp", "env.txt: " + e);
            }
        }
        // Step 38d: Settings > GPU driver = custom: the game loads the installed driver package (see GpuDriver and
        // src/runtime/os/android_gpu_driver.cpp); without one it uses the system driver.
        if (dir != null && "custom".equals(new GameSettings(new File(dir, "settings.toml")).get("gpu_driver", "system"))) {
            GpuDriver.Info d = GpuDriver.installed(this);
            if (d == null) driverNotice = getString(R.string.driver_gone);
            // a "trial" marker stays until the game has run 2 minutes with the custom driver (native code removes it);
            // still there = last time it froze or closed: back to the system driver, and the game says why
            File trial = new File(getFilesDir(), "gpu_driver_trial");
            try {
                if (d != null && trial.isFile()) {
                    new GameSettings(new File(dir, "settings.toml")).set("gpu_driver", "\"system\"");
                    trial.delete();
                    Os.setenv("FS_GPU_DRIVER_FAILED_LAST", d.name, true);
                    d = null;
                }
                if (d != null) {
                    trial.createNewFile();
                    Os.setenv("FS_GPU_DRIVER_MARKER", trial.getAbsolutePath(), true);
                    Os.setenv("FS_GPU_DRIVER_DIR", d.dir.getAbsolutePath() + "/", true);
                    Os.setenv("FS_GPU_DRIVER_LIB", d.library, true);
                    Os.setenv("FS_GPU_DRIVER_NAME", d.name, true);
                    String hooks = GpuDriver.hookDir(this); // libadrenotools' hook libraries, copied out of the APK
                    Os.setenv("FS_NATIVE_LIB_DIR", hooks != null ? hooks : getApplicationInfo().nativeLibraryDir + "/", true);
                }
            } catch (Exception e) {
                // the game then starts with the device's own driver: the player chose another one, so they are told
                android.util.Log.e("FSRecomp", "custom GPU driver setup failed", e);
                driverNotice = getString(R.string.driver_not_ready, e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        if (!MeterView.OFF.equals(meterDesign(dir))) {
            // setenv only fails with a malformed name; without it the meter shows no GPU share, nothing else
            try { Os.setenv("FS_METER", "1", true); } catch (Exception e) { android.util.Log.w("FSRecomp", "FS_METER: " + e); }
        }
        super.onCreate(savedInstanceState);
        if (mBrokenLibraries) { // SDL could not load the engine and shows its own English box: ours goes on top
            showLibraryProblem();
            return;
        }
        if (driverNotice != null) android.widget.Toast.makeText(this, driverNotice, android.widget.Toast.LENGTH_LONG).show();
        // the picture uses the whole screen, also next to the camera hole (the on-screen pad keeps clear of it)
        getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        running = true;
        String meter = meterDesign(dir);
        MeterPlacement place = MeterView.OFF.equals(meter) ? null : meterPlace(dir, meter);
        if (place != null) addMeter(meter, place); // under the touch buttons
        addTouchPad(dir);
        if (touchPad != null && place != null && place.line) {
            if (place.atBottomEdge()) touchPad.leaveFreeAtTheBottom(MeterLine.heightIn(this));
            else if (place.atTopEdge()) touchPad.leaveFreeAtTheTop(MeterLine.heightIn(this));
        }
        startAchievementToasts();
        followScreen();
    }

    /** The game stands still while another app is in front, when there is no screen to draw on. */
    private static void followScreen() {
        if (mSurface == null) return;
        mSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) { }
            @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { nativeScreenReady(holder.getSurface()); }
            @Override public void surfaceDestroyed(SurfaceHolder holder) { nativeScreenLost(); }
        });
    }

    private static String meterDesign(File dir) {
        return dir == null ? MeterView.OFF : new GameSettings(new File(dir, "settings.toml")).get("meter", MeterView.OFF);
    }

    /** Settings > Meter position: where the player put it, or where this design always was. */
    private static MeterPlacement meterPlace(File dir, String design) {
        GameSettings s = new GameSettings(new File(dir, "settings.toml"));
        return MeterPlacement.of(design, s.get("meter_place", null), s.get("meter_spot", null));
    }

    /** Settings > Performance meter: the chosen design, with the game's own readings (nativeReading, one per second), in
     *  its place. It takes no touches: the game and the touch buttons get every one. */
    private void addMeter(final String design, final MeterPlacement place) {
        if (mLayout == null) return;
        final MeterView meter = MeterView.create(this, design);
        if (meter instanceof MeterLine) ((MeterLine) meter).putAtBottom(place.atBottom());
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
            place.line ? RelativeLayout.LayoutParams.MATCH_PARENT : RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
        mLayout.addView(meter, lp);
        final List<float[]> noButtons = Collections.emptyList();
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            private MeterReading.Source source;
            @Override public void run() {
                if (!running) return;
                h.postDelayed(this, 250);
                if (source == null) source = new MeterReading.Source(GameActivity.this, customDriver());
                MeterReading reading = source.next(nativeReading());
                if (reading == null) return;
                // clear of the camera hole and, while they are shown, of the touch buttons
                place.put(meter, mLayout, touchPad == null ? noButtons : touchPad.shownButtons(), design);
                meter.show(reading);
            }
        });
    }

    private static String customDriver() {
        String driver = nativeGpuDriver();
        return "system".equals(driver) ? null : driver;
    }

    // Step 38f (the tester: achievements): a new unlock (from the game's XUserWriteAchievements, kernel/achievements.cpp) is
    // shown for a few seconds at the top of the screen: icon, "Achievement unlocked", gamerscore and name. It takes no
    // input and covers nothing in the middle of the screen.
    private void startAchievementToasts() {
        if (mLayout == null) return;
        final float dp = getResources().getDisplayMetrics().density;
        final LinearLayout toast = new LinearLayout(this);
        toast.setOrientation(LinearLayout.HORIZONTAL);
        toast.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE0181512);
        bg.setCornerRadius(14 * dp);
        bg.setStroke(Math.round(2 * dp), 0xFFD8B060);
        toast.setBackground(bg);
        toast.setPadding(Math.round(10 * dp), Math.round(8 * dp), Math.round(18 * dp), Math.round(8 * dp));
        final ImageView icon = new ImageView(this);
        toast.addView(icon, new LinearLayout.LayoutParams(Math.round(44 * dp), Math.round(44 * dp)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Math.round(12 * dp), 0, 0, 0);
        TextView title = new TextView(this);
        title.setText(R.string.achievement_unlocked);
        title.setTextColor(0xFFD8B060);
        title.setTextSize(12);
        final TextView name = new TextView(this);
        name.setTextColor(Color.WHITE);
        name.setTextSize(16);
        texts.addView(title);
        texts.addView(name);
        toast.addView(texts);
        toast.setVisibility(View.GONE);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.topMargin = Math.round(16 * dp);
        mLayout.addView(toast, lp);
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                if (!running) return;
                String n = null;
                try { n = nativePollAchievement(); } catch (Throwable t) { android.util.Log.w("FSRecomp", "achievement poll failed", t); h.postDelayed(this, 10000); return; }
                if (n == null) { h.postDelayed(this, 1000); return; }
                // "id \t name \t gamerscore \t icon path"
                String[] p = n.split("\t", -1);
                name.setText((p.length > 2 ? p[2] + " G  -  " : "") + (p.length > 1 ? p[1] : n));
                Bitmap b = p.length > 3 && !p[3].isEmpty() ? BitmapFactory.decodeFile(p[3]) : null;
                icon.setImageBitmap(b);
                icon.setVisibility(b != null ? View.VISIBLE : View.GONE);
                android.util.Log.i("FSRecomp", "achievement notice: " + n);
                toast.bringToFront();
                toast.setAlpha(0f);
                toast.setVisibility(View.VISIBLE);
                toast.animate().alpha(1f).setDuration(300);
                // the 5 s on screen are timed with the handler, not an animation delay: with Android's animations off
                // (developer options, power saving - the tester's S26) animation delays are 0 and the notice vanished at once
                h.postDelayed(() -> toast.animate().alpha(0f).setDuration(500).withEndAction(() -> toast.setVisibility(View.GONE)), 5300);
                h.postDelayed(this, 6300); // the next one (if any) after this one is gone
            }
        });
    }

    private static native String nativePollAchievement(); // Step 38f: next new unlock or null

    private static native float[] nativeReading();
    private static native void nativeScreenReady(Surface surface);
    private static native void nativeScreenLost();
    private static native String nativeGpuDriver(); // Step 38d: "system" or the custom driver's name

    // Step 37 (the tester: "add support for touch screen controls ... test this build on my galaxy s26"): the on-screen pad.
    // settings.toml touch_controls = "auto" (default: shown while no controller is used), "on" or "off".
    private TouchPadView touchPad;

    private void addTouchPad(File dir) {
        GameSettings s = dir != null ? new GameSettings(new File(dir, "settings.toml")) : null;
        String mode = s != null ? s.get("touch_controls", "auto") : "auto";
        if ("off".equals(mode) || mLayout == null) return;
        touchPad = new TouchPadView(this, s != null ? s.get("button_style", "odin") : "odin", mode,
            s != null ? s.get("touch_camera_speed", "normal") : "normal",
            s != null ? s.get("touch_camera_invert", "off") : "off");
        mLayout.addView(touchPad, new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT));
    }

    /** true if a controller (gamepad / joystick) is connected, built in or not. */
    static boolean hasGamepad() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int src = d.getSources();
            if ((src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)
                return true;
        }
        return false;
    }

    private static boolean fromController(int source) {
        return (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int k = event.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK && !SDLControllerManager.isDeviceSDLJoystick(event.getDeviceId())) {
            // Android's back gesture is easy to make by accident while playing on the screen: it opens the pause menu.
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) TouchPadView.pressStart(mLayout);
            return true;
        }
        if (touchPad != null && event.getAction() == KeyEvent.ACTION_DOWN && fromController(event.getSource())
                && k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN && k != KeyEvent.KEYCODE_VOLUME_MUTE)
            touchPad.controllerUsed();
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (touchPad != null && fromController(event.getSource())) {
            float m = Math.max(Math.max(Math.abs(event.getAxisValue(MotionEvent.AXIS_X)), Math.abs(event.getAxisValue(MotionEvent.AXIS_Y))),
                Math.max(Math.abs(event.getAxisValue(MotionEvent.AXIS_Z)), Math.abs(event.getAxisValue(MotionEvent.AXIS_RZ))));
            if (m > 0.4f || Math.abs(event.getAxisValue(MotionEvent.AXIS_HAT_X)) > 0.5f || Math.abs(event.getAxisValue(MotionEvent.AXIS_HAT_Y)) > 0.5f)
                touchPad.controllerUsed();
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    protected void onDestroy() {
        running = false;
        super.onDestroy();
    }

    // ---------------------------------------------------------------- why the game cannot go on

    private String driverNotice;
    private static String libraryProblem;

    @Override
    public void loadLibraries() {
        try {
            super.loadLibraries();
        } catch (UnsatisfiedLinkError | RuntimeException e) {
            libraryProblem = String.valueOf(e.getMessage());
            throw e;
        }
    }

    private void showLibraryProblem() {
        String why = libraryProblem != null ? libraryProblem : "SDL";
        new android.app.AlertDialog.Builder(this, R.style.FsDialog) // opaque, as in the setup: SDL's own box may be under it
            .setTitle(R.string.problem_title)
            .setMessage(getString(R.string.library_problem, why) + reportHint())
            .setPositiveButton(R.string.ok, (d, w) -> finish())
            .setCancelable(false)
            .show();
    }

    /** Where the game's log is, to report a problem with it. */
    private String reportHint() {
        File dir = getExternalFilesDir(null);
        return getString(R.string.problem_report, dir != null ? dir.getPath() : "Android/data/" + getPackageName() + "/files");
    }

    /**
     * Called by the engine (os/android_problem.cpp) from its own thread when it has to stop, or has to warn: says why in
     * the player's language, with the exact cause it gives in {@code detail}, and waits for OK. {@code code}: memory,
     * files, version, xex, gpu, gpu_fatal, driver (only a warning). Kept by name: the engine looks it up at run time.
     */
    public void problem(String code, String detail) {
        final boolean warning = "driver".equals(code);
        final String text = problemText(code, detail) + (warning ? "" : reportHint());
        android.util.Log.e("FSRecomp", "problem " + code + ": " + detail);
        final java.util.concurrent.CountDownLatch closed = new java.util.concurrent.CountDownLatch(1);
        runOnUiThread(() -> {
            try {
                new android.app.AlertDialog.Builder(this, R.style.FsDialog) // opaque, as in the setup: SDL's own box may be under it
                    .setTitle(warning ? R.string.problem_driver_title : R.string.problem_title)
                    .setMessage(text)
                    .setPositiveButton(R.string.ok, null)
                    .setOnDismissListener(d -> closed.countDown())
                    .setCancelable(false)
                    .show();
            } catch (RuntimeException e) { // the activity is already gone: nobody to tell, and nobody to wait for
                android.util.Log.e("FSRecomp", "problem dialog", e);
                closed.countDown();
            }
        });
        if (Looper.myLooper() == Looper.getMainLooper()) return; // waiting here would stop the dialog itself
        try { closed.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private String problemText(String code, String detail) {
        switch (code) {
            case "memory": return getString(R.string.problem_memory, detail);
            case "files": return getString(R.string.problem_files, detail);
            case "version": return getString(R.string.problem_version, detail);
            case "xex": return getString(R.string.problem_xex, detail);
            case "gpu": return getString(R.string.problem_gpu, detail);
            case "gpu_fatal": return getString(R.string.problem_gpu_fatal, detail);
            case "driver": return getString(R.string.problem_driver, detail);
            default: return detail;
        }
    }

    @Override
    protected String[] getLibraries() {
        return new String[] { "c++_shared", "dxcompiler", "main" };
    }
}
