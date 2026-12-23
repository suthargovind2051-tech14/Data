package com.cricketcoach.core;

/** Where a shot would have gone, from bat speed, timing and shot type. Used by the watch, and by the phone when you correct a shot. */
public final class Projection {
    private Projection() {}

    /** typical direction of each shot for a right-hander, degrees clockwise from straight (+ = off side) */
    public static double base(BallEvent.Shot s) {
        if (s == null) return 3;
        switch (s) { case COVER_DRIVE: return 55; case CUT: return 95; case PULL: return -100; case FLICK: return -40; default: return 3; }
    }

    /** fills directionDeg, projectedDistanceM and projectedRuns from the other fields */
    public static void apply(BallEvent e, boolean rightHanded) {
        e.directionDeg = base(e.shot) + Vec.clamp(e.wristRollDeg * 0.35, -22, 22);
        if (!rightHanded) e.directionDeg = -e.directionDeg;
        double q = e.contact ? Math.pow(e.timingScore / 100.0, 1.5) : 0;
        e.projectedDistanceM = e.shot == BallEvent.Shot.DEFENCE ? Vec.clamp(e.batSpeedKmh * 0.12, 0, 10) * (e.contact ? 1 : 0) : Vec.clamp((e.batSpeedKmh - 35) * 1.05 * q, 0, 95);
        boolean lofted = (e.shot == BallEvent.Shot.PULL || e.shot == BallEvent.Shot.FLICK || e.shot == BallEvent.Shot.STRAIGHT_DRIVE) && e.power >= 86;
        e.projectedRuns = e.projectedDistanceM >= 66 ? (lofted ? 6 : 4) : e.projectedDistanceM >= 45 ? 2 : e.projectedDistanceM >= 18 ? 1 : 0;
    }
}
