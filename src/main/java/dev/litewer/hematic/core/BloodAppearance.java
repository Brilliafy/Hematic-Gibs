/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.CompatibleMaterial;

public final class BloodAppearance {
    public static float opacity = 1.0f;
    public static float softness = 0.0f;
    public static float outline = 0.0f;
    public static int color = 9700886;
    public static int outlineColor = 2163722;

    public static int parse(String value, int fallback) {
        try {
            return Integer.parseInt(value.replace("#", ""), 16) & 0xFFFFFF;
        }
        catch (RuntimeException e) {
            return fallback;
        }
    }

    public static void configure(double alpha, double soft, String blood, String edge, double strength) {
        opacity = (float)Math.max(0.1, Math.min(1.0, alpha));
        softness = (float)Math.max(0.0, Math.min(1.0, soft));
        outline = (float)Math.max(0.0, Math.min(1.0, strength));
        color = BloodAppearance.parse(blood, 9700886);
        outlineColor = BloodAppearance.parse(edge, 2163722);
        CompatibleMaterial.rebuild();
    }

    public static float red(int color) {
        return (float)(color >>> 16 & 0xFF) / 255.0f;
    }

    public static float green(int color) {
        return (float)(color >>> 8 & 0xFF) / 255.0f;
    }

    public static float blue(int color) {
        return (float)(color & 0xFF) / 255.0f;
    }

    private BloodAppearance() {
    }
}

