package com.fsrecomp.forgottensands;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;

/**
 * Settings > Meter position > Where I put it: the chosen meter, with made-up readings, on a dark screen as big as the
 * game's. The player drags it with a finger (the line only up and down), or moves it with the D-pad, and keeps it with
 * Done (or A); back (or B) leaves
 * everything as it was. Near an edge or the middle it settles there, so those are easy to hit. It takes no touches in the
 * game, so nothing here can take one from the game either.
 *
 * Gives back the share of the free room (MeterPlacement.spot) in {@link #SPOT}: the settings screen saves it, and says why
 * if it cannot. The same file in every port but its package.
 */
public final class MeterPlacementActivity extends Activity {
    static final String DESIGN = "design", SPOT = "spot";
    private static final float STEP = 0.05f;   // of the free room, per press of the D-pad
    private static final float SETTLE_DP = 10;  // this near an edge or the middle, the meter settles on it
    private static final int SAMPLES = 40;

    private FrameLayout screen;
    private MeterView meter;
    private LinearLayout bar;
    private boolean line;
    private float x, y, grabX, grabY;

    /** {@code spot}: where the meter is now (MeterPlacement.spot()). */
    static Intent intent(Context context, String design, String spot) {
        return new Intent(context, MeterPlacementActivity.class).putExtra(DESIGN, design).putExtra(SPOT, spot);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String design = getIntent().getStringExtra(DESIGN);
        float[] spot = MeterPlacement.spot(saved != null ? saved.getString(SPOT) : getIntent().getStringExtra(SPOT));
        if (design == null || MeterView.OFF.equals(design) || spot == null) {
            finish(); // there is a meter to place, and the settings always say where it is now
            return;
        }
        line = MeterView.LINE.equals(design);
        x = spot[0];
        y = spot[1];
        screen = new FrameLayout(this);
        screen.addView(new GameScreen(this), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        meter = MeterView.create(this, design);
        for (int i = 0; i < SAMPLES; i++) meter.show(MeterReading.sample(57 + 4 * (float) Math.sin(i / 2.5)));
        int width = line ? FrameLayout.LayoutParams.MATCH_PARENT : FrameLayout.LayoutParams.WRAP_CONTENT;
        screen.addView(meter, new FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        bar = buttons();
        screen.addView(bar);
        screen.setOnTouchListener((v, e) -> drag(e));
        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> show());
        setContentView(screen);
        fullScreen();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(SPOT, MeterPlacement.at(x, y, line).spot());
    }

    /** As the game: the whole screen, also beside the camera hole, without Android's bars. */
    private void fullScreen() {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(attributes);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) return;
            bars.hide(WindowInsets.Type.systemBars());
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    /** The hint, Cancel and Done, on the half of the screen the meter is not on. */
    private LinearLayout buttons() {
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(16 * dp), Math.round(6 * dp), Math.round(6 * dp), Math.round(6 * dp));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(MeterView.BACKGROUND);
        bg.setCornerRadius(26 * dp);
        bg.setStroke(Math.round(dp), 0xFF3A4658);
        row.setBackground(bg);
        TextView hint = new TextView(this);
        hint.setText(line ? R.string.meter_place_line : R.string.meter_place_hint);
        hint.setTextSize(14);
        hint.setTextColor(MeterView.TEXT);
        int wide = getResources().getDisplayMetrics().widthPixels;
        hint.setMaxWidth(Math.max(Math.round(120 * dp), Math.min(Math.round(330 * dp), wide - Math.round(270 * dp))));
        row.addView(hint);
        row.addView(button(R.string.cancel, false, v -> finish()), spaced(dp, 12));
        row.addView(button(R.string.meter_place_done, true, v -> done()), spaced(dp, 8));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        lp.topMargin = lp.bottomMargin = Math.round(14 * dp);
        row.setLayoutParams(lp);
        return row;
    }

    private static LinearLayout.LayoutParams spaced(float dp, int left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Math.round(left * dp);
        return lp;
    }

    private TextView button(int text, boolean main, View.OnClickListener click) {
        float dp = getResources().getDisplayMetrics().density;
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(MeterView.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(Math.round((main ? 120 : 76) * dp));
        b.setMinHeight(Math.round(44 * dp));
        b.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), 0);
        GradientDrawable bg = new GradientDrawable(); // Done as in every port: a blue pill
        bg.setColor(main ? MeterView.BLUE : 0);
        bg.setCornerRadius(22 * dp);
        if (!main) bg.setStroke(Math.round(dp), 0x88F2F6FA);
        b.setBackground(bg);
        b.setOnClickListener(click);
        return b;
    }

    private void show() {
        if (meter.getWidth() == 0) return;
        if (meter instanceof MeterLine) ((MeterLine) meter).putAtBottom(y > 0.5f); // its edge towards the middle, as in the game
        float[] at = MeterPlacement.at(x, y, line).where(screen, meter.getWidth(), meter.getHeight(), Collections.<float[]>emptyList());
        MeterPlacement.moveTo(meter, Math.round(at[0]), Math.round(at[1])); // by its margins, as in the game
        boolean meterBelow = at[1] + meter.getHeight() / 2f > screen.getHeight() / 2f;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
        int gravity = Gravity.CENTER_HORIZONTAL | (meterBelow ? Gravity.TOP : Gravity.BOTTOM);
        if (lp.gravity == gravity) return;
        lp.gravity = gravity;
        bar.setLayoutParams(lp);
    }

    /** A finger on the meter takes it where it was held; anywhere else, by its middle. */
    private boolean drag(MotionEvent e) {
        int action = e.getActionMasked();
        float width = meter.getWidth(), height = meter.getHeight();
        if (action == MotionEvent.ACTION_DOWN) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) meter.getLayoutParams();
            float left = lp.leftMargin, top = lp.topMargin;
            boolean onMeter = e.getX() >= left && e.getX() <= left + width && e.getY() >= top && e.getY() <= top + height;
            grabX = onMeter ? e.getX() - left : width / 2;
            grabY = onMeter ? e.getY() - top : height / 2;
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) moveTo(e.getX() - grabX, e.getY() - grabY);
        return true;
    }

    private void moveTo(float left, float top) {
        float width = meter.getWidth(), height = meter.getHeight();
        float[] room = MeterPlacement.room(screen, line), share = MeterPlacement.share(room, width, height, left, top);
        float near = SETTLE_DP * getResources().getDisplayMetrics().density;
        if (!line) x = settle(share[0], near / Math.max(1, room[2] - room[0] - width));
        y = settle(share[1], near / Math.max(1, room[3] - room[1] - height));
        show();
    }

    private static float settle(float share, float near) {
        for (float line : new float[] { 0, 0.5f, 1 }) if (Math.abs(share - line) < near) return line;
        return share;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, first = down && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (down) nudge(-STEP, 0); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (down) nudge(STEP, 0); return true;
            case KeyEvent.KEYCODE_DPAD_UP: if (down) nudge(0, -STEP); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (down) nudge(0, STEP); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (first) done();
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
                if (first) finish();
                return true;
            default: return super.dispatchKeyEvent(e);
        }
    }

    private void nudge(float across, float downwards) {
        if (!line) x = Math.max(0, Math.min(1, x + across));
        y = Math.max(0, Math.min(1, y + downwards));
        show();
    }

    private void done() {
        setResult(RESULT_OK, new Intent().putExtra(SPOT, MeterPlacement.at(x, y, line).spot()));
        finish();
    }

    /** The game's screen: dark, with the middle marked faintly; where the camera hole is, black, as the game leaves it. */
    private static final class GameScreen extends View {
        private final Paint paint = new Paint();
        private final float dp;

        GameScreen(Context context) {
            super(context);
            dp = context.getResources().getDisplayMetrics().density;
        }

        @Override
        public WindowInsets onApplyWindowInsets(WindowInsets insets) {
            invalidate(); // turned round: the camera hole is on the other side
            return super.onApplyWindowInsets(insets);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFF000000);
            float[] game = MeterPlacement.safeArea(this);
            paint.setShader(new LinearGradient(0, game[1], 0, game[3], 0xFF16202E, 0xFF070A10, Shader.TileMode.CLAMP));
            canvas.drawRect(game[0], game[1], game[2], game[3], paint);
            paint.setShader(null);
            paint.setColor(0x22F2F6FA);
            paint.setStrokeWidth(dp);
            float middleX = (game[0] + game[2]) / 2, middleY = (game[1] + game[3]) / 2;
            canvas.drawLine(middleX, game[1], middleX, game[3], paint);
            canvas.drawLine(game[0], middleY, game[2], middleY, paint);
        }
    }
}
