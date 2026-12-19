package dev.litewer.hematic;

import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.SurfaceFlow;
import net.minecraft.block.Block;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Snow layer handling and plane reseating. */
public final class SnowSupport {
    public static boolean isSnow(IBlockState state) {
        return state.getBlock() instanceof BlockSnow
                || state.getBlock() == Blocks.SNOW
                || state.getMaterial() == net.minecraft.block.material.Material.SNOW
                || state.getMaterial() == net.minecraft.block.material.Material.CRAFTED_SNOW;
    }

    public static int top(IBlockState state) {
        if (state.getBlock() == Blocks.SNOW_LAYER) {
            return state.getValue(BlockSnow.LAYERS) * 32;
        }
        return 256;
    }

    public static SurfaceKey reseat(World level, BloodStore store, SurfaceKey old, BloodCanvas c) {
        BlockPos pos = old.pos();
        IBlockState state = level.getBlockState(pos);
        if (old.face() != EnumFacing.UP
                || !(state.getBlock() instanceof BlockSnow || state.getBlock() == Blocks.SNOW)
                || old.plane() == top(state)) {
            return old;
        }
        SurfaceKey key = new SurfaceKey(pos, EnumFacing.UP, top(state));
        long tick = c.lastTick;
        long paint = c.lastPaintTick;
        long maintenance = c.lastMaintenance;
        store.remove(old);
        BloodCanvas target = store.install(level, key, c);
        if (target != c) {
            for (int i = 0; i < 576; ++i) {
                target.mass[i] = Math.min(48.0f, target.mass[i] + c.mass[i]);
                target.liquid[i] = Math.min(target.mass[i], target.liquid[i] + c.liquid[i]);
                if (c.mass[i] > 0.0f) target.pigments[i] = c.pigments[i];
            }
        }
        target.lastTick = tick;
        target.lastPaintTick = paint;
        target.lastMaintenance = maintenance;
        ++target.revision;
        SurfaceGeometry.refresh(level, key, target);
        for (SurfaceFlow flow : store.flows) {
            if (flow.key.equals(old)) flow.key = key;
        }
        store.touch(key);
        return key;
    }

    private SnowSupport() {
    }
}
