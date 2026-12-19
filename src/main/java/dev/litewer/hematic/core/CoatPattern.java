/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.util.Mth
 */
package dev.litewer.hematic.core;

import dev.litewer.hematic.core.CoatCoverage;
import dev.litewer.hematic.core.FluidPalette;
import java.util.Arrays;
import java.util.Random;
import java.util.UUID;
import net.minecraft.util.math.MathHelper;

public final class CoatPattern {
    public static int size(boolean humanoid, float width, float height) {
        return humanoid && (double)width < 1.5 && (double)height < 2.6 ? 64 : 128;
    }

    public static void stencil(UUID id, int size, byte[] strength, byte[] threshold) {
        Arrays.fill(threshold, (byte)-1);
        Random random = new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits());
        int drops = size == 64 ? 68 : 220;
        for (int drop = 0; drop < drops; ++drop) {
            double cx = random.nextDouble() * (double)size;
            double cy = random.nextDouble() * (double)size;
            double rx = 0.45 + random.nextDouble() * 1.25;
            double ry = rx * (1.2 + random.nextDouble() * 1.6);
            int gate = random.nextInt(230);
            for (int y = Math.max(0, (int)(cy - ry)); y <= Math.min(size - 1, (int)(cy + ry)); ++y) {
                for (int x = Math.max(0, (int)(cx - rx)); x <= Math.min(size - 1, (int)(cx + rx)); ++x) {
                    double dx = ((double)x + 0.5 - cx) / rx;
                    double dy = ((double)y + 0.5 - cy) / ry;
                    double q = dx * dx + dy * dy;
                    if (q >= 1.0) continue;
                    int i = x + y * size;
                    int ink = (int)(230.0 * Math.sqrt(1.0 - q));
                    if (ink <= (strength[i] & 0xFF)) continue;
                    strength[i] = (byte)ink;
                    threshold[i] = (byte)gate;
                }
            }
        }
    }

    public static int region(byte[] regions, boolean humanoid, int x, int y, int size) {
        if (!humanoid) {
            int best = 7;
            for (int i = 0; i < 8; ++i) {
                if ((regions[i] & 0xFF) <= (regions[best] & 0xFF)) continue;
                best = i;
            }
            return best;
        }
        x = x * 64 / size;
        if ((y = y * 64 / size) < 16) {
            return 0;
        }
        if (y >= 48) {
            return x < 32 ? 5 : 3;
        }
        if (x < 16) {
            return 4;
        }
        if (x < 40) {
            return x >= 32 ? 6 : 1;
        }
        return 2;
    }

    public static int pixel(byte[] regions, boolean humanoid, boolean pixel, byte[] coverage, int x, int y, int size, byte[] strength, byte[] threshold) {
        int zone = CoatPattern.region(regions, humanoid, x, y, size);
        int i = x + y * size;
        double amount = Math.min(1.0, (double)(regions[zone] & 0xFF) / 255.0 * 0.9 + (double)(regions[7] & 0xFF) / 255.0 * 0.25);
        double wet = (double)(regions[zone + 8] & 0xFF) / 255.0;
        double density = (double)(strength[i] & 0xFF) / 255.0 * MathHelper.clamp((double)((amount * 255.0 - (double)(threshold[i] & 0xFF)) / 42.0), (double)0.0, (double)1.0);
        int alpha = CoatCoverage.clip((int)(Math.min(0.96, density * 2.0) * 255.0), coverage, x * 64 / size, y * 64 / size);
        int r = pixel ? (density > 0.7 ? 88 : 164) : (int)(68.0 + wet * 51.0);
        int g = pixel ? 12 : 7;
        int b = pixel ? 35 : 9;
        int color = alpha << 24 | b << 16 | g << 8 | r;
        return FluidPalette.recolor(color, regions.length >= 24 ? regions[zone + 16] & 0xFF : 0);
    }

    private CoatPattern() {
    }
}

