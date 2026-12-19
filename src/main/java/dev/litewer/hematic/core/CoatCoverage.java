/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

public final class CoatCoverage {
    public static final int SIZE = 64;

    public static byte[] sample(int width, int height, int[] argb) {
        if (width <= 0 || height <= 0 || argb.length != width * height) {
            throw new IllegalArgumentException("Invalid skin size");
        }
        byte[] alpha = new byte[4096];
        for (int y = 0; y < 64; ++y) {
            for (int x = 0; x < 64; ++x) {
                int sx = Math.min(width - 1, (2 * x + 1) * width / 128);
                int sy = Math.min(height - 1, (2 * y + 1) * height / 128);
                alpha[x + y * 64] = (byte)(argb[sx + sy * width] >>> 24);
            }
        }
        return alpha;
    }

    public static byte[] union(Iterable<byte[]> layers) {
        byte[] out = new byte[4096];
        for (byte[] layer : layers) {
            if (layer.length != out.length) {
                throw new IllegalArgumentException("Invalid alpha mask");
            }
            for (int i = 0; i < out.length; ++i) {
                out[i] = (byte)Math.max(out[i] & 0xFF, layer[i] & 0xFF);
            }
        }
        return out;
    }

    public static int clip(int alpha, byte[] mask, int x, int y) {
        return alpha * (mask[x + y * 64] & 0xFF) / 255;
    }

    private CoatCoverage() {
    }
}

