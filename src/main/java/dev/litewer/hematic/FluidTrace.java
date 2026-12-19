package dev.litewer.hematic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Accurate collision + water ray tracing for droplets, brush and cleaning.
 * Uses the same collision boxes as SurfaceGeometry and the 1.12 liquid height.
 */
public final class FluidTrace {
    private static final double EPS = 1.0E-7;

    public static boolean isWater(IBlockState state) {
        return state.getMaterial() == Material.WATER;
    }

    public static float waterHeight(World level, BlockPos pos, IBlockState state) {
        if (!isWater(state)) return 0.0f;
        if (state.getBlock() instanceof BlockLiquid) {
            float h = BlockLiquid.getBlockLiquidHeight(state, level, pos);
            if (h < 0.02f) h = 0.8888889f;
            return Math.min(1.0f, Math.max(0.0f, h));
        }
        return 1.0f;
    }

    public static boolean inWater(World level, Vec3d point) {
        return inside(level, point, true);
    }

    public static boolean anyLiquid(World level, Vec3d point) {
        return inside(level, point, false);
    }

    public static List<AxisAlignedBB> waterVolumes(World level, BlockPos pos) {
        if (!level.isBlockLoaded(pos, false)) return Collections.emptyList();
        IBlockState state = level.getBlockState(pos);
        if (!isWater(state)) return Collections.emptyList();
        float h = waterHeight(level, pos, state);
        AxisAlignedBB water = new AxisAlignedBB(
                pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1.0, pos.getY() + h, pos.getZ() + 1.0);
        List<AxisAlignedBB> boxes = new ArrayList<AxisAlignedBB>(1);
        boxes.add(water);
        return boxes;
    }

    private static boolean inside(World level, Vec3d point, boolean waterOnly) {
        BlockPos pos = new BlockPos(point.x, point.y, point.z);
        if (!level.isBlockLoaded(pos, false)) return false;
        IBlockState state = level.getBlockState(pos);
        Material mat = state.getMaterial();
        if (!mat.isLiquid() || (waterOnly && mat != Material.WATER)) return false;
        float h = waterHeight(level, pos, state);
        if (point.y >= pos.getY() + h) return false;
        double lx = point.x - pos.getX();
        double ly = point.y - pos.getY();
        double lz = point.z - pos.getZ();
        for (AxisAlignedBB box : SurfaceGeometry.shape(level, pos)) {
            if (lx > box.minX && lx < box.maxX && ly > box.minY && ly < box.maxY
                    && lz > box.minZ && lz < box.maxZ) {
                return false;
            }
        }
        return true;
    }

    public static Contact trace(World level, Vec3d from, Vec3d to) {
        if (inside(level, from, false)) {
            BlockPos pos = new BlockPos(from.x, from.y, from.z);
            boolean water = isWater(level.getBlockState(pos));
            RayTraceResult r = new RayTraceResult(from, EnumFacing.UP, pos);
            return new Contact(r, true, water);
        }
        Vec3d delta = to.subtract(from);
        double length = delta.length();
        if (length < 1.0E-9) {
            return new Contact(new RayTraceResult(RayTraceResult.Type.MISS, from, null, new BlockPos(from.x, from.y, from.z)), false, false);
        }
        Vec3d dir = delta.scale(1.0 / length);
        int x = (int) Math.floor(from.x);
        int y = (int) Math.floor(from.y);
        int z = (int) Math.floor(from.z);
        int stepX = dir.x > 0 ? 1 : (dir.x < 0 ? -1 : 0);
        int stepY = dir.y > 0 ? 1 : (dir.y < 0 ? -1 : 0);
        int stepZ = dir.z > 0 ? 1 : (dir.z < 0 ? -1 : 0);
        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.x);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.y);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.z);
        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : (stepX > 0 ? (x + 1 - from.x) : (from.x - x)) * tDeltaX;
        double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY : (stepY > 0 ? (y + 1 - from.y) : (from.y - y)) * tDeltaY;
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (stepZ > 0 ? (z + 1 - from.z) : (from.z - z)) * tDeltaZ;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 512 && y >= 0 && y < 256; ++i) {
            pos.setPos(x, y, z);
            if (level.isBlockLoaded(pos, false)) {
                IBlockState state = level.getBlockState(pos);
                double bestT = Double.POSITIVE_INFINITY;
                RayTraceResult bestHit = null;
                boolean bestLiquid = false;
                boolean bestWater = false;
                // Collision boxes
                for (AxisAlignedBB local : SurfaceGeometry.shape(level, pos)) {
                    AxisAlignedBB world = local.offset(x, y, z);
                    RayTraceResult hit = world.calculateIntercept(from, to);
                    if (hit != null) {
                        double t = from.squareDistanceTo(hit.hitVec);
                        if (t < bestT) {
                            bestT = t;
                            bestHit = hit;
                            bestLiquid = false;
                            bestWater = false;
                        }
                    }
                }
                // Liquid volume
                if (state.getMaterial().isLiquid()) {
                    float h = waterHeight(level, pos, state);
                    AxisAlignedBB waterBox = new AxisAlignedBB(x, y, z, x + 1.0, y + h, z + 1.0);
                    RayTraceResult hit = waterBox.calculateIntercept(from, to);
                    if (hit != null) {
                        double t = from.squareDistanceTo(hit.hitVec);
                        if (t < bestT - 1.0E-9) {
                            bestT = t;
                            bestHit = hit;
                            bestLiquid = true;
                            bestWater = state.getMaterial() == Material.WATER;
                        }
                    }
                }
                if (bestHit != null) {
                    RayTraceResult result = new RayTraceResult(bestHit.hitVec,
                            bestHit.sideHit == null ? EnumFacing.UP : bestHit.sideHit,
                            new BlockPos(x, y, z));
                    return new Contact(result, bestLiquid, bestWater);
                }
            }
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                if (tMaxX > length) break;
                x += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY < tMaxZ) {
                if (tMaxY > length) break;
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                if (tMaxZ > length) break;
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }
        BlockPos end = new BlockPos(to.x, to.y, to.z);
        return new Contact(new RayTraceResult(RayTraceResult.Type.MISS, to, null, end), false, false);
    }

    private FluidTrace() {
    }

    public static final class Contact {
        public final RayTraceResult hit;
        public final boolean liquid;
        public final boolean water;

        public Contact(RayTraceResult hit, boolean liquid, boolean water) {
            this.hit = hit;
            this.liquid = liquid;
            this.water = water;
        }

        public RayTraceResult hit() { return this.hit; }
        public boolean liquid() { return this.liquid; }
        public boolean water() { return this.water; }
    }
}
