package com.cricketcoach.core;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * The raw sensor readings around one ball, packed small enough to send over Bluetooth (14 bytes a reading).
 * Kept so detection can be checked, and improved, against real balls instead of simulated ones.
 */
public final class Recording {
    private Recording() {}
    private static final double A = 200, G = 800; // accelerometer to 0.005 m/s^2, gyroscope to 0.00125 rad/s

    public static String encode(List<ImuSample> s) {
        ByteBuffer b = ByteBuffer.allocate(4 + s.size() * 14); b.putInt(s.size()); long prev = s.isEmpty() ? 0 : s.get(0).tNanos;
        for (ImuSample x : s) {
            b.putShort((short) Math.min(65535, Math.round((x.tNanos - prev) / 1000.0))); prev = x.tNanos;
            for (double v : new double[]{x.ax * A, x.ay * A, x.az * A, x.gx * G, x.gy * G, x.gz * G}) b.putShort((short) Vec.clamp(Math.round(v), -32768, 32767));
        }
        return Base64.getEncoder().encodeToString(b.array());
    }
    public static List<ImuSample> decode(String text) {
        ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(text)); int n = b.getInt(); List<ImuSample> out = new ArrayList<>(n); long t = 1_000_000_000L;
        for (int i = 0; i < n; i++) {
            t += (b.getShort() & 0xffff) * 1000L;
            out.add(new ImuSample(t, (float) (b.getShort() / A), (float) (b.getShort() / A), (float) (b.getShort() / A), (float) (b.getShort() / G), (float) (b.getShort() / G), (float) (b.getShort() / G)));
        }
        return out;
    }
}
