package com.fsrecomp.forgottensands;

import android.util.Log;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Where the performance meter goes: one of nine places, or where the player left it (MeterPlacementActivity). A place is a
 * share of the free room, never pixels: 0 is its left or top edge, 1 the right or bottom one. So it is the same place on
 * another screen, turned round or next to the camera hole, and the meter never leaves the screen. The line, as wide as the
 * screen, goes at the top, at the bottom or at the height the player drags it to.
 *
 * Rectangles are {left, top, right, bottom} and corners {left, top}, in pixels. The same file in every port but its package.
 */
final class MeterPlacement {
    static final String CUSTOM = "custom";
    /** The nine places, row by row (top, middle, bottom), each from left to right. */
    static final String[] PLACES = { "top_left", "top", "top_right", "left", "center", "right", "bottom_left", "bottom", "bottom_right" };
    private static final String TOP = "top", BOTTOM = "bottom", TOP_RIGHT = "top_right";
    private static final int[] NAMES = { R.string.meter_place_top_left, R.string.meter_place_top, R.string.meter_place_top_right,
        R.string.meter_place_left, R.string.meter_place_center, R.string.meter_place_right,
        R.string.meter_place_bottom_left, R.string.meter_place_bottom, R.string.meter_place_bottom_right };
    /** Between the meter and the edge of the screen or a touch button. */
    private static final float GAP_DP = 4;

    /** Where in the free room, from 0 to 1: across and down. */
    final float x, y;
    final boolean line;
    /** One of PLACES or CUSTOM, for the log; null for a placement made on the placing screen. */
    final String name;

    private MeterPlacement(float x, float y, boolean line, String name) {
        this.x = clamp(x);
        this.y = clamp(y);
        this.line = line;
        this.name = name;
    }

    /** The place a design has when the player has chosen none: where it always was. */
    static String usual(String design) {
        return MeterView.LINE.equals(design) ? TOP : TOP_RIGHT;
    }

    /** The line goes at the top, the bottom or where the player drags it; the other designs anywhere. */
    static boolean allowed(String design, String place) {
        if (CUSTOM.equals(place)) return true;
        if (!MeterView.LINE.equals(design)) return index(place) >= 0;
        return TOP.equals(place) || BOTTOM.equals(place);
    }

    /** The place the design uses, from what is saved ({@code place} and {@code spot} may be null): for the line, the edge
     *  nearest to the chosen place; for an unknown place or a lost spot, the usual one. */
    static String forDesign(String design, String place, String spot) {
        if (place == null || (CUSTOM.equals(place) && spot(spot) == null)) return usual(design);
        if (allowed(design, place)) return place;
        if (!MeterView.LINE.equals(design) || !(CUSTOM.equals(place) || index(place) >= 0)) return usual(design);
        float down = CUSTOM.equals(place) ? spot(spot)[1] : index(place) / 3 / 2f;
        return down > 0.5f ? BOTTOM : TOP;
    }

    /** The placement the game uses, from what is saved. */
    static MeterPlacement of(String design, String place, String spot) {
        String p = forDesign(design, place, spot);
        boolean line = MeterView.LINE.equals(design);
        if (CUSTOM.equals(p)) return new MeterPlacement(spot(spot)[0], spot(spot)[1], line, p);
        int i = index(p);
        return new MeterPlacement(i % 3 / 2f, i / 3 / 2f, line, p);
    }

    /** A meter at this share of the free room. */
    static MeterPlacement at(float x, float y, boolean line) {
        return new MeterPlacement(x, y, line, null);
    }

    /** The name of a place (or of CUSTOM) for the settings: for the line, the top and the bottom have no centre. */
    static int nameOf(String design, String place) {
        if (CUSTOM.equals(place)) return R.string.meter_place_custom;
        if (MeterView.LINE.equals(design) && TOP.equals(place)) return R.string.meter_place_line_top;
        if (MeterView.LINE.equals(design) && BOTTOM.equals(place)) return R.string.meter_place_line_bottom;
        return NAMES[Math.max(0, index(place))];
    }

    static int index(String place) {
        for (int i = 0; i < PLACES.length; i++) if (PLACES[i].equals(place)) return i;
        return -1;
    }

    /** In the lower half: the line draws its edge on top. */
    boolean atBottom() {
        return y > 0.5f;
    }

    /** At the very top or the very bottom of the screen: where the touch buttons leave the line free. */
    boolean atTopEdge() {
        return y == 0;
    }

    boolean atBottomEdge() {
        return y == 1;
    }

    /** This share as the settings keep it: "0.2500,0.7000". */
    String spot() {
        return String.format(Locale.US, "%.4f,%.4f", x, y);
    }

    /** A share the settings kept, or null if there is none or it is not one. */
    static float[] spot(String text) {
        if (text == null) return null;
        String[] parts = text.split(",");
        if (parts.length != 2) return null;
        try {
            float x = Float.parseFloat(parts[0].trim()), y = Float.parseFloat(parts[1].trim());
            if (Float.isNaN(x) || Float.isNaN(y)) return null;
            return new float[] { clamp(x), clamp(y) };
        } catch (NumberFormatException notASpot) {
            return null;
        }
    }

    // ---------------------------------------------------------------- on the screen

    /** The part of {@code screen} the game is seen in: all but the camera hole. */
    static float[] safeArea(View screen) {
        float[] area = { 0, 0, screen.getWidth(), screen.getHeight() };
        WindowInsets insets = screen.getRootWindowInsets();
        DisplayCutout hole = insets == null ? null : insets.getDisplayCutout();
        if (hole == null) return area;
        return new float[] { hole.getSafeInsetLeft(), hole.getSafeInsetTop(),
            area[2] - hole.getSafeInsetRight(), area[3] - hole.getSafeInsetBottom() };
    }

    /** Where a meter may go: the safe area less a small gap; the line spans the camera hole and keeps its values clear of it. */
    static float[] room(View screen, boolean line) {
        float[] room = safeArea(screen);
        if (line) {
            room[0] = 0;
            room[2] = screen.getWidth();
            return room;
        }
        float gap = GAP_DP * screen.getResources().getDisplayMetrics().density;
        return new float[] { room[0] + gap, room[1] + gap, room[2] - gap, room[3] - gap };
    }

    /** The top left corner for a meter of this size on {@code screen}, clear of {@code buttons}. The line never moves for
     *  them: at the top or the bottom the touch buttons leave it free; anywhere else it may hide some, never take a touch. */
    float[] where(View screen, float width, float height, List<float[]> buttons) {
        float[] room = room(screen, line), at = corner(room, width, height);
        if (line) return at;
        float gap = GAP_DP * screen.getResources().getDisplayMetrics().density;
        return keepClear(at, width, height, room, buttons, gap);
    }

    /** Puts a meter laid out from the top left of {@code screen} in its place, and says so in the log when it moves. */
    void put(View meter, View screen, List<float[]> buttons, String design) {
        float[] at = where(screen, meter.getWidth(), meter.getHeight(), buttons);
        if (moveTo(meter, Math.round(at[0]), Math.round(at[1])))
            Log.i("Meter", "meter: " + design + " at place " + name + " " + spot() + ", " + meter.getWidth() + "x" + meter.getHeight()
                + " at " + Math.round(at[0]) + "," + Math.round(at[1]) + " on " + screen.getWidth() + "x" + screen.getHeight());
    }

    /**
     * Lays the meter out at {@code left}, {@code top} by its margins; false if it was already there. Not with setX / setY or
     * a translation: over the game's surface Android then draws it clipped to where the layout first put it (on the Pova 5
     * a box in another place showed nothing). A new layout is only asked for when the place changes.
     */
    static boolean moveTo(View meter, int left, int top) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) meter.getLayoutParams();
        if (lp.leftMargin == left && lp.topMargin == top) return false;
        lp.leftMargin = left;
        lp.topMargin = top;
        lp.rightMargin = lp.bottomMargin = 0;
        meter.setLayoutParams(lp);
        return true;
    }

    float[] corner(float[] room, float width, float height) {
        return new float[] { room[0] + x * Math.max(0, room[2] - room[0] - width), room[1] + y * Math.max(0, room[3] - room[1] - height) };
    }

    /** The opposite of corner: the share of the room for a meter whose top left corner is at {@code left}, {@code top}. */
    static float[] share(float[] room, float width, float height, float left, float top) {
        float across = room[2] - room[0] - width, down = room[3] - room[1] - height;
        return new float[] { across > 0 ? clamp((left - room[0]) / across) : 0, down > 0 ? clamp((top - room[1]) / down) : 0 };
    }

    /**
     * Moves a meter at {@code at} the least it can so that it covers none of {@code buttons}, staying in {@code room}. It
     * tries each side of every button in its way and, if none is free, each side of the next one in the way from there.
     * Where nothing is free it stays where it is: it takes no touches, so it can only hide a button, never take one.
     */
    static float[] keepClear(float[] at, float width, float height, float[] room, List<float[]> buttons, float gap) {
        if (isFree(at, width, height, buttons)) return at;
        List<float[]> tries = Collections.singletonList(at);
        float[] best = null;
        float bestDistance = Float.MAX_VALUE;
        for (int round = 0; round < 2 && best == null; round++) {
            List<float[]> next = new ArrayList<>();
            for (float[] from : tries) {
                for (float[] button : buttons) {
                    if (!covers(from, width, height, button)) continue;
                    for (float[] side : sides(from, width, height, button, room, gap)) {
                        float distance = Math.abs(side[0] - at[0]) + Math.abs(side[1] - at[1]);
                        if (!isFree(side, width, height, buttons)) next.add(side);
                        else if (distance < bestDistance) { best = side; bestDistance = distance; }
                    }
                }
            }
            tries = next;
        }
        return best != null ? best : at;
    }

    /** The meter moved just past each side of {@code button}, and back into the room. */
    private static float[][] sides(float[] at, float width, float height, float[] button, float[] room, float gap) {
        float[][] sides = {
            { button[0] - gap - width, at[1] }, { button[2] + gap, at[1] },
            { at[0], button[1] - gap - height }, { at[0], button[3] + gap },
        };
        for (float[] side : sides) {
            side[0] = Math.max(room[0], Math.min(side[0], room[2] - width));
            side[1] = Math.max(room[1], Math.min(side[1], room[3] - height));
        }
        return sides;
    }

    private static boolean isFree(float[] at, float width, float height, List<float[]> buttons) {
        for (float[] button : buttons) if (covers(at, width, height, button)) return false;
        return true;
    }

    private static boolean covers(float[] at, float width, float height, float[] button) {
        return at[0] < button[2] && button[0] < at[0] + width && at[1] < button[3] && button[1] < at[1] + height;
    }

    private static float clamp(float share) {
        return Math.max(0, Math.min(1, share));
    }
}
