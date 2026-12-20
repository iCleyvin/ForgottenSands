package com.fsrecomp.forgottensands;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/** The smallest performance meter: our mark and the fps, for a corner. */
final class MeterSmall extends MeterView {
    private static final int HEIGHT_DP = 24;
    private static final float LETTERS = 14, MARK_DP = 13, SIDE_DP = 9, GAP_DP = 6;
    private static final String WIDEST = "888";

    private final Paint inside = new Paint(Paint.ANTI_ALIAS_FLAG);

    MeterSmall(Context context) {
        super(context);
        inside.setColor(BACKGROUND);
    }

    @Override
    protected void onMeasure(int width, int height) {
        float number = widthOf(WIDEST, LETTERS, Typeface.DEFAULT_BOLD); // the same width with two digits: it does not jump
        setMeasuredDimension(Math.round((2 * SIDE_DP + MARK_DP + GAP_DP) * dp + number), Math.round(HEIGHT_DP * dp));
    }

    @Override
    protected void drawMeter(Canvas canvas) {
        float radius = getHeight() / 2f;
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, inside);
        drawMark(canvas, SIDE_DP * dp, (getHeight() - MARK_DP * dp) / 2, MARK_DP * dp);
        String fps = wholeFps();
        float left = (SIDE_DP + MARK_DP + GAP_DP) * dp, room = getWidth() - SIDE_DP * dp - left;
        float x = left + (room - widthOf(fps, LETTERS, Typeface.DEFAULT_BOLD)) / 2;
        drawText(canvas, fps, x, getHeight() / 2f + 5 * dp, LETTERS, TEXT, Typeface.DEFAULT_BOLD);
    }
}
