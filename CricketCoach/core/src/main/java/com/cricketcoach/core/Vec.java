package com.cricketcoach.core;

final class Vec {
    private Vec() {}
    static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    static double norm(double[] a) { return Math.sqrt(dot(a, a)); }
    static double[] unit(double[] a) { double n = norm(a); return n < 1e-9 ? new double[]{0, 0, 1} : new double[]{a[0] / n, a[1] / n, a[2] / n}; }
    static double[] cross(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }
    static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }
}
