package com.cricketcoach.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The real swing path against a simulated forearm whose true rotation is known, and running against simulated runs of known length. */
public final class MovementTest {
    static int checks, fails; static Random R = new Random(3);
    static void check(boolean ok, String m) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + m); } }

    // ---- the swing path ----
    static void paths() {
        double worst = 0, sum = 0; int n = 0, n2 = 0; double worstOld = 0;
        double[][] axes = {{1, .05, .08}, {1, .1, -.62}, {.2, .15, 1}, {.25, .1, -1}, {1, -.1, .6}, {1, 0, .05}}; double[] peaks = {26, 25, 25, 25.5, 24, 10.5};
        for (int trial = 0; trial < 30; trial++) {
            RealisticTest.Sim s = new RealisticTest.Sim(1000, RealisticTest.randomRot()); s.still(1.5);
            // moved a thousand times a second, read by the watch a hundred or two hundred times
            RealisticTest.shot(s, axes[trial % 6], Math.max(22, peaks[trial % 6]), false, 0, (R.nextDouble() - .5) * 12); s.still(2.5);
            CricketEngine e = new CricketEngine(new Config(), CricketEngine.Mode.BAT, "t"); BallEvent b = null; List<ImuSample> raw = null; int every = trial % 2 == 0 ? 10 : 5; for (int i = 0; i < s.out.size(); i += every) for (BallEvent y : e.push(s.out.get(i))) { b = y; raw = e.lastRaw(); }
            check(b != null && !b.path.isEmpty(), "swing " + trial + " has a path"); if (b == null) continue;
            SwingPath p = SwingPath.decode(b.path); check(p != null && p.fromMs <= -900 && p.fromMs + (p.turn.length - 1) * p.stepMs -0 >= 220, "path covers the swing: " + p.fromMs + " x" + p.turn.length); check(b.path.length() < 720, "small: " + b.path.length());
            double[][] key = s.at(b.keyNanos);
            // heading is unknown by design: turn the truth to the heading that fits best, then every other angle has to be right
            double bestSum = 1e9, bestWorst = 0; for (int deg = 0; deg < 360; deg++) { double h = Math.toRadians(deg); double[][] z = {{Math.cos(h), -Math.sin(h), 0}, {Math.sin(h), Math.cos(h), 0}, {0, 0, 1}}; double u = 0, wst = 0;
                for (int ms = -600; ms <= 240; ms += 40) { double[][] rel = RealisticTest.mm(z, RealisticTest.mm(RealisticTest.mm(s.at(b.keyNanos + ms * 1_000_000L), tr(key)), tr(z))); double d = angle(rel, p.turnAt(ms)); u += d; wst = Math.max(wst, d); } if (u < bestSum) { bestSum = u; bestWorst = wst; } }
            worst = Math.max(worst, bestWorst); sum += bestSum; n += 22; double[] ht = RealisticTest.mv(key, new double[]{1, 0, 0}); check(Math.abs(Math.abs(p.hand[2]) - Math.abs(ht[2])) < .12, "forearm tilt at impact " + p.hand[2] + " / " + ht[2]);
            // the same from the saved recording, the way older balls are done
            SwingPath q = SwingPath.of(Recording.decode(Recording.encode(raw)), BallEvent.fromJson(b.toJson())); check(q != null, "path from a recording"); if (q == null) continue;
            for (int ms = -600; ms <= 240; ms += 40) { double[] u = p.turnAt(ms), v = q.turnAt(ms); double d = 2 * Math.toDegrees(Math.acos(Math.min(1, Math.abs(u[0] * v[0] + u[1] * v[1] + u[2] * v[2] + u[3] * v[3])))); worstOld = Math.max(worstOld, d); n2++; }
            RealisticTest.Sim o = new RealisticTest.Sim(100, RealisticTest.randomRot()); o.still(1.5); RealisticTest.shot(o, axes[(trial + 2) % 6], 14, true, 0, 0); o.still(1); check(SwingPath.of(o.out, b) == null, "another ball's recording is refused");
        }
        System.out.printf("  swing path: %.1f degrees off on average, %.1f at worst; from an old recording within %.1f of it%n", sum / n, worst, worstOld);
        check(sum / n < 3 && worst < 8, "swing path close to the truth"); check(worstOld < 14, "old recordings give the same path");
        check(SwingPath.decode("") == null && SwingPath.decode("AAAA") == null && SwingPath.decode("%%") == null, "damaged paths are refused");
        List<ImuSample> hole = new ArrayList<>(); for (int i = 0; i < 400; i++) if (i < 190 || i > 205) hole.add(new ImuSample(i * 10_000_000L, 0, 0, 9.81f, i > 170 && i < 230 ? 20 : 0, 0, 0)); check(SwingPath.of(hole, 2_100_000_000L) == null, "a hole in the readings gives no path");
    }
    static double[][] tr(double[][] m) { double[][] r = new double[3][3]; for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) r[i][j] = m[j][i]; return r; }
    static double angle(double[][] m, double[] q) { double t = 0; double[][] c = new double[3][]; for (int j = 0; j < 3; j++) c[j] = SwingPath.rotate(q, j == 0 ? 1 : 0, j == 1 ? 1 : 0, j == 2 ? 1 : 0); for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) t += m[i][j] * c[j][i]; return Math.toDegrees(Math.acos(Vec.clamp((t - 1) / 2, -1, 1))); }

    // ---- running ----
    /** moves the simulated wrist the way a runner's moves; returns metres covered */
    static double move(RealisticTest.Sim s, double sec, double c0, double c1, double shake, double arm, double height, double strideK, double turnAt) {
        double ph = R.nextDouble(), dist = 0, T = 0; double[] side = {1, 0, 0}; double k = 1, limp = .9 + R.nextDouble() * .2; double head = 0; double turned = 0;
        while (T < sec) {
            double dt = 1 / s.fs, ramp = Math.min(1, Math.min(T / 0.8 + .55, (sec - T) / 0.6 + .5)), slow = turnAt > 0 && Math.abs(T - turnAt) < .55 ? .75 : 1, f = (c0 + (c1 - c0) * Math.min(1, T / 1.2)) * (.8 + .2 * ramp) * slow;
            double before = ph; ph += f * dt; if ((int) ph != (int) before) k = .85 + R.nextDouble() * .3;
            double x = ph % 1, stance = .58, force = x < stance ? Math.PI / 2 / stance * Math.sin(Math.PI * x / stance) : 0, up = (force - 1) * 9.81 * shake * k * ((int) ph % 2 == 0 ? limp : 2 - limp);
            double w = arm * Math.cos(Math.PI * ph) * slow, yaw = turnAt > 0 && Math.abs(T - turnAt) < .35 ? Math.PI / .7 : 0; turned += yaw * dt; head += yaw * dt;
            double[] ax = {Math.cos(head), Math.sin(head), 0}; double fwd = 3 * shake * Math.sin(2 * Math.PI * ph);
            s.step(new double[]{ax[0] * w + R.nextGaussian() * .4, ax[1] * w + R.nextGaussian() * .4, yaw + R.nextGaussian() * .4}, new double[]{-Math.sin(head) * fwd, Math.cos(head) * fwd, up});
            dist += f * RunTracker.stepLength(f, height) * strideK * dt * Math.min(1, .5 + ramp / 2) * (slow < 1 ? .6 : 1); T += dt;
        }
        return dist;
    }
    static List<Run> track(List<ImuSample> in, CricketEngine.Mode m, List<BallEvent> balls) { CricketEngine e = new CricketEngine(new Config(), m, "t"); List<Run> o = new ArrayList<>(); for (ImuSample x : in) { balls.addAll(e.push(x)); Run r; while ((r = e.pollRun()) != null) o.add(r); } e.end(); Run r; while ((r = e.pollRun()) != null) o.add(r); return o; }

    static void running() {
        int found = 0, tries = 0, extra = 0; double err = 0, serr = 0, bad = 0; int turnsRight = 0, turnTries = 0;
        for (int i = 0; i < 60; i++) {
            RealisticTest.Sim s = new RealisticTest.Sim(i % 3 == 0 ? 200 : 100, RealisticTest.randomRot()); s.still(3); boolean two = i % 3 == 1; double sec = two ? 6.5 : 2.6 + R.nextDouble() * 4, c = 3.0 + R.nextDouble() * 1.0;
            double d = move(s, sec, c * .9, c, .45 + R.nextDouble() * .4, 1.5 + R.nextDouble() * 4, 1.75, 1, two ? 3.2 : 0); s.still(6); List<BallEvent> b = new ArrayList<>(); List<Run> r = track(s.out, CricketEngine.Mode.BAT, b); tries++;
            if (r.size() == 1) { found++; Run x = r.get(0); err += Math.abs(x.distanceM / d - 1); bad = Math.max(bad, Math.abs(x.distanceM / d - 1)); serr += Math.abs(x.durationMs / 1000.0 - sec); if (two) { turnTries++; if (x.turns == 1) turnsRight++; } else check(x.turns == 0, "no turn in a straight run: " + x.turns); } else extra += Math.max(0, r.size() - 1);
            check(b.isEmpty(), "running is not a ball");
        }
        System.out.printf("  running: %d of %d found, %d split; distance off by %.0f%% on average (%.0f%% worst), length by %.1f s, turns right in %d of %d%n", found, tries, extra, 100 * err / found, 100 * bad, serr / found, turnsRight, turnTries);
        check(found >= tries - 1, "runs found"); check(err / found < .15, "distance"); check(turnsRight >= turnTries - 2, "turns");
        // things that are not running
        int wrong = 0;
        for (int i = 0; i < 40; i++) {
            RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2);
            move(s, 14, 1.7 + R.nextDouble() * .4, 1.8 + R.nextDouble() * .4, .12 + R.nextDouble() * .1, 1.5 + R.nextDouble() * 1.5, 1.75, 1, 0); s.still(1); // walking
            for (int k = 0; k < 3; k++) { for (int j = 0; j < 45; j++) s.step(new double[]{1.5 * Math.sin(2 * Math.PI * j / 45), 0, 0}, new double[]{0, 0, j % 45 == 40 ? 18 : 2 * Math.sin(2 * Math.PI * j / 45)}); } s.still(1); // tapping the bat
            for (int k = 0; k < 3; k++) { RealisticTest.shot(s, new double[]{1, R.nextGaussian() * .3, R.nextGaussian() * .8}, 14 + R.nextDouble() * 13, true, 0, 3); s.still(2 + R.nextDouble() * 2); }
            for (int j = 0; j < 500; j++) { double t = j / 100.0; s.step(new double[]{3 * Math.sin(t * 5 + 2 * Math.sin(t)), 2 * Math.cos(t * 3.3), 2 * Math.sin(t * 2.1)}, new double[]{4 * R.nextGaussian(), 2 * Math.sin(t * 6), 3 * Math.sin(t * 4.4 + Math.sin(3 * t))}); } s.still(3); // fiddling
            wrong += track(s.out, CricketEngine.Mode.BAT, new ArrayList<>()).size();
        }
        System.out.printf("  walking, tapping, shots and fiddling: %d false runs in 40 minutes' worth of trials%n", wrong); check(wrong == 0, "not running");
        // hit it and run two: one ball, one run, joined together
        int linked = 0, balls = 0; for (int i = 0; i < 20; i++) { RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2); RealisticTest.shot(s, new double[]{1, .1, -.6}, 24, true, 0, 3); s.out.subList((int) (s.out.size() - 25), s.out.size()).clear(); s.t = s.out.get(s.out.size() - 1).tNanos / 1e9 + .01;
            s.trim(); move(s, 6.6, 3.1, 3.6, .6, 3, 1.75, 1, 3.3); s.still(6); List<BallEvent> b = new ArrayList<>(); List<Run> r = track(s.out, CricketEngine.Mode.BAT, b); balls += b.size(); if (b.size() == 1 && r.size() == 1 && r.get(0).ballId.equals(b.get(0).id) && r.get(0).runs() == 2) linked++; }
        System.out.printf("  hit and run two: %d of 20 read as one ball and two runs (%d balls)%n", linked, balls); check(balls == 20 && linked >= 17, "hit and run");
        // the watch's GPS: used when good, ignored when poor, and it settles what the step estimate can't know
        for (double kd : new double[]{.85, 1.0, 1.2}) { double st = 1; double lastErr = 0; for (int i = 0; i < 12; i++) {
            RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2); double t0 = s.t; double d = move(s, 8, 3.1, 3.5, .6, 3, 1.75, kd, 0); double v = d / 8; s.still(5); CricketEngine e = new CricketEngine(new Config(), CricketEngine.Mode.BAT, "t", st); double nextFix = 0; Run got = null; boolean gps = i < 11;
            for (ImuSample x : s.out) { e.push(x); if (gps && x.tSec() >= nextFix) { double q = x.tSec() - .4 - t0; e.runs().fix(x.tNanos, q > 0 && q < 8 ? v * (q < 1 ? q : 1) * 1.05 + R.nextGaussian() * .2 : .1, .5, 5); nextFix++; } Run r = e.pollRun(); if (r != null) got = r; }
            check(got != null, "run with GPS"); if (got == null) continue; check(got.gps == gps, "gps used " + got.gps); lastErr = Math.abs(got.distanceM / d - 1); if (gps) check(lastErr < .16, "GPS distance " + got.distanceM + " of " + d); st = e.runs().stride(); }
            System.out.printf("  stride %.2f of the textbook one: learned %.2f, then %.0f%% off without GPS%n", kd, st, 100 * lastErr); check(lastErr < .15, "learned stride"); }
        { RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2); move(s, 5, 3, 3.2, .5, 3, 1.75, 1, 0); s.still(5); CricketEngine e = new CricketEngine(new Config(), CricketEngine.Mode.BAT, "t"); int k = 0; List<Run> o = new ArrayList<>(); for (ImuSample x : s.out) { e.push(x); if (x.tSec() >= k) { e.runs().fix(x.tNanos, .2, .4, 4); k++; } Run r = e.pollRun(); if (r != null) o.add(r); } check(o.isEmpty(), "GPS says standing still: not a run"); }
        // a bowler's run-up in "bat and bowl" is not a batter's run, and nothing is tracked while bowling
        Run x = new Run(); x.ballId = "b\"1".replace("\"", ""); x.turns = 2; x.distanceM = 53.04; x.gps = true; x.timeMs = 1_770_000_000_123L; Run y = Run.fromJson(x.toJson()); check(y.runs() == 3 && y.distanceM == 53.04 && y.gps && y.timeMs == x.timeMs && y.id.equals(x.id), "run survives the trip to the phone");
        RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2); move(s, 5, 3, 3.2, .5, 3, 1.75, 1, 0); s.still(5); check(track(s.out, CricketEngine.Mode.BOWL, new ArrayList<>()).isEmpty(), "nothing tracked while bowling");
        RealisticTest.Sim g = new RealisticTest.Sim(100, RealisticTest.randomRot()); g.still(2); move(g, 5, 3, 3.2, .5, 3, 1.75, 1, 0); check(track(g.out, CricketEngine.Mode.BAT, new ArrayList<>()).size() == 1, "session ended in the middle of a run");
    }

    public static void main(String[] a) {
        paths(); running();
        System.out.println(fails == 0 ? "ALL " + checks + " MOVEMENT CHECKS PASSED" : fails + " of " + checks + " MOVEMENT CHECKS FAILED"); if (fails > 0) System.exit(1);
    }
}
