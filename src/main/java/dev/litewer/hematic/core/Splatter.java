/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.BloodCanvas;
import java.util.Random;

public final class Splatter {
    public final double u;
    public final double v;
    public final double ru;
    public final double rv;
    public final double angle;
    public final double impact;
    public final long seed;
    public final Kind kind;
    private final double ca;
    private final double sa;
    private final double p0;
    private final double p1;
    private final double p2;
    private final double[][] fingers;
    private final double[][] satellites;
    private final double aspect;
    private static final double[][] TOES = new double[][]{{0.4, -0.44}, {0.62, -0.18}, {0.62, 0.18}, {0.4, 0.44}};

    public Splatter(double u, double v, double ru, double rv, double angle, double impact, long seed, Kind kind) {
        boolean impactKind;
        this.u = u;
        this.v = v;
        this.ru = Math.max(0.018, ru);
        this.rv = Math.max(0.018, rv);
        this.angle = angle;
        this.impact = impact;
        this.seed = seed;
        this.kind = kind;
        this.ca = Math.cos(angle);
        this.sa = Math.sin(angle);
        Random r = new Random(seed);
        this.p0 = r.nextDouble() * 6.28;
        this.p1 = r.nextDouble() * 6.28;
        this.p2 = r.nextDouble() * 6.28;
        this.aspect = this.ru / this.rv;
        double elongation = Math.max(1.0, this.aspect / 1.25);
        boolean glancing = elongation > 1.45;
        boolean bl = impactKind = kind == Kind.IMPACT;
        this.fingers = new double[impactKind ? (glancing ? 3 + r.nextInt(3) : 6 + r.nextInt(4)) : 0][4];
        for (int i = 0; i < this.fingers.length; ++i) {
            double a = glancing ? (r.nextDouble() - 0.5) * (0.75 / elongation) : (double)i * Math.PI * 2.0 / (double)this.fingers.length + (r.nextDouble() - 0.5) * 0.55;
            double length = glancing ? 1.2 + r.nextDouble() * (0.5 + impact * 0.6) : 1.1 + r.nextDouble() * (0.5 + impact * 0.8);
            this.fingers[i] = new double[]{Math.cos(a), Math.sin(a), length, 0.1 + r.nextDouble() * 0.13};
        }
        int count = !impactKind ? 0 : (glancing ? 1 + r.nextInt(2) + (impact > 0.5 ? 1 : 0) : (impact > 0.35 ? r.nextInt(3) : 0));
        this.satellites = new double[count][3];
        for (int i = 0; i < count; ++i) {
            if (glancing) {
                this.satellites[i] = new double[]{1.75 + (double)i * 0.5 + r.nextDouble() * 0.25, (r.nextDouble() - 0.5) * 0.3, 0.26 - (double)i * 0.05 + r.nextDouble() * 0.06};
            } else {
                double a = r.nextDouble() * Math.PI * 2.0;
                double d = 1.55 + r.nextDouble() * 0.7;
                this.satellites[i] = new double[]{Math.cos(a) * d, Math.sin(a) * d, 0.13 + r.nextDouble() * 0.08};
            }
            this.satellites[i][2] = Math.max(this.satellites[i][2], 0.62 / (24.0 * this.rv));
        }
    }

    public double bound() {
        return Math.max(this.ru, this.rv) * (this.kind == Kind.IMPACT ? 3.2 : 1.4);
    }

    public double weight(double worldU, double worldV) {
        double bound;
        double dx = worldU - this.u;
        double dy = worldV - this.v;
        double x = (dx * this.ca + dy * this.sa) / this.ru;
        double y = (-dx * this.sa + dy * this.ca) / this.rv;
        double d = bound = this.kind == Kind.IMPACT ? 3.2 : 1.4;
        if (Math.abs(x) > bound || Math.abs(y) > bound) {
            return 0.0;
        }
        if (this.kind == Kind.PAW) {
            double shape = Splatter.oval(x + 0.3, y, 0.42, 0.5);
            for (double[] toe : TOES) {
                shape = Math.max(shape, Splatter.oval(x - toe[0], y - toe[1], 0.19, 0.19));
            }
            return (shape = Math.max(shape, this.drag(x, y, -0.72))) == 0.0 ? 0.0 : shape * (0.7 + 0.3 * Splatter.smoothNoise(x * 7.0, y * 7.0, this.seed));
        }
        if (this.kind == Kind.FOOT) {
            double tread;
            double toe;
            double heel = Splatter.oval(x + 0.63, y, 0.34, 0.65);
            double shape = Math.max(Math.max(heel, toe = Splatter.oval(x - 0.36, y, 0.72, 0.94)), this.drag(x, y, -0.97));
            if (shape == 0.0) {
                return 0.0;
            }
            double d2 = tread = Math.sin((x + 1.4) * 22.0) > 0.6 ? 0.22 : 1.0;
            if (Math.abs(x) < 0.15 && Math.abs(y) > 0.45) {
                shape *= 0.18;
            }
            return shape * tread * (0.65 + 0.35 * Splatter.smoothNoise(x * 8.0, y * 8.0, this.seed));
        }
        double a = Math.atan2(y, x);
        double r = Math.hypot(x, y);
        double edge = 0.88 + 0.14 * Math.sin(a * 3.0 + this.p0) + 0.1 * Math.sin(a * 5.0 + this.p1) + 0.055 * Math.sin(a * 9.0 + this.p2);
        double q = r / (edge += 0.065 * (Splatter.smoothNoise(x * 3.0 + 7.0, y * 3.0 + 2.0, this.seed) - 0.5));
        double w = q < 1.0 ? Math.pow(1.0 - q * q, 0.48) * (0.85 + 0.15 * Splatter.smoothNoise(x * 5.0, y * 5.0, this.seed)) : 0.0;
        for (double[] f : this.fingers) {
            double width;
            double along = x * f[0] + y * f[1];
            double cross = Math.abs(-x * f[1] + y * f[0]);
            if (along < 0.45 || along > f[2] || !(cross < (width = f[3] * (0.2 + 0.8 * (1.0 - along / f[2]))))) continue;
            w = Math.max(w, 0.42 * (1.0 - cross / width) * (0.25 + 0.75 * (1.0 - along / f[2])));
        }
        for (double[] s : this.satellites) {
            double sx = (x - s[0]) * this.aspect;
            double sy = y - s[1];
            double sq = (sx * sx + sy * sy) / (s[2] * s[2]);
            if (!(sq < 1.0)) continue;
            w = Math.max(w, 0.55 * Math.sqrt(1.0 - sq));
        }
        return w;
    }

    private double drag(double x, double y, double back) {
        if (this.impact <= 0.0 || x > back || x < back - this.impact * 0.42) {
            return 0.0;
        }
        double t = (back - x) / (this.impact * 0.42 + 1.0E-6);
        double half = 0.44 * (1.0 - t * 0.55);
        return Math.abs(y) < half ? 0.6 * (1.0 - t * 0.8) * (1.0 - Math.abs(y) / half) : 0.0;
    }

    private static double oval(double x, double y, double rx, double ry) {
        double q = x * x / (rx * rx) + y * y / (ry * ry);
        return q < 1.0 ? Math.pow(1.0 - q, 0.35) : 0.0;
    }

    public static double smoothNoise(double x, double y, long seed) {
        int ix = (int)Math.floor(x);
        int iy = (int)Math.floor(y);
        double a = x - (double)ix;
        double b = y - (double)iy;
        a = a * a * (3.0 - 2.0 * a);
        b = b * b * (3.0 - 2.0 * b);
        double p = BloodCanvas.noise(ix, iy, seed) * (1.0 - a) + BloodCanvas.noise(ix + 1, iy, seed) * a;
        double q = BloodCanvas.noise(ix, iy + 1, seed) * (1.0 - a) + BloodCanvas.noise(ix + 1, iy + 1, seed) * a;
        return p * (1.0 - b) + q * b;
    }

    public static enum Kind {
        IMPACT,
        POOL,
        SMEAR,
        FOOT,
        PAW;

    }
}

