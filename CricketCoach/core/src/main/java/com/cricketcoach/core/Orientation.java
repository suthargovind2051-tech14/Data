package com.cricketcoach.core;

/**
 * Tracks which way the watch is pointing, so every rotation can be judged in the real world
 * (up/down vs horizontal) no matter how the wrist turns during a shot.
 *
 * Gyroscope integration (accurate over a 1-second swing) plus a gentle accelerometer correction
 * whenever the wrist is still. The magnetometer is deliberately not used: steel net poles and
 * bowling machines bend the magnetic field, which would corrupt the reading.
 */
public final class Orientation {
    // quaternion body -> world, world z = up
    private double qw = 1, qx, qy, qz;
    private boolean init;

    public boolean ready() { return init; }

    /** align world-up with the accelerometer's rest reading (which points up) */
    public void initFrom(double ax, double ay, double az) {
        double n = Math.sqrt(ax * ax + ay * ay + az * az); if (n < 1e-6) return;
        double ux = ax / n, uy = ay / n, uz = az / n;
        // rotation taking body vector u to world z: axis = u x z, angle = acos(u.z)
        double cx = uy, cy = -ux, cz = 0, dot = uz;
        if (dot < -0.9999) { qw = 0; qx = 1; qy = 0; qz = 0; }
        else { double s = Math.sqrt((1 + dot) * 2); qw = s / 2; qx = cx / s; qy = cy / s; qz = cz / s; }
        norm(); init = true;
    }

    /** one sample: gyro rad/s and accel m/s^2 in the watch frame */
    public void update(double gx, double gy, double gz, double ax, double ay, double az, double dt) {
        if (!init || dt <= 0 || dt > 0.1) return;
        double an = Math.sqrt(ax * ax + ay * ay + az * az), wn = Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (Math.abs(an - 9.81) < 0.8 && wn < 1.0) {
            // predicted up in body frame
            double[] v = toBody(0, 0, 1);
            double ux = ax / an, uy = ay / an, uz = az / an;
            // far off (e.g. after a long gap): snap back to the measured up direction
            if (ux * v[0] + uy * v[1] + uz * v[2] < Math.cos(Math.toRadians(20))) { initFrom(ax, ay, az); return; }
            double ex = uy * v[2] - uz * v[1], ey = uz * v[0] - ux * v[2], ez = ux * v[1] - uy * v[0];
            double k = 2.0;
            gx += k * ex; gy += k * ey; gz += k * ez;
        }
        double hx = gx * dt / 2, hy = gy * dt / 2, hz = gz * dt / 2;
        double nw = qw - qx * hx - qy * hy - qz * hz;
        double nx = qx + qw * hx + qy * hz - qz * hy;
        double ny = qy + qw * hy - qx * hz + qz * hx;
        double nz = qz + qw * hz + qx * hy - qy * hx;
        qw = nw; qx = nx; qy = ny; qz = nz; norm();
    }

    /** rotate a watch-frame vector into the world frame */
    public double[] toWorld(double x, double y, double z) {
        // v' = q v q*
        double tx = 2 * (qy * z - qz * y), ty = 2 * (qz * x - qx * z), tz = 2 * (qx * y - qy * x);
        return new double[]{x + qw * tx + (qy * tz - qz * ty), y + qw * ty + (qz * tx - qx * tz), z + qw * tz + (qx * ty - qy * tx)};
    }
    double[] toBody(double x, double y, double z) {
        double cw = qw, cx = -qx, cy = -qy, cz = -qz;
        double tx = 2 * (cy * z - cz * y), ty = 2 * (cz * x - cx * z), tz = 2 * (cx * y - cy * x);
        return new double[]{x + cw * tx + (cy * tz - cz * ty), y + cw * ty + (cz * tx - cx * tz), z + cw * tz + (cx * ty - cy * tx)};
    }
    double[] quaternion() { return new double[]{qw, qx, qy, qz}; }
    private void norm() { double n = Math.sqrt(qw * qw + qx * qx + qy * qy + qz * qz); qw /= n; qx /= n; qy /= n; qz /= n; }
}
