package com.cricketcoach.core;

import java.util.List;

/** Arrays derived from one motion window, plus the main rotation peak. */
final class Signals {
    final int n;
    final double[] t, w, a;
    final double[][] g, av, gw;
    final boolean world;
    int iPeak, segL, segR;
    double peak, tPeak;
    boolean repaired;

    Signals(List<ImuSample> s, Config cfg) {
        n = s.size(); t = new double[n]; w = new double[n]; a = new double[n]; g = new double[n][]; av = new double[n][]; gw = new double[n][]; boolean wAll = true;
        double t0 = s.get(0).tSec();
        for (int i = 0; i < n; i++) {
            ImuSample x = s.get(i);
            t[i] = x.tSec() - t0; w[i] = x.gyroMag(); a[i] = x.accelMag(); g[i] = new double[]{x.gx, x.gy, x.gz}; av[i] = new double[]{x.ax, x.ay, x.az}; gw[i] = new double[]{x.wx, x.wy, x.wz}; wAll &= x.hasWorld;
        }
        world = wAll && cfg.worldFrame;
        iPeak = 0; for (int i = 1; i < n; i++) if (w[i] > w[iPeak]) iPeak = i;
        double clip = cfg.gyroRangeRad * 0.97;
        double[] pk = PeakRepair.peak(t, w, clip);
        peak = pk[0]; tPeak = pk[1]; repaired = w[iPeak] >= clip;
        double cut = 0.15 * peak;
        segL = iPeak; while (segL > 0 && w[segL - 1] > cut && !(w[segL - 1] > w[segL] && w[segL] < 0.35 * peak)) segL--;
        segR = iPeak; while (segR < n - 1 && w[segR + 1] > cut) segR++;
    }

    double dt(int i) { return i == 0 ? (n > 1 ? t[1] - t[0] : 0.01) : t[i] - t[i - 1]; }

    /** longest hole between readings (s) within +-span seconds of t0 */
    double gap(double t0, double span) { double g = 0; for (int i = 1; i < n; i++) if (t[i] > t0 - span && t[i - 1] < t0 + span) g = Math.max(g, t[i] - t[i - 1]); return g; }
    double hz() { return n > 1 ? (n - 1) / (t[n - 1] - t[0]) : 0; }

    /** the measured speed curve from a to b ms around t0, resampled every 10 ms */
    void curve(BallEvent e, double t0, int a, int b) {
        a = Math.max(a, (int) Math.ceil((t[0] - t0) * 100) * 10); b = Math.min(b, (int) Math.floor((t[n - 1] - t0) * 100) * 10);
        StringBuilder s = new StringBuilder(); int j = 0;
        for (int ms = a; ms <= b; ms += 10) {
            double x = t0 + ms / 1000.0; while (j < n - 2 && t[j + 1] < x) j++;
            double k = Vec.clamp((x - t[j]) / Math.max(1e-6, t[j + 1] - t[j]), 0, 1);
            if (s.length() > 0) s.append(','); s.append(Math.round((w[j] + k * (w[j + 1] - w[j])) * 10));
        }
        e.curve = s.toString(); e.curveFromMs = a; e.curveStepMs = 10;
    }

    /**
     * When would the bat have peaked if the ball had not been there? The ball slows the bat, so for a late swing the true
     * peak never happens and has to be read from how the speed was still building. Fits a parabola to the rise.
     * @return seconds after impact (negative = the peak came first), or NaN when it can't be told
     */
    double peakAroundImpact(int iImp) {
        int end = iImp - 1, top = Math.max(0, end); if (end < 4) return Double.NaN;
        for (int i = end; i >= 0 && t[end] - t[i] < 0.20; i--) if (w[i] > w[top]) top = i;
        double tImp = t[iImp] - 0.5 * dt(iImp); // the ball struck somewhere between the last quiet reading and the first jolted one
        // clearly past its peak before the ball arrived
        if (end - top >= 2 && w[end] < 0.985 * w[top]) {
            if (top > 0 && top < n - 1) { double y0 = w[top - 1], y1 = w[top], y2 = w[top + 1], den = y0 - 2 * y1 + y2; if (den < -1e-9) return t[top] + Vec.clamp(0.5 * (y0 - y2) / den, -1, 1) * (t[top + 1] - t[top - 1]) / 2 - tImp; }
            return t[top] - tImp;
        }
        // still building: fit the log of the speed over the last 70 ms (a swing's speed is close to bell-shaped)
        double s0 = 0, s1 = 0, s2 = 0, s3 = 0, s4 = 0, y0 = 0, y1 = 0, y2 = 0; int m = 0;
        for (int i = end; i >= 0 && t[end] - t[i] <= Math.max(0.07, 5.5 / hz()); i--) { double u = (t[i] - tImp) * 100, y = Math.log(Math.max(0.1, w[i])), q = w[i] * w[i], u2 = u * u; s0 += q; s1 += q * u; s2 += q * u2; s3 += q * u2 * u; s4 += q * u2 * u2; y0 += q * y; y1 += q * u * y; y2 += q * u2 * y; m++; }
        if (m < 4) return Double.NaN;
        double D = s0 * (s2 * s4 - s3 * s3) - s1 * (s1 * s4 - s3 * s2) + s2 * (s1 * s3 - s2 * s2); if (Math.abs(D) < 1e-9) return Double.NaN;
        double c1 = (s0 * (y1 * s4 - s3 * y2) - y0 * (s1 * s4 - s3 * s2) + s2 * (s1 * y2 - y1 * s2)) / D, c2 = (s0 * (s2 * y2 - y1 * s3) - s1 * (s1 * y2 - y1 * s2) + y0 * (s1 * s3 - s2 * s2)) / D;
        if (c2 >= -1e-6) return 0.06; // speed still climbing steeply: very late
        return Vec.clamp(-c1 / (2 * c2) / 100, -0.06, 0.06);
    }

    /** integrated rotation angle, rad, between indices inclusive */
    double angle(int i0, int i1) { double th = 0; for (int i = Math.max(1, i0); i <= i1; i++) th += 0.5 * (w[i] + w[i - 1]) * (t[i] - t[i - 1]); return th; }

    /** mean rotation axis (unit) over [i0, i1], weighted by angular velocity */
    double[] axis(int i0, int i1) {
        double[] s = new double[3];
        for (int i = i0; i <= i1; i++) { double d = dt(i); s[0] += g[i][0] * d; s[1] += g[i][1] * d; s[2] += g[i][2] * d; }
        return Vec.unit(s);
    }

    /** mean rotation axis in the WORLD frame (z = up), weighted by angular velocity */
    double[] axisWorld(int i0, int i1) {
        double[] s = new double[3];
        for (int i = i0; i <= i1; i++) { double d = dt(i); s[0] += gw[i][0] * d; s[1] += gw[i][1] * d; s[2] += gw[i][2] * d; }
        return Vec.unit(s);
    }

    /** sharp accelerometer jolt (m/s^2) that a smooth swing curve cannot explain */
    double spike(int i) { return quadResidual(av, i); }
    /** sharp change in angular velocity: the bat being jolted by the ball (rad/s). Works even when the
     *  accelerometer is saturated by a fast swing. */
    double gyroSpike(int i) { return quadResidual(g, i); }

    /** residual against a local quadratic fit of the neighbours (k = ±2..±5): a smooth swing curve fits a
     *  quadratic almost perfectly; a ball jolting the bat does not */
    private double quadResidual(double[][] v, int i) {
        double S2 = 0, S4 = 0; int cnt = 0; double[] Sy = new double[3], Sky = new double[3];
        for (int k = -5; k <= 5; k++) {
            if (Math.abs(k) < 2) continue; int j = i + k; if (j < 0 || j >= n) return 0;
            double k2 = k * k; S2 += k2; S4 += k2 * k2; cnt++;
            for (int d = 0; d < 3; d++) { Sy[d] += v[j][d]; Sky[d] += k2 * v[j][d]; }
        }
        double den = cnt * S4 - S2 * S2, r2 = 0;
        for (int d = 0; d < 3; d++) { double fit0 = (S4 * Sy[d] - S2 * Sky[d]) / den; double r = v[i][d] - fit0; r2 += r * r; }
        return Math.sqrt(r2);
    }

    int indexAt(double time) { int i = 0; while (i < n - 1 && t[i] < time) i++; return i; }
}
