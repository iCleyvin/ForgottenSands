package com.fsrecomp.forgottensands;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

/**
 * Settings > Meter position: the nine places drawn as little screens, three by three, beside "Where I put it". Laid out
 * side by side so that it fits a 854x480 screen with its buttons in sight. Of the nine, the line takes only the top and the
 * bottom, and it says why. A finger or the D-pad and A choose. The same file in every port but its package.
 */
final class MeterPlaceDialog {
    private static final int SCREEN = 0xFF101826, EDGE = 0xFF3A4658, CHOSEN = 0xFF16304D;

    private MeterPlaceDialog() { }

    /** {@code theme}: the port's dialog theme (0: the activity's own). {@code chosen} gets a place or MeterPlacement.CUSTOM. */
    static void show(Context context, int theme, String design, String place, Consumer<String> chosen) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context, theme);
        Context themed = builder.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        boolean line = MeterView.LINE.equals(design);
        AlertDialog[] dialog = new AlertDialog[1];
        Consumer<String> choose = p -> { dialog[0].dismiss(); chosen.accept(p); };

        TextView name = new TextView(themed);
        name.setText(MeterPlacement.nameOf(design, place));
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        GridLayout grid = new GridLayout(themed);
        grid.setColumnCount(3);
        View[] now = new View[1];
        for (int i = 0; i < MeterPlacement.PLACES.length; i++) {
            String p = MeterPlacement.PLACES[i];
            Cell cell = new Cell(themed, i, line, p.equals(place), MeterPlacement.allowed(design, p));
            cell.setOnClickListener(v -> choose.accept(p));
            cell.setOnFocusChangeListener((v, focused) -> { if (focused) name.setText(MeterPlacement.nameOf(design, p)); });
            if (p.equals(place)) now[0] = cell;
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = Math.round(62 * dp);
            lp.height = Math.round(36 * dp);
            lp.setMargins(Math.round(3 * dp), Math.round(3 * dp), Math.round(3 * dp), Math.round(3 * dp));
            grid.addView(cell, lp);
        }

        LinearLayout side = new LinearLayout(themed);
        side.setOrientation(LinearLayout.VERTICAL);
        side.addView(name);
        if (line) side.addView(note(themed, R.string.meter_place_line));
        TextView custom = customButton(themed, dp, MeterPlacement.CUSTOM.equals(place));
        custom.setOnClickListener(v -> choose.accept(MeterPlacement.CUSTOM));
        custom.setOnFocusChangeListener((v, focused) -> { if (focused) name.setText(R.string.meter_place_custom); });
        if (now[0] == null) now[0] = custom;
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.topMargin = Math.round(12 * dp);
        side.addView(custom, cp);

        LinearLayout row = new LinearLayout(themed);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(20 * dp);
        row.setPadding(pad, Math.round(8 * dp), pad, 0);
        row.addView(grid);
        // a fixed width, as wide as "Where I put it" on one line: the dialog does not jump as the name changes
        custom.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Math.max(Math.round(150 * dp), custom.getMeasuredWidth()),
            LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = Math.round(18 * dp);
        row.addView(side, sp);
        ScrollView scroll = new ScrollView(themed); // a very small screen can still see all of it
        scroll.setFocusable(false); // the D-pad goes to the places, not to the list around them
        scroll.addView(row);

        dialog[0] = builder.setTitle(R.string.meter_place).setView(scroll).setNegativeButton(R.string.cancel, null).create();
        // with a controller, the D-pad starts from the place it has now (once shown: the dialog sets its own focus first)
        dialog[0].setOnShowListener(d -> now[0].post(now[0]::requestFocus));
        dialog[0].show();
        // as wide as the places and the column beside them (and the dialog's own frame): some ports' dialog themes are
        // narrower than that. Never wider than the screen.
        row.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int wide = Math.min(row.getMeasuredWidth() + Math.round(48 * dp), context.getResources().getDisplayMetrics().widthPixels);
        if (dialog[0].getWindow() != null && dialog[0].getWindow().getDecorView().getWidth() < wide)
            dialog[0].getWindow().setLayout(wide, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static TextView note(Context context, int text) {
        TextView note = new TextView(context);
        note.setText(text);
        note.setTextSize(13);
        note.setPadding(0, Math.round(6 * context.getResources().getDisplayMetrics().density), 0, 0);
        return note;
    }

    private static TextView customButton(Context context, float dp, boolean current) {
        TextView b = new TextView(context);
        b.setText(R.string.meter_place_custom);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(MeterView.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Math.round(40 * dp));
        b.setSingleLine(true);
        b.setPadding(Math.round(16 * dp), Math.round(8 * dp), Math.round(16 * dp), Math.round(8 * dp));
        StateListDrawable bg = new StateListDrawable(); // the D-pad's choice is drawn white, as on the little screens
        bg.addState(new int[] { android.R.attr.state_focused }, pill(dp, current, MeterView.TEXT));
        bg.addState(new int[] {}, pill(dp, current, current ? MeterView.BLUE : EDGE));
        b.setBackground(bg);
        b.setFocusable(true);
        return b;
    }

    private static GradientDrawable pill(float dp, boolean current, int edge) {
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(current ? CHOSEN : SCREEN);
        pill.setCornerRadius(20 * dp);
        pill.setStroke(Math.round((current || edge == MeterView.TEXT ? 2 : 1) * dp), edge);
        return pill;
    }

    /** One place as a little screen with the meter on it: the line as a bar across, the others as a block. */
    private static final class Cell extends View {
        private final int place;
        private final boolean line, current;
        private final float dp;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Cell(Context context, int place, boolean line, boolean current, boolean enabled) {
            super(context);
            this.place = place;
            this.line = line;
            this.current = current;
            dp = context.getResources().getDisplayMetrics().density;
            setContentDescription(context.getString(MeterPlacement.nameOf(line ? MeterView.LINE : null, MeterPlacement.PLACES[place])));
            setEnabled(enabled);
            setFocusable(enabled);
            setClickable(enabled);
            setAlpha(enabled ? 1 : 0.3f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), edge = 1.5f * dp, inset = 4 * dp;
            r.set(edge, edge, w - edge, h - edge);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(current ? CHOSEN : SCREEN);
            canvas.drawRoundRect(r, 5 * dp, 5 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((current || isFocused() ? 2 : 1) * dp);
            paint.setColor(isFocused() ? MeterView.TEXT : current ? MeterView.BLUE : EDGE);
            canvas.drawRoundRect(r, 5 * dp, 5 * dp, paint);

            float mw = line ? w - 2 * edge - 2 * dp : w * 0.34f, mh = h * (line ? 0.2f : 0.26f);
            float left = line ? edge + dp : inset + place % 3 / 2f * (w - 2 * inset - mw);
            float top = inset + place / 3 / 2f * (h - 2 * inset - mh);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(MeterView.BLUE);
            r.set(left, top, left + mw, top + mh);
            canvas.drawRoundRect(r, mh / 2, mh / 2, paint);
        }
    }
}
