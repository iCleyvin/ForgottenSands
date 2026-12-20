package com.fsrecomp.forgottensands;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.DisplayCutout;

/** The performance meter as one line across the top. Values that do not fit are left out; the letters never shrink. */
final class MeterLine extends MeterView {
    private static final int HEIGHT_DP = 22, BAR_DP = 19;
    private static final float LETTERS = 10.5f;

    private final Paint bar = new Paint(), border = new Paint(), glow = new Paint();

    MeterLine(Context context) {
        super(context);
        bar.setColor(BACKGROUND);
        border.setColor(BLUE);
        glow.setColor(BLUE & 0x38FFFFFF);
    }

    static int heightIn(Context context) {
        return Math.round(HEIGHT_DP * context.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width), heightIn(getContext()));
    }

    @Override
    protected void drawMeter(Canvas canvas) {
        float height = BAR_DP * dp, gap = 11 * dp, baseline = height / 2 + 3.8f * dp;
        canvas.drawRect(0, 0, getWidth(), height, bar);
        canvas.drawRect(0, height, getWidth(), height + 3 * dp, glow);
        canvas.drawRect(0, height - 1.5f * dp, getWidth(), height, border);

        DisplayCutout cutout = getRootWindowInsets().getDisplayCutout(); // the camera hole
        float left = 10 * dp + (cutout == null ? 0 : cutout.getSafeInsetLeft());
        float right = getWidth() - 10 * dp - (cutout == null ? 0 : cutout.getSafeInsetRight());

        String time = time();
        right -= widthOf(time, LETTERS - 1, Typeface.DEFAULT);
        drawText(canvas, time, right, baseline, LETTERS - 1, DIM, Typeface.DEFAULT);

        float x = left, mark = 11 * dp, graph = 46 * dp;
        drawMark(canvas, x, (height - 1.5f * dp - mark) / 2, mark);
        x += mark + gap;
        x += drawText(canvas, fps(), x, baseline, LETTERS + 1.5f, TEXT, Typeface.DEFAULT_BOLD) + 3 * dp;
        x += drawText(canvas, "FPS", x, baseline, LETTERS - 1.5f, DIM, Typeface.DEFAULT_BOLD) + gap;
        drawGraph(canvas, x, 4 * dp, x + graph, height - 5 * dp);
        x += graph + gap;
        for (Value v : values()) {
            float name = widthOf(v.name, LETTERS - 1.5f, Typeface.DEFAULT_BOLD) + 4 * dp;
            if (x + name + widthOf(v.value, LETTERS, Typeface.MONOSPACE) + gap > right) return;
            drawText(canvas, v.name, x, baseline, LETTERS - 1.5f, v.color, Typeface.DEFAULT_BOLD);
            x += name + drawText(canvas, v.value, x + name, baseline, LETTERS, TEXT, Typeface.MONOSPACE) + gap;
        }
    }
}
