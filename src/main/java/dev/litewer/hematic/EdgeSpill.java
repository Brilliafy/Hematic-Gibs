package dev.litewer.hematic;

import dev.litewer.hematic.core.SurfaceFlow;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Flow off block edges and onto vertical sides, plus wall coverage test. */
public final class EdgeSpill {
    private static final int[][] DIRECTIONS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final double PULL = 0.011;
    private static final double LIP = 0.045;

    public static boolean dropOff(Terrain terrain, SurfaceKey key, double u, double v) {
        if (key.face() != EnumFacing.UP || terrain.supported(key, u, v)) return false;
        Vec3d p = key.point(u, v);
        return !terrain.fluid(p.add(0.0, 0.02, 0.0))
                && !terrain.solid(p.add(0.0, 0.02, 0.0))
                && !terrain.solid(p.add(0.0, -0.04, 0.0));
    }

    public static boolean pull(Terrain terrain, SurfaceFlow flow) {
        if (flow.key.face() != EnumFacing.UP) return false;
        double reach = flow.radius * (1.0 + flow.age * 0.032) * 1.35 + 0.04;
        boolean pulled = false;
        for (int[] d : DIRECTIONS) {
            if (!dropOff(terrain, flow.key, flow.u + d[0] * reach, flow.v + d[1] * reach)) continue;
            flow.vu += d[0] * PULL;
            flow.vv += d[1] * PULL;
            pulled = true;
        }
        flow.rate = pulled ? 0.055f : 0.12f;
        return pulled;
    }

    public static SurfaceFlow over(Terrain terrain, SurfaceFlow flow, float reserve) {
        SurfaceKey key = flow.key;
        if (key.face() != EnumFacing.UP || !(reserve > 5.0E-4f)
                || !dropOff(terrain, key, flow.u, flow.v)) return null;
        double moveU = flow.vu;
        double moveV = flow.vv;
        if (moveU * moveU + moveV * moveV < 1.0E-10) {
            for (int[] d : DIRECTIONS) {
                if (terrain.supported(key, flow.u - d[0] * 0.05, flow.v - d[1] * 0.05)) continue;
                moveU = d[0] * 0.02;
                moveV = d[1] * 0.02;
                break;
            }
        }
        boolean alongU = Math.abs(moveU) >= Math.abs(moveV);
        double step = alongU ? Math.signum(moveU) : Math.signum(moveV);
        if (step == 0.0) return null;
        double inside = Double.NaN;
        for (int i = 1; i <= 60; ++i) {
            double t = i * 0.01;
            double u = alongU ? flow.u - step * t : flow.u;
            double v = alongU ? flow.v : flow.v - step * t;
            if (!terrain.supported(key, u, v)) continue;
            inside = alongU ? u : v;
            break;
        }
        if (Double.isNaN(inside)) return null;
        double outside = inside + step * 0.01;
        for (int i = 0; i < 6; ++i) {
            double mid = (inside + outside) * 0.5;
            double u = alongU ? mid : flow.u;
            double v = alongU ? flow.v : mid;
            if (terrain.supported(key, u, v)) inside = mid;
            else outside = mid;
        }
        double rim = (inside + outside) * 0.5;
        double across = alongU ? flow.v : flow.u;
        double insideU = alongU ? inside : across;
        double insideV = alongU ? across : inside;
        int blockU = (int) Math.floor(insideU);
        int blockV = (int) Math.floor(insideV);
        BlockPos edge = key.neighbor(blockU, blockV).pos();
        EnumFacing face = alongU
                ? (step > 0.0 ? EnumFacing.EAST : EnumFacing.WEST)
                : (step > 0.0 ? EnumFacing.SOUTH : EnumFacing.NORTH);
        double local = rim - (alongU ? blockU : blockV);
        int plane = (int) Math.round(Math.max(0.0, Math.min(1.0, local)) * 256.0);
        SurfaceKey side = new SurfaceKey(edge, face, plane);
        double sideU = (alongU ? insideV : insideU) - (alongU ? blockV : blockU);
        double sideV = key.plane() / 256.0 - LIP;
        if (sideV <= 0.0 || !terrain.supported(side, sideU, sideV)) return null;
        Vec3d front = side.point(sideU, sideV).add(side.normal().scale(0.01));
        if (terrain.solid(front) || terrain.fluid(front)) return null;
        double drift = Math.max(-0.01, Math.min(0.01, (alongU ? moveV : moveU) * 0.3));
        SurfaceFlow run = new SurfaceFlow(side, sideU, sideV, drift, -0.03,
                Math.max(0.06, Math.min(0.16, flow.radius * 0.7)), reserve, flow.wet,
                flow.seed ^ 0x5A11L);
        run.pigment = flow.pigment;
        run.rate = 0.05f;
        return run;
    }

    public static boolean covered(Terrain terrain, SurfaceKey key, double u, double v) {
        return key.wall() && terrain.solid(key.point(u, v).add(key.normal().scale(0.01)));
    }

    public static Terrain of(final World level) {
        return new Terrain() {
            @Override
            public boolean supported(SurfaceKey key, double u, double v) {
                int du = (int) Math.floor(u);
                int dv = (int) Math.floor(v);
                SurfaceKey block = key.neighbor(du, dv);
                if (!level.isBlockLoaded(block.pos(), false)) return true;
                return SurfaceGeometry.supports(level, block, u - du, v - dv);
            }

            @Override
            public boolean solid(Vec3d p) {
                BlockPos pos = new BlockPos(p.x, p.y, p.z);
                if (!level.isBlockLoaded(pos, false)) return true;
                double x = p.x - pos.getX();
                double y = p.y - pos.getY();
                double z = p.z - pos.getZ();
                for (AxisAlignedBB b : SurfaceGeometry.shape(level, pos)) {
                    if (x > b.minX && x < b.maxX && y > b.minY && y < b.maxY
                            && z > b.minZ && z < b.maxZ) return true;
                }
                return false;
            }

            @Override
            public boolean fluid(Vec3d p) {
                BlockPos pos = new BlockPos(p.x, p.y, p.z);
                return level.isBlockLoaded(pos, false)
                        && level.getBlockState(pos).getMaterial().isLiquid();
            }
        };
    }

    private EdgeSpill() {
    }

    public static interface Terrain {
        boolean supported(SurfaceKey var1, double var2, double var4);
        boolean solid(Vec3d var1);
        boolean fluid(Vec3d var1);
    }
}
