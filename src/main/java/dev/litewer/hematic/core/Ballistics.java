/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.Numbers;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class Ballistics {
    public static final double GRAVITY = 0.024525;
    public static final double DRAG = 0.985;

    public static List<Drop> burst(double x, double y, double z, double dx, double dy, double dz, float amount, long seed) {
        int i;
        ArrayList<Drop> drops = new ArrayList<Drop>();
        if (!(amount > 0.0f) || !Float.isFinite(amount)) {
            return drops;
        }
        Random rng = new Random(seed);
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-9) {
            dx = 0.0;
            dy = 0.3;
            dz = 1.0;
            len = Math.sqrt(1.09);
        }
        dx /= len;
        dy /= len;
        dz /= len;
        int count = Numbers.clamp(5 + (int)Math.sqrt(amount), 5, 10);
        float[] weights = new float[count];
        float sum = 0.0f;
        for (i = 0; i < count; ++i) {
            weights[i] = i < 3 ? 3.5f + rng.nextFloat() * 3.0f : ((double)i < (double)count * 0.65 ? 0.35f + rng.nextFloat() : 0.035f + rng.nextFloat() * 0.12f);
            sum += weights[i];
        }
        for (i = 0; i < count; ++i) {
            double speed;
            double d = speed = i < 3 ? 0.025 + rng.nextDouble() * 0.055 : 0.08 + rng.nextDouble() * 0.27;
            double spread = i < 3 ? 0.5 : ((double)i < (double)count * 0.65 ? 0.22 : 0.75);
            drops.add(new Drop(x + (rng.nextDouble() - 0.5) * 0.12, y + (rng.nextDouble() - 0.5) * 0.14, z + (rng.nextDouble() - 0.5) * 0.12, (dx + rng.nextGaussian() * spread) * speed, (dy + rng.nextGaussian() * spread) * speed + (i < 3 ? -0.035 : 0.035), (dz + rng.nextGaussian() * spread) * speed, amount * 0.48f * weights[i] / sum));
        }
        drops.addAll(Ballistics.stream(x, y, z, dx * 0.23, dy * 0.23 + 0.045, dz * 0.23, amount * 0.36f, seed ^ 0x2741L, 4.6f));
        drops.addAll(Ballistics.stream(x, y, z, dx * 0.13 + rng.nextGaussian() * 0.025, dy * 0.13 + 0.065, dz * 0.13 + rng.nextGaussian() * 0.025, amount * 0.16f, seed ^ 0x7913L, 3.4f));
        return drops;
    }

    public static List<Drop> stream(double x, double y, double z, double vx, double vy, double vz, float amount, long seed, float duration) {
        if (!(amount > 0.0f) || !Float.isFinite(amount)) {
            return java.util.Collections.emptyList();
        }
        Random rng = new Random(seed);
        int count = Numbers.clamp(4 + (int)Math.sqrt(amount), 4, 7);
        ArrayList<Drop> out = new ArrayList<Drop>();
        for (int i = 0; i < count; ++i) {
            Drop d = new Drop(x, y, z, vx * (0.98 + rng.nextDouble() * 0.04), vy * (0.98 + rng.nextDouble() * 0.04), vz * (0.98 + rng.nextDouble() * 0.04), amount / (float)count);
            d.jet = seed == 0L ? 1L : seed;
            d.link = i;
            d.delay = duration * (float)i / ((float)count - 1.0f);
            out.add(d);
        }
        return out;
    }

    private Ballistics() {
    }

    public static final class Drop {
        public double x;
        public double y;
        public double z;
        public double vx;
        public double vy;
        public double vz;
        public double ox;
        public double oy;
        public double oz;
        public float volume;
        public byte pigment;
        public int age;
        public long jet;
        public int link = -1;
        public float delay;
        public boolean anchored;
        public double anchorX;
        public double anchorY;
        public double anchorZ;

        public Drop(double x, double y, double z, double vx, double vy, double vz, float volume) {
            this.x = this.ox = x;
            this.y = this.oy = y;
            this.z = this.oz = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.volume = volume;
        }

        public void advance(double dt) {
            this.ox = this.x;
            this.oy = this.y;
            this.oz = this.z;
            double drag = Math.pow(0.985, dt);
            this.x += this.vx * dt;
            this.y += this.vy * dt - 0.024525 * dt * dt * 0.5;
            this.z += this.vz * dt;
            this.vx *= drag;
            this.vy = (this.vy - 0.024525 * dt) * drag;
            this.vz *= drag;
        }

        public boolean finite() {
            return Double.isFinite(this.x) && Double.isFinite(this.y) && Double.isFinite(this.z) && Double.isFinite(this.vx) && Double.isFinite(this.vy) && Double.isFinite(this.vz);
        }

        public Drop snapshot() {
            Drop d = new Drop(this.x, this.y, this.z, this.vx, this.vy, this.vz, this.volume);
            d.jet = this.jet;
            d.link = this.link;
            d.delay = this.delay;
            d.pigment = this.pigment;
            return d;
        }
    }
}

