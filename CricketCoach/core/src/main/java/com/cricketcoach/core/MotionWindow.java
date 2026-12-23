package com.cricketcoach.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Cuts the continuous sensor stream into motion windows: it opens when the wrist starts rotating fast,
 * includes a short pre-roll so the backlift or gather is captured, and closes after the rotation settles.
 */
final class MotionWindow {
    private final double startThr, endThr, holdSec, preSec, maxSec;
    private final ArrayDeque<ImuSample> pre = new ArrayDeque<>();
    private ArrayList<ImuSample> win;
    private double belowSince = -1, startT, lastFast;
    private static final double FAST = 7.0; // rad/s: a real swing or arm action is under way

    MotionWindow(double startThr, double endThr, double holdSec, double preSec, double maxSec) {
        this.startThr = startThr; this.endThr = endThr; this.holdSec = holdSec; this.preSec = preSec; this.maxSec = maxSec;
    }

    /** @return a completed window, or null */
    List<ImuSample> push(ImuSample s) {
        double w = s.gyroMag(), t = s.tSec();
        if (win == null) {
            pre.addLast(s);
            while (!pre.isEmpty() && t - pre.peekFirst().tSec() > preSec) pre.removeFirst();
            if (w > startThr) { win = new ArrayList<>(pre); startT = t; belowSince = -1; lastFast = -9; }
            return null;
        }
        win.add(s);
        if (w < endThr) { if (belowSince < 0) belowSince = t; } else belowSince = -1;
        if (w > FAST) lastFast = t;
        // a long continuous motion is cut at maxSec, but never through the middle of a swing
        boolean cut = t - startT > maxSec && (t - lastFast > 0.6 || t - startT > maxSec + 1.5);
        if ((belowSince >= 0 && t - belowSince >= holdSec) || cut) {
            List<ImuSample> out = win; win = null; pre.clear();
            for (ImuSample x : out) if (t - x.tSec() <= preSec) pre.addLast(x);
            return out;
        }
        return null;
    }
    boolean active() { return win != null; }
}
