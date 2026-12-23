package com.cricketcoach.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Bowling with every run-up length, on the bowling arm and on the front arm, plus the things bowlers do between balls.
 * Run: java com.cricketcoach.core.BowlingTest
 */
public final class BowlingTest {
    static int checks, fails;
    static void check(boolean ok, String m) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + m); } }
    static double g(double t, double c, double w) { return Math.exp(-Math.pow((t - c) / w, 2)); }

    /** jog or run: arm pumping and foot strikes */
    static void run(RealisticTest.Sim s, double sec, double stepsPerSec, double arm, double foot, Random r) {
        double ph = r.nextDouble() * 6.28;
        for (int i = 0; i < (int) (sec * s.fs); i++) {
            double t = i / s.fs, ramp = Math.min(1, t / 0.6);
            double w = ramp * arm * Math.sin(Math.PI * stepsPerSec * t + ph);
            double step = ramp * foot * Math.pow(Math.max(0, Math.sin(Math.PI * stepsPerSec * t)), 12) + ramp * foot * Math.pow(Math.max(0, -Math.sin(Math.PI * stepsPerSec * t)), 12);
            s.step(new double[]{w, 0.25 * w, 0}, new double[]{0, 0, step});
        }
    }
    /** the action itself: gather then full arm circle (bowling arm) or reach up and pull down (front arm) */
    static void action(RealisticTest.Sim s, boolean front, double peak) {
        for (int i = 0; i < (int) (1.1 * s.fs); i++) {
            double t = i / s.fs, w = front ? -5.0 * g(t, 0.16, 0.13) + peak * g(t, 0.50, 0.13) : 3.0 * g(t, 0.14, 0.12) + peak * g(t, 0.50, 0.14);
            double land = 20 * g(t, 0.30, 0.02) + 28 * g(t, 0.44, 0.02);
            s.step(new double[]{w, 0.12 * w, 0.05 * w}, new double[]{0, 0, land});
        }
    }
    static Config cfg(boolean front) { Config c = new Config(); c.rightArmBowler = false; c.watchOnLeftWrist = !front; return c; }

    /** share of deliveries found, one per run-up; prints a line */
    static int[] session(boolean front, double runSec, double fs, long seed, CricketEngine.Mode mode, double peak) {
        Random r = new Random(seed); RealisticTest.Sim s = new RealisticTest.Sim(fs, RealisticTest.randomRot()); s.still(2);
        int n = 12; List<double[]> truth = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            run(s, runSec, 2.7 + r.nextDouble() * 0.6, 3.6 + r.nextDouble() * 1.8, 11 + r.nextDouble() * 6, r);
            double t0 = s.t; action(s, front, peak * (0.92 + r.nextDouble() * 0.16)); truth.add(new double[]{t0, s.t});
            run(s, 1.0, 2.2, 2.4, 6, r);                       // follow-through, slowing down
            run(s, 8, 1.8, 1.6, 3, r); s.still(1.5);            // walk back
        }
        CricketEngine e = new CricketEngine(cfg(front), mode, "t"); int hit = 0, extra = 0, cadence = 0; boolean[] got = new boolean[n];
        for (ImuSample x : s.out) for (BallEvent b : e.push(x)) {
            double t = x.tSec(); int m = -1; for (int k = 0; k < n; k++) if (t > truth.get(k)[0] && t < truth.get(k)[1] + 1.6) m = k;
            if (m >= 0 && !got[m] && b.kind == BallEvent.Kind.BOWL) { got[m] = true; hit++; if (b.runUpSpm > 130 && b.runUpSpm < 230) cadence++; } else extra++;
        }
        return new int[]{hit, extra, cadence, n};
    }

    public static void main(String[] a) {
        for (boolean front : new boolean[]{true, false}) for (double run : new double[]{1.2, 2, 3, 4, 5, 7}) {
            int hit = 0, extra = 0, cad = 0, n = 0;
            for (int k = 0; k < 4; k++) { int[] r = session(front, run, k % 2 == 0 ? 100 : 200, 50 + k, CricketEngine.Mode.BOWL, front ? 12 : 26); hit += r[0]; extra += r[1]; cad += r[2]; n += r[3]; }
            System.out.printf("  %-11s run-up %.1f s: %d of %d counted, %d extra, run-up rhythm right on %d%n", front ? "front arm" : "bowling arm", run, hit, n, extra, cad);
            check(hit >= n * 0.95, (front ? "front" : "bowling") + " arm, run-up " + run + " s: only " + hit + " of " + n);
            check(extra == 0, (front ? "front" : "bowling") + " arm, run-up " + run + " s: " + extra + " extra balls");
            if (run >= 2) check(cad >= hit * 0.9, (front ? "front" : "bowling") + " arm, run-up " + run + " s: rhythm right on " + cad + " of " + hit);
        }
        // things that are not deliveries
        for (boolean front : new boolean[]{true, false}) {
            Random r = new Random(9); RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2);
            for (int k = 0; k < 8; k++) {
                run(s, 5, 2.6, 4.2, 12, r); s.still(1);                                                        // jogging to field a ball
                for (int i = 0; i < 70; i++) { double t = i / 100.0; double w = -4 * g(t, .15, .1) + 10 * g(t, .4, .08); s.step(new double[]{w, 0, 0}, new double[3]); } s.still(2); // lobbing it back, standing
                run(s, 3, 1.8, 2, 4, r); s.still(1);
                run(s, 3, 2.8, 4.5, 13, r); run(s, 1.2, 1.8, 2, 5, r); s.still(2);                              // a run-up pulled out of
            }
            int c = 0; CricketEngine e = new CricketEngine(cfg(front), CricketEngine.Mode.BOWL, "t"); for (ImuSample x : s.out) c += e.push(x).size();
            System.out.println("  " + (front ? "front arm" : "bowling arm") + ": jogging, lobbing the ball back, aborted run-ups -> " + c + " false balls"); check(c == 0, "false deliveries: " + c);
        }
        System.out.println(fails == 0 ? "ALL " + checks + " BOWLING CHECKS PASSED" : fails + " of " + checks + " BOWLING CHECKS FAILED"); if (fails > 0) System.exit(1);
    }
}
