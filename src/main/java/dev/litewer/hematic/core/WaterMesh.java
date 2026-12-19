package dev.litewer.hematic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;

/** Builds clipped quads for dissolved blood clouds. */
public final class WaterMesh {
    public static final int MAX_QUADS = 192;
    private static final float[][] UV = new float[][]{{0.0f, 1.0f}, {1.0f, 1.0f}, {1.0f, 0.0f}, {0.0f, 0.0f}};

    public static int render(WaterDissolve.Pool pool, float partial, Vec3d camera, boolean pixel, double range,
                             ToIntFunction<Vec3d> lighting, Sink sink) {
        ArrayList<WaterDissolve.Node> nodes = new ArrayList<WaterDissolve.Node>();
        for (WaterDissolve.Cloud cloud : pool.clouds) {
            for (WaterDissolve.Node n2 : cloud.nodes) {
                if (n2.position.squareDistanceTo(camera) < range * range) nodes.add(n2);
            }
        }
        Collections.sort(nodes, new Comparator<WaterDissolve.Node>() {
            @Override
            public int compare(WaterDissolve.Node a, WaterDissolve.Node b) {
                return Double.compare(b.position.squareDistanceTo(camera), a.position.squareDistanceTo(camera));
            }
        });
        int quads = 0;
        for (WaterDissolve.Node n3 : nodes) {
            float alpha = (float) n3.opacity(partial);
            if ((double) alpha < 0.001) continue;
            Vec3d p = Vec.lerp(n3.previous, n3.position, (double) partial);
            Vec3d view = camera.subtract(p).normalize();
            if (view.length() < 0.1) continue;
            Vec3d axis = n3.velocity.add(Math.cos(n3.phase) * 0.012, -0.018, Math.sin(n3.phase) * 0.012);
            axis = axis.subtract(view.scale(axis.dotProduct(view))).normalize();
            if (axis.length() < 0.1) {
                axis = new Vec3d(0.0, 1.0, 0.0).subtract(view.scale(view.y)).normalize();
            }
            if (axis.length() < 0.1) axis = new Vec3d(1.0, 0.0, 0.0);
            Vec3d side = axis.crossProduct(view).normalize();
            double angle = Math.sin((n3.age - 1.0 + partial) * 0.08 + n3.phase) * 0.18;
            axis = axis.scale(Math.cos(angle)).add(side.scale(Math.sin(angle))).normalize();
            side = axis.crossProduct(view).normalize();
            double radius = n3.radius(partial);
            Vec3d along = axis.scale(radius * 1.15);
            Vec3d across = side.scale(radius * 0.95);
            Vec3d[] points = new Vec3d[]{
                    p.subtract(across).subtract(along), p.add(across).subtract(along),
                    p.add(across).add(along), p.subtract(across).add(along)};
            FluidPalette color = FluidPalette.of(n3.pigment);
            quads += clipped(points, n3.water,
                    n3.pigment == 0 ? (pixel ? 0.74f : 0.64f) : color.red(),
                    n3.pigment == 0 ? (pixel ? 0.035f : 0.025f) : color.green(),
                    n3.pigment == 0 ? (pixel ? 0.085f : 0.055f) : color.blue(),
                    alpha, lighting.applyAsInt(p), 192 - quads, sink);
            if (quads >= 192) return quads;
        }
        for (WaterDissolve.Cloud cloud : pool.clouds) {
            if (!cloud.surface || cloud.age >= 22 || cloud.nodes.isEmpty()) continue;
            WaterDissolve.Node first = cloud.nodes.get(0);
            Vec3d c = Vec.lerp(first.previous, first.position, (double) partial);
            if (c.squareDistanceTo(camera) > range * range) continue;
            double radius = 0.12 + ((cloud.age - 1) + partial) * 0.02;
            double y = cloud.surfaceY;
            float alpha = (float) (0.35 * first.strength
                    * Math.pow(Math.max(0.0, 1.0 - ((cloud.age - 1) + partial) / 22.0), 1.6));
            Vec3d[] p = new Vec3d[]{
                    new Vec3d(c.x - radius, y, c.z - radius * 0.65),
                    new Vec3d(c.x + radius, y, c.z - radius * 0.65),
                    new Vec3d(c.x + radius, y, c.z + radius * 0.65),
                    new Vec3d(c.x - radius, y, c.z + radius * 0.65)};
            FluidPalette color = FluidPalette.of(first.pigment);
            quads += clipped(p, first.water,
                    first.pigment == 0 ? 0.6f : color.red(),
                    first.pigment == 0 ? 0.025f : color.green(),
                    first.pigment == 0 ? 0.06f : color.blue(),
                    alpha, lighting.applyAsInt(c), 192 - quads, sink);
            if (quads >= 192) break;
        }
        return quads;
    }

    public static int clipped(Vec3d[] points, List<AxisAlignedBB> volumes, float red, float green,
                              float blue, float alpha, int light, int budget, Sink sink) {
        if (budget <= 0 || alpha <= 0.0f) return 0;
        for (AxisAlignedBB box : volumes) {
            boolean inside = true;
            for (Vec3d p : points) inside &= contains(box, p);
            if (!inside) continue;
            for (int i = 0; i < 4; ++i) {
                sink.vertex(points[i], UV[i][0], UV[i][1], red, green, blue, alpha, light);
            }
            return 1;
        }
        int count = 0;
        for (AxisAlignedBB box : volumes) {
            List<Vertex> polygon = new ArrayList<Vertex>(4);
            for (int i = 0; i < 4; ++i) polygon.add(new Vertex(points[i], UV[i][0], UV[i][1]));
            for (int axis = 0; axis < 3 && !polygon.isEmpty(); ++axis) {
                polygon = clip(polygon, axis, min(box, axis), true);
                polygon = clip(polygon, axis, max(box, axis), false);
            }
            if (polygon.size() < 3) continue;
            int i = 1;
            while (i + 1 < polygon.size() && count < budget) {
                Vertex v0 = polygon.get(0);
                Vertex v1 = polygon.get(i);
                Vertex v2 = polygon.get(i + 1);
                for (Vertex v : new Vertex[]{v0, v1, v2, v2}) {
                    sink.vertex(v.p, v.u, v.v, red, green, blue, alpha, light);
                }
                ++count;
                ++i;
            }
            if (count >= budget) break;
        }
        return count;
    }

    private static List<Vertex> clip(List<Vertex> input, int axis, double boundary, boolean minimum) {
        ArrayList<Vertex> out = new ArrayList<Vertex>(input.size() + 1);
        if (input.isEmpty()) return out;
        Vertex previous = input.get(input.size() - 1);
        double before = (coordinate(previous.p, axis) - boundary) * (minimum ? 1.0 : -1.0);
        for (Vertex current : input) {
            double after = (coordinate(current.p, axis) - boundary) * (minimum ? 1.0 : -1.0);
            boolean a = before >= -1.0E-9;
            boolean b = after >= -1.0E-9;
            if (a != b) {
                double t = Numbers.clamp(before / (before - after), 0.0, 1.0);
                out.add(new Vertex(Vec.lerp(previous.p, current.p, t),
                        (float) (previous.u + (current.u - previous.u) * t),
                        (float) (previous.v + (current.v - previous.v) * t)));
            }
            if (b) out.add(current);
            previous = current;
            before = after;
        }
        return out;
    }

    private static boolean contains(AxisAlignedBB b, Vec3d p) {
        return p.x >= b.minX - 1.0E-9 && p.x <= b.maxX + 1.0E-9
                && p.y >= b.minY - 1.0E-9 && p.y <= b.maxY + 1.0E-9
                && p.z >= b.minZ - 1.0E-9 && p.z <= b.maxZ + 1.0E-9;
    }

    private static double coordinate(Vec3d p, int axis) {
        return axis == 0 ? p.x : (axis == 1 ? p.y : p.z);
    }

    private static double min(AxisAlignedBB b, int axis) {
        return axis == 0 ? b.minX : (axis == 1 ? b.minY : b.minZ);
    }

    private static double max(AxisAlignedBB b, int axis) {
        return axis == 0 ? b.maxX : (axis == 1 ? b.maxY : b.maxZ);
    }

    private WaterMesh() {
    }

    public static interface Sink {
        public void vertex(Vec3d var1, float var2, float var3, float var4, float var5, float var6, float var7, int var8);
    }

    private static final class Vertex {
        final Vec3d p;
        final float u;
        final float v;

        Vertex(Vec3d p, float u, float v) {
            this.p = p;
            this.u = u;
            this.v = v;
        }
    }
}
