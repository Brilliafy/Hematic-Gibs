/*
 * Decompiled with CFR 0.152.
 */
package dev.litewer.hematic.core;

public enum FluidPalette {
    BLOOD(9700886),
    ENDER(10433243),
    SLIME(6798640),
    MAGMA(16737555),
    INK(2504269),
    ICHOR(12884772),
    SCULK(1354148);

    private static final FluidPalette[] ALL;
    public static final int COUNT;
    public final int rgb;

    private FluidPalette(int rgb) {
        this.rgb = rgb;
    }

    public static FluidPalette of(int id) {
        return id >= 0 && id < ALL.length ? ALL[id] : BLOOD;
    }

    public float red() {
        return (float)(this.rgb >> 16 & 0xFF) / 255.0f;
    }

    public float green() {
        return (float)(this.rgb >> 8 & 0xFF) / 255.0f;
    }

    public float blue() {
        return (float)(this.rgb & 0xFF) / 255.0f;
    }

    public static int recolor(int abgr, int id) {
        if (id == 0) {
            return abgr;
        }
        FluidPalette p = FluidPalette.of(id);
        double brightness = Math.max(id == 3 ? 0.75 : (id == 4 ? 0.0 : 0.35), (double)(abgr & 0xFF) / 148.0);
        int r = (int)Math.min(255.0, (double)(p.red() * 255.0f) * brightness);
        int g = (int)Math.min(255.0, (double)(p.green() * 255.0f) * brightness);
        int b = (int)Math.min(255.0, (double)(p.blue() * 255.0f) * brightness);
        return abgr & 0xFF000000 | r | g << 8 | b << 16;
    }

    static {
        ALL = FluidPalette.values();
        COUNT = ALL.length;
    }
}

