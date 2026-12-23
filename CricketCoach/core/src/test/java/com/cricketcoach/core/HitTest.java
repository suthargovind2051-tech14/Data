package com.cricketcoach.core;

import java.util.List;
import java.util.Random;

/** Hits must read as hits however hard the swing, misses as misses, with the shot classifier the watch really uses. */
public final class HitTest {
    static int checks, fails;
    static void check(boolean ok, String m) { checks++; if (!ok) { fails++; System.out.println("  FAIL " + m); } }

    public static void main(String[] args) {
        Random r = new Random(5);
        for (int fs : new int[]{100, 150, 200}) for (double pk : new double[]{15, 19, 24, 28, 32}) {
            int lost = 0, ghost = 0, n = 40; double err = 0;
            for (int k = 0; k < n; k++) {
                double imp = (r.nextDouble() - .5) * 30, z = (r.nextDouble() - .5) * 2;
                Config c = new Config(); c.rightHandedBatter = false; c.watchOnLeftWrist = false; c.shotModel = new ShotModel();
                for (boolean hit : new boolean[]{true, false}) {
                    RealisticTest.Sim s = new RealisticTest.Sim(fs, RealisticTest.randomRot()); s.still(1.2);
                    RealisticTest.shot(s, new double[]{1, .05, z}, pk, hit, imp, (r.nextDouble() - .5) * 12); s.still(2);
                    List<BallEvent> ev = RealisticTest.run(s.out, c, CricketEngine.Mode.BAT);
                    boolean contact = !ev.isEmpty() && ev.get(0).contact;
                    if (hit && !contact) lost++; if (!hit && contact) ghost++;
                    if (hit && contact) err += Math.abs(ev.get(0).peakVsImpactMs - imp) / n;
                }
            }
            check(lost <= 1, fs + " Hz, swing " + pk + ": " + lost + " of " + n + " hits read as misses");
            check(ghost == 0, fs + " Hz, swing " + pk + ": " + ghost + " of " + n + " misses read as hits");
            check(err < 20, String.format("%d Hz, swing %.0f: timing off by %.0f ms", fs, pk, err));
        }
        System.out.println(fails == 0 ? "ALL " + checks + " HIT CHECKS PASSED" : fails + " of " + checks + " HIT CHECKS FAILED"); if (fails > 0) System.exit(1);
    }
}
