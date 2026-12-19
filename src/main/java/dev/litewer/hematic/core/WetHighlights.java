package dev.litewer.hematic.core;

import dev.litewer.hematic.SurfaceKey;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;

/** GGX wet highlight maths and mesh generation. */
public final class WetHighlights {
    public static final int GRID = 8;
    public static final int MAX_SURFACES = 96;
    public static final float MAX_ALPHA = 0.16f;
    public static final float ALPHA_GAIN = 4.0f;
    public static final double RANGE = 24.0;

    public static Sun sun(double angle, double rotation, double rain, double moonBrightness, boolean skylight) {
        double y = Math.cos(angle);
        double s = Math.sin(angle);
        double r = Math.toRadians(rotation);
        boolean day = y >= 0.0;
        double sign = day ? 1.0 : -1.0;
        Vec3d direction = new Vec3d(-s * sign, y * Math.cos(r) * sign, -y * Math.sin(r) * sign).normalize();
        double elevation = Math.max(0.0, direction.y);
        double horizon = smooth(elevation / 0.12);
        float strength = skylight ? (float) (horizon * (1.0 - 0.9 * clamp(rain))
                * (day ? 1.0 : 0.075 * clamp(moonBrightness))) : 0.0f;
        double warm = day ? 1.0 - smooth(elevation / 0.55) : 0.0;
        return new Sun(direction, day ? 1.0f : 0.65f,
                day ? (float) (0.96 - 0.28 * warm) : 0.77f,
                day ? (float) (0.88 - 0.42 * warm) : 1.0f, strength);
    }

    public static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static double smooth(double value) {
        double t = clamp(value);
        return t * t * (3.0 - 2.0 * t);
    }

    public static float response(Vec3d normal, Vec3d view, Vec3d light, double wetness, double strength) {
        return response(normal, view.x, view.y, view.z, light, wetness, strength);
    }

    private static float response(Vec3d normal, double vx, double vy, double vz, Vec3d light,
                                  double wetness, double strength) {
        double wet = clamp(wetness);
        double length = vx * vx + vy * vy + vz * vz;
        if (wet < 0.005 || strength <= 0.0 || length < 1.0E-12) return 0.0f;
        double inv = 1.0 / Math.sqrt(length);
        vx *= inv;
        vy *= inv;
        vz *= inv;
        double nv = normal.x * vx + normal.y * vy + normal.z * vz;
        double nl = normal.dotProduct(light);
        if (nv <= 0.0 || nl <= 0.0) return 0.0f;
        double hx = vx + light.x;
        double hy = vy + light.y;
        double hz = vz + light.z;
        inv = 1.0 / Math.sqrt(Math.max(1.0E-12, hx * hx + hy * hy + hz * hz));
        hx *= inv;
        hy *= inv;
        hz *= inv;
        double nh = Math.max(0.0, normal.x * hx + normal.y * hy + normal.z * hz);
        double vh = Math.max(0.0, vx * hx + vy * hy + vz * hz);
        double roughness = 0.13 + 0.35 * (1.0 - wet);
        double a = roughness * roughness;
        double a2 = a * a;
        double denominator = nh * nh * (a2 - 1.0) + 1.0;
        double distribution = a2 / (Math.PI * denominator * denominator);
        double k = (roughness + 1.0) * (roughness + 1.0) / 8.0;
        double visibility = nv / (nv * (1.0 - k) + k) * (nl / (nl * (1.0 - k) + k));
        double fresnel = 0.028 + 0.972 * Math.pow(1.0 - vh, 5.0);
        double energy = distribution * visibility * fresnel / (4.0 * Math.max(0.025, nv)) * strength * wet * wet;
        return (float) (0.16f * -Math.expm1(-energy * 2.0));
    }

    public static Vec3d normal(SurfaceKey key, double u, double v) {
        Vec3d p = key.point(u, v);
        double a = key.face().getAxis() == EnumFacing.Axis.X ? p.z : p.x;
        double b = key.face().getAxis() == EnumFacing.Axis.Y ? p.z : p.y;
        double du = 0.016 * Math.cos(a * 11.3 + b * 3.7) + 0.009 * Math.cos(a * 23.1 - b * 9.2);
        double dv = 0.016 * Math.sin(b * 12.7 - a * 2.9) + 0.009 * Math.sin(b * 21.7 + a * 7.1);
        Vec3d tangent = key.face().getAxis() == EnumFacing.Axis.X
                ? new Vec3d(0.0, dv, du)
                : (key.wall() ? new Vec3d(du, dv, 0.0) : new Vec3d(du, 0.0, dv));
        return key.normal().add(tangent).normalize();
    }

    public static void mesh(Patch patch, Vec3d camera, Sun sun, double wetness, double exposure, Sink sink) {
        if (wetness < 0.005 || exposure <= 0.0 || sun.strength <= 0.0f) return;
        SurfaceKey key = patch.key;
        int side = patch.cols + 1;
        float[] alpha = patch.alpha;
        boolean any = false;
        for (int y = 0; y <= patch.rows; ++y) {
            for (int x = 0; x <= patch.cols; ++x) {
                int index = x + y * side;
                Vec3d point = patch.points[index];
                float value = response(patch.normals[index],
                        camera.x - point.x, camera.y - point.y, camera.z - point.z,
                        sun.direction, wetness, (double) sun.strength * exposure);
                alpha[index] = value;
                any |= value >= 0.003921569f;
            }
        }
        if (!any) return;
        boolean forward = key.face() == EnumFacing.SOUTH || key.face() == EnumFacing.DOWN
                || key.face() == EnumFacing.WEST;
        int[][] corners;
        if (forward) {
            corners = new int[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        } else {
            corners = new int[][]{{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        }
        Vec3d n = key.normal();
        for (int y = 0; y < patch.rows; ++y) {
            for (int x = 0; x < patch.cols; ++x) {
                if (Math.max(Math.max(alpha[x + y * side], alpha[x + 1 + y * side]),
                        Math.max(alpha[x + (y + 1) * side], alpha[x + 1 + (y + 1) * side])) < 0.003921569f) continue;
                for (int[] c : corners) {
                    int gx = x + c[0];
                    int gy = y + c[1];
                    double u = patch.u0 + (double) gx / patch.cols * (patch.u1 - patch.u0);
                    double v = patch.v0 + (double) gy / patch.rows * (patch.v1 - patch.v0);
                    sink.vertex(patch.points[gx + gy * side], n, u, v, alpha[gx + gy * side]);
                }
            }
        }
    }

    public static int mask(int previous, int current, int blend, boolean pixel, long x, long y) {
        int rgba = CompatibleMaterial.pixel(previous, current, blend, pixel);
        int coverage = rgba >>> 24;
        double wet = (double) ((previous >>> 8 & 0xFF) * (255 - blend)
                + (current >>> 8 & 0xFF) * blend) / 65025.0;
        double grain = 1.0;
        if (pixel) {
            long hash = x * 7146057691288625177L ^ y * -7046029254386353131L;
            hash = (hash ^ hash >>> 30) * -4658895280553007687L;
            hash = (hash ^ hash >>> 27) * -7723592293110705685L;
            hash ^= hash >>> 31;
            double noise = (double) (hash & 0xFFL) / 255.0;
            grain = 0.12 + 0.88 * noise * noise * noise * noise;
        }
        int color = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int base = rgba >>> shift & 0xFF;
            color |= Math.round((float) base + (float) (255 - base) / 4.0f) << shift;
        }
        return (int) Math.round((double) coverage * wet * wet * grain) << 24 | color;
    }

    private WetHighlights() {
    }

    public static final class Sun {
        public final Vec3d direction;
        public final float red;
        public final float green;
        public final float blue;
        public final float strength;

        public Sun(Vec3d direction, float red, float green, float blue, float strength) {
            this.direction = direction;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.strength = strength;
        }
    }

    public static final class Patch {
        public final SurfaceKey key;
        private final double u0;
        private final double v0;
        private final double u1;
        private final double v1;
        private final int cols;
        private final int rows;
        private final Vec3d[] points;
        private final Vec3d[] normals;
        private final float[] alpha;

        public Patch(SurfaceKey key) {
            this(key, 0.0, 0.0, 1.0, 1.0);
        }

        public Patch(SurfaceKey key, double u0, double v0, double u1, double v1) {
            this.key = key;
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
            this.cols = Math.max(1, (int) Math.ceil((u1 - u0) * 8.0));
            this.rows = Math.max(1, (int) Math.ceil((v1 - v0) * 8.0));
            this.points = new Vec3d[(this.cols + 1) * (this.rows + 1)];
            this.normals = new Vec3d[this.points.length];
            this.alpha = new float[this.points.length];
            Vec3d offset = key.normal().scale(0.0017);
            for (int y = 0; y <= this.rows; ++y) {
                for (int x = 0; x <= this.cols; ++x) {
                    int i = x + y * (this.cols + 1);
                    double u = u0 + (double) x / this.cols * (u1 - u0);
                    double v = v0 + (double) y / this.rows * (v1 - v0);
                    this.points[i] = key.point(u, v).add(offset);
                    this.normals[i] = WetHighlights.normal(key, u, v);
                }
            }
        }
    }

    public static interface Sink {
        public void vertex(Vec3d var1, Vec3d var2, double var3, double var5, float var7);
    }
}
