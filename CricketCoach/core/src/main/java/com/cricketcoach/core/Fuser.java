package com.cricketcoach.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The accelerometer and gyroscope tick at different moments. Pairing each gyroscope reading with "the last
 * accelerometer value" shifts them by up to one sample (10 ms at 100 Hz), which is as large as the timing errors
 * a batter cares about. This waits for the accelerometer reading on either side and interpolates between them.
 */
public final class Fuser {
    private static final long MAX_WAIT = 40_000_000L;
    private long at0 = Long.MIN_VALUE, at1 = Long.MIN_VALUE;
    private float[] a0 = new float[3], a1 = new float[3];
    private final ArrayDeque<float[]> gyro = new ArrayDeque<>();
    private final ArrayDeque<Long> gyroT = new ArrayDeque<>();
    private long lastOut = Long.MIN_VALUE;

    public List<ImuSample> accel(long t, float x, float y, float z) {
        if (at1 != Long.MIN_VALUE && t <= at1) return java.util.Collections.emptyList(); // out of order
        at0 = at1; a0 = a1; at1 = t; a1 = new float[]{x, y, z};
        return drain();
    }
    public List<ImuSample> gyro(long t, float x, float y, float z) {
        gyroT.addLast(t); gyro.addLast(new float[]{x, y, z});
        return drain();
    }
    private List<ImuSample> drain() {
        if (at1 == Long.MIN_VALUE || gyro.isEmpty()) return java.util.Collections.emptyList();
        List<ImuSample> out = new ArrayList<>(2);
        while (!gyro.isEmpty()) {
            long t = gyroT.peekFirst();
            // still ahead of the accelerometer: wait for the next reading, unless the accelerometer has stalled
            if (t > at1 && gyroT.peekLast() - at1 < MAX_WAIT) break;
            float[] g = gyro.removeFirst(); gyroT.removeFirst();
            if (t <= lastOut) continue;
            float[] a = a1;
            if (at0 != Long.MIN_VALUE && t < at1) {
                float k = t <= at0 ? 0 : (float) ((double) (t - at0) / (at1 - at0));
                a = new float[]{a0[0] + k * (a1[0] - a0[0]), a0[1] + k * (a1[1] - a0[1]), a0[2] + k * (a1[2] - a0[2])};
            }
            lastOut = t; out.add(new ImuSample(t, a[0], a[1], a[2], g[0], g[1], g[2]));
        }
        return out;
    }
}
