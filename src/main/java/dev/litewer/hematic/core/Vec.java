package dev.litewer.hematic.core;

import net.minecraft.util.math.Vec3d;

/** Small 1.12.2-compatible vector helpers replacing newer Minecraft Vec3 methods. */
public final class Vec {
    private Vec() {
    }

    public static Vec3d lerp(Vec3d a, Vec3d b, double t) {
        return new Vec3d(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
    }

    public static double horizontalDistance(Vec3d a, Vec3d b) {
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public static Vec3d yRot(Vec3d v, float radians) {
        float c = (float) Math.cos(radians);
        float s = (float) Math.sin(radians);
        return new Vec3d(v.x * c + v.z * s, v.y, v.z * c - v.x * s);
    }

    public static Vec3d fromVec3i(net.minecraft.util.math.Vec3i v) {
        return new Vec3d(v.getX(), v.getY(), v.getZ());
    }

    public static Vec3d axis(EnumFacingRef ref) {
        return new Vec3d(ref.x, ref.y, ref.z);
    }
}
