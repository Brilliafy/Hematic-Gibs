/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.MopScrub;
import dev.litewer.hematic.core.Numbers;

public final class BrushScrub {
    public static final double RADIUS = 0.2;
    public static final double MAX_STROKE = 0.65;
    public static final float CAPACITY = 24.0f;

    public static Cut cut(BloodCanvas c, double ax, double ay, double bx, double by, double rhythm, boolean pressure) {
        double dx = bx - ax;
        double dy = by - ay;
        double length = Math.hypot(dx, dy);
        if (length < 0.006 || length > 0.65) {
            return new Cut(0.0f, 0.0f);
        }
        int x0 = Math.max(0, (int)Math.floor((Math.min(ax, bx) - 0.2) * 24.0));
        int x1 = Math.min(23, (int)Math.floor((Math.max(ax, bx) + 0.2) * 24.0));
        int y0 = Math.max(0, (int)Math.floor((Math.min(ay, by) - 0.2) * 24.0));
        int y1 = Math.min(23, (int)Math.floor((Math.max(ay, by) + 0.2) * 24.0));
        float removed = 0.0f;
        float water = 0.0f;
        for (int y = y0; y <= y1; ++y) {
            for (int x = x0; x <= x1; ++x) {
                double v;
                double u;
                double d;
                int i = x + y * 24;
                if (c.mass[i] <= 0.0f || (d = MopScrub.segmentDistance(u = ((double)x + 0.5) / 24.0, v = ((double)y + 0.5) / 24.0, ax, ay, bx, by)) >= 0.2) continue;
                double edge = Math.min(1.0, (1.0 - d / 0.2) / 0.35);
                double contact = edge * edge * (3.0 - 2.0 * edge);
                double across = ((u - ax) * -dy + (v - ay) * dx) / length;
                double streaks = 0.82 + 0.18 * Math.cos(across * Math.PI * 2.0 / 0.055);
                double force = length * 5.0 * (pressure ? 1.35 : 1.0) * (0.5 + 0.5 * (double)c.wetness(i)) * contact * streaks;
                float part = (float)Numbers.clamp(1.0 - Math.exp(-force), 0.0, 0.85);
                float m = c.mass[i] * part;
                float w = c.liquid[i] * part;
                int n = i;
                c.mass[n] = c.mass[n] - m;
                int n2 = i;
                c.liquid[n2] = c.liquid[n2] - w;
                removed += m;
                water += w;
                c.liquid[i] = Math.min(c.mass[i], c.liquid[i] + c.mass[i] * (float)(length * 0.2 * contact));
            }
        }
        if (removed > 0.0f) {
            ++c.revision;
        }
        return new Cut(removed, water);
    }

    private BrushScrub() {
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
}

