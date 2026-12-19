package dev.litewer.hematic.client;

import dev.litewer.hematic.core.FluidPalette;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Light sampling helpers for 1.12.2 packed light values. */
public final class ClientLight {
    public static int packed(World world, BlockPos pos) {
        if (world == null || !world.isBlockLoaded(pos, false)) return 0;
        return world.getCombinedLight(pos, 0);
    }

    public static float brightness(World world, BlockPos pos) {
        return brightness(world, pos, packed(world, pos));
    }

    public static float brightness(World world, BlockPos pos, int light) {
        int sky = (light >>> 20) & 0xF;
        int block = (light >>> 4) & 0xF;
        float sun = 1.0f;
        if (world != null) sun = Math.max(0.15f, world.getSunBrightness(1.0f));
        float value = Math.max(block / 15.0f, sky / 15.0f * sun);
        return 0.2f + 0.8f * Math.min(1.0f, value);
    }

    public static int glowLevel(int pigment) {
        FluidPalette p = FluidPalette.of(pigment);
        if (p == FluidPalette.MAGMA) return 12;
        if (p == FluidPalette.SCULK) return 7;
        if (p == FluidPalette.ENDER) return 6;
        return 0;
    }

    private ClientLight() {
    }
}
