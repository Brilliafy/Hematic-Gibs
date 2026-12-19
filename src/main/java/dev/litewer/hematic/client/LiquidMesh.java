package dev.litewer.hematic.client;

import dev.litewer.hematic.core.Ballistics;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Ribbon/bead mesh generation for flying blood droplets. */
public final class LiquidMesh {
    private static final IdentityHashMap<Ballistics.Drop, Ballistics.Drop> NEXT =
            new IdentityHashMap<Ballistics.Drop, Ballistics.Drop>();
    private static int topology;

    private static void prepare(List<Ballistics.Drop> drops) {
        int hash = drops.size();
        for (Ballistics.Drop d2 : drops) {
            hash = 31 * hash + System.identityHashCode(d2) + (d2.delay > 0.0f ? 7 : 0) + d2.age;
        }
        if (hash == topology) return;
        topology = hash;
        NEXT.clear();
        HashMap<Long, List<Ballistics.Drop>> jets = new HashMap<Long, List<Ballistics.Drop>>();
        for (Ballistics.Drop d3 : drops) {
            if (d3.jet == 0L || d3.delay != 0.0f || d3.age <= 0 || d3.age >= 17) continue;
            List<Ballistics.Drop> list = jets.get(d3.jet);
            if (list == null) {
                list = new ArrayList<Ballistics.Drop>();
                jets.put(d3.jet, list);
            }
            list.add(d3);
        }
        for (List<Ballistics.Drop> list : jets.values()) {
            Collections.sort(list, new Comparator<Ballistics.Drop>() {
                @Override
                public int compare(Ballistics.Drop a, Ballistics.Drop b) {
                    return Integer.compare(a.link, b.link);
                }
            });
            int i = 0;
            while (i + 1 < list.size()) {
                Ballistics.Drop a = list.get(i);
                Ballistics.Drop c = list.get(i + 1);
                if (c.link == a.link + 1 && a.age < 14) NEXT.put(a, c);
                ++i;
            }
        }
    }

    public static void render(List<Ballistics.Drop> drops, float partial, int detail, boolean pixel,
                              Vec3d camera, boolean lod, ToIntFunction<Vec3d> lighting, Sink sink) {
        prepare(drops);
        for (Ballistics.Drop d : drops) {
            if (d.delay > 0.0f || d.age <= 0 && d.anchored) continue;
            sink.pigment(d.pigment);
            Vec3d p = point(d, partial);
            double distance = p.squareDistanceTo(camera);
            if (distance > 9216.0 || lod && distance > 1024.0 && d.jet == 0L && d.volume < 0.08) continue;
            Ballistics.Drop next = NEXT.get(d);
            boolean linked = false;
            float width = (float) MathHelper.clamp(0.004 + Math.cbrt(d.volume) * 0.020, 0.006, 0.050);
            if (next != null) {
                Vec3d q = point(next, partial);
                if (p.squareDistanceTo(q) < 0.9) {
                    ribbon(p, q, width, camera, lighting.applyAsInt(p), sink);
                    linked = true;
                }
            }
            if (!linked) bead(d, p, width, pixel, camera, lighting.applyAsInt(p), sink);
        }
    }

    public static void bead(Ballistics.Drop d, Vec3d p, float width, boolean pixel,
                            Vec3d camera, int light, Sink sink) {
        Vec3d velocity = new Vec3d(d.vx, d.vy, d.vz);
        double speed = velocity.length();
        Vec3d axis = speed < 1.0E-4 ? new Vec3d(0.0, -1.0, 0.0) : velocity.scale(1.0 / speed);
        Vec3d toCamera = camera.subtract(p).normalize();
        Vec3d side = axis.crossProduct(toCamera);
        if (side.length() < 1.0E-4) side = new Vec3d(1.0, 0.0, 0.0);
        side = side.normalize();
        Vec3d up = toCamera.crossProduct(side).normalize();
        Vec3d across = side.scale(width);
        Vec3d along = (pixel ? up : axis).scale(width * (1.0 + Math.min(0.6, speed * 1.5)));
        quad(p.subtract(across).subtract(along), p.add(across).subtract(along),
                p.add(across).add(along), p.subtract(across).add(along), toCamera, light, sink);
        double tail = MathHelper.clamp(speed * 0.75, 0.0, 0.32);
        if (tail < width * 1.2) return;
        Vec3d end = p.subtract(axis.scale(tail + width));
        Vec3d mid = p.subtract(axis.scale((tail + width) * 0.5));
        Vec3d thin = side.scale(width * 0.45);
        Vec3d half = axis.scale((tail + width) * 0.5);
        quad(mid.subtract(thin).subtract(half), mid.add(thin).subtract(half),
                mid.add(thin).add(half), mid.subtract(thin).add(half), toCamera, light, sink);
    }

    private static Vec3d point(Ballistics.Drop d, float t) {
        return new Vec3d(d.ox + (d.x - d.ox) * t, d.oy + (d.y - d.oy) * t, d.oz + (d.z - d.oz) * t);
    }

    private static void ribbon(Vec3d a, Vec3d b, double width, Vec3d camera, int light, Sink sink) {
        Vec3d axis = b.subtract(a);
        Vec3d view = camera.subtract(a).normalize();
        Vec3d side = axis.crossProduct(view).normalize().scale(width);
        if (side.length() < 1.0E-10) return;
        quad(a.subtract(side), a.add(side), b.add(side), b.subtract(side), view, light, sink);
    }

    private static void quad(Vec3d a, Vec3d b, Vec3d c, Vec3d d, Vec3d n, int light, Sink sink) {
        sink.vertex(a, n, 0.0f, 0.0f, 1.0f, light);
        sink.vertex(b, n, 1.0f, 0.0f, 1.0f, light);
        sink.vertex(c, n, 1.0f, 1.0f, 1.0f, light);
        sink.vertex(d, n, 0.0f, 1.0f, 1.0f, light);
    }

    public static void clear() {
        NEXT.clear();
        topology = 0;
    }

    private LiquidMesh() {
    }

    public static interface Sink {
        void vertex(Vec3d p, Vec3d n, float u, float v, float tint, int light);

        default void pigment(int id) {
        }
    }
}
