/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.SurfaceKey;
import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.Splatter;

public final class SurfaceFlow {
    public byte pigment;
    public SurfaceKey key;
    public double u;
    public double v;
    public double vu;
    public double vv;
    public double radius;
    public float reserve;
    public float wet;
    public int age;
    public long seed;
    public float rate = 0.15f;

    public SurfaceFlow(SurfaceKey key, double u, double v, double vu, double vv, double radius, float volume, float wet, long seed) {
        this.key = key;
        this.u = u;
        this.v = v;
        this.vu = vu;
        this.vv = vv;
        this.radius = radius;
        this.reserve = volume;
        this.wet = wet;
        this.seed = seed;
    }

    public float portion() {
        return this.age >= 30 ? this.reserve : Math.min(this.reserve, Math.max(0.003f, this.reserve * this.rate));
    }

    public Splatter shape() {
        double drift = (BloodCanvas.noise(this.age / 3, 0, this.seed) - 0.5) * 0.014;
        double ru = this.key.wall() ? Math.max(0.075, Math.abs(this.vv) * 1.8) : this.radius * (1.0 + (double)this.age * 0.032);
        double rv = this.key.wall() ? Math.max(0.032, this.radius * 0.28) : ru * 0.84;
        return new Splatter(this.u + drift, this.v, ru, rv, this.key.wall() ? 1.5707963267948966 : Math.atan2(this.vv, this.vu), 0.0, this.seed, Splatter.Kind.POOL);
    }

    public void advance() {
        ++this.age;
        this.vu *= 0.90;
        this.vv = this.key.wall() ? Math.max(-0.12, this.vv - 0.0035) : this.vv * 0.90;
        this.u += this.vu;
        this.v += this.vv;
    }

    public boolean finished() {
        return (double)this.reserve < 1.0E-4 || this.age > 32;
    }
}

