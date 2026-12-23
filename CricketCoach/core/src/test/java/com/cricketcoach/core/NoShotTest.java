package com.cricketcoach.core;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * Things a batter does in the nets that are NOT shots, mixed in with real shots in one stream:
 * leaving the ball (bat lifted, then held or checked sharply), adjusting gloves, waggling the bat,
 * tapping it in the crease and shadow swings while walking back. Only the real shots may count.
 * Run: java com.cricketcoach.core.NoShotTest
 */
public final class NoShotTest {
    static int checks, fails;
    static void check(boolean ok, String m) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + m); } }
    static final java.util.Random R = RealisticTest.R;

    /** point the forearm roughly across the rotation axis, like a batter in stance */
    static void stanceOrientation(RealisticTest.Sim s, double[] A) {
        double[] a = Vec.unit(A), r0 = {R.nextGaussian(), R.nextGaussian(), R.nextGaussian()}; double d = Vec.dot(r0, a);
        double[] x = Vec.unit(new double[]{r0[0] - d * a[0], r0[1] - d * a[1], r0[2] - d * a[2]}), y = Vec.cross(a, x);
        double[] z = Vec.unit(Vec.cross(x, y)); double[] yb = Vec.cross(z, x);
        s.Rm = new double[][]{{x[0], yb[0], z[0]}, {x[1], yb[1], z[1]}, {x[2], yb[2], z[2]}};
    }

    /** rotate about world axis A with speed w(t) for dur seconds; optional sharp jolt (m/s^2) at joltT, like the wrist stopping dead */
    static void move(RealisticTest.Sim s, double[] A, double dur, DoubleUnaryOperator w, double joltT, double jolt) {
        double[] a = Vec.unit(A); boolean hit = false;
        for (int i = 0; i < (int) (dur * s.fs); i++) {
            double tt = i / s.fs, om = w.applyAsDouble(tt);
            double[] fa = s.forearm();
            double[] rad = {fa[0] - Vec.dot(a, fa) * a[0], fa[1] - Vec.dot(a, fa) * a[1], fa[2] - Vec.dot(a, fa) * a[2]};
            double[] ru = Vec.unit(rad), tg = Vec.unit(Vec.cross(a, ru)); double cm = -om * om * 0.35;
            double[] ex = {ru[0] * cm, ru[1] * cm, ru[2] * cm};
            if (jolt > 0 && !hit && tt >= joltT) { hit = true; for (int k = 0; k < 3; k++) ex[k] -= tg[k] * jolt; }
            s.step(new double[]{a[0] * om, a[1] * om, a[2] * om}, ex);
        }
    }

    /** a speed that ramps up smoothly to v, then stops dead at tStop */
    static DoubleUnaryOperator checked(double v, double tUp, double tStop) {
        return t -> t < tUp ? v * Math.sin(Math.PI / 2 * t / tUp) : t < tStop ? v : t < tStop + 0.02 ? v * (1 - (t - tStop) / 0.02) : 0;
    }
    static DoubleUnaryOperator bump(double v, double t0, double sd) { return t -> v * Math.exp(-Math.pow((t - t0) / sd, 2)); }

    /** walking back to the crease: the wrist swings and wobbles, never still */
    static void walk(RealisticTest.Sim s, double sec) {
        for (int i = 0; i < (int) (sec * s.fs); i++) { double tt = i / s.fs; s.step(new double[]{2.2 * Math.sin(2 * Math.PI * 1.8 * tt) + R.nextGaussian() * .3, 1.2 * Math.sin(2 * Math.PI * 0.9 * tt), R.nextGaussian() * .3}, new double[]{0, 0, 3 * Math.sin(2 * Math.PI * 3.6 * tt)}); }
    }

    public static void main(String[] args) {
        String[] names = {"straight", "cover", "pull", "cut", "flick", "defence"};
        for (boolean rightHanded : new boolean[]{false, true}) for (int fs : new int[]{100, 200}) {
            double m = rightHanded ? 1 : -1;
            double[][] axes = {{1, 0.05 * m, 0.08 * m}, {1, 0.1, -0.62 * m}, {0.2, 0.15, 1 * m}, {0.25, 0.1, -1 * m}, {1, -0.1, 0.6 * m}, {1, 0, 0.05 * m}};
            double[] peaks = {26, 25, 25, 25.5, 24, 10.5};
            double[] up = {1, 0.05 * m, 0.08 * m}; // lifting the bat: the backlift direction is -up
            RealisticTest.Sim s = new RealisticTest.Sim(fs, RealisticTest.randomRot()); s.still(1.2);
            int real = 0;
            for (int k = 0; k < names.length; k++) {
                // a real shot
                RealisticTest.shot(s, axes[k], peaks[k], true, -4 + k * 3, (R.nextDouble() - .5) * 10); real++; s.still(3.0);
                // then something that is not a shot, from the stance
                stanceOrientation(s, up); s.still(1.4);
                switch (k) {
                    case 0: move(s, up, 0.5, bump(-15, 0.2, 0.09), 0, 0); s.still(1.2); move(s, up, 0.6, bump(4, 0.3, 0.13), 0, 0); break;   // leave: lift, hold, lower
                    case 1: move(s, up, 0.4, checked(-16, 0.12, 0.2), 0.2, 70); s.still(1.2); move(s, up, 0.6, bump(4, 0.3, 0.13), 0, 0); break; // leave, bat checked hard at the top
                    case 2: move(s, new double[]{0.3, 1, 0.2}, 0.4, checked(13, 0.1, 0.16), 0.16, 60); break;                                   // glove adjust: quick flick, stopped dead
                    case 3: move(s, up, 0.6, t -> 17 * Math.sin(2 * Math.PI * 4 * t) * (t < 0.5 ? 1 : 0), 0.125, 40); break;                    // bat waggle / shake
                    case 4: move(s, up, 0.5, t -> -5 * Math.exp(-Math.pow((t - .12) / .06, 2)) + 9 * Math.exp(-Math.pow((t - .3) / .05, 2)), 0.33, 60); break; // tapping the bat in the crease
                    default: break;
                }
                s.still(1.0);
                // walking back, with a shadow swing that stops sharply
                walk(s, 1.5);
                move(s, axes[k], 1.0, t -> -5.5 * Math.exp(-Math.pow((t - .18) / .08, 2)) + (t < 0.55 ? 22 * Math.exp(-Math.pow((t - .55) / .085, 2)) : t < 0.57 ? 22 * (1 - (t - .55) / .02) : 0), 0.55, 60);
                walk(s, 1.2); s.still(3.0);
            }
            Config c = new Config(); c.rightHandedBatter = rightHanded; c.watchOnLeftWrist = !rightHanded; c.countMisses = true;
            List<BallEvent> ev = RealisticTest.run(s.out, c, CricketEngine.Mode.BAT);
            String tag = (rightHanded ? "RH" : "LH") + " bat, watch on top hand, " + fs + " Hz";
            StringBuilder got = new StringBuilder(); for (BallEvent x : ev) got.append(x.shot).append(x.contact ? "" : "(miss)").append(' ');
            System.out.println("  " + tag + ": " + ev.size() + " counted (" + real + " real): " + got);
            check(ev.size() == real, tag + ": counted " + ev.size() + ", expected only the " + real + " real shots");
            for (int k = 0; k < Math.min(ev.size(), real); k++) check(ev.get(k).contact, tag + ": ball " + (k + 1) + " should be a hit");
        }
        System.out.println(fails == 0 ? "ALL " + checks + " NO-SHOT CHECKS PASSED" : fails + " of " + checks + " NO-SHOT CHECKS FAILED");
        if (fails > 0) System.exit(1);
    }
}
