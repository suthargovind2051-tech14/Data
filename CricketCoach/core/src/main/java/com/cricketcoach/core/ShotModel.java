package com.cricketcoach.core;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Personal shot classifier. Every shot is a point (swing plane, swing speed); each shot type has a centre.
 * It starts from textbook centres and moves them toward YOUR swings whenever you correct a shot in the app,
 * so your own straight drive (which may be a little angled) stops being read as a cover drive.
 */
public final class ShotModel {
    /** features: legSide in -1..1 (plane tilt, + = towards leg side), speed in rad/s */
    private final Map<BallEvent.Shot, double[]> centre = new EnumMap<>(BallEvent.Shot.class); // {plane, speed, weight}

    public ShotModel() {
        put(BallEvent.Shot.STRAIGHT_DRIVE, 0.0, 24);
        put(BallEvent.Shot.COVER_DRIVE, -0.52, 24);
        put(BallEvent.Shot.FLICK, 0.52, 23);
        put(BallEvent.Shot.PULL, 0.95, 24);
        put(BallEvent.Shot.CUT, -0.95, 24);
        put(BallEvent.Shot.DEFENCE, 0.0, 9);
    }
    private void put(BallEvent.Shot s, double plane, double speed) { centre.put(s, new double[]{plane, speed, 1}); }

    public BallEvent.Shot classify(double legSide, double speed) {
        BallEvent.Shot best = BallEvent.Shot.STRAIGHT_DRIVE; double bd = Double.MAX_VALUE;
        for (Map.Entry<BallEvent.Shot, double[]> e : centre.entrySet()) {
            double[] c = e.getValue();
            double dp = (legSide - c[0]) / 0.22, ds = (speed - c[1]) / 6.0;
            double d = dp * dp + ds * ds;
            if (d < bd) { bd = d; best = e.getKey(); }
        }
        return best;
    }

    /** 0..1: the share of the evidence that points at the chosen shot; low when the swing lies between two shots or is unlike any */
    public double sureness(double legSide, double speed) {
        double sum = 0, best = Double.MAX_VALUE;
        for (double[] c : centre.values()) { double dp = (legSide - c[0]) / 0.22, ds = (speed - c[1]) / 6.0, d = dp * dp + ds * ds; best = Math.min(best, d); sum += Math.exp(-d / 2); }
        if (sum < 1e-12) return 0.01;
        // hitting harder than usual doesn't make the shot type less clear, only an unusual swing plane does
        double off = Double.MAX_VALUE; for (double[] c : centre.values()) off = Math.min(off, Math.abs(legSide - c[0]) / 0.22);
        return Vec.clamp(Math.exp(-best / 2) / sum * (off > 2.5 ? 0.6 : 1), 0.01, 1);
    }

    /** you told the app what this shot really was */
    public void learn(BallEvent.Shot truth, double legSide, double speed) {
        double[] c = centre.get(truth); double w = c[2];
        c[0] = (c[0] * w + legSide) / (w + 1); c[1] = (c[1] * w + speed) / (w + 1); c[2] = Math.min(w + 1, 30);
        // the same swing must be read correctly next time: keep moving this centre until it is
        for (int k = 0; k < 12 && classify(legSide, speed) != truth; k++) { c[0] += 0.3 * (legSide - c[0]); c[1] += 0.3 * (speed - c[1]); }
    }

    /** set a shot from a guided lesson: your own swings replace the textbook ones */
    void teach(BallEvent.Shot shot, double plane, double speed) { double[] c = centre.get(shot); c[0] = plane; if (!Double.isNaN(speed)) c[1] = speed; c[2] = 8; }
    /** how many shot types have been learned from you */
    public int learnedShots() { int n = 0; for (double[] c : centre.values()) if (c[2] > 1) n++; return n; }

    public String save() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<BallEvent.Shot, double[]> e : centre.entrySet()) { double[] c = e.getValue(); b.append(e.getKey().name()).append(':').append(String.format(Locale.US, "%.4f,%.3f,%.1f", c[0], c[1], c[2])).append(';'); }
        return b.toString();
    }
    public static ShotModel load(String s) {
        ShotModel m = new ShotModel(); if (s == null) return m;
        for (String part : s.split(";")) {
            int i = part.indexOf(':'); if (i < 0) continue;
            try { String[] v = part.substring(i + 1).split(","); m.centre.put(BallEvent.Shot.valueOf(part.substring(0, i)), new double[]{Double.parseDouble(v[0]), Double.parseDouble(v[1]), Double.parseDouble(v[2])}); }
            catch (RuntimeException ignored) { }
        }
        return m;
    }
}
