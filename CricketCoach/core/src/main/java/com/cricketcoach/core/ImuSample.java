package com.cricketcoach.core;

/** One fused reading: accelerometer (m/s^2, includes gravity) and gyroscope (rad/s), in the watch's sensor frame. */
public final class ImuSample {
    public final long tNanos;
    public final float ax, ay, az, gx, gy, gz;
    /** gyroscope rotated into the world frame (z = up); filled in by the engine */
    public float wx, wy, wz;
    public boolean hasWorld;

    public ImuSample(long tNanos, float ax, float ay, float az, float gx, float gy, float gz) {
        this.tNanos = tNanos; this.ax = ax; this.ay = ay; this.az = az; this.gx = gx; this.gy = gy; this.gz = gz;
    }
    public double accelMag() { return Math.sqrt(ax * ax + ay * ay + az * az); }
    public double gyroMag() { return Math.sqrt(gx * gx + gy * gy + gz * gz); }
    public double tSec() { return tNanos / 1e9; }
}
