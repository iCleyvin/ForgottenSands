package com.fsrecomp.forgottensands;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.View;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** What the designs of the performance meter share: the values, the graph of the last seconds, the colours and our
 *  mark. They are drawn again with every new reading, once per second, and take no touches. */
abstract class MeterView extends View {
    static final String OFF = "off", SMALL = "small", LINE = "line", BOX = "box";

    static final int BACKGROUND = 0xD90A1220, BLUE = 0xFF2E9BFF, TEXT = 0xFFF2F6FA, DIM = 0xFF8FA3BA;
    private static final int SECONDS = 40; // of the graph and of the average
    private static final float MARK_GAP = 80; // degrees open on the right of the C

    static final class Value {
        final String name, value;
        final int color;
        Value(String name, int color, String value) { this.name = name; this.color = color; this.value = value; }
    }

    protected final float dp;
    private final float sp;
    private MeterReading last;
    private final float[] history = new float[SECONDS];
    private int count, next;
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path graph = new Path();
    private final RectF arc = new RectF();

    MeterView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        sp = context.getResources().getDisplayMetrics().scaledDensity;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    static MeterView create(Context context, String design) {
        switch (design) {
            case LINE: return new MeterLine(context);
            case BOX: return new MeterBox(context);
            default: return new MeterSmall(context);
        }
    }

    final void show(MeterReading reading) {
        last = reading;
        history[next] = reading.fps;
        next = (next + 1) % SECONDS;
        count = Math.min(count + 1, SECONDS);
        invalidate();
    }

    @Override
    protected final void onDraw(Canvas canvas) {
        if (last == null) return;
        int saved = canvas.save(); // a design may move the canvas
        drawMeter(canvas);
        canvas.restoreToCount(saved);
    }

    protected abstract void drawMeter(Canvas canvas);

    protected final String fps() {
        return String.format(Locale.US, last.fps >= 100 ? "%.0f" : "%.1f", last.fps);
    }

    protected final String wholeFps() {
        return Integer.toString(Math.round(last.fps));
    }

    protected final String time() {
        return DateFormat.getTimeFormat(getContext()).format(new Date());
    }

    /** The most useful first: a narrow screen leaves out the last ones. What this phone does not tell is not shown. */
    protected final List<Value> values() {
        List<Value> all = new ArrayList<>();
        all.add(new Value("AVG", 0xFFE6EDF5, String.format(Locale.US, "%.1f", average())));
        all.add(new Value("MS", 0xFF9AA7B8, Math.round(last.worstMs) + ""));
        if (last.gpu >= 0) all.add(new Value("GPU", 0xFF4FC3F7, Math.round(last.gpu) + "%"));
        all.add(new Value("CPU", 0xFFFFD54F, Math.round(last.cpu) + "%"));
        if (last.battery > 0) all.add(new Value("BAT", 0xFFFF8A65, Math.round(last.battery) + "°"));
        if (last.watts >= 0) all.add(new Value("W", 0xFF81C784, (last.charging ? "+" : "") + String.format(Locale.US, "%.1f", last.watts)));
        if (last.driver != null) all.add(new Value("DRV", DIM, last.driver));
        return all;
    }

    private float average() {
        float sum = 0;
        for (int i = 0; i < count; i++) sum += history[i];
        return sum / count;
    }

    protected final void drawGraph(Canvas canvas, float left, float top, float right, float bottom) {
        if (count < 2) return;
        float highest = 30;
        for (int i = 0; i < count; i++) highest = Math.max(highest, history[i]);
        graph.reset();
        float step = (right - left) / (SECONDS - 1);
        for (int i = 0; i < count; i++) {
            float x = right - (count - 1 - i) * step;
            float y = bottom - (bottom - top) * history[(next - count + i + SECONDS) % SECONDS] / highest;
            if (i == 0) graph.moveTo(x, y); else graph.lineTo(x, y);
        }
        line.setColor(BLUE);
        line.setStrokeWidth(1.4f * dp);
        canvas.drawPath(graph, line);
    }

    /** Our mark, as wide as it is high: a C with a blue dot in the middle. */
    protected final void drawMark(Canvas canvas, float left, float top, float size) {
        float stroke = size * 0.22f, radius = (size - stroke) / 2, x = left + size / 2, y = top + size / 2;
        line.setColor(TEXT);
        line.setStrokeWidth(stroke);
        arc.set(x - radius, y - radius, x + radius, y + radius);
        canvas.drawArc(arc, MARK_GAP / 2, 360 - MARK_GAP, false, line);
        letters.setColor(BLUE);
        canvas.drawCircle(x, y, size * 0.16f, letters);
    }

    /** Draws a text (its size in sp) and returns its width. */
    protected final float drawText(Canvas canvas, String s, float x, float baseline, float size, int color, Typeface face) {
        float width = widthOf(s, size, face);
        letters.setColor(color);
        canvas.drawText(s, x, baseline, letters);
        return width;
    }

    protected final float widthOf(String s, float size, Typeface face) {
        letters.setTextSize(size * sp);
        letters.setTypeface(face);
        return letters.measureText(s);
    }
}
