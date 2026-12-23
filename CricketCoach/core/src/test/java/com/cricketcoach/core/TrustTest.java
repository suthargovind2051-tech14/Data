package com.cricketcoach.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The numbers must be right when shown, and absent when they can't be: timing, shot certainty, curves, sensor holes, recordings. */
public final class TrustTest {
    static int checks, fails;
    static void check(boolean ok, String m) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + m); } }
    static final double[][] AX = {{1, .05, .08}, {1, .1, -.62}, {.2, .15, 1}, {.25, .1, -1}, {1, -.1, .6}, {1, 0, .05}};
    static final BallEvent.Shot[] TRUE = {BallEvent.Shot.STRAIGHT_DRIVE, BallEvent.Shot.COVER_DRIVE, BallEvent.Shot.PULL, BallEvent.Shot.CUT, BallEvent.Shot.FLICK, BallEvent.Shot.DEFENCE};

    public static void main(String[] args) {
        Random r = new Random(11);
        for (int fs : new int[]{100, 150, 200}) {
            double err = 0; int n = 0, sure = 0, sureWrong = 0, clear = 0, clearRight = 0, flips = 0;
            for (int k = 0; k < 400; k++) {
                int i = r.nextInt(6); double[] ax = AX[i].clone(); if (i != 2 && i != 3) ax[2] += r.nextGaussian() * .12;
                double pk = i == 5 ? 9 + r.nextDouble() * 4 : 18 + r.nextDouble() * 14, imp = (r.nextDouble() - .5) * 80;
                RealisticTest.Sim s = new RealisticTest.Sim(fs, RealisticTest.randomRot()); s.still(1.2); RealisticTest.shot(s, ax, pk, true, imp, (r.nextDouble() - .5) * 12); s.still(2);
                Config c = new Config(); c.shotModel = new ShotModel(); List<BallEvent> ev = RealisticTest.run(s.out, c, CricketEngine.Mode.BAT);
                if (ev.isEmpty() || !ev.get(0).contact) continue; BallEvent b = ev.get(0);
                err += Math.abs(b.peakVsImpactMs - imp); n++;
                if (Math.abs(imp) < 8 || Math.abs(imp) > 25) { clear++; BallEvent.Timing t = Math.abs(imp) < 8 ? BallEvent.Timing.ON_TIME : imp < 0 ? BallEvent.Timing.EARLY : BallEvent.Timing.LATE;
                    if (t == b.timing()) clearRight++; else if (t != BallEvent.Timing.ON_TIME && b.timing() != BallEvent.Timing.ON_TIME) flips++; }
                if (!b.needsCheck()) { sure++; if (b.shot != TRUE[i]) sureWrong++; }
                double[] cv = b.curveValues(); double top = 0; for (double v : cv) top = Math.max(top, v);
                if (k % 20 == 0) { check(cv.length > 40 && b.curveFromMs < -200, "curve covers the swing: " + cv.length + " from " + b.curveFromMs); check(top > b.peakOmega * 0.93 && top < b.peakOmega * 1.25 + 5, "curve is the measured one: top " + top + " vs " + b.peakOmega); }
            }
            System.out.printf("  %d Hz: timing off by %.1f ms on average, early/on time/late right on %d of %d; shot type wrong on %d of %d it was sure about%n", fs, err / n, clearRight, clear, sureWrong, sure);
            check(err / n < 7, fs + " Hz timing error " + err / n); check(clearRight >= clear * 0.95, "timing verdicts " + clearRight + "/" + clear); check(flips == 0, "early called late " + flips); check(sureWrong <= sure * 0.03, "sure but wrong " + sureWrong + "/" + sure);
        }
        // a hole in the sensor stream at impact: no timing is better than a wrong timing
        { RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(1.2); RealisticTest.shot(s, AX[1], 25, true, 0, 2); s.still(2); List<ImuSample> cut = new ArrayList<>(); double tI = 1.2 + 0.9 + 0.55;
          for (ImuSample x : s.out) if (x.tSec() < tI - 0.075 || x.tSec() > tI - 0.02) cut.add(x);
          Config c = new Config(); c.shotModel = new ShotModel(); List<BallEvent> ev = RealisticTest.run(cut, c, CricketEngine.Mode.BAT);
          check(ev.isEmpty() || !ev.get(0).contact || ev.get(0).timing() == BallEvent.Timing.UNKNOWN, "a sensor hole must not produce a timing verdict"); }
        // sensors ticking at different moments are lined up
        { Fuser f = new Fuser(); List<ImuSample> out = new ArrayList<>(); double worst = 0;
          for (int i = 0; i < 400; i++) { long ta = i * 10_000_000L, tg = ta + 7_000_000L; out.addAll(f.accel(ta, (float) Math.sin(ta / 1e9 * 20) * 50, 0, 9.8f)); out.addAll(f.gyro(tg, 1, 2, 3)); if (i == 200) out.addAll(f.accel(ta - 5, 999, 0, 0)); }
          for (ImuSample x : out) worst = Math.max(worst, Math.abs(x.ax - Math.sin(x.tNanos / 1e9 * 20) * 50));
          check(out.size() >= 398, "fused " + out.size()); check(worst < 0.4, "aligned within " + worst); boolean up = true; for (int i = 1; i < out.size(); i++) up &= out.get(i).tNanos > out.get(i - 1).tNanos; check(up, "in order");
          Fuser g = new Fuser(); int m = g.accel(0, 0, 0, 9.8f).size(); for (int i = 1; i < 100; i++) m += g.gyro(i * 10_000_000L, 1, 1, 1).size(); check(m > 90, "a stalled accelerometer must not stop detection: " + m); }
        // a recording replays to the same ball
        { RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(4); RealisticTest.shot(s, AX[1], 25, true, 12, 2); s.still(2); Config c = new Config(); c.shotModel = new ShotModel();
          CricketEngine e = new CricketEngine(c, CricketEngine.Mode.BAT, "t"); BallEvent b = null; String rec = null; for (ImuSample x : s.out) for (BallEvent q : e.push(x)) { b = q; rec = Recording.encode(e.lastRaw()); }
          List<ImuSample> back = Recording.decode(rec); for (int i = 0; i < 60; i++) { ImuSample z = back.get(back.size() - 1); back.add(new ImuSample(z.tNanos + 10_000_000L, z.ax, z.ay, z.az, 0, 0, 0)); }
          List<BallEvent> again = RealisticTest.run(back, c, CricketEngine.Mode.BAT);
          check(again.size() == 1 && again.get(0).shot == b.shot && Math.abs(again.get(0).batSpeedKmh - b.batSpeedKmh) < 0.5 && Math.abs(again.get(0).peakVsImpactMs - b.peakVsImpactMs) < 1.5, "a recording replays to the same ball"); check(rec.length() < 24000, "recording size " + rec.length());
          BallEvent j = BallEvent.fromJson(b.toJson()); check(j.curve.equals(b.curve) && j.autoShot == b.autoShot && j.timing() == b.timing() && Math.abs(j.shotSure - b.shotSure) < .001, "trust data survives the trip to the phone"); }
        // lessons: an unusual technique is learned, a stray swing isn't
        { ShotTeacher t = new ShotTeacher(new ShotModel()); double[] mine = {-0.35, -0.75, -0.95, 0.9, 0.3}; Random q = new Random(4); // everything played squarer than the textbook
          check(t.model().classify(-0.35, 25) != BallEvent.Shot.STRAIGHT_DRIVE, "starts wrong for this player");
          for (int i = 0; i < 5; i++) { check(t.shot() == ShotTeacher.ORDER[i], "order"); int n = 0; ShotTeacher.Result res = null;
            while (n < 5) { if (n == 3) check(t.add(mine[i] > 0 ? -0.6 : 0.6, 25, false) == ShotTeacher.Result.DIFFERENT, "a stray swing isn't learned"); res = t.add(mine[i] + q.nextGaussian() * .04, 24, true); n++; }
            check(res == (i == 4 ? ShotTeacher.Result.FINISHED : ShotTeacher.Result.SHOT_DONE), "shot done " + res); }
          int ok = 0; for (int k = 0; k < 500; k++) { int i = q.nextInt(5); double pl = mine[i] + q.nextGaussian() * .05; if (t.model().classify(pl, 24) == ShotTeacher.ORDER[i] || t.model().sureness(pl, 24) < .7) ok++; } check(ok > 485, "after the lesson " + ok + "/500 right or asked");
          check(t.learned() == 5 && t.tooClose() != null, "cover drive and cut are close for this player"); check(ShotModel.load(t.model().save()).learnedShots() == 5, "lesson is kept");
          ShotTeacher u = new ShotTeacher(new ShotModel()); u.add(.9, 20, false); u.add(.85, 20, false); u.add(0, 20, false); u.add(.05, 20, false); check(u.count() == 2, "started on the wrong shot: begins again"); u.skip(); check(u.learned() == 0 && u.shot() == BallEvent.Shot.COVER_DRIVE, "skip"); }
        // tiredness is only claimed when it is real
        { int falseTired = 0, found = 0; for (int k = 0; k < 40; k++) for (boolean tired : new boolean[]{false, true}) { CricketEngine e = new CricketEngine(BowlingTest.cfg(false), CricketEngine.Mode.BOWL, "t"); RealisticTest.Sim s = new RealisticTest.Sim(100, RealisticTest.randomRot()); s.still(2); double last = 0; Random q = new Random(k);
            for (int b = 0; b < 18; b++) { BowlingTest.run(s, 2.4, 2.8, 4, 13, q); BowlingTest.action(s, false, 26 * (1 + q.nextGaussian() * .03) * (tired && b >= 12 ? 0.88 : 1)); s.still(4); }
            for (ImuSample x : s.out) for (BallEvent b : e.push(x)) last = b.fatigueDropPct; if (tired && last > 0) found++; if (!tired && last > 0) falseTired++; }
          System.out.println("  tiredness found " + found + " of 40, claimed wrongly " + falseTired + " of 40"); check(found >= 38, "tired found " + found); check(falseTired <= 2, "false tired " + falseTired); }
        System.out.println(fails == 0 ? "ALL " + checks + " TRUST CHECKS PASSED" : fails + " of " + checks + " TRUST CHECKS FAILED"); if (fails > 0) System.exit(1);
    }
}
