package com.cricketcoach.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Physically consistent simulation: the watch is a rigid body on the wrist. Its orientation turns with the
 * swing and the forearm rolls, exactly the case that confused the first version (straight drive read as pull).
 * Run: java com.cricketcoach.core.RealisticTest
 */
public final class RealisticTest {
    static final Random R = new Random(7);
    static int checks, fails;
    static void check(boolean ok, String m) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + m); } }

    static double[] mv(double[][] m, double[] v) { return new double[]{m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2], m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2], m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2]}; }
    static double[] mtv(double[][] m, double[] v) { return new double[]{m[0][0] * v[0] + m[1][0] * v[1] + m[2][0] * v[2], m[0][1] * v[0] + m[1][1] * v[1] + m[2][1] * v[2], m[0][2] * v[0] + m[1][2] * v[1] + m[2][2] * v[2]}; }
    static double[][] mm(double[][] a, double[][] b) { double[][] c = new double[3][3]; for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) c[i][j] += a[i][k] * b[k][j]; return c; }
    static double[][] rot(double[] w, double dt) { // Rodrigues
        double th = Vec.norm(w) * dt; if (th < 1e-12) return new double[][]{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        double[] k = Vec.unit(w); double c = Math.cos(th), s = Math.sin(th), v = 1 - c;
        return new double[][]{{c + k[0] * k[0] * v, k[0] * k[1] * v - k[2] * s, k[0] * k[2] * v + k[1] * s},
            {k[1] * k[0] * v + k[2] * s, c + k[1] * k[1] * v, k[1] * k[2] * v - k[0] * s},
            {k[2] * k[0] * v - k[1] * s, k[2] * k[1] * v + k[0] * s, c + k[2] * k[2] * v}};
    }
    static double[][] randomRot() { double[] a = {R.nextGaussian(), R.nextGaussian(), R.nextGaussian()}; return rot(a, 1.0 / Vec.norm(a) * (R.nextDouble() * Math.PI)); }

    /** body (watch) -> world rotation, evolving */
    static final class Sim {
        final double fs; double[][] Rm; double t; final List<ImuSample> out = new ArrayList<>(); final List<double[][]> turns = new ArrayList<>(); final double range = Math.toRadians(2000);
        Sim(double fs, double[][] r0) { this.fs = fs; Rm = r0; }
        void step(double[] wWorld, double[] extraWorldAccel) {
            turns.add(Rm); double[] wb = mtv(Rm, wWorld);
            double[] aw = {extraWorldAccel[0], extraWorldAccel[1], extraWorldAccel[2] + 9.81};
            double[] ab = mtv(Rm, aw);
            out.add(new ImuSample((long) (t * 1e9), (float) aclip(ab[0] + R.nextGaussian() * .25), (float) aclip(ab[1] + R.nextGaussian() * .25), (float) aclip(ab[2] + R.nextGaussian() * .25),
                (float) clip(wb[0] + R.nextGaussian() * .06), (float) clip(wb[1] + R.nextGaussian() * .06), (float) clip(wb[2] + R.nextGaussian() * .06)));
            Rm = mm(rot(wWorld, 1 / fs), Rm); t += 1 / fs;
        }
        /** the true orientation at a moment on the sensor clock */
        double[][] at(long nanos) { int i = 0; while (i < out.size() - 2 && out.get(i + 1).tNanos <= nanos) i++; double f = (nanos - out.get(i).tNanos) / (double) (out.get(i + 1).tNanos - out.get(i).tNanos); double[][] a = turns.get(i), b = turns.get(i + 1), r = new double[3][3]; for (int j = 0; j < 9; j++) r[j / 3][j % 3] = a[j / 3][j % 3] + f * (b[j / 3][j % 3] - a[j / 3][j % 3]); return r; }
        /** after cutting readings off the end */
        void trim() { while (turns.size() > out.size()) turns.remove(turns.size() - 1); Rm = turns.get(turns.size() - 1); }
        double clip(double v) { return Math.max(-range, Math.min(range, v)); }
        double aclip(double v) { double r = 16 * 9.80665; return Math.max(-r, Math.min(r, v)); }
        void still(double sec) { for (int i = 0; i < (int) (sec * fs); i++) step(new double[3], new double[3]); }
        double[] forearm() { return mv(Rm, new double[]{1, 0, 0}); }
    }

    /** a shot: bat rotates about world axis A; the forearm also rolls; impact jolts against the swing */
    static void shot(Sim s, double[] A, double peak, boolean contact, double impactMs, double rollPeak) { shot(s, A, peak, contact, impactMs, rollPeak, true); }
    static void shot(Sim s, double[] A, double peak, boolean contact, double impactMs, double rollPeak, boolean settle) {
        double[] a = Vec.unit(A);
        if (settle) { double[] r0 = {R.nextGaussian(), R.nextGaussian(), R.nextGaussian()}; double d = Vec.dot(r0, a);
          double[] x = Vec.unit(new double[]{r0[0] - d * a[0], r0[1] - d * a[1], r0[2] - d * a[2]});
          double[] y = Vec.cross(a, x); double ang = (R.nextDouble() - .5) * 0.6; // forearm within ~17 deg of the swing plane
          double[] xb = Vec.unit(new double[]{x[0] * Math.cos(ang) + a[0] * Math.sin(ang), x[1] * Math.cos(ang) + a[1] * Math.sin(ang), x[2] * Math.cos(ang) + a[2] * Math.sin(ang)});
          double[] zb = Vec.unit(Vec.cross(xb, y)); double[] yb = Vec.cross(zb, xb);
          s.Rm = new double[][]{{xb[0], yb[0], zb[0]}, {xb[1], yb[1], zb[1]}, {xb[2], yb[2], zb[2]}}; s.still(0.9); } double tp = 0.55, tImp = tp - impactMs / 1000; boolean hit = false;
        for (int i = 0; i < (int) (1.0 * s.fs); i++) {
            double tt = i / s.fs;
            double w = -5.5 * Math.exp(-Math.pow((tt - .18) / .08, 2)) + peak * Math.exp(-Math.pow((tt - tp) / (tt < tp ? .085 : .11), 2));
            if (contact && tt >= tImp) { double k = (tt - tImp) * s.fs; w *= 0.9; if (k < 4) w += (k % 2 == 0 ? 1 : -1) * 4.5 * Math.pow(.6, k); }
            double roll = rollPeak * Math.exp(-Math.pow((tt - tp + .03) / .07, 2));
            double[] fa = s.forearm();
            double[] ww = {a[0] * w + fa[0] * roll, a[1] * w + fa[1] * roll, a[2] * w + fa[2] * roll};
            double[] rad = {fa[0] - Vec.dot(a, fa) * a[0], fa[1] - Vec.dot(a, fa) * a[1], fa[2] - Vec.dot(a, fa) * a[2]};
            double[] ru = Vec.unit(rad); double cm = -w * w * 0.35;
            double[] ex = {ru[0] * cm, ru[1] * cm, ru[2] * cm};
            if (contact && !hit && tt >= tImp) { hit = true; double[] tg = Vec.unit(Vec.cross(a, ru)); for (int k = 0; k < 3; k++) ex[k] -= tg[k] * 50; }
            else if (contact && hit && tt - tImp < .04) { double[] tg = Vec.unit(Vec.cross(a, ru)); double f = 25 * Math.pow(.5, (tt - tImp) * s.fs - 1); for (int k = 0; k < 3; k++) ex[k] += tg[k] * f; }
            s.step(ww, ex);
        }
    }

    static List<BallEvent> run(List<ImuSample> in, Config c, CricketEngine.Mode m) {
        CricketEngine e = new CricketEngine(c, m, "t"); List<BallEvent> o = new ArrayList<>();
        for (ImuSample x : in) o.addAll(e.push(x)); return o;
    }

    public static void main(String[] args) {
        String[] names = {"straight", "cover", "pull", "cut", "flick", "defence"};
        String[] want = {"STRAIGHT_DRIVE", "COVER_DRIVE", "PULL", "CUT", "FLICK", "DEFENCE"};
        int oldWrong = 0, oldTotal = 0;
        for (boolean rightHanded : new boolean[]{true, false}) for (boolean leftWrist : new boolean[]{true, false}) for (int trial = 0; trial < 3; trial++) {
            double m = rightHanded ? 1 : -1; // a left-hander mirrors every rotation about the vertical
            // world: z up, pitch along y. Axes for a right-hander; z component mirrored for a left-hander
            double[][] axes = {{1, 0.05 * m, 0.08 * m}, {1, 0.1, -0.62 * m}, {0.2, 0.15, 1 * m}, {0.25, 0.1, -1 * m}, {1, -0.1, 0.6 * m}, {1, 0, 0.05 * m}};
            double[] peaks = {26, 25, 25, 25.5, 24, 10.5};
            Sim s = new Sim(100 + trial * 50, randomRot()); s.still(1.2);
            for (int k = 0; k < names.length; k++) { shot(s, axes[k], peaks[k], true, -6 + k * 4, (R.nextDouble() - .5) * 12); s.still(3.2); }
            Config c = new Config(); c.rightHandedBatter = rightHanded; c.watchOnLeftWrist = leftWrist;
            List<BallEvent> ev = run(s.out, c, CricketEngine.Mode.BAT);
            String tag = (rightHanded ? "RH" : "LH") + " bat, watch " + (leftWrist ? "left" : "right") + " wrist, " + (int) s.fs + " Hz";
            check(ev.size() == names.length, tag + ": " + ev.size() + " balls");
            StringBuilder got = new StringBuilder();
            for (int k = 0; k < Math.min(ev.size(), names.length); k++) { got.append(ev.get(k).shot).append(' '); check(ev.get(k).shot.name().equals(want[k]), tag + ": " + names[k] + " -> " + ev.get(k).shot); }
            if (trial == 0) System.out.println("  " + tag + ": " + got);
            // the old watch-frame method on the same data
            Config o = new Config(); o.rightHandedBatter = rightHanded; o.watchOnLeftWrist = leftWrist; o.worldFrame = false;
            List<BallEvent> ov = run(s.out, o, CricketEngine.Mode.BAT);
            for (int k = 0; k < Math.min(ov.size(), names.length); k++) { oldTotal++; if (!ov.get(k).shot.name().equals(want[k])) oldWrong++; }
        }
        // ---- the personal model with no corrections must agree with the textbook rules ----
        {
            Sim s = new Sim(120, randomRot()); s.still(1.2);
            double[][] axes = {{1, 0.05, 0.08}, {1, 0.1, -0.62}, {0.2, 0.15, 1}, {0.25, 0.1, -1}, {1, -0.1, 0.6}, {1, 0, 0.05}};
            double[] peaks = {26, 25, 25, 25.5, 24, 10.5};
            for (int k = 0; k < 6; k++) { shot(s, axes[k], peaks[k], true, 0, 3); s.still(3.2); }
            Config c = new Config(); c.shotModel = new ShotModel();
            List<BallEvent> ev = run(s.out, c, CricketEngine.Mode.BAT);
            for (int k = 0; k < Math.min(6, ev.size()); k++) check(ev.get(k).shot.name().equals(want[k]), "default personal model: " + names[k] + " -> " + ev.get(k).shot);
        }
        // ---- learning: this player's straight drive is angled (plane -0.40) and cover drive very angled (-0.80) ----
        {
            double[] straightAxis = {1, 0.1, -0.44}, coverAxis = {1, 0.1, -1.35};
            Sim s = new Sim(100, randomRot()); s.still(1.2);
            for (int k = 0; k < 10; k++) { shot(s, k % 2 == 0 ? straightAxis : coverAxis, 25, true, 0, 3); s.still(3.2); }
            Config c = new Config(); c.shotModel = new ShotModel();
            List<BallEvent> before = run(s.out, c, CricketEngine.Mode.BAT);
            int wrongBefore = 0; for (int k = 0; k < before.size(); k++) if (before.get(k).shot != (k % 2 == 0 ? BallEvent.Shot.STRAIGHT_DRIVE : BallEvent.Shot.COVER_DRIVE)) wrongBefore++;
            // the player corrects the first 6 shots in the app
            for (int k = 0; k < 6 && k < before.size(); k++) c.shotModel.learn(k % 2 == 0 ? BallEvent.Shot.STRAIGHT_DRIVE : BallEvent.Shot.COVER_DRIVE, before.get(k).swingPlane, before.get(k).peakOmega);
            Sim s2 = new Sim(100, randomRot()); s2.still(1.2);
            for (int k = 0; k < 10; k++) { shot(s2, k % 2 == 0 ? straightAxis : coverAxis, 25, true, 0, 3); s2.still(3.2); }
            List<BallEvent> after = run(s2.out, c, CricketEngine.Mode.BAT);
            int wrongAfter = 0; for (int k = 0; k < after.size(); k++) if (after.get(k).shot != (k % 2 == 0 ? BallEvent.Shot.STRAIGHT_DRIVE : BallEvent.Shot.COVER_DRIVE)) wrongAfter++;
            System.out.printf("  personal learning: %d of %d wrong before corrections, %d of %d after 6 corrections%n", wrongBefore, before.size(), wrongAfter, after.size());
            check(after.size() == 10 && wrongAfter == 0, "after corrections the player's own straight and cover drives are told apart");
            check(ShotModel.load(c.shotModel.save()).classify(after.get(0).swingPlane, 25) == BallEvent.Shot.STRAIGHT_DRIVE, "model survives save/load");
        }
        System.out.printf("  old watch-frame method on the same swings: %d of %d shots wrong%n", oldWrong, oldTotal);

        // ---- hand movements between balls: fidgeting, shadow swings without a stance, bat taps ----
        Sim f = new Sim(100, randomRot()); f.still(0.3);
        for (int k = 0; k < 12; k++) { shot(f, new double[]{1, R.nextGaussian() * .3, R.nextGaussian() * .5}, 11 + R.nextDouble() * 7, false, 0, 4, false); f.still(0.15 + R.nextDouble() * 0.15); }
        Config cf = new Config(); cf.rightHandedBatter = false; cf.watchOnLeftWrist = false;
        List<BallEvent> fe = run(f.out, cf, CricketEngine.Mode.BAT); for (BallEvent x : fe) System.out.printf("   fidget counted: contact=%s stance=%s peak=%.1f imp=%.1f%n", x.contact, x.fromStance, x.peakOmega, x.impactStrength);
        check(fe.isEmpty(), "moving the hands about must not count as balls faced");
        // a real play-and-miss after a stance still counts; with misses switched off it doesn't
        Sim pm = new Sim(100, randomRot()); pm.still(1.5); shot(pm, new double[]{1, 0, -.6}, 24, false, 0, 3); pm.still(2);
        check(run(pm.out, cf, CricketEngine.Mode.BAT).size() == 1, "play-and-miss from a stance counts");
        cf.countMisses = false;
        List<BallEvent> pe = run(pm.out, cf, CricketEngine.Mode.BAT); for (BallEvent x : pe) System.out.printf("   miss counted: contact=%s stance=%s imp=%.1f%n", x.contact, x.fromStance, x.impactStrength);
        check(pe.isEmpty(), "play-and-miss ignored when 'count misses' is off");

        // ---- bowling with the watch on the FRONT arm (left-arm bowler, watch on right wrist) ----
        Config cb = new Config(); cb.rightArmBowler = false; cb.watchOnLeftWrist = false;
        check(!cb.watchOnBowlingArm(), "left-arm bowler with watch on right wrist = front arm");
        Sim b = new Sim(100, randomRot()); b.still(1.5);
        for (int k = 0; k < 6; k++) {
            for (int i = 0; i < 240; i++) { double tt = i / 100.0; double step = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 2.8 * tt)), 12) * 16; b.step(new double[]{4.0 * Math.sin(2 * Math.PI * 1.4 * tt), 0, 0}, new double[]{0, 0, step}); }
            for (int i = 0; i < 80; i++) { double tt = i / 100.0; double w = 5 * Math.exp(-Math.pow((tt - .2) / .1, 2)) - 15 * Math.exp(-Math.pow((tt - .52) / .1, 2)); b.step(new double[]{w, 0, 0}, new double[3]); }
            b.still(6);
        }
        List<BallEvent> bv = run(b.out, cb, CricketEngine.Mode.BOWL);
        check(bv.size() == 6, "front-arm bowling: expected 6 deliveries, got " + bv.size());
        if (!bv.isEmpty()) { BallEvent d = bv.get(0); System.out.printf("  front-arm delivery: frontArm=%s pace=%s run-up %.0f spm%n", d.frontArm, d.paceKmh == 0 ? "not measured" : String.valueOf(d.paceKmh), d.runUpSpm); check(d.frontArm && d.paceKmh == 0, "front-arm deliveries carry no pace"); }
        // the same arm swinging without a run-up (stretching, throwing a ball back) must not count
        Sim nb = new Sim(100, randomRot()); nb.still(1);
        for (int k = 0; k < 5; k++) { for (int i = 0; i < 80; i++) { double tt = i / 100.0; nb.step(new double[]{5 * Math.exp(-Math.pow((tt - .2) / .1, 2)) - 13 * Math.exp(-Math.pow((tt - .52) / .09, 2)), 0, 0}, new double[3]); } nb.still(4); }
        check(run(nb.out, cb, CricketEngine.Mode.BOWL).isEmpty(), "front-arm swings without a run-up are ignored");

        System.out.println(fails == 0 ? "ALL " + checks + " REALISTIC CHECKS PASSED" : fails + " of " + checks + " REALISTIC CHECKS FAILED");
        if (fails > 0) System.exit(1);
    }
}
