package com.fsrecomp.forgottensands;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.List;

/** The performance meter as a box for a corner: large fps, the graph and six values in two columns. */
final class MeterBox extends MeterView {
    private static final int WIDTH_DP = 244, HEIGHT_DP = 84, VALUES = 6;

    private final Paint inside = new Paint(Paint.ANTI_ALIAS_FLAG), border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), divider = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final RectF box = new RectF();

    MeterBox(Context context) {
        super(context);
        inside.setColor(BACKGROUND);
        border.setStyle(Paint.Style.STROKE);
        border.setColor(BLUE);
        border.setStrokeWidth(1.5f * dp);
        glow.setStyle(Paint.Style.STROKE);
        glow.setColor(BLUE & 0x40FFFFFF);
        glow.setStrokeWidth(5 * dp);
        divider.setColor(BLUE & 0x66FFFFFF);
        divider.setStrokeWidth(dp);
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(Math.round(WIDTH_DP * dp), Math.round(HEIGHT_DP * dp));
    }

    @Override
    protected void drawMeter(Canvas canvas) {
        float margin = 3 * dp, radius = 14 * dp; // the margin leaves room for the glow
        box.set(margin, margin, getWidth() - margin, getHeight() - margin);
        canvas.drawRoundRect(box, radius, radius, inside);
        canvas.drawRoundRect(box, radius, radius, glow);
        canvas.drawRoundRect(box, radius, radius, border);

        float x = 13 * dp;
        drawMark(canvas, x, 8 * dp, 11 * dp);
        x += 11.5f * dp;
        x += drawText(canvas, "leyvin", x, 18 * dp, 11.5f, TEXT, Typeface.DEFAULT_BOLD) + 5 * dp; // the mark is its C
        drawText(canvas, "· " + time(), x, 18 * dp, 9.5f, DIM, Typeface.DEFAULT);
        canvas.drawLine(12 * dp, 23 * dp, getWidth() - 12 * dp, 23 * dp, divider);

        x = 13 * dp;
        x += drawText(canvas, fps(), x, 58 * dp, 27, TEXT, light) + 3 * dp;
        drawText(canvas, "fps", x, 58 * dp, 10, DIM, Typeface.DEFAULT);
        drawGraph(canvas, 104 * dp, 27 * dp, getWidth() - 14 * dp, 38 * dp);

        List<Value> values = values();
        for (int i = 0; i < Math.min(values.size(), VALUES); i++) {
            Value v = values.get(i);
            float left = (i % 2 == 0 ? 104 : 170) * dp, baseline = (52 + i / 2 * 11) * dp;
            float name = drawText(canvas, v.name, left, baseline, 9.5f, v.color, Typeface.DEFAULT_BOLD);
            drawText(canvas, v.value, left + Math.max(name, 27 * dp) + 4 * dp, baseline, 9.5f, TEXT, Typeface.MONOSPACE);
        }
    }
}
