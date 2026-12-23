package com.cricketcoach.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Streaming detector used by the watch. Feed it every IMU sample; it returns finished balls.
 * BAT and BOWL modes are most accurate; AUTO decides per motion from rotation, run-up and impact.
 */
public final class CricketEngine {
    public enum Mode { BAT, BOWL, AUTO }

    private volatile Config cfg;
    private volatile Mode mode;
    private final String sessionId;
    private final MotionWindow window = new MotionWindow(3.0, 2.0, 0.10, 0.5, 2.4);
    private final ArrayDeque<ImuSample> history = new ArrayDeque<>();
    private final double[] gravity = {0, 0, 9.81};
    private boolean gravityInit;
    private final Orientation orient = new Orientation();
    private long prevNanos = Long.MIN_VALUE;
    private int heartRate;
    private long lastEventNanos = Long.MIN_VALUE;

    // bowling session state for consistency and fatigue
    private final List<Double> armSpeeds = new ArrayList<>();

    /** raw readings behind the last window the engine judged, and whether it counted: for recordings */
    private List<ImuSample> lastRaw = java.util.Collections.emptyList();
    public List<ImuSample> lastRaw() { return lastRaw; }
    /** a fast movement that was judged not to be a ball (null right after a counted one) */
    public boolean lastRejected;

    public int balls, faced, bowled;

    // running while batting
    private final RunTracker runs;
    private Run waiting; private long lastHitNanos = Long.MIN_VALUE, lastBowlNanos = Long.MIN_VALUE; private String lastHitId = "";
    /** a finished run, a few seconds after it ended so that the ball before it is known; null when there is none */
    private final ArrayDeque<Run> done = new ArrayDeque<>();
    public Run pollRun() { return done.pollFirst(); }
    public RunTracker runs() { return runs; }

    public CricketEngine(Config cfg, Mode mode, String sessionId) { this(cfg, mode, sessionId, 1); }
    /** @param stride what earlier runs taught about this player's stride */
    public CricketEngine(Config cfg, Mode mode, String sessionId, double stride) { this.cfg = cfg; this.mode = mode; this.sessionId = sessionId; runs = new RunTracker(cfg.heightM, stride); }
    public void setMode(Mode m) { mode = m; }
    /** new settings or a corrected shot take effect straight away, even in the middle of a session */
    public void setConfig(Config c) { cfg = c; runs.setHeight(c.heightM); }
    public Mode mode() { return mode; }
    public void setHeartRate(int bpm) { heartRate = bpm; }

    public List<BallEvent> push(ImuSample s) {
        List<BallEvent> out = ball(s);
        for (BallEvent e : out) if (e.kind == BallEvent.Kind.BOWL) lastBowlNanos = s.tNanos; else if (e.contact) { lastHitNanos = e.keyNanos; lastHitId = e.id; }
        Run r = mode == Mode.BOWL ? null : runs.push(s);
        if (r != null) { settle(); waiting = r; }
        if (waiting != null && s.tNanos - waiting.endNanos > 4_500_000_000L) settle();
        return out;
    }
    /** the session is over: hand out a run that was still going */
    public void end() { Run r = mode == Mode.BOWL ? null : runs.end(); settle(); waiting = r; settle(); }

    private void settle() {
        Run r = waiting; waiting = null; if (r == null) return;
        if (lastBowlNanos != Long.MIN_VALUE && lastBowlNanos >= r.startNanos) return; // that was a bowler's run-up
        r.sessionId = sessionId; r.timeMs = System.currentTimeMillis() - Math.max(0, prevNanos - r.startNanos) / 1_000_000;
        if (lastHitNanos != Long.MIN_VALUE && r.startNanos > lastHitNanos - 300_000_000L && r.startNanos - lastHitNanos < 4_000_000_000L) r.ballId = lastHitId;
        done.addLast(r);
    }

    private List<BallEvent> ball(ImuSample s) {
        final Config cfg = this.cfg; final Mode mode = this.mode; // one consistent view per sample
        // gravity estimate while the wrist is still
        if (s.gyroMag() < 0.8 && Math.abs(s.accelMag() - 9.81) < 1.2) {
            double k = gravityInit ? 0.05 : 1; gravityInit = true;
            gravity[0] += k * (s.ax - gravity[0]); gravity[1] += k * (s.ay - gravity[1]); gravity[2] += k * (s.az - gravity[2]);
        }
        // keep the watch's orientation through every swing, and express the rotation in world terms
        if (!orient.ready() && gravityInit && s.gyroMag() < 0.8) orient.initFrom(gravity[0], gravity[1], gravity[2]);
        double dt = prevNanos == Long.MIN_VALUE ? 0 : (s.tNanos - prevNanos) / 1e9; prevNanos = s.tNanos;
        orient.update(s.gx, s.gy, s.gz, s.ax, s.ay, s.az, dt);
        if (orient.ready()) { double[] w = orient.toWorld(s.gx, s.gy, s.gz); s.wx = (float) w[0]; s.wy = (float) w[1]; s.wz = (float) w[2]; s.hasWorld = true; }
        history.addLast(s);
        while (s.tSec() - history.peekFirst().tSec() > 7.5) history.removeFirst();
        List<ImuSample> w = window.push(s);
        if (w == null) return java.util.Collections.emptyList();
        // ignore anything starting within minBallGapSec of the previous ball (follow-through, bat tap)
        if (lastEventNanos != Long.MIN_VALUE && w.get(0).tNanos - lastEventNanos < (long) (cfg.minBallGapSec * 1e9)) return java.util.Collections.emptyList();
        lastRejected = false;
        List<ImuSample> runUp = new ArrayList<>();
        double t0 = w.get(0).tSec();
        for (ImuSample h : history) if (h.tSec() < t0 && t0 - h.tSec() <= 3.0) runUp.add(h);

        double tGo = t0; for (ImuSample x : w) if (x.gyroMag() > 3.0) { tGo = x.tSec(); break; }
        double still = stillBefore(tGo);
        List<ImuSample> pre = new ArrayList<>();
        for (ImuSample h : history) if (h.tSec() < t0 && t0 - h.tSec() <= 1.0) pre.add(h);
        BallEvent e = null;
        if (mode == Mode.BAT) e = SwingAnalyzer.analyze(w, pre, gravity, cfg, still);
        else if (mode == Mode.BOWL) e = DeliveryAnalyzer.analyze(w, runUp, gravity, cfg);
        else {
            BallEvent d = DeliveryAnalyzer.analyze(w, runUp, gravity, cfg);
            BallEvent b = SwingAnalyzer.analyze(w, pre, gravity, cfg, still);
            boolean ranIn = d != null && d.runUpSpm > 110;
            if (d != null && (b == null || !b.contact) && (ranIn || d.rotationDeg > 300)) e = d; else e = b;
        }
        lastRaw = new ArrayList<>(); for (ImuSample h : history) if (h.tSec() >= t0 - 3.4) lastRaw.add(h);
        if (e == null) { for (ImuSample x : w) lastRejected |= x.gyroMag() > 8; return java.util.Collections.emptyList(); }
        e.sessionId = sessionId; e.heartRate = heartRate; e.timeMs = System.currentTimeMillis(); e.keyMs = e.timeMs - (e.keyNanos == 0 ? 0 : (s.tNanos - e.keyNanos) / 1_000_000);
        if (e.kind == BallEvent.Kind.BAT) { SwingPath p = SwingPath.of(new ArrayList<>(history), e.keyNanos); if (p != null) e.path = p.encode(); }
        lastEventNanos = w.get(w.size() - 1).tNanos;
        balls++;
        if (e.kind == BallEvent.Kind.BAT) faced++; else { bowled++; finishDelivery(e); }
        List<BallEvent> out = new ArrayList<>(1); out.add(e); return out;
    }

    /** compares each ball with your own balls, never with an invented ideal, and only once there are enough of them */
    private void finishDelivery(BallEvent e) {
        double sp = e.peakOmega; int n = armSpeeds.size();
        if (n >= 4) {
            List<Double> sorted = new ArrayList<>(armSpeeds); java.util.Collections.sort(sorted);
            double med = sorted.get(n / 2); e.usualPct = (sp / med - 1) * 100;
            e.consistency = (int) Math.round(Vec.clamp(100 - 2.5 * Math.abs(e.usualPct), 0, 100));
        }
        armSpeeds.add(sp); n++;
        // tiring: the last six balls against the first six, and only when the drop is bigger than your normal ball-to-ball variation
        if (n >= 12) {
            double[] a = meanVar(armSpeeds.subList(0, 6)), b = meanVar(armSpeeds.subList(n - 6, n));
            double drop = a[0] - b[0], se = Math.sqrt((a[1] + b[1]) / 6);
            if (drop > 3.5 * se && drop > 0.04 * a[0]) e.fatigueDropPct = drop / a[0] * 100;
        }
    }
    private static double[] meanVar(List<Double> v) { double m = 0, q = 0; for (double x : v) m += x / v.size(); for (double x : v) q += (x - m) * (x - m) / (v.size() - 1); return new double[]{m, q}; }

    /**
     * A batter's stance: how long (s) the wrist was held still just before the swing began at tGo.
     * The still spell must end at most 0.8 s before the swing (that gap is the backlift). Standing still,
     * then walking or fiddling, then swinging, is not a stance.
     */
    private double stillBefore(double tGo) {
        double run = 0, last = -1, best = 0;
        for (ImuSample h : history) {
            double t = h.tSec(); if (t >= tGo || tGo - t > 3.3) continue;
            if (h.gyroMag() < 1.0) { if (last >= 0) run += t - last; last = t; if (tGo - t <= 0.8) best = Math.max(best, run); }
            else { run = 0; last = -1; }
        }
        return best;
    }

    public double[] gravity() { return gravity.clone(); }
}
