package dev.litewer.hematic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.util.math.Vec3d;

/** Generates balanced blood droplet patterns for each combat impact type. */
public final class CombatPattern {
    public static final int MAX_SAMPLES = 32;

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static Vec3d unit(Vec3d v, Vec3d fallback) {
        return v != null && Double.isFinite(v.length()) && v.length() > 1.0E-10 ? v.normalize() : fallback;
    }

    private static Mix mix(Kind kind, double p) {
        switch (kind) {
            case SLASH:
                return new Mix(0.24, 0.4, 0.08, 0.06, 0.22, 0.24 + 0.24 * p, 0.3);
            case HEAVY:
                return new Mix(0.26, 0.04, 0.38, 0.08, 0.24, 0.16 + 0.16 * p, 0.55);
            case PUNCH:
                return new Mix(0.3, 0.0, 0.16, 0.1, 0.44, 0.1 + 0.12 * p, 0.45);
            case IMPACT:
                return new Mix(0.34, 0.06, 0.22, 0.08, 0.3, 0.14 + 0.16 * p, 0.45);
            case PROJECTILE:
                return new Mix(0.62, 0.0, 0.04, 0.1, 0.24, 0.3 + 0.45 * p, 0.07 + 0.07 * p);
            case HEADSHOT:
                return new Mix(0.66, 0.0, 0.08, 0.1, 0.16, 0.32 + 0.42 * p, 0.16 + 0.06 * p);
            case SHOTGUN:
                return new Mix(0.6, 0.0, 0.1, 0.1, 0.2, 0.26 + 0.4 * p, 0.26 + 0.2 * p);
            case FALL:
                return new Mix(0.0, 0.0, 0.78, 0.0, 0.22, 0.08 + 0.12 * p, 1.2);
            case EXPLOSION:
                return new Mix(0.6, 0.0, 0.3, 0.0, 0.1, 0.24 + 0.3 * p, 0.95);
            default:
                return new Mix(0.34, 0.06, 0.22, 0.08, 0.3, 0.14 + 0.16 * p, 0.45);
        }
    }

    public static List<Ballistics.Drop> emit(Kind kind, Vec3d origin, Vec3d direction, Vec3d tangent,
                                             float amount, float strength, long seed) {
        return emit(kind, origin, direction, tangent, amount, strength, seed, false);
    }

    public static List<Ballistics.Drop> emit(Kind kind, Vec3d origin, Vec3d direction, Vec3d tangent,
                                             float amount, float strength, long seed, boolean arcade) {
        int i;
        if (!(amount > 0.0f && Float.isFinite(amount) && origin != null && Double.isFinite(origin.length()))) {
            return Collections.emptyList();
        }
        double p = Float.isFinite(strength) ? clamp(strength, 0.15, 1.0) : 0.5;
        Random r = new Random(seed);
        Vec3d f = unit(direction, new Vec3d(0.0, 0.1, 1.0));
        Vec3d s = unit(tangent == null ? null : tangent.subtract(f.scale(tangent.dotProduct(f))),
                unit(f.crossProduct(new Vec3d(0.0, 1.0, 0.0)), new Vec3d(1.0, 0.0, 0.0)));
        Vec3d u = unit(s.crossProduct(f), new Vec3d(0.0, 1.0, 0.0));
        if (u.y < 0.0) u = u.scale(-1.0);
        if (kind == Kind.FALL) {
            f = new Vec3d(0.0, -1.0, 0.0);
            s = new Vec3d(1.0, 0.0, 0.0);
            u = new Vec3d(0.0, 0.0, 1.0);
        }
        Mix m = mix(kind, p);
        boolean aimed = kind == Kind.PROJECTILE || kind == Kind.HEADSHOT || kind == Kind.SHOTGUN;
        double[] share = new double[]{m.carry * (arcade ? 1.4 : 1.0), m.cast,
                m.burst * (arcade ? 1.5 : 1.0), m.back, m.drip * (arcade ? 0.55 : 1.0)};
        double total = 0.0;
        for (i = 0; i < share.length; ++i) {
            if (share[i] > 0.0) share[i] = share[i] * Math.exp(r.nextGaussian() * 0.45);
            total += share[i];
        }
        for (i = 0; i < share.length; ++i) share[i] = share[i] / total;
        double force = m.speed * Math.exp(r.nextGaussian() * 0.18) * (arcade ? 1.35 : 1.0);
        double spread = m.spread * (arcade ? 1.3 : 1.0);
        double tilt = r.nextGaussian() * 0.35;
        Vec3d swing = s.scale(Math.cos(tilt)).add(u.scale(Math.sin(tilt)));
        double arc = 0.5 + r.nextDouble() * 0.7;
        double arcCentre = (r.nextDouble() - 0.5) * 0.4;
        int pressureCount = (int) Math.round(clamp(10.0 + p * 10.0 + r.nextInt(5) + (arcade ? 5 : 0), 8.0, 30.0));
        int amountCount = (int) Math.round(4.0 + Math.sqrt(amount) * 6.0 + (arcade ? 4 : 0));
        int count = (int) clamp(Math.min(pressureCount, amountCount), 4.0, MAX_SAMPLES);
        ArrayList<Ballistics.Drop> out = new ArrayList<Ballistics.Drop>(count);
        float[] weight = new float[count];
        for (int i2 = 0; i2 < count; ++i2) {
            Source src = pick(r, share);
            double size = Math.exp(r.nextGaussian() * 0.95)
                    * (src == Source.DRIP ? 2.6 : (src == Source.BACK ? 0.45 : 1.0));
            double speedScale = Math.min(2.0, Math.pow(size, -0.28) * Math.exp(r.nextGaussian() * 0.22));
            Vec3d dir;
            double speed;
            float delay;
            switch (src) {
                case CARRY:
                    dir = around(f, spread * (0.4 + r.nextDouble()), s, u, r)
                            .add(0.0, aimed ? 0.0 : 0.05 + r.nextDouble() * 0.08, 0.0);
                    speed = force * speedScale;
                    delay = (float) (r.nextDouble() * r.nextDouble() * 0.6);
                    break;
                case CAST: {
                    double t = r.nextDouble();
                    Vec3d along = f.scale(Math.cos((t - 0.5) * arc + arcCentre))
                            .add(swing.scale(Math.sin((t - 0.5) * arc + arcCentre) + 0.35));
                    dir = around(along, 0.1, s, u, r).add(0.0, 0.04, 0.0);
                    speed = force * (1.15 - 0.35 * t) * speedScale;
                    delay = (float) (t * 2.2 + r.nextDouble() * 0.3);
                    break;
                }
                case BURST: {
                    double a = r.nextDouble() * Math.PI * 2.0;
                    Vec3d radial = s.scale(Math.cos(a)).add(u.scale(Math.sin(a) * 0.55 + 0.08));
                    dir = kind == Kind.FALL
                            ? new Vec3d(Math.cos(a), 0.12 + r.nextDouble() * 0.25, Math.sin(a))
                            : radial.add(f.scale(0.25 + r.nextDouble() * 0.5));
                    dir = around(unit(dir, f), 0.18, s, u, r);
                    speed = force * 0.75 * speedScale;
                    delay = (float) (r.nextDouble() * r.nextDouble() * 0.8);
                    break;
                }
                case BACK:
                    dir = around(f.scale(-1.0).add(0.0, 0.12, 0.0), 0.55, s, u, r);
                    speed = force * (0.18 + 0.15 * r.nextDouble());
                    delay = (float) (r.nextDouble() * 0.3);
                    break;
                default:
                    dir = f.scale(0.4 + r.nextDouble() * 0.6).add(s.scale(r.nextGaussian() * 0.4))
                            .add(0.0, -0.4 - r.nextDouble() * 0.5, 0.0);
                    speed = 0.025 + r.nextDouble() * 0.045;
                    delay = (float) (0.8 + r.nextDouble() * 3.2);
                    break;
            }
            Vec3d v = unit(dir, f).scale(clamp(speed, 0.012, 0.8));
            Ballistics.Drop d = new Ballistics.Drop(origin.x, origin.y, origin.z, v.x, v.y, v.z, 0.0f);
            d.delay = Math.min(4.5f, delay);
            out.add(d);
            weight[i2] = (float) size;
        }
        float sum = 0.0f;
        for (float w : weight) sum += w;
        for (int i3 = 0; i3 < count; ++i3) {
            out.get(i3).volume = amount * weight[i3] / sum;
        }
        conserve(out, amount);
        return out;
    }

    private static Source pick(Random r, double[] share) {
        double x = r.nextDouble();
        for (int i = 0; i < share.length; ++i) {
            if ((x -= share[i]) < 0.0) return Source.values()[i];
        }
        return Source.DRIP;
    }

    private static Vec3d around(Vec3d axis, double spread, Vec3d s, Vec3d u, Random r) {
        Vec3d a = unit(axis, s.crossProduct(u));
        Vec3d x = unit(s.subtract(a.scale(s.dotProduct(a))),
                unit(a.crossProduct(new Vec3d(0.0, 1.0, 0.0)), new Vec3d(1.0, 0.0, 0.0)));
        Vec3d y = unit(a.crossProduct(x), u);
        double angle = Math.abs(r.nextGaussian()) * spread * 0.6;
        double around = r.nextDouble() * Math.PI * 2.0;
        return a.scale(Math.cos(angle))
                .add(x.scale(Math.sin(angle) * Math.cos(around)))
                .add(y.scale(Math.sin(angle) * Math.sin(around)));
    }

    private static void conserve(List<Ballistics.Drop> out, float amount) {
        if (out.isEmpty()) return;
        double total = 0.0;
        Ballistics.Drop largest = out.get(0);
        for (Ballistics.Drop d : out) {
            total += d.volume;
            if (d.volume > largest.volume) largest = d;
        }
        float error = (float) (amount - total);
        if (largest.volume + error > 0.0f) largest.volume += error;
    }

    private CombatPattern() {
    }

    public static enum Kind {
        IMPACT, SLASH, PROJECTILE, HEAVY, FALL, EXPLOSION, HEADSHOT, SHOTGUN, PUNCH
    }

    private static final class Mix {
        final double carry, cast, burst, back, drip, speed, spread;

        Mix(double carry, double cast, double burst, double back, double drip, double speed, double spread) {
            this.carry = carry;
            this.cast = cast;
            this.burst = burst;
            this.back = back;
            this.drip = drip;
            this.speed = speed;
            this.spread = spread;
        }
    }

    private static enum Source {
        CARRY, CAST, BURST, BACK, DRIP
    }
}
