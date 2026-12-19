/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.Numbers;

public final class MopScrub {
    public static final double RADIUS = 0.19;
    public static final float CAPACITY = 32.0f;

    public static double segmentDistance(double x, double y, double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double l = dx * dx + dy * dy;
        double t = l < 1.0E-12 ? 0.0 : Numbers.clamp(((x - ax) * dx + (y - ay) * dy) / l, 0.0, 1.0);
        return Math.hypot(x - ax - t * dx, y - ay - t * dy);
    }

    public static Cut cut(BloodCanvas canvas, double ax, double ay, double bx, double by, double rhythm, boolean pressure) {
        double travel = Math.hypot(bx - ax, by - ay);
        if (travel < 0.008 || travel > 0.9) {
            return new Cut(0.0f, 0.0f);
        }
        int minX = Math.max(0, (int)Math.floor((Math.min(ax, bx) - 0.19) * 24.0));
        int maxX = Math.min(23, (int)Math.floor((Math.max(ax, bx) + 0.19) * 24.0));
        int minY = Math.max(0, (int)Math.floor((Math.min(ay, by) - 0.19) * 24.0));
        int maxY = Math.min(23, (int)Math.floor((Math.max(ay, by) + 0.19) * 24.0));
        float removed = 0.0f;
        float water = 0.0f;
        for (int y = minY; y <= maxY; ++y) {
            for (int x = minX; x <= maxX; ++x) {
                double d;
                int i = x + y * 24;
                if (canvas.mass[i] <= 0.0f || (d = MopScrub.segmentDistance(((double)x + 0.5) / 24.0, ((double)y + 0.5) / 24.0, ax, ay, bx, by)) >= 0.19) continue;
                float wet = canvas.wetness(i);
                double contact = 1.0 - d / 0.19;
                double force = travel * (3.4 + rhythm * 2.0) * (pressure ? 1.35 : 1.0) * (0.45 + 0.55 * (double)wet) * contact;
                float fraction = (float)Numbers.clamp(1.0 - Math.exp(-force), 0.0, 0.38);
                float m = canvas.mass[i] * fraction;
                float w = canvas.liquid[i] * fraction;
                int n = i;
                canvas.mass[n] = canvas.mass[n] - m;
                int n2 = i;
                canvas.liquid[n2] = canvas.liquid[n2] - w;
                removed += m;
                water += w;
                canvas.liquid[i] = Math.min(canvas.mass[i], canvas.liquid[i] + canvas.mass[i] * (float)(travel * 0.1 * contact));
            }
        }
        if (removed > 0.0f) {
            ++canvas.revision;
        }
        return new Cut(removed, water);
    }

    private MopScrub() {
    }

    public static final class Cut {
        private final float mass;
        private final float liquid;

        public Cut(float mass, float liquid) {
            this.mass = mass;
            this.liquid = liquid;
        }

        public float mass() {
            return this.mass;
        }

        public float liquid() {
            return this.liquid;
        }
    }

    public static final class Rhythm {
        private double dx;
        private double dy;
        public float quality;
        public int combo;

        public void stroke(double x, double y, int ticks) {
            boolean paced;
            double len = Math.hypot(x, y);
            double speed = len / (double)Math.max(1, ticks);
            if (len < 0.008) {
                this.quality *= 0.85f;
                if (this.quality < 0.15f) {
                    this.combo = 0;
                }
                return;
            }
            double nx = x / len;
            double ny = y / len;
            double dot = nx * this.dx + ny * this.dy;
            boolean bl = paced = speed >= 0.025 && speed <= 0.23;
            if (paced && dot < -0.35) {
                this.combo = Math.min(12, this.combo + 1);
                this.quality = Math.min(1.0f, this.quality + 0.14f);
            } else {
                this.quality = Numbers.clamp(this.quality + (paced ? 0.015f : -0.06f), 0.0f, 1.0f);
                if (!paced) {
                    this.combo = 0;
                }
            }
            this.dx = nx;
            this.dy = ny;
        }
    }
}

