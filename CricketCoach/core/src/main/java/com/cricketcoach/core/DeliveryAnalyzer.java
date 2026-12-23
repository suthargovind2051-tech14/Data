package com.cricketcoach.core;

import java.util.List;

/** Turns one bowling-arm motion window into a delivery, or rejects it (run-up arm swing, throws, stretches). */
final class DeliveryAnalyzer {
    static final double MIN_PEAK = 11.0;   // rad/s
    static final double MIN_ROTATION = 4.0; // rad (about 230 degrees) of continuous arm rotation
    static final double FRONT_PEAK = 8.0, FRONT_ROTATION = 1.8, FRONT_RUNUP_SPM = 100, PUMP_RATIO = 1.2; // front-arm pull-down

    private DeliveryAnalyzer() {}

    static BallEvent analyze(List<ImuSample> win, List<ImuSample> runUp, double[] gravity, Config cfg) {
        if (win.size() < 8) return null;
        Signals s = new Signals(win, cfg);
        boolean front = !cfg.watchOnBowlingArm();
        if (s.peak < (front ? FRONT_PEAK : MIN_PEAK)) return null;
        double rot = s.angle(s.segL, s.segR);
        if (rot < (front ? FRONT_ROTATION : MIN_ROTATION)) return null;

        BallEvent e = new BallEvent();
        e.kind = BallEvent.Kind.BOWL;
        // the last strides overlap the start of the motion window, so read the run-up right up to the arm action
        List<ImuSample> run = new java.util.ArrayList<>(runUp == null ? java.util.Collections.emptyList() : runUp);
        for (int i = 0; i < s.segL; i++) run.add(win.get(i));
        double tAct = win.get(s.segL).tSec(); while (!run.isEmpty() && tAct - run.get(0).tSec() > 3.2) run.remove(0);
        cadence(e, run, tAct, cfg);
        if (front) {
            // the front arm only pulls down (about half a turn), so a real run-up is required to avoid false balls
            if (e.runUpSpm < FRONT_RUNUP_SPM) return null;
            // and the pull-down must stand out from the arms pumping while running (a hard jog also swings the arm fast)
            double[] pump = new double[run.size()]; for (int i = 0; i < pump.length; i++) pump[i] = run.get(i).gyroMag();
            java.util.Arrays.sort(pump);
            if (pump.length > 0 && s.peak < PUMP_RATIO * pump[(int) (pump.length * 0.95)]) return null;
            e.frontArm = true;
        }
        e.peakOmega = s.peak; e.peakRepaired = s.repaired;
        e.sampleHz = s.hz(); e.gapMs = s.gap(s.tPeak, 0.12) * 1000; s.curve(e, s.tPeak, -500, 300); e.keyNanos = win.get(0).tNanos + (long) (s.tPeak * 1e9);
        e.rotationDeg = Math.toDegrees(rot);
        e.armSpeedMs = front ? 0 : s.peak * cfg.armLength();
        e.paceKmh = front ? 0 : e.armSpeedMs * 3.6 * cfg.paceFactor;
        int l = s.iPeak, r = s.iPeak; double cut = 0.3 * s.peak;
        while (l > 0 && s.w[l - 1] > cut) l--; while (r < s.n - 1 && s.w[r + 1] > cut) r++;
        e.actionMs = (s.t[r] - s.t[l]) * 1000;
        // arm tilt from vertical: a pure windmill rotates about a horizontal axis
        double[] axis = s.axis(l, r);
        double tilt = Math.asin(Vec.clamp(Math.abs(Vec.dot(axis, Vec.unit(gravity))), 0, 1));
        e.armTiltDeg = Math.toDegrees(tilt);
        e.releaseHeightM = front ? 0 : cfg.shoulderHeight() + cfg.armLength() * Math.cos(tilt);
        e.confidence = Vec.clamp(0.5 + 0.25 * Vec.clamp((rot - MIN_ROTATION) / 2, 0, 1) + 0.25 * Vec.clamp((s.peak - MIN_PEAK) / 15, 0, 1), 0, 1);
        return e;
    }

    /** run-up cadence from foot strikes in the 3 s before the action (which starts at tAct) */
    static void cadence(BallEvent e, List<ImuSample> runUp, double tAct, Config cfg) {
        if (runUp != null && runUp.size() > 20) {
            double mean = 0, sq = 0; int m = runUp.size();
            for (ImuSample x : runUp) { double am = x.accelMag(); mean += am / m; sq += am * am / m; }
            double sd = Math.sqrt(Math.max(0, sq - mean * mean)), thr = Math.max(12.0, mean + 1.2 * sd);
            int steps = 0; double last = -1, first = -1;
            for (int i = 1; i < runUp.size() - 1; i++) {
                double am = runUp.get(i).accelMag();
                if (sd > 0.8 && am > thr && am >= runUp.get(i - 1).accelMag() && am >= runUp.get(i + 1).accelMag()) {
                    double tt = runUp.get(i).tSec(); if (last < 0 || tt - last > 0.22) { steps++; if (first < 0) first = tt; last = tt; }
                }
            }
            double span = last - first;
            // the strides must lead into the action: a jog that stopped a while ago is not a run-up
            if (steps >= 3 && span > 0.5 && tAct - last < 0.9) { e.runUpSpm = (steps - 1) / span * 60; e.runUpSpeedMs = e.runUpSpm / 60 * cfg.heightM * 0.68; }
        }
    }
}
