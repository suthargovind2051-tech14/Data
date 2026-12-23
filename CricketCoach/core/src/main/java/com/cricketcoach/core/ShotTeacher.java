package com.cricketcoach.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Guided learning: the player plays each shot a few times and the watch learns what THEIR version looks like. */
public final class ShotTeacher {
    public static final BallEvent.Shot[] ORDER = {BallEvent.Shot.STRAIGHT_DRIVE, BallEvent.Shot.COVER_DRIVE, BallEvent.Shot.CUT, BallEvent.Shot.PULL, BallEvent.Shot.FLICK};
    public static final int NEED = 5;
    static final double ODD = 0.35, AGREE = 0.25, TOO_CLOSE = 0.30;
    public enum Result { COUNTED, DIFFERENT, SHOT_DONE, FINISHED }

    private final ShotModel model;
    private int at;
    private List<double[]> got = new ArrayList<>();
    private double[] odd;
    private final double[] taught = new double[ORDER.length];
    private final boolean[] done = new boolean[ORDER.length];

    public ShotTeacher(ShotModel m) { model = m; }
    public BallEvent.Shot shot() { return at < ORDER.length ? ORDER[at] : null; }
    public int count() { return got.size(); }
    public boolean finished() { return at >= ORDER.length; }
    public int learned() { int n = 0; for (boolean b : done) if (b) n++; return n; }
    public ShotModel model() { return model; }

    public Result add(double plane, double speed, boolean hit) {
        if (finished()) return Result.FINISHED;
        double[] x = {plane, speed, hit ? 1 : 0};
        if (got.size() >= 2 && Math.abs(plane - median(0)) > ODD) {
            // two odd ones in a row that agree with each other: the first swings were the odd ones, start again from these
            if (odd != null && Math.abs(odd[0] - plane) < AGREE) { got = new ArrayList<>(); got.add(odd); got.add(x); odd = null; return Result.COUNTED; }
            odd = x; return Result.DIFFERENT;
        }
        odd = null; got.add(x);
        if (got.size() < NEED) return Result.COUNTED;
        double hits = 0; for (double[] g : got) hits += g[2];
        // a practice swing without a ball is slower, so it teaches the shape of the shot but not its speed
        model.teach(ORDER[at], median(0), hits >= 3 ? median(1) : Double.NaN);
        taught[at] = median(0); done[at] = true;
        return next();
    }
    public Result skip() { return finished() ? Result.FINISHED : next(); }
    private Result next() { at++; got = new ArrayList<>(); odd = null; return finished() ? Result.FINISHED : Result.SHOT_DONE; }
    private double median(int k) { List<Double> v = new ArrayList<>(); for (double[] g : got) v.add(g[k]); Collections.sort(v); int n = v.size(); return n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2; }

    /** two shots you play so alike that the watch can't always separate them (it will ask instead of guessing); null if none */
    public BallEvent.Shot[] tooClose() {
        for (int i = 0; i < ORDER.length; i++) for (int j = i + 1; j < ORDER.length; j++) if (done[i] && done[j] && Math.abs(taught[i] - taught[j]) < TOO_CLOSE) return new BallEvent.Shot[]{ORDER[i], ORDER[j]};
        return null;
    }
}
