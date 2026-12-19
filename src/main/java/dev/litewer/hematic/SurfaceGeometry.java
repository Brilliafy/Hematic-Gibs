package dev.litewer.hematic;

import dev.litewer.hematic.core.BloodCanvas;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.block.state.IBlockState;

/**
 * Computes exposed collision surface cells. 1.12 blocks expose their collision
 * boxes through addCollisionBoxToList, giving accurate fence/wall/snow shapes.
 */
public final class SurfaceGeometry {
    private static final AxisAlignedBB FULL_LOCAL = new AxisAlignedBB(0, 0, 0, 1, 1, 1);

    public static List<AxisAlignedBB> shape(World level, BlockPos pos) {
        IBlockState state = level.getBlockState(pos);
        List<AxisAlignedBB> worldBoxes = new ArrayList<AxisAlignedBB>(2);
        try {
            state.getBlock().addCollisionBoxToList(state, level, pos, new AxisAlignedBB(pos), worldBoxes, (Entity) null, false);
        } catch (RuntimeException ignored) {
            worldBoxes.clear();
        }
        if (worldBoxes.isEmpty()) {
            AxisAlignedBB box = state.getCollisionBoundingBox(level, pos);
            if (box != null && box != net.minecraft.block.Block.NULL_AABB) {
                worldBoxes.add(box.offset(pos.getX(), pos.getY(), pos.getZ()));
            }
        }
        if (worldBoxes.isEmpty()) return Collections.emptyList();
        List<AxisAlignedBB> local = new ArrayList<AxisAlignedBB>(worldBoxes.size());
        for (AxisAlignedBB b : worldBoxes) {
            AxisAlignedBB l = new AxisAlignedBB(
                    b.minX - pos.getX(), b.minY - pos.getY(), b.minZ - pos.getZ(),
                    b.maxX - pos.getX(), b.maxY - pos.getY(), b.maxZ - pos.getZ());
            local.add(l);
        }
        return local;
    }

    private static boolean exposed(List<AxisAlignedBB> boxes, SurfaceKey key, double u, double v) {
        double x;
        double y;
        double z;
        double plane = key.plane() / 256.0;
        switch (key.face().getAxis()) {
            case X:
                x = plane;
                y = v;
                z = u;
                break;
            case Y:
                x = u;
                y = plane;
                z = v;
                break;
            default:
                x = u;
                y = v;
                z = plane;
                break;
        }
        int nx = key.face().getXOffset();
        int ny = key.face().getYOffset();
        int nz = key.face().getZOffset();
        return contains(boxes, x - nx * 0.003, y - ny * 0.003, z - nz * 0.003)
                && !contains(boxes, x + nx * 0.003, y + ny * 0.003, z + nz * 0.003);
    }

    public static boolean refresh(World level, SurfaceKey key, BloodCanvas canvas) {
        List<AxisAlignedBB> boxes = shape(level, key.pos());
        boolean removed = false;
        for (int v = 0; v < 24; ++v) {
            for (int u = 0; u < 24; ++u) {
                int i = u + v * 24;
                canvas.supported[i] = exposed(boxes, key, (u + 0.5) / 24.0, (v + 0.5) / 24.0);
                if (!canvas.supported[i]) {
                    removed |= canvas.mass[i] != 0.0f || canvas.liquid[i] != 0.0f;
                    canvas.liquid[i] = 0.0f;
                    canvas.mass[i] = 0.0f;
                }
            }
        }
        return removed;
    }

    public static boolean supports(World level, SurfaceKey key, double u, double v) {
        return exposed(shape(level, key.pos()), key, u, v);
    }

    public static List<Rect> faces(World level, SurfaceKey key) {
        List<AxisAlignedBB> boxes = shape(level, key.pos());
        TreeSet<Double> us = new TreeSet<Double>();
        TreeSet<Double> vs = new TreeSet<Double>();
        us.add(0.0);
        us.add(1.0);
        vs.add(0.0);
        vs.add(1.0);
        for (AxisAlignedBB b : boxes) {
            double a = key.face().getAxis() == EnumFacing.Axis.X ? b.minZ : b.minX;
            double c = key.face().getAxis() == EnumFacing.Axis.X ? b.maxZ : b.maxX;
            double d = key.face().getAxis() == EnumFacing.Axis.Y ? b.minZ : b.minY;
            double e = key.face().getAxis() == EnumFacing.Axis.Y ? b.maxZ : b.maxY;
            us.add(Math.max(0.0, Math.min(1.0, a)));
            us.add(Math.max(0.0, Math.min(1.0, c)));
            vs.add(Math.max(0.0, Math.min(1.0, d)));
            vs.add(Math.max(0.0, Math.min(1.0, e)));
        }
        Double[] u = us.toArray(new Double[0]);
        Double[] v = vs.toArray(new Double[0]);
        ArrayList<Rect> result = new ArrayList<Rect>();
        for (int y = 0; y < v.length - 1; ++y) {
            int x = 0;
            while (x < u.length - 1) {
                if (!exposed(boxes, key, (u[x] + u[x + 1]) * 0.5, (v[y] + v[y + 1]) * 0.5)) {
                    ++x;
                    continue;
                }
                int start = x++;
                while (x < u.length - 1 && exposed(boxes, key,
                        (u[x] + u[x + 1]) * 0.5, (v[y] + v[y + 1]) * 0.5)) {
                    ++x;
                }
                Rect r = new Rect(u[start], v[y], u[x], v[y + 1]);
                boolean merged = false;
                for (int i = 0; i < result.size(); ++i) {
                    Rect p = result.get(i);
                    if (p.u0 == r.u0 && p.u1 == r.u1 && p.v1 == r.v0) {
                        result.set(i, new Rect(p.u0, p.v0, p.u1, r.v1));
                        merged = true;
                        break;
                    }
                }
                if (!merged) result.add(r);
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static boolean contains(List<AxisAlignedBB> boxes, double x, double y, double z) {
        for (AxisAlignedBB b : boxes) {
            if (x > b.minX - 1.0E-7 && x < b.maxX + 1.0E-7
                    && y > b.minY - 1.0E-7 && y < b.maxY + 1.0E-7
                    && z > b.minZ - 1.0E-7 && z < b.maxZ + 1.0E-7) {
                return true;
            }
        }
        return false;
    }

    private SurfaceGeometry() {
    }

    public static final class Rect {
        public final double u0;
        public final double v0;
        public final double u1;
        public final double v1;

        public Rect(double u0, double v0, double u1, double v1) {
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
        }

        public double u0() { return this.u0; }
        public double v0() { return this.v0; }
        public double u1() { return this.u1; }
        public double v1() { return this.v1; }
    }
}
