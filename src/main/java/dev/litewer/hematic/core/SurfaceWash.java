package dev.litewer.hematic.core;

import dev.litewer.hematic.SurfaceKey;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;

/** Removes cells of a blood canvas that lie under a water volume. */
public final class SurfaceWash {
    public static Result wash(BloodCanvas canvas, SurfaceKey key, List<AxisAlignedBB> volumes) {
        float amount = 0.0f;
        Vec3d first = null;
        int n = 24;
        Vec3d offset = key.normal().scale(0.02);
        Vec3d origin = key.point(0.0, 0.0).add(offset);
        EnumFacing.Axis axis = key.face().getAxis();
        for (AxisAlignedBB box : volumes) {
            double plane = axis == EnumFacing.Axis.X ? origin.x : (axis == EnumFacing.Axis.Y ? origin.y : origin.z);
            double min = axis == EnumFacing.Axis.X ? box.minX : (axis == EnumFacing.Axis.Y ? box.minY : box.minZ);
            double max = axis == EnumFacing.Axis.X ? box.maxX : (axis == EnumFacing.Axis.Y ? box.maxY : box.maxZ);
            if (plane < min || plane >= max) continue;
            double minU = (axis == EnumFacing.Axis.X ? box.minZ : box.minX) - (axis == EnumFacing.Axis.X ? origin.z : origin.x);
            double maxU = (axis == EnumFacing.Axis.X ? box.maxZ : box.maxX) - (axis == EnumFacing.Axis.X ? origin.z : origin.x);
            double minV = (axis == EnumFacing.Axis.Y ? box.minZ : box.minY) - (axis == EnumFacing.Axis.Y ? origin.z : origin.y);
            double maxV = (axis == EnumFacing.Axis.Y ? box.maxZ : box.maxY) - (axis == EnumFacing.Axis.Y ? origin.z : origin.y);
            int x0 = Math.max(0, (int) Math.ceil(minU * n - 0.5));
            int x1 = Math.min(n - 1, (int) Math.ceil(maxU * n - 0.5) - 1);
            int y0 = Math.max(0, (int) Math.ceil(minV * n - 0.5));
            int y1 = Math.min(n - 1, (int) Math.ceil(maxV * n - 0.5) - 1);
            for (int y = y0; y <= y1; ++y) {
                for (int x = x0; x <= x1; ++x) {
                    int i = x + y * n;
                    float mass = canvas.mass[i];
                    if (mass <= 0.0f) continue;
                    amount += mass;
                    canvas.liquid[i] = 0.0f;
                    canvas.mass[i] = 0.0f;
                    if (first == null) {
                        first = key.point((x + 0.5) / n, (y + 0.5) / n).add(offset);
                    }
                }
            }
        }
        if (amount > 0.0f) {
            ++canvas.revision;
        }
        return new Result(amount, first);
    }

    public static boolean contains(List<AxisAlignedBB> volumes, Vec3d point) {
        for (AxisAlignedBB box : volumes) {
            if (box.contains(point)) return true;
        }
        return false;
    }

    private SurfaceWash() {
    }

    public static final class Result {
        private final float amount;
        private final Vec3d point;

        public Result(float amount, Vec3d point) {
            this.amount = amount;
            this.point = point;
        }

        public float amount() {
            return this.amount;
        }

        public Vec3d point() {
            return this.point;
        }
    }
}
