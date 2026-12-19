package dev.litewer.hematic.client;

import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.Ballistics;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.function.ToIntFunction;
import net.minecraft.util.math.Vec3d;

/** Client-side mist droplets spawned from impact bursts. */
public final class ImpactMist {
    private static final int MAX = 360;
    private static final List<Ballistics.Drop> MIST = new ArrayList<Ballistics.Drop>();
    private static final Random RANDOM = new Random();

    public static void spawn(List<Ballistics.Drop> burst) {
        if (burst.size() < 5) return;
        boolean arcade = HematicConfig.spatter == HematicConfig.SpatterStyle.ARCADE;
        int count = Math.min(360 - MIST.size(), arcade ? Math.min(130, burst.size() * 4) : Math.min(64, burst.size() * 2));
        for (int i = 0; i < count; ++i) {
            Ballistics.Drop source = burst.get(RANDOM.nextInt(burst.size()));
            Vec3d v = new Vec3d(source.vx, source.vy, source.vz);
            double speed = v.length();
            Vec3d dir = speed < 1.0E-4
                    ? new Vec3d(RANDOM.nextGaussian(), RANDOM.nextGaussian() + 0.5, RANDOM.nextGaussian()).normalize()
                    : v.scale(1.0 / speed);
            dir = dir.add(RANDOM.nextGaussian() * 0.32, RANDOM.nextGaussian() * 0.32,
                    RANDOM.nextGaussian() * 0.32).normalize();
            double fly = (Math.max(0.06, speed) * (1.2 + RANDOM.nextDouble() * 1.3) + 0.04) * (arcade ? 1.45 : 1.0);
            Ballistics.Drop d = new Ballistics.Drop(source.x, source.y, source.z,
                    dir.x * fly, dir.y * fly, dir.z * fly, (float) (0.4 + RANDOM.nextDouble() * 0.6));
            d.pigment = source.pigment;
            d.link = (arcade ? 8 : 5) + RANDOM.nextInt(arcade ? 14 : 10);
            d.delay = RANDOM.nextBoolean() ? 0.0f : (float) (RANDOM.nextDouble() * RANDOM.nextDouble());
            MIST.add(d);
        }
    }

    public static void tick() {
        Iterator<Ballistics.Drop> it = MIST.iterator();
        while (it.hasNext()) {
            Ballistics.Drop d = it.next();
            if (d.delay >= 1.0f) {
                d.delay -= 1.0f;
                continue;
            }
            d.delay = 0.0f;
            if (++d.age > d.link) {
                it.remove();
                continue;
            }
            d.ox = d.x;
            d.oy = d.y;
            d.oz = d.z;
            d.x += d.vx;
            d.y += d.vy;
            d.z += d.vz;
            d.vx *= 0.74;
            d.vz *= 0.74;
            d.vy = d.vy * 0.74 - 0.006;
        }
    }

    public static void render(float partial, boolean pixel, Vec3d camera,
                              ToIntFunction<Vec3d> lighting, LiquidMesh.Sink sink) {
        for (Ballistics.Drop d : MIST) {
            if (d.delay > 0.0f) continue;
            Vec3d p = new Vec3d(d.ox + (d.x - d.ox) * partial,
                    d.oy + (d.y - d.oy) * partial, d.oz + (d.z - d.oz) * partial);
            if (p.squareDistanceTo(camera) > 2304.0) continue;
            float life = 1.0f - (d.age + partial) / (d.link + 1.0f);
            if (life <= 0.0f) continue;
            sink.pigment(d.pigment);
            LiquidMesh.bead(d, p, (float) (0.0045 * d.volume * Math.sqrt(life) + 0.0015),
                    pixel, camera, lighting.applyAsInt(p), sink);
        }
    }

    public static void clear() {
        MIST.clear();
    }

    private ImpactMist() {
    }
}
