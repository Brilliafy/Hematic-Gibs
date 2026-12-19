/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.BloodCanvas;

public final class SurfaceField {
    public static final int HALO = 2;
    public static final int SIZE = 28;

    public static int[] pixels(Neighbors neighbors) {
        return SurfaceField.packedPixels((u, v) -> {
            BloodCanvas c = neighbors.get(u, v);
            return c == null ? null : c.packed();
        });
    }

    public static int[] packedPixels(PackedNeighbors neighbors) {
        return SurfaceField.packedPixels(neighbors, (u, v) -> false);
    }

    public static int[] packedPixels(PackedNeighbors neighbors, SnowNeighbors material) {
        int[] out = new int[784];
        boolean colored = false;
        for (int dv = -1; dv <= 1; ++dv) {
            for (int du = -1; du <= 1; ++du) {
                byte[] packed = neighbors.get(du, dv);
                if (packed == null) continue;
                boolean snow = material.snow(du, dv);
                int sx = du < 0 ? 22 : 0;
                int sy = dv < 0 ? 22 : 0;
                int dx = du < 0 ? 0 : (du == 0 ? 2 : 26);
                int dy = dv < 0 ? 0 : (dv == 0 ? 2 : 26);
                int width = du == 0 ? 24 : 2;
                int height = dv == 0 ? 24 : 2;
                for (int y = 0; y < height; ++y) {
                    for (int x = 0; x < width; ++x) {
                        int i = sx + x + (sy + y) * 24;
                        int pigment = packed.length == 1728 ? packed[i + 1152] & 0xFF : 0;
                        int density = packed[i] & 0xFF;
                        int wet = packed[i + 576] & 0xFF;
                        if (snow) {
                            pigment |= 0x80;
                            density = Math.max(0, density - (int)((1.0 - BloodCanvas.noise(i % 24, i / 24, 1397641047L)) * 12.0));
                            wet = (int)((double)wet * 0.2);
                        }
                        colored |= pigment != 0;
                        out[dx + x + (dy + y) * 28] = 0xFF000000 | density | wet << 8 | pigment << 16;
                    }
                }
            }
        }
        if (!colored) {
            return out;
        }
        int[] edge = new int[out.length];
        for (int y = 0; y < 28; ++y) {
            for (int x = 0; x < 28; ++x) {
                int index = x + y * 28;
                if ((out[index] & 0xFF) != 0) continue;
                int best = 0;
                int color = 0;
                for (int dy = -1; dy <= 1; ++dy) {
                    for (int dx = -1; dx <= 1; ++dx) {
                        int value;
                        int density;
                        int xx = x + dx;
                        int yy = y + dy;
                        if (xx < 0 || yy < 0 || xx >= 28 || yy >= 28 || (density = (value = out[xx + yy * 28]) & 0xFF) <= best) continue;
                        best = density;
                        color = value & 0xFF0000;
                    }
                }
                edge[index] = color;
            }
        }
        for (int i = 0; i < out.length; ++i) {
            if ((out[i] & 0xFF) != 0) continue;
            out[i] = out[i] & 0xFF00FFFF | edge[i];
        }
        return out;
    }

    private SurfaceField() {
    }

    public static interface Neighbors {
        public BloodCanvas get(int var1, int var2);
    }

    public static interface PackedNeighbors {
        public byte[] get(int var1, int var2);
    }

    public static interface SnowNeighbors {
        public boolean snow(int var1, int var2);
    }
}

