package com.cricketcoach.core;

/**
 * Fast bowling arms and hard swings can exceed the gyroscope's range, which flattens the top of the
 * angular-velocity curve. This fits a parabola through the unclipped samples on both sides of the
 * flat top and returns the estimated true peak.
 */
final class PeakRepair {
    private PeakRepair() {}

    /** @return {peakValue, peakTimeSec} */
    static double[] peak(double[] t, double[] v, double clipLevel) {
        int n = v.length, iMax = 0;
        for (int i = 1; i < n; i++) if (v[i] > v[iMax]) iMax = i;
        int a = iMax, b = iMax;
        while (a > 0 && v[a - 1] >= clipLevel) a--;
        while (b < n - 1 && v[b + 1] >= clipLevel) b++;
        boolean clipped = v[iMax] >= clipLevel && b - a >= 1;
        if (!clipped) {
            if (iMax > 0 && iMax < n - 1) {
                double y0 = v[iMax - 1], y1 = v[iMax], y2 = v[iMax + 1], den = y0 - 2 * y1 + y2;
                if (Math.abs(den) > 1e-9) {
                    double off = 0.5 * (y0 - y2) / den, dt = (t[iMax + 1] - t[iMax - 1]) / 2;
                    return new double[]{y1 - 0.25 * (y0 - y2) * off, t[iMax] + off * dt};
                }
            }
            return new double[]{v[iMax], t[iMax]};
        }
        // collect up to 3 unclipped samples each side
        int cnt = 0; double[] xs = new double[6], ys = new double[6];
        for (int i = a - 1; i >= 0 && i >= a - 3; i--) { xs[cnt] = t[i]; ys[cnt] = v[i]; cnt++; }
        for (int i = b + 1; i < n && i <= b + 3; i++) { xs[cnt] = t[i]; ys[cnt] = v[i]; cnt++; }
        if (cnt < 3) return new double[]{v[iMax] * 1.05, (t[a] + t[b]) / 2};
        double[] c = fitQuadratic(xs, ys, cnt);
        if (c == null || c[2] >= 0) return new double[]{v[iMax] * 1.05, (t[a] + t[b]) / 2};
        double tp = -c[1] / (2 * c[2]);
        double vp = c[0] + c[1] * tp + c[2] * tp * tp;
        // a clipped peak cannot be lower than the clip level, nor absurdly higher
        vp = Vec.clamp(vp, clipLevel, clipLevel * 1.8);
        return new double[]{vp, Vec.clamp(tp, t[a], t[b])};
    }

    /** least squares y = c0 + c1 x + c2 x^2, with x centred for stability */
    private static double[] fitQuadratic(double[] x, double[] y, int n) {
        double mx = 0; for (int i = 0; i < n; i++) mx += x[i]; mx /= n;
        double s0 = n, s1 = 0, s2 = 0, s3 = 0, s4 = 0, t0 = 0, t1 = 0, t2 = 0;
        for (int i = 0; i < n; i++) {
            double u = x[i] - mx, u2 = u * u;
            s1 += u; s2 += u2; s3 += u2 * u; s4 += u2 * u2; t0 += y[i]; t1 += u * y[i]; t2 += u2 * y[i];
        }
        double[][] m = {{s0, s1, s2, t0}, {s1, s2, s3, t1}, {s2, s3, s4, t2}};
        for (int col = 0; col < 3; col++) {
            int piv = col; for (int r = col + 1; r < 3; r++) if (Math.abs(m[r][col]) > Math.abs(m[piv][col])) piv = r;
            double[] tmp = m[col]; m[col] = m[piv]; m[piv] = tmp;
            if (Math.abs(m[col][col]) < 1e-12) return null;
            for (int r = 0; r < 3; r++) if (r != col) { double f = m[r][col] / m[col][col]; for (int k = col; k < 4; k++) m[r][k] -= f * m[col][k]; }
        }
        double a0 = m[0][3] / m[0][0], a1 = m[1][3] / m[1][1], a2 = m[2][3] / m[2][2];
        // convert back from centred u = x - mx
        return new double[]{a0 - a1 * mx + a2 * mx * mx, a1 - 2 * a2 * mx, a2};
    }
}
