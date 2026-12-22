package com.fsrecomp.forgottensands;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Process;
import android.os.SystemClock;

/** One second of play for the performance meter, with what Android lets every app know: the temperature and the power are
 *  the battery's, and the processor's share is this app's. */
final class MeterReading {
    /** Android gives battery currents in µA, but some phones in mA. A phone that plays uses more than 10 mA: a smaller number
     *  means mA. While it charges that cannot be told, since a full battery takes next to nothing. */
    private static final int SMALLEST_MICROAMPS = 10000;

    final float fps, worstMs, cpu, battery, watts;
    /** -1: this GPU does not tell. */
    final float gpu;
    final boolean charging;
    /** The name of a custom GPU driver, or null. */
    final String driver;

    private MeterReading(float[] game, float cpu, Intent status, float amps, String driver) {
        fps = game[0];
        worstMs = game[1];
        gpu = game[2];
        this.cpu = cpu;
        battery = status == null ? 0 : status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        charging = isPlugged(status);
        float volts = status == null ? 0 : status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f;
        watts = amps < 0 || volts <= 0 ? -1 : amps * volts;
        this.driver = driver;
    }

    /** Made-up readings, to show the meter on the screen where it is placed (MeterPlacementActivity). */
    static MeterReading sample(float fps) {
        return new MeterReading(fps, 21, 64, 31, 34.5f, 3.8f);
    }

    private MeterReading(float fps, float worstMs, float gpu, float cpu, float battery, float watts) {
        this.fps = fps;
        this.worstMs = worstMs;
        this.gpu = gpu;
        this.cpu = cpu;
        this.battery = battery;
        this.watts = watts;
        charging = false;
        driver = null;
    }

    private static boolean isPlugged(Intent status) {
        return status != null && status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** Turns the game's readings into complete ones. */
    static final class Source {
        private static final IntentFilter BATTERY = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);

        private final Context context;
        private final BatteryManager batteryManager;
        private final String driver;
        private float number;
        private boolean inMilliamps;
        private long cpuTime = Process.getElapsedCpuTime(), time = SystemClock.elapsedRealtime();

        Source(Context context, String driver) {
            this.context = context;
            this.driver = driver;
            batteryManager = context.getSystemService(BatteryManager.class);
        }

        /** {@code game}: fps, worst frame, GPU % and the number of the reading. Returns null if it is not a new one. */
        MeterReading next(float[] game) {
            if (game[3] == number) return null;
            number = game[3];
            Intent status = context.registerReceiver(null, BATTERY);
            return new MeterReading(game, cpu(), status, amps(isPlugged(status)), driver);
        }

        private float cpu() {
            long cpuNow = Process.getElapsedCpuTime(), now = SystemClock.elapsedRealtime();
            float share = 100f * (cpuNow - cpuTime) / Math.max(1, now - time) / Runtime.getRuntime().availableProcessors();
            cpuTime = cpuNow;
            time = now;
            return Math.min(100, share);
        }

        /** Phones do not agree on its sign either. -1: this phone does not tell. */
        private float amps(boolean charging) {
            int current = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (current == Integer.MIN_VALUE) return -1;
            float size = Math.abs((float) current);
            if (!charging && size > 0) inMilliamps = size < SMALLEST_MICROAMPS;
            return size / (inMilliamps ? 1e3f : 1e6f);
        }
    }
}
