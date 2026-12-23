package com.cricketcoach.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Simulated-sensor test bench. Run: java com.cricketcoach.core.EngineTest */
public final class EngineTest {
    static final double G = 9.81;
    static int fails = 0, checks = 0;
    static final Random R = new Random(42);

    static void check(boolean ok, String msg) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + msg); } }

    /** stream builder at a fixed rate */
    static final class Stream {
        final double fs; final double[] grav; final double range; double t = 0; final List<ImuSample> out = new ArrayList<>();
        Stream(double fs, double[] grav, double range) { this.fs = fs; this.grav = grav; this.range = range; }
        void add(double[] w, double[] extraA) {
            double gx = clip(w[0] + R.nextGaussian() * 0.06), gy = clip(w[1] + R.nextGaussian() * 0.06), gz = clip(w[2] + R.nextGaussian() * 0.06);
            double ax = grav[0] + extraA[0] + R.nextGaussian() * 0.25, ay = grav[1] + extraA[1] + R.nextGaussian() * 0.25, az = grav[2] + extraA[2] + R.nextGaussian() * 0.25;
            out.add(new ImuSample((long) (t * 1e9), (float) ax, (float) ay, (float) az, (float) gx, (float) gy, (float) gz));
            t += 1 / fs;
        }
        double clip(double v) { return Math.max(-range, Math.min(range, v)); }
        void still(double sec) { int n = (int) (sec * fs); for (int i = 0; i < n; i++) add(new double[3], new double[3]); }
    }

    /** a batting swing: backlift (reverse rotation), downswing peak, optional impact */
    static void swing(Stream s, double[] axis, double peak, boolean contact, double impactOffsetMs, double impactAmp) {
        double[] a = Vec.unit(axis);
        double dur = 1.0, tp = 0.55, tImp = tp - impactOffsetMs / 1000.0; int n = (int) (dur * s.fs);
        boolean hit = false;
        for (int i = 0; i < n; i++) {
            double tt = i / s.fs;
            double back = -5.5 * Math.exp(-Math.pow((tt - 0.18) / 0.08, 2));
            double down = peak * Math.exp(-Math.pow((tt - tp) / (tt < tp ? 0.085 : 0.11), 2));
            double w = back + down;
            double[] extra = {a[1] * w * w * 0.08, -a[0] * w * w * 0.08, 0};
            if (contact && !hit && tt >= tImp) { hit = true; extra[2] += impactAmp; extra[0] += impactAmp * 0.4; }
            else if (contact && hit && tt - tImp < 0.04) { double k = (tt - tImp) * s.fs; extra[2] += -impactAmp * 0.55 * Math.pow(0.5, k - 1); }
            s.add(new double[]{a[0] * w, a[1] * w, a[2] * w}, extra);
        }
    }

    /** a bowling run-up (arm swinging, foot strikes) then a full-arm delivery */
    static void delivery(Stream s, double[] axis, double peak, double runSec) {
        int nr = (int) (runSec * s.fs);
        for (int i = 0; i < nr; i++) {
            double tt = i / s.fs, arm = 4.2 * Math.sin(2 * Math.PI * 1.4 * tt);
            double step = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 2.8 * tt)), 12) * 16;
            s.add(new double[]{arm, 0, 0}, new double[]{0, 0, step});
        }
        double[] a = Vec.unit(axis); double dur = 0.9, tp = 0.42;
        for (int i = 0; i < (int) (dur * s.fs); i++) {
            double tt = i / s.fs, w = peak * Math.exp(-Math.pow((tt - tp) / 0.13, 2));
            s.add(new double[]{a[0] * w, a[1] * w, a[2] * w}, new double[]{0, 0, 0});
        }
    }

    static List<BallEvent> run(Stream s, CricketEngine.Mode m, Config cfg) {
        CricketEngine e = new CricketEngine(cfg, m, "test"); List<BallEvent> all = new ArrayList<>();
        for (ImuSample x : s.out) all.addAll(e.push(x));
        return all;
    }

    public static void main(String[] args) {
        Config cfg = new Config();
        double[] grav = {0, -G, 0};
        double[] gu = {0, -1, 0};
        double range = cfg.gyroRangeRad;
        for (double fs : new double[]{100, 200}) {
            System.out.println("== sample rate " + fs + " Hz ==");
            // --- batting session: 6 shots + a miss + bat taps between balls ---
            Stream s = new Stream(fs, grav, range); s.still(1.0);
            Object[][] plan = {
                {"cover", new double[]{0, 0.47, 0.88}, 26.0, true, -8.0},
                {"straight", new double[]{0, 0.1, 1}, 27.0, true, 0.0},
                {"pull", new double[]{0.25, -1, 0.1}, 25.0, true, 40.0},
                {"cut", new double[]{0.25, 1, 0.1}, 25.5, true, -20.0},
                {"defence", new double[]{0, 0.05, 1}, 10.5, true, 5.0},
                {"flick", new double[]{0, -0.5, 0.86}, 24.0, true, 10.0},
                {"miss", new double[]{0, 0.47, 0.88}, 24.0, false, 0.0},
            };
            for (Object[] p : plan) {
                swing(s, (double[]) p[1], (Double) p[2], (Boolean) p[3], (Double) p[4], 48);
                s.still(0.8);
                // bat tap / adjustment: small slow rotation, must be ignored
                for (int i = 0; i < (int) (0.4 * fs); i++) { double w = 2.6 * Math.sin(Math.PI * i / (0.4 * fs)); s.add(new double[]{0, 0, w}, new double[3]); }
                s.still(2.0);
            }
            List<BallEvent> ev = run(s, CricketEngine.Mode.BAT, cfg);
            check(ev.size() == plan.length, "batting: expected " + plan.length + " balls, got " + ev.size());
            String[] expect = {"COVER_DRIVE", "STRAIGHT_DRIVE", "PULL", "CUT", "DEFENCE", "FLICK", "COVER_DRIVE"};
            for (int i = 0; i < Math.min(ev.size(), plan.length); i++) {
                BallEvent b = ev.get(i); Object[] p = plan[i];
                check(b.backliftDeg > 25 && b.backliftDeg < 70, p[0] + ": backlift " + b.backliftDeg);
                System.out.printf("  %-8s -> %-14s contact=%-5s bat=%5.1f km/h peakVsImpact=%6.1f ms timing=%3d power=%3d backlift=%5.1f° dir=%6.1f° runs=%d%n",
                        p[0], b.shot, b.contact, b.batSpeedKmh, b.peakVsImpactMs, b.timingScore, b.power, b.backliftDeg, b.directionDeg, b.projectedRuns);
                check(b.shot.name().equals(expect[i]), p[0] + ": shot " + b.shot + " != " + expect[i]);
                check(b.contact == (Boolean) p[3], p[0] + ": contact " + b.contact);
                double expKmh = (Double) p[2] * cfg.batLeverM * 3.6;
                check(Math.abs(b.batSpeedKmh - expKmh) / expKmh < 0.06, p[0] + String.format(": bat speed %.1f vs %.1f", b.batSpeedKmh, expKmh));
                if ((Boolean) p[3]) check(Math.abs(b.peakVsImpactMs - (Double) p[4]) <= 1000 / fs + 6, p[0] + String.format(": peak-vs-impact %.1f vs %.1f", b.peakVsImpactMs, (Double) p[4]));
            }

            // --- bowling session: 6 deliveries, incl. two that clip the gyro range ---
            Stream b = new Stream(fs, grav, range); b.still(1.5);
            double[] peaks = {28, 30, 33, 37, 40, 27};
            for (double pk : peaks) { delivery(b, new double[]{1, 0.18, 0.05}, pk, 2.4); b.still(6); }
            List<BallEvent> dv = run(b, CricketEngine.Mode.BOWL, cfg);
            check(dv.size() == peaks.length, "bowling: expected " + peaks.length + " deliveries, got " + dv.size());
            for (int i = 0; i < Math.min(dv.size(), peaks.length); i++) {
                BallEvent d = dv.get(i);
                System.out.printf("  delivery peak %4.1f -> est %5.1f rad/s%s arm %4.1f m/s pace %5.1f km/h rot %5.0f° tilt %4.1f° release %.2f m run-up %3.0f spm consist %3d fatigue %4.1f%%%n",
                        peaks[i], d.peakOmega, d.peakRepaired ? " (repaired)" : "", d.armSpeedMs, d.paceKmh, d.rotationDeg, d.armTiltDeg, d.releaseHeightM, d.runUpSpm, d.consistency, d.fatigueDropPct);
                check(Math.abs(d.peakOmega - peaks[i]) / peaks[i] < 0.08, String.format("delivery %d: peak %.1f vs %.1f", i, d.peakOmega, peaks[i]));
                check(d.runUpSpm > 140 && d.runUpSpm < 200, "delivery " + i + ": run-up cadence " + d.runUpSpm);
            }
            check(dv.size() == 6 && dv.get(5).fatigueDropPct == 0 && Double.isNaN(dv.get(1).usualPct) && dv.get(5).usualPct < 0, "six balls are too few to claim tiredness, and the slow last one is below usual");

            // --- AUTO mode on a mixed stream ---
            Stream m = new Stream(fs, grav, range); m.still(1);
            swing(m, new double[]{0, 0.47, 0.88}, 26, true, 0, 48); m.still(3);
            delivery(m, new double[]{1, 0.18, 0.05}, 31, 2.4); m.still(4);
            swing(m, new double[]{0.25, -1, 0.1}, 25, true, 10, 48); m.still(3);
            List<BallEvent> au = run(m, CricketEngine.Mode.AUTO, cfg);
            check(au.size() == 3 && au.get(0).kind == BallEvent.Kind.BAT && au.get(1).kind == BallEvent.Kind.BOWL && au.get(2).kind == BallEvent.Kind.BAT, "auto mode kinds: " + kinds(au));

            // --- negatives: walking, arm waving, clapping, a throw-down without full rotation ---
            Stream n = new Stream(fs, grav, range);
            for (int i = 0; i < (int) (20 * fs); i++) { double tt = i / fs; n.add(new double[]{3.5 * Math.sin(2 * Math.PI * 0.9 * tt), 0, 0}, new double[]{0, 0, Math.pow(Math.max(0, Math.sin(2 * Math.PI * 1.8 * tt)), 10) * 6}); }
            for (int k = 0; k < 4; k++) { for (int i = 0; i < (int) (0.25 * fs); i++) n.add(new double[]{0, 0, 6.5 * Math.sin(Math.PI * i / (0.25 * fs))}, new double[3]); n.still(1); }
            check(run(n, CricketEngine.Mode.BAT, cfg).isEmpty(), "walking/waving must not count as shots in BAT mode");
            check(run(n, CricketEngine.Mode.BOWL, cfg).isEmpty(), "walking/waving must not count as deliveries");
        }
        // JSON round trip
        BallEvent e = new BallEvent(); e.shot = BallEvent.Shot.PULL; e.batSpeedKmh = 104.25; e.contact = true; e.length = BallEvent.Length.GOOD;
        BallEvent r = BallEvent.fromJson(e.toJson());
        check(r.shot == BallEvent.Shot.PULL && Math.abs(r.batSpeedKmh - 104.25) < 1e-6 && r.contact && r.length == BallEvent.Length.GOOD && Double.isNaN(r.peakVsImpactMs), "json round trip");
        System.out.println(fails == 0 ? "ALL " + checks + " CHECKS PASSED" : fails + " of " + checks + " CHECKS FAILED");
        if (fails > 0) System.exit(1);
    }
    static String kinds(List<BallEvent> l) { StringBuilder b = new StringBuilder(); for (BallEvent e : l) b.append(e.kind).append(' '); return b.toString(); }
}
