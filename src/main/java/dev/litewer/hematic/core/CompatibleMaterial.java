/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.util.Mth
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.BloodAppearance;
import dev.litewer.hematic.core.FluidPalette;
import net.minecraft.util.math.MathHelper;

public final class CompatibleMaterial {
    private static final int[][][] COLORS = new int[2][4][65536];

    public static void rebuild() {
        double baseR = Math.max(0.05, (double)BloodAppearance.red(BloodAppearance.color));
        double baseG = Math.max(0.008, (double)BloodAppearance.green(BloodAppearance.color));
        double baseB = Math.max(0.012, (double)BloodAppearance.blue(BloodAppearance.color));
        double cr = (double)BloodAppearance.red(BloodAppearance.color) - 0.5803921568627451;
        double cg = (double)BloodAppearance.green(BloodAppearance.color) - 0.023529411764705882;
        double cb = (double)BloodAppearance.blue(BloodAppearance.color) - 0.08627450980392157;
        for (int d = 0; d < 256; ++d) {
            double mass = Math.expm1((double)d / 255.0 * 7.965893) / 240.0;
            double depth = 1.0 - Math.exp(-mass * 58.0);
            double edge = (double)BloodAppearance.outline * (1.0 - CompatibleMaterial.smooth((mass - 0.001) / 0.014));
            for (int style = 0; style < 2; ++style) {
                // Thin smears stay translucent; thicker pools become dense and opaque.
                double coverage = CompatibleMaterial.smooth((mass - 6.0E-4) / (0.0030 * (double)(1.0f + BloodAppearance.softness * 4.0f)))
                        * (0.50 + 0.50 * depth);
                for (int w = 0; w < 256; ++w) {
                    double b;
                    double g;
                    double r;
                    double wet = (double)w / 255.0;
                    if (style == 1) {
                        // Pixel style: stepped thickness bands with wetness sheen.
                        double band = depth > 0.75 ? 0.62 : (depth > 0.35 ? 0.86 : 1.06);
                        double sheen = 0.78 + 0.30 * wet;
                        r = baseR * band * sheen;
                        g = baseG * (0.62 + 0.50 * (1.0 - depth)) * (0.84 + 0.26 * wet);
                        b = baseB * (0.72 + 0.45 * (1.0 - depth)) * (0.84 + 0.26 * wet);
                    } else {
                        // Realistic style: fresh thin blood is vivid crimson, thick/dried blood darkens.
                        double fresh = 1.10 - 0.36 * depth;
                        r = baseR * fresh * (0.78 + 0.30 * wet);
                        g = baseG * (0.68 + 0.62 * wet) * (1.0 - 0.18 * depth);
                        b = baseB * (0.80 + 0.55 * wet) * (1.0 - 0.15 * depth);
                    }
                    double l = r / 0.5803921568627451;
                    int index = d + (w << 8);
                    CompatibleMaterial.COLORS[style][1][index] = CompatibleMaterial.rgba(r * (1.0 - edge), g * (1.0 - edge), b * (1.0 - edge), coverage * 0.98 * (double)BloodAppearance.opacity);
                    CompatibleMaterial.COLORS[style][0][index] = CompatibleMaterial.rgba((r + l * cr) * (1.0 - edge) + (double)BloodAppearance.red(BloodAppearance.outlineColor) * edge, (g + l * cg) * (1.0 - edge) + (double)BloodAppearance.green(BloodAppearance.outlineColor) * edge, (b + l * cb) * (1.0 - edge) + (double)BloodAppearance.blue(BloodAppearance.outlineColor) * edge, coverage * 0.98 * (double)BloodAppearance.opacity);
                    double soak = 0.18 + 0.25 * (1.0 - depth);
                    int blood = COLORS[style][0][index];
                    int other = COLORS[style][1][index];
                    CompatibleMaterial.COLORS[style][2][index] = CompatibleMaterial.snow(blood, soak);
                    CompatibleMaterial.COLORS[style][3][index] = CompatibleMaterial.snow(other, soak);
                }
            }
        }
    }

    private static int snow(int c, double t) {
        return CompatibleMaterial.rgba((double)(c & 0xFF) / 255.0 * (1.0 - t) + 0.95 * t, (double)(c >>> 8 & 0xFF) / 255.0 * (1.0 - t) + 0.32 * t, (double)(c >>> 16 & 0xFF) / 255.0 * (1.0 - t) + 0.4 * t, (double)(c >>> 24) / 255.0);
    }

    private static double smooth(double t) {
        t = MathHelper.clamp((double)t, (double)0.0, (double)1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static int channel(double v) {
        return (int)Math.round(MathHelper.clamp((double)v, (double)0.0, (double)1.0) * 255.0);
    }

    private static int rgba(double r, double g, double b, double a) {
        return CompatibleMaterial.channel(r) | CompatibleMaterial.channel(g) << 8 | CompatibleMaterial.channel(b) << 16 | CompatibleMaterial.channel(a) << 24;
    }

    public static int pixel(int previous, int current, int blend, boolean pixel) {
        blend = MathHelper.clamp((int)blend, (int)0, (int)255);
        int d = ((previous & 0xFF) * (255 - blend) + (current & 0xFF) * blend + 127) / 255;
        int w = ((previous >>> 8 & 0xFF) * (255 - blend) + (current >>> 8 & 0xFF) * blend + 127) / 255;
        int id = (blend < 128 && previous >>> 24 != 0 ? previous : current) >>> 16 & 0xFF;
        return FluidPalette.recolor(COLORS[pixel ? 1 : 0][((id & 0x80) != 0 ? 2 : 0) + ((id & 0x7F) == 0 ? 0 : 1)][d + (w << 8)], id & 0x7F);
    }

    private CompatibleMaterial() {
    }

    static {
        CompatibleMaterial.rebuild();
    }
}

