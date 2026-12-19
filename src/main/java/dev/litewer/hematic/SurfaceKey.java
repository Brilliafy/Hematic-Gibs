package dev.litewer.hematic;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/**
 * Identifies one 24x24 blood canvas on a block face, including fractional
 * offset planes (used for snow layers and edge spills).
 */
public final class SurfaceKey {
    private final BlockPos pos;
    private final EnumFacing face;
    private final int plane;

    public SurfaceKey(BlockPos pos, EnumFacing face, int plane) {
        this.pos = new BlockPos(pos.getX(), pos.getY(), pos.getZ());
        this.face = face;
        this.plane = Math.max(0, Math.min(256, plane));
    }

    public BlockPos pos() {
        return this.pos;
    }

    public EnumFacing face() {
        return this.face;
    }

    public int plane() {
        return this.plane;
    }

    public static SurfaceKey of(RayTraceResult hit) {
        Vec3d p = hit.hitVec.subtract(hit.getBlockPos().getX(), hit.getBlockPos().getY(), hit.getBlockPos().getZ());
        double axis;
        switch (hit.sideHit.getAxis()) {
            case X:
                axis = p.x;
                break;
            case Y:
                axis = p.y;
                break;
            default:
                axis = p.z;
                break;
        }
        return new SurfaceKey(hit.getBlockPos(), hit.sideHit, (int) Math.round(axis * 256.0));
    }

    public Vec3d point(double u, double v) {
        double p = this.plane / 256.0;
        double x = this.pos.getX();
        double y = this.pos.getY();
        double z = this.pos.getZ();
        switch (this.face.getAxis()) {
            case X:
                return new Vec3d(x + p, y + v, z + u);
            case Y:
                return new Vec3d(x + u, y + p, z + v);
            default:
                return new Vec3d(x + u, y + v, z + p);
        }
    }

    public double u(Vec3d p) {
        return this.face.getAxis() == EnumFacing.Axis.X ? p.z - this.pos.getZ() : p.x - this.pos.getX();
    }

    public double v(Vec3d p) {
        return this.face.getAxis() == EnumFacing.Axis.Y ? p.z - this.pos.getZ() : p.y - this.pos.getY();
    }

    public Vec3d normal() {
        return new Vec3d(this.face.getXOffset(), this.face.getYOffset(), this.face.getZOffset());
    }

    public boolean wall() {
        return this.face.getAxis() != EnumFacing.Axis.Y;
    }

    public SurfaceKey neighbor(int du, int dv) {
        switch (this.face.getAxis()) {
            case X:
                return new SurfaceKey(this.pos.add(0, dv, du), this.face, this.plane);
            case Y:
                return new SurfaceKey(this.pos.add(du, 0, dv), this.face, this.plane);
            default:
                return new SurfaceKey(this.pos.add(du, dv, 0), this.face, this.plane);
        }
    }

    public long chunk() {
        return ChunkPos.asLong(this.pos.getX() >> 4, this.pos.getZ() >> 4);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SurfaceKey)) return false;
        SurfaceKey k = (SurfaceKey) o;
        return this.plane == k.plane && this.face == k.face && this.pos.equals(k.pos);
    }

    @Override
    public int hashCode() {
        int r = this.pos.hashCode();
        r = 31 * r + this.face.hashCode();
        r = 31 * r + this.plane;
        return r;
    }

    @Override
    public String toString() {
        return "SurfaceKey[" + this.pos + "," + this.face + "," + this.plane + "]";
    }
}
