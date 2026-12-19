/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.FluidPalette;
import dev.litewer.hematic.core.Numbers;
import dev.litewer.hematic.core.Splatter;
import java.util.Arrays;

public final class BloodCanvas {
    public static final int N = 24;
    public static final int CELLS = 576;
    public static final float DENSITY_SCALE = 1.0f;
    public final float[] mass = new float[576];
    public final float[] liquid = new float[576];
    public final boolean[] supported = new boolean[576];
    public final byte[] pigments = new byte[576];
    public byte paintPigment;
    public long lastTick;
    public long lastPaintTick;
    public long lastMaintenance;
    public int revision;
    private byte[] packedCache;
    private int packedRevision = -1;
    private static final double LOG_MAX = Math.log1p(2880.0);
    private static final float[] DECODE = new float[256];

    public BloodCanvas() {
        Arrays.fill(this.supported, true);
    }

    public float total() {
        float sum = 0.0f;
        for (float value : this.mass) {
            sum += value;
        }
        return sum;
    }

    public float wetness(int i) {
        return (double)this.mass[i] > 1.0E-8 ? Math.min(1.0f, this.liquid[i] / this.mass[i]) : 0.0f;
    }

    public boolean active() {
        for (float w : this.liquid) {
            if (!((double)w > 2.0E-6)) continue;
            return true;
        }
        return false;
    }

    public float deposit(double u, double v, double ru, double rv, float amount, float wet, long seed) {
        return this.stamp(new Splatter(u, v, ru, rv, 0.0, 0.0, seed, Splatter.Kind.POOL), 0.0, 0.0, amount, wet, 0.0, 0.0);
    }

    public float stamp(Splatter shape, double offsetU, double offsetV, float amount, float wet, double ignoredU, double ignoredV) {
        double[] weights = this.weights(shape, offsetU, offsetV);
        double sum = 0.0;
        for (double w : weights) {
            sum += w;
        }
        return this.apply(weights, sum, amount, wet);
    }

    public double[] weights(Splatter shape, double offsetU, double offsetV) {
        double[] weights = new double[576];
        double bound = shape.bound();
        int minX = Math.max(0, (int)Math.floor((shape.u - bound - offsetU) * 24.0));
        int maxX = Math.min(23, (int)Math.ceil((shape.u + bound - offsetU) * 24.0));
        int minY = Math.max(0, (int)Math.floor((shape.v - bound - offsetV) * 24.0));
        int maxY = Math.min(23, (int)Math.ceil((shape.v + bound - offsetV) * 24.0));
        for (int y = minY; y <= maxY; ++y) {
            for (int x = minX; x <= maxX; ++x) {
                if (!this.supported[x + y * 24]) continue;
                weights[x + y * 24] = shape.weight(((double)x + 0.5) / 24.0 + offsetU, ((double)y + 0.5) / 24.0 + offsetV);
            }
        }
        return weights;
    }

    public double coverage(Splatter shape, double u, double v) {
        double sum = 0.0;
        for (double w : this.weights(shape, u, v)) {
            sum += w;
        }
        return sum;
    }

    public float apply(double[] weights, double sum, float amount, float wet) {
        if (!(amount > 0.0f) || !Float.isFinite(amount) || sum <= 1.0E-12) {
            return 0.0f;
        }
        float accepted = 0.0f;
        wet = Numbers.clamp(wet, 0.0f, 1.0f);
        for (int i = 0; i < 576; ++i) {
            if (!(weights[i] > 0.0)) continue;
            float add = Math.min(Math.max(0.0f, 48.0f - this.mass[i]), (float)((double)amount * weights[i] / sum));
            if (add > this.mass[i] * 0.35f) {
                this.pigments[i] = this.paintPigment;
            }
            int n = i;
            this.mass[n] = this.mass[n] + add;
            int n2 = i;
            this.liquid[n2] = this.liquid[n2] + add * wet;
            accepted += add;
        }
        if (accepted > 0.0f) {
            ++this.revision;
        }
        return accepted;
    }

    public byte dominantPigment() {
        float[] totals = new float[FluidPalette.COUNT];
        for (int i = 0; i < 576; ++i) {
            int n = FluidPalette.of(this.pigments[i]).ordinal();
            totals[n] = totals[n] + this.mass[i];
        }
        int best = 0;
        for (int i = 1; i < totals.length; ++i) {
            if (!(totals[i] > totals[best])) continue;
            best = i;
        }
        return (byte)best;
    }

    public Removed extract(double u, double v, double radius, float fraction, boolean wetOnly) {
        float removed = 0.0f;
        float water = 0.0f;
        float[] colors = new float[FluidPalette.COUNT];
        int x0 = Math.max(0, (int)((u - radius) * 24.0));
        int x1 = Math.min(23, (int)((u + radius) * 24.0));
        int y0 = Math.max(0, (int)((v - radius) * 24.0));
        int y1 = Math.min(23, (int)((v + radius) * 24.0));
        for (int y = y0; y <= y1; ++y) {
            for (int x = x0; x <= x1; ++x) {
                int i = x + y * 24;
                double d = Math.hypot(((double)x + 0.5) / 24.0 - u, ((double)y + 0.5) / 24.0 - v);
                if (d >= radius || this.mass[i] <= 0.0f) continue;
                float f = (float)((1.0 - d / radius) * (double)Numbers.clamp(fraction, 0.0f, 1.0f));
                if (wetOnly) {
                    f *= this.wetness(i);
                }
                float m = this.mass[i] * f;
                float w = this.liquid[i] * f;
                int n = i;
                this.mass[n] = this.mass[n] - m;
                int n2 = i;
                this.liquid[n2] = this.liquid[n2] - w;
                removed += m;
                water += w;
                int n3 = FluidPalette.of(this.pigments[i]).ordinal();
                colors[n3] = colors[n3] + m;
            }
        }
        if (removed > 0.0f) {
            ++this.revision;
        }
        int best = 0;
        for (int i = 1; i < colors.length; ++i) {
            if (!(colors[i] > colors[best])) continue;
            best = i;
        }
        return new Removed(removed, water, (byte)best);
    }

    public Removed stroke(double u0, double v0, double u1, double v1, double radius, float absorption) {
        Removed removed = this.extract(u0, v0, radius, 0.35f, true);
        float rest = removed.mass * (1.0f - Numbers.clamp(absorption, 0.0f, 1.0f));
        this.paintPigment = removed.pigment;
        float accepted = this.deposit(u1, v1, radius * 1.3, radius * 0.75, rest, removed.mass > 0.0f ? removed.liquid / removed.mass : 0.0f, 31L);
        return new Removed(removed.mass - accepted, removed.liquid * (removed.mass > 0.0f ? (removed.mass - accepted) / removed.mass : 0.0f));
    }

    public void age(long now, int dryingTicks) {
        long elapsed = Math.max(0L, now - this.lastTick);
        if (elapsed == 0L) {
            return;
        }
        float evaporation = (float)Math.exp((double)(-elapsed) * 3.5 / (double)Math.max(20, dryingTicks));
        int i = 0;
        while (i < 576) {
            int n = i++;
            this.liquid[n] = this.liquid[n] * evaporation;
        }
        this.lastTick = now;
        ++this.revision;
    }

    public void wash(float keep) {
        int i = 0;
        while (i < 576) {
            int n = i;
            this.mass[n] = this.mass[n] * keep;
            int n2 = i++;
            this.liquid[n2] = this.liquid[n2] * keep;
        }
        ++this.revision;
    }

    public byte[] packed() {
        if (this.packedRevision == this.revision && this.packedCache != null) {
            return this.packedCache;
        }
        byte[] out = new byte[1728];
        for (int i = 0; i < 576; ++i) {
            out[i] = (byte)Numbers.clamp(Math.round(Math.log1p(this.mass[i] * 240.0f) / LOG_MAX * 255.0), 0, 255);
            out[i + 576] = (byte)Math.round(this.wetness(i) * 255.0f);
            out[i + 1152] = this.pigments[i];
        }
        this.packedRevision = this.revision;
        this.packedCache = out;
        return out;
    }

    public static BloodCanvas unpack(byte[] values) {
        BloodCanvas c = new BloodCanvas();
        BloodCanvas.readPacked(c, values);
        return c;
    }

    public static void readPacked(BloodCanvas c, byte[] values) {
        if (values.length != 1152 && values.length != 1728) {
            return;
        }
        for (int i = 0; i < 576; ++i) {
            c.pigments[i] = values.length == 1728 ? (byte)FluidPalette.of(values[i + 1152]).ordinal() : (byte)0;
            c.mass[i] = DECODE[values[i] & 0xFF];
            c.liquid[i] = c.mass[i] * (float)(values[i + 576] & 0xFF) / 255.0f;
        }
        ++c.revision;
    }

    public static BloodCanvas restore(float[] solids, float[] water, float[] ... ignored) {
        BloodCanvas f = new BloodCanvas();
        int old = (int)Math.round(Math.sqrt(solids.length));
        if (old * old != solids.length || solids.length != water.length || old < 1 || old > 128) {
            return f;
        }
        if (old == 24) {
            for (int i = 0; i < 576; ++i) {
                f.mass[i] = Float.isFinite(solids[i]) ? Numbers.clamp(solids[i], 0.0f, 48.0f) : 0.0f;
                f.liquid[i] = Float.isFinite(water[i]) ? Numbers.clamp(water[i], 0.0f, f.mass[i]) : 0.0f;
            }
            return f;
        }
        for (int y = 0; y < 24; ++y) {
            for (int x = 0; x < 24; ++x) {
                for (int oy = y * old / 24; oy < Math.min(old, (int)Math.ceil(((double)y + 1.0) * (double)old / 24.0)); ++oy) {
                    for (int ox = x * old / 24; ox < Math.min(old, (int)Math.ceil(((double)x + 1.0) * (double)old / 24.0)); ++ox) {
                        int i = x + y * 24;
                        int j = ox + oy * old;
                        double area = Math.max(0.0, Math.min(((double)x + 1.0) / 24.0, ((double)ox + 1.0) / (double)old) - Math.max((double)x / 24.0, (double)ox / (double)old)) * Math.max(0.0, Math.min(((double)y + 1.0) / 24.0, ((double)oy + 1.0) / (double)old) - Math.max((double)y / 24.0, (double)oy / (double)old)) * (double)old * (double)old;
                        float m = Float.isFinite(solids[j]) ? Numbers.clamp(solids[j], 0.0f, 48.0f) : 0.0f;
                        float w = Float.isFinite(water[j]) ? Numbers.clamp(water[j], 0.0f, m) : 0.0f;
                        int n = i;
                        f.mass[n] = (float)((double)f.mass[n] + (double)m * area);
                        int n2 = i;
                        f.liquid[n2] = (float)((double)f.liquid[n2] + (double)w * area);
                    }
                }
            }
        }
        return f;
    }

    public static double noise(int x, int y, long seed) {
        long n = seed + (long)x * 374761393L + (long)y * 668265263L;
        n = (n ^ n >>> 13) * 1274126177L;
        return (double)((n ^ n >>> 16) & 0xFFFFL) / 65535.0;
    }

    static {
        for (int i = 0; i < 256; ++i) {
            BloodCanvas.DECODE[i] = (float)Math.expm1((double)i / 255.0 * LOG_MAX) / 240.0f;
        }
    }

    public static final class Removed {
        private final float mass;
        private final float liquid;
        private final byte pigment;

        public Removed(float mass, float liquid, byte pigment) {
            this.mass = mass;
            this.liquid = liquid;
            this.pigment = pigment;
        }

        public Removed(float m, float w) {
            this(m, w, (byte) 0);
        }

        public float mass() {
            return this.mass;
        }

        public float liquid() {
            return this.liquid;
        }

        public byte pigment() {
            return this.pigment;
        }
    }
}

