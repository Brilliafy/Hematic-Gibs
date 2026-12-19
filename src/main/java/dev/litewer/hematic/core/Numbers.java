/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

public final class Numbers {
    public static int clamp(int value, int min, int max) {
        if (min > max) {
            throw new IllegalArgumentException("min > max");
        }
        return Math.max(min, Math.min(max, value));
    }

    public static int clamp(long value, int min, int max) {
        if (min > max) {
            throw new IllegalArgumentException("min > max");
        }
        return (int)Math.max((long)min, Math.min((long)max, value));
    }

    public static float clamp(float value, float min, float max) {
        if (!(min <= max)) {
            throw new IllegalArgumentException("invalid range");
        }
        return Math.max(min, Math.min(max, value));
    }

    public static double clamp(double value, double min, double max) {
        if (!(min <= max)) {
            throw new IllegalArgumentException("invalid range");
        }
        return Math.max(min, Math.min(max, value));
    }

    private Numbers() {
    }
}

