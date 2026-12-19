package dev.litewer.hematic.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.util.math.Vec3d;

/** Generates visual gore chunks. */
public final class GorePattern {
    public static final int MAX_CHUNKS = 40;

    public static List<Chunk> emit(Kind kind, Vec3d origin, Vec3d direction, float strength,
                                   float scale, int pigment, long seed) {
        Random r = new Random(seed);
        double p = clamp(strength, 0.0, 1.0);
        double size = clamp(scale, 0.5, 1.8);
        Vec3d f = unit(direction, new Vec3d(0.0, 0.2, 1.0));
        Vec3d s = unit(f.crossProduct(new Vec3d(0.0, 1.0, 0.0)), new Vec3d(1.0, 0.0, 0.0));
        Vec3d u = unit(s.crossProduct(f), new Vec3d(0.0, 1.0, 0.0));
        int count = kind == Kind.HEAD ? (int) Math.round(11.0 + p * 11.0)
                : (int) Math.round(Math.min(40.0, (17.0 + p * 15.0) * Math.sqrt(size)));
        ArrayList<Chunk> out = new ArrayList<Chunk>(count);
        for (int i = 0; i < count; ++i) {
            Material m = material(kind, pigment, r);
            Vec3d dir;
            double speed;
            if (kind == Kind.HEAD) {
                double radial = 0.62 * Math.sqrt(r.nextDouble());
                double around = r.nextDouble() * Math.PI * 2.0;
                dir = f.scale(Math.cos(radial))
                        .add(s.scale(Math.sin(radial) * Math.cos(around)))
                        .add(u.scale(Math.sin(radial) * Math.sin(around) + 0.18));
                speed = (0.14 + p * 0.2) * (0.6 + r.nextDouble() * 0.7);
                if ((double) r.nextFloat() < 0.18) {
                    dir = new Vec3d((r.nextDouble() - 0.5) * 0.4, -0.2, (r.nextDouble() - 0.5) * 0.4);
                    speed = 0.05 + r.nextDouble() * 0.05;
                }
            } else {
                Vec3d any = new Vec3d(r.nextGaussian(), Math.abs(r.nextGaussian()) * 0.8, r.nextGaussian());
                dir = unit(any, u).add(f.scale(0.9)).add(0.0, 0.35, 0.0);
                speed = (0.18 + p * 0.3) * (0.55 + r.nextDouble() * 0.8);
            }
            dir = unit(dir, f);
            double base = (kind == Kind.HEAD ? 0.035 + r.nextDouble() * 0.04
                    : 0.05 + r.nextDouble() * 0.07) * (kind == Kind.HEAD ? 1.0 : size);
            float sx;
            float sy;
            float sz;
            switch (m) {
                case BONE:
                    if (kind == Kind.HEAD) {
                        sx = (float) (base * 1.1);
                        sy = (float) (base * 0.3);
                        sz = (float) (base * 0.8);
                    } else {
                        sx = (float) (base * 0.35);
                        sy = (float) (base * 0.35);
                        sz = (float) (base * 1.7);
                    }
                    break;
                case BRAIN:
                    sx = (float) (base * 1.15);
                    sy = (float) (base * 0.85);
                    sz = (float) (base * 1.0);
                    break;
                case ORGAN:
                    sx = (float) (base * 1.2);
                    sy = (float) (base * 0.7);
                    sz = (float) (base * 1.1);
                    break;
                default:
                    sx = (float) (base * (0.8 + r.nextDouble() * 0.5));
                    sy = (float) (base * (0.6 + r.nextDouble() * 0.5));
                    sz = (float) (base * (0.8 + r.nextDouble() * 0.5));
                    break;
            }
            Vec3d at = origin.add(dir.scale(0.05 + r.nextDouble() * 0.08));
            int rgb = pigment == 0 ? m.colors[r.nextInt(m.colors.length)]
                    : tint(FluidPalette.of(pigment).rgb, 0.55 + r.nextDouble() * 0.45);
            out.add(new Chunk(m, rgb, at.x, at.y, at.z, dir.x * speed, dir.y * speed, dir.z * speed,
                    sx, sy, sz, (float) (r.nextDouble() * Math.PI * 2.0),
                    (float) (r.nextDouble() * Math.PI), (float) ((r.nextDouble() - 0.5) * 0.9),
                    160 + r.nextInt(80)));
        }
        return out;
    }

    private static Material material(Kind kind, int pigment, Random r) {
        if (pigment != 0) return r.nextFloat() < 0.3f ? Material.ORGAN : Material.FLESH;
        float x = r.nextFloat();
        if (kind == Kind.HEAD) return x < 0.45f ? Material.BRAIN : (x < 0.8f ? Material.FLESH : Material.BONE);
        return x < 0.55f ? Material.FLESH : (x < 0.8f ? Material.ORGAN : Material.BONE);
    }

    private static int tint(int rgb, double k) {
        int r = (int) ((rgb >> 16 & 0xFF) * k);
        int g = (int) ((rgb >> 8 & 0xFF) * k);
        int b = (int) ((rgb & 0xFF) * k);
        return r << 16 | g << 8 | b;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static Vec3d unit(Vec3d v, Vec3d fallback) {
        return v != null && Double.isFinite(v.length()) && v.length() > 1.0E-10 ? v.normalize() : fallback;
    }

    private GorePattern() {
    }

    public static enum Kind {
        HEAD, BLAST
    }

    public static enum Material {
        BRAIN(new int[]{14264234, 13012885, 14990521, 12155523}),
        FLESH(new int[]{8130585, 9377826, 6949908, 10232105}),
        ORGAN(new int[]{5113870, 6032147, 4130315}),
        BONE(new int[]{15459281, 14471610, 15854558});

        final int[] colors;

        Material(int[] colors) {
            this.colors = colors;
        }
    }

    public static final class Chunk {
        public final Material material;
        public final int rgb;
        public final double x, y, z;
        public final double vx, vy, vz;
        public final float sx, sy, sz;
        public final float yaw, pitch, spin;
        public final int life;

        public Chunk(Material material, int rgb, double x, double y, double z,
                     double vx, double vy, double vz, float sx, float sy, float sz,
                     float yaw, float pitch, float spin, int life) {
            this.material = material;
            this.rgb = rgb;
            this.x = x; this.y = y; this.z = z;
            this.vx = vx; this.vy = vy; this.vz = vz;
            this.sx = sx; this.sy = sy; this.sz = sz;
            this.yaw = yaw; this.pitch = pitch; this.spin = spin;
            this.life = life;
        }
    }
}
