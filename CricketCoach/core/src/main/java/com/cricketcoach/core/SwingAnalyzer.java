package com.cricketcoach.core;

import java.util.List;

/** Turns one batting motion window into a ball event, or rejects it (bat adjustments, walking, waving). */
final class SwingAnalyzer {
    static final double MIN_SWING = 8.0;        // rad/s peak to count as a played shot
    static final double DEFENCE_MAX = 15.0;     // rad/s: slower than this is a defensive push
    static final double IMPACT_MIN = 16.0;      // m/s^2 accelerometer transient that marks bat-on-ball
    static final double GYRO_IMPACT_MIN = 3.0;  // rad/s jolt in angular velocity at bat-on-ball
    static final double MISS_MIN = 14.0;        // rad/s: a no-contact swing must be at least this fast to count
    static final double STANCE_SEC = 0.7;       // s of still wrist before a swing that hit nothing
    static final double STANCE_HIT_SEC = 0.4;   // s of still wrist before a swing that hit the ball
    static final double BACKLIFT_MIN = 0.35;    // rad (20 deg) of bat lift against the downswing direction
    static final double IMPACT_SPEED = 0.55;    // the bat must be moving at least this share of its peak when the ball hits
    static final double FOLLOW_MIN = 0.30;      // after a hit the bat carries on at this share of peak (an abrupt stop does not)
    static final double WAGGLE_MAX = 0.60;      // a snap back against the swing at this share of peak = a waggle, not a shot
    static final double BACKLIFT_FAST = 0.80;   // a "backlift" this fast compared with the downswing is a waggle, not a backlift

    private SwingAnalyzer() {}
    private static double maxAxis(double[] v) { return Math.max(Math.abs(v[0]), Math.max(Math.abs(v[1]), Math.abs(v[2]))); }

    /** @param pre the second of samples before the window (to see the backlift)  @param stillSec longest still spell before it */
    static BallEvent analyze(List<ImuSample> win, List<ImuSample> pre, double[] gravity, Config cfg, double stillSec) {
        if (win.size() < 8) return null;
        boolean stance = stillSec >= STANCE_SEC;
        Signals s = new Signals(win, cfg);
        if (s.peak < MIN_SWING) return null;
        double swingAngle = s.angle(s.segL, s.segR);
        if (swingAngle < 1.2) return null; // a flick of the wrist, not a shot

        BallEvent e = new BallEvent();
        e.kind = BallEvent.Kind.BAT;
        e.peakOmega = s.peak; e.peakRepaired = s.repaired;

        // ---- downswing and backlift ----
        int iDs = s.iPeak; while (iDs > s.segL && s.w[iDs - 1] < s.w[iDs]) iDs--;
        e.downswingMs = (s.tPeak - s.t[iDs]) * 1000;
        // backlift: the rotation just before the downswing (up to 0.8 s earlier), ignoring the still wrist before it
        double bl = 0; int j = s.segL; double tStart = s.t[s.segL] - 0.8;
        while (j > 0 && s.t[j - 1] >= tStart) { if (s.w[j] > 1.2) bl += 0.5 * (s.w[j] + s.w[j - 1]) * (s.t[j] - s.t[j - 1]); j--; }
        e.backliftDeg = Vec.clamp(Math.toDegrees(bl), 0, 200);

        // ---- impact: largest sharp transient near the speed peak ----
        // A fast swing can max out the accelerometer (centripetal force alone reaches 20-40 g at the wrist),
        // so a saturated reading is NOT contact. Use accelerometer jolts only where it isn't clipped, and also
        // the gyroscope jolt the ball gives the bat.
        int lo = s.indexAt(s.tPeak - 0.15), hi = s.indexAt(s.tPeak + 0.15), iImp = -1; double best = 0, bestG = 0; int iG = -1;
        double clipA = cfg.accelRange * 0.96;
        for (int i = lo; i <= hi; i++) {
            // the jolt is measured against 5 neighbours each side, so none of them may be clipped: the edge of a
            // flat, saturated stretch looks just like a jolt and used to turn the hardest hits into misses
            boolean clipped = false; for (int k = Math.max(0, i - 5); k <= Math.min(s.n - 1, i + 5); k++) clipped |= maxAxis(s.av[k]) >= clipA;
            if (!clipped) { double tr = s.spike(i); if (tr > best) { best = tr; iImp = i; } }
            double gs = s.gyroSpike(i); if (gs > bestG) { bestG = gs; iG = i; }
        }
        boolean byAccel = best >= IMPACT_MIN, byGyro = bestG >= GYRO_IMPACT_MIN;
        if (byGyro && (!byAccel || bestG / GYRO_IMPACT_MIN > best / IMPACT_MIN)) iImp = iG; // trust the clearer of the two
        e.impactStrength = Math.max(best, bestG * 8);
        e.contact = byAccel || byGyro;

        // ---- is this really a shot? ----
        // The downswing direction, and how far the bat was lifted the other way first (the backlift).
        boolean wf = s.world;
        double[] down = new double[3];
        for (int i = iDs; i <= s.iPeak; i++) { double[] v = wf ? s.gw[i] : s.g[i]; double d = s.dt(i); down[0] += v[0] * d; down[1] += v[1] * d; down[2] += v[2] * d; }
        double[] du = Vec.unit(down);
        double back = 0, backFast = 0;
        long prevT = Long.MIN_VALUE;
        for (ImuSample h : pre) {
            double along = wf ? h.wx * du[0] + h.wy * du[1] + h.wz * du[2] : h.gx * du[0] + h.gy * du[1] + h.gz * du[2];
            if (prevT != Long.MIN_VALUE) back -= along * (h.tNanos - prevT) / 1e9;
            prevT = h.tNanos; backFast = Math.max(backFast, -along);
        }
        for (int i = 0; i < iDs; i++) { double[] v = wf ? s.gw[i] : s.g[i]; double along = Vec.dot(v, du); back -= along * s.dt(i); backFast = Math.max(backFast, -along); }
        // the bat is lifted slowly and brought down fast; flicking it back and forth equally fast is a waggle
        if (backFast >= BACKLIFT_FAST * s.peak) return null;
        boolean backlift = back >= BACKLIFT_MIN;
        // A waggle or shake snaps straight back against the swing; a real swing carries on into the follow-through.
        double snapBack = 0;
        for (int i = s.iPeak + 1; i < s.n && s.t[i] <= s.tPeak + 0.35; i++) { double[] v = wf ? s.gw[i] : s.g[i]; snapBack = Math.max(snapBack, -Vec.dot(v, du)); }
        if (snapBack >= WAGGLE_MAX * s.peak) return null;
        if (e.contact && iImp >= 0) {
            // the ball meets a fast-moving bat: a jolt while the wrist is slow is a bump, not a ball
            double vImp = 0; for (int i = Math.max(0, iImp - 3); i < iImp; i++) vImp = Math.max(vImp, s.w[i]);
            // after a hit the bat carries on; stopping the wrist dead (leaving a ball, adjusting gloves) also jolts it
            double follow = 0; int nf = 0;
            for (int i = iImp; i < s.n; i++) { double dtI = s.t[i] - s.t[iImp]; if (dtI < 0.03) continue; if (dtI > 0.09) break; follow += s.w[i]; nf++; }
            follow = nf > 0 ? follow / nf : 0;
            // only a slow defensive block may stop dead at the ball, and it still needs a backlift
            boolean carriesOn = follow >= FOLLOW_MIN * s.peak, block = s.peak < DEFENCE_MAX && backlift;
            if (vImp < IMPACT_SPEED * s.peak || !(carriesOn || block)) e.contact = false;
        }
        // Every ball faced starts from a stance. Movements between balls (walking, adjusting, waving) don't.
        if (e.contact && stillSec < STANCE_HIT_SEC) return null;
        // the ball makes the bat ring for ~40 ms; those samples are not swing speed
        double peak = s.peak, tPeak = s.tPeak;
        if (e.contact && iImp >= 0) {
            int im = -1; double pv = 0; double tRingEnd = s.t[iImp] + 0.045;
            for (int i = s.segL; i <= Math.min(s.n - 1, s.segR + 3); i++) { if (i >= iImp && s.t[i] <= tRingEnd && s.gyroSpike(i) > GYRO_IMPACT_MIN * 0.5) continue; if (s.w[i] > pv) { pv = s.w[i]; im = i; } }
            if (im >= 0 && !s.repaired) { peak = pv; tPeak = s.t[im]; }
        }
        e.peakOmega = peak; // what the shot model classifies on, so corrections teach it the same number
        e.fromStance = stance;
        // A swing that hits nothing only counts as a ball faced when it started from a still stance and was a
        // real attacking swing: a backlift, then a fast downswing. Leaving the ball lifts the bat and stops,
        // so it never counts. Waving, adjusting gloves or shadow-batting between balls is ignored.
        if (!e.contact && !(stance && cfg.countMisses && s.peak >= MISS_MIN && backlift)) return null;

        // ---- speed, timing, power ----
        double tKey = e.contact && iImp >= 0 ? s.t[iImp] : tPeak;
        e.sampleHz = s.hz(); e.gapMs = s.gap(tKey, 0.12) * 1000; s.curve(e, tKey, -400, 250); e.keyNanos = win.get(0).tNanos + (long) (tKey * 1e9);
        e.batSpeedKmh = peak * cfg.batLeverM * cfg.batSpeedFactor * 3.6;
        if (e.contact && iImp >= 0) {
            // no timing at all is better than a wrong one: it needs a steady stream of readings around impact
            if (e.gapMs <= 30 && e.sampleHz >= 80) e.peakVsImpactMs = s.peakAroundImpact(iImp) * 1000;
            e.timingScore = Double.isNaN(e.peakVsImpactMs) ? 0 : (int) Math.round(Vec.clamp(100 - 0.8 * Math.max(0, Math.abs(e.peakVsImpactMs) - e.timingTolMs()), 0, 100));
        } else e.timingScore = 0;
        double speedN = Vec.clamp((e.batSpeedKmh - 40) / 85, 0, 1), impN = Vec.clamp(best / 60, 0, 1);
        e.power = (int) Math.round(100 * Vec.clamp(0.72 * speedN + 0.28 * impN * (e.contact ? Math.max(0.5, e.timingScore / 100.0) : 0), 0, 1));

        // ---- forearm roll (bat-face proxy): rotation about the watch x axis (along the forearm) ----
        int iEnd = e.contact && iImp >= 0 ? iImp : s.iPeak; double roll = 0;
        for (int i = iDs + 1; i <= iEnd; i++) roll += s.g[i][0] * s.dt(i);
        double side = cfg.watchOnLeftWrist ? 1 : -1;
        e.wristRollDeg = Math.toDegrees(roll) * side;

        // ---- shot type from the swing plane relative to gravity ----
        // Judge the swing plane in the real world: the watch turns over during a shot, so a direction measured
        // at the stance is meaningless by impact. World z is up (tracked through the swing by Orientation).
        int a0 = s.iPeak, a1 = s.iPeak;
        while (a0 > s.segL && s.w[a0 - 1] > 0.6 * s.w[s.iPeak]) a0--;
        while (a1 < s.n - 1 && s.w[a1 + 1] > 0.6 * s.w[s.iPeak] && a1 < s.iPeak + 3) a1++;
        double vert;
        if (s.world) vert = s.axisWorld(a0, a1)[2];
        else vert = Vec.dot(s.axis(a0, a1), Vec.unit(gravity));
        // gravity here is the accelerometer's rest reading, which points UP; rotation about +up is anticlockwise from above
        double hand = cfg.rightHandedBatter ? 1 : -1;
        double legSide = vert * hand;
        double av = Math.abs(vert);
        BallEvent.Shot shot;
        e.swingPlane = Vec.clamp(legSide, -1, 1);
        if (cfg.shotModel != null) shot = cfg.shotModel.classify(e.swingPlane, peak);
        else if (peak < DEFENCE_MAX) shot = BallEvent.Shot.DEFENCE;
        else if (av > 0.75) shot = legSide > 0 ? BallEvent.Shot.PULL : BallEvent.Shot.CUT;
        else if (av > 0.30) shot = legSide > 0 ? BallEvent.Shot.FLICK : BallEvent.Shot.COVER_DRIVE;
        else shot = BallEvent.Shot.STRAIGHT_DRIVE;
        e.shot = shot; e.autoShot = shot;
        e.shotSure = cfg.shotModel != null ? cfg.shotModel.sureness(e.swingPlane, peak) : 1;

        // ---- predicted direction and distance (for the wagon wheel and 3D replay) ----
        Projection.apply(e, cfg.rightHandedBatter);

        e.confidence = Vec.clamp(0.4 + 0.3 * Vec.clamp((s.peak - MIN_SWING) / 10, 0, 1) + (e.contact ? 0.3 : 0), 0, 1);
        return e;
    }
}
