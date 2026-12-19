package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodNetwork;
import dev.litewer.hematic.EntityBlood;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.Ballistics;
import dev.litewer.hematic.core.FluidPalette;
import dev.litewer.hematic.core.GorePattern;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Full client integration for Gibbed's client-side EntityGib entities:
 * hooks from modified Gibbed give exact entity pigment/volume + landing timing;
 * a class-name fallback tracker still handles unmodified Gibbed jars.
 */
public final class GibbedClient {
    private static final String GIB_CLASS = "fonnymunkey.gibbed.client.gib.EntityGib";
    private static final Map<Entity, Tracker> TRACKERS = new WeakHashMap<Entity, Tracker>();
    private static final List<BloodNetwork.GibHit> PENDING = new ArrayList<BloodNetwork.GibHit>();
    private static Field scaleField;
    private static Field particleScaleField;
    private static Field pigmentField;
    private static Field bloodScaleField;
    private static boolean fieldsTried;
    private static long hookBurstUntilTick = Long.MIN_VALUE;

    private static void initFields(Class<?> cls) {
        if (fieldsTried) return;
        fieldsTried = true;
        try { scaleField = cls.getField("scale"); } catch (Throwable ignored) {}
        try { particleScaleField = cls.getField("particleScale"); } catch (Throwable ignored) {}
        try { pigmentField = cls.getField("hematicPigment"); } catch (Throwable ignored) {}
        try { bloodScaleField = cls.getField("hematicBloodScale"); } catch (Throwable ignored) {}
    }

    private static float fieldFloat(Field f, Entity entity, float fallback) {
        if (f == null) return fallback;
        try {
            float v = f.getFloat(entity);
            return Float.isFinite(v) ? v : fallback;
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static int fieldInt(Field f, Entity entity, int fallback) {
        if (f == null) return fallback;
        try {
            return f.getInt(entity);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static boolean active() {
        return HematicConfig.gibbedEnabled && dev.litewer.hematic.GibbedCompat.isEnabled()
                && HematicConfig.gibbedIntegration && HematicConfig.visible && ClientBlood.visible;
    }

    /** Called by modified Gibbed once per gibbed entity after its gibs spawn. */
    public static void onGibsCreated(EntityLivingBase entity, int gibCount, boolean explosion, float particleScale) {
        if (entity == null || !active()) return;
        WorldClient world = Minecraft.getMinecraft().world;
        if (world == null) return;
        long now = world.getTotalWorldTime();
        hookBurstUntilTick = now + 3L;
        Vec3d center = new Vec3d(entity.posX, entity.posY + entity.height * 0.55, entity.posZ);
        int pigment = EntityBlood.profile(entity).ordinal();
        float volume = EntityBlood.volumeScale(entity);
        float health = MathHelper.clamp(entity.getMaxHealth() / 60.0f, 0.0f, 1.0f);
        float scale = MathHelper.clamp(volume * (1.0f + health * 0.65f), 0.6f, 4.0f);
        float base = (float) MathHelper.clamp(
                (5.0 + entity.getMaxHealth() * 0.42 + gibCount * 1.7) * scale
                        * HematicConfig.brutality * HematicConfig.gibbedBloodScale,
                6.0, 80.0);
        int bursts = explosion ? 5 : 4;
        for (int i = 0; i < bursts; ++i) {
            double yaw = world.rand.nextDouble() * Math.PI * 2.0;
            double up = (explosion ? 0.25 : 0.08) + world.rand.nextDouble() * 0.45;
            Vec3d dir = new Vec3d(Math.cos(yaw) * 0.55, up, Math.sin(yaw) * 0.55).normalize();
            spawnLocalBurst(center.add(0.0, (world.rand.nextDouble() - 0.5) * 0.35, 0.0),
                    dir.scale(0.6), base / bursts * (0.65f + world.rand.nextFloat() * 0.55f), pigment);
        }
        if (HematicConfig.gore) {
            Vec3d dir = new Vec3d(world.rand.nextGaussian() * 0.5, 0.55, world.rand.nextGaussian() * 0.5).normalize();
            GoreClient.spawnLocal(GorePattern.Kind.BLAST, center, dir,
                    Math.min(1.0f, 0.55f + entity.getMaxHealth() / 90.0f),
                    Math.min(1.8f, 0.9f + scale * 0.25f), pigment, world.rand.nextLong());
            if (explosion) {
                GoreClient.spawnLocal(GorePattern.Kind.HEAD, center, dir.scale(-1.0),
                        0.95f, Math.min(1.7f, 0.85f + scale * 0.22f), pigment, world.rand.nextLong());
            }
        }
    }

    /** Called by modified Gibbed the tick a gib first hits ground/water. */
    public static void onExternalLanding(Entity gib) {
        if (gib == null || !active()) return;
        WorldClient world = Minecraft.getMinecraft().world;
        if (world == null) return;
        initFields(gib.getClass());
        long now = world.getTotalWorldTime();
        Tracker tracker = TRACKERS.get(gib);
        if (tracker == null) {
            tracker = trackerFor(gib, world, now, false);
            TRACKERS.put(gib, tracker);
        }
        if (tracker.hooked) return;
        tracker.hooked = true;
        tracker.landed = true;
        tracker.landedTick = now;
        double mx = tracker.lastMotionX != 0.0 ? tracker.lastMotionX : gib.motionX;
        double my = tracker.lastMotionY != 0.0 ? tracker.lastMotionY : gib.motionY;
        double mz = tracker.lastMotionZ != 0.0 ? tracker.lastMotionZ : gib.motionZ;
        float amount = landingAmount(tracker);
        PENDING.add(new BloodNetwork.GibHit(gib.posX, gib.posY + 0.02, gib.posZ,
                (float) (mx * 0.25), (float) (my * 0.2), (float) (mz * 0.25),
                amount, (byte) tracker.pigment));
        spawnLocalBurst(new Vec3d(gib.posX, gib.posY + 0.04, gib.posZ),
                new Vec3d(mx * 0.35, Math.min(0.12, Math.abs(my) * 0.18), mz * 0.35),
                amount * 0.6f, tracker.pigment);
        if (PENDING.size() >= 12) flushPending();
    }

    private static float landingAmount(Tracker tracker) {
        float amount = (0.85f + tracker.particleScale * 0.30f + tracker.scale * 12.0f)
                * tracker.bloodScale * 0.8f;
        amount *= (float) MathHelper.clamp(0.75 + HematicConfig.brutality * 0.32, 0.7, 1.8);
        return MathHelper.clamp(amount, 0.6f, 12.0f);
    }

    private static Tracker trackerFor(Entity entity, WorldClient world, long now, boolean initialBurst) {
        float scale = fieldFloat(scaleField, entity, 0.0625f);
        float ps = fieldFloat(particleScaleField, entity, 1.0f);
        int pigment = fieldInt(pigmentField, entity, 0);
        float bloodScale = fieldFloat(bloodScaleField, entity, 1.0f);
        Tracker tracker = new Tracker(scale, ps, pigment, bloodScale,
                entity.motionX, entity.motionY, entity.motionZ);
        if (initialBurst && now > hookBurstUntilTick) {
            float burst = MathHelper.clamp((0.25f + ps * 0.08f + scale * 4.0f) * bloodScale, 0.18f, 3.0f);
            spawnLocalBurst(new Vec3d(entity.posX, entity.posY + entity.height * 0.5, entity.posZ),
                    new Vec3d(entity.motionX, entity.motionY, entity.motionZ), burst, pigment);
        }
        return tracker;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        WorldClient world = mc.world;
        if (world == null) {
            TRACKERS.clear();
            PENDING.clear();
            return;
        }
        if (!HematicConfig.gibbedEnabled || !dev.litewer.hematic.GibbedCompat.isEnabled()
                || !HematicConfig.gibbedIntegration || !HematicConfig.visible) {
            TRACKERS.clear();
            PENDING.clear();
            return;
        }
        if (!ClientBlood.visible) return;
        long now = world.getTotalWorldTime();
        for (Entity entity : world.loadedEntityList) {
            if (entity == null || !GIB_CLASS.equals(entity.getClass().getName())) continue;
            if (entity.isDead) {
                TRACKERS.remove(entity);
                continue;
            }
            initFields(entity.getClass());
            Tracker tracker = TRACKERS.get(entity);
            if (tracker == null) {
                tracker = trackerFor(entity, world, now, true);
                TRACKERS.put(entity, tracker);
            }
            if (tracker.landed) continue;
            if (!entity.onGround && !entity.isInWater()) {
                if (entity.ticksExisted % 2 == 0 && world.rand.nextFloat() < 0.9f) {
                    int n = 1 + world.rand.nextInt(tracker.bloodScale > 1.8f ? 3 : 2);
                    List<Ballistics.Drop> drops = new ArrayList<Ballistics.Drop>(n);
                    for (int i = 0; i < n; ++i) {
                        float volume = (float) ((0.05 + world.rand.nextDouble() * 0.14)
                                * Math.min(2.0, tracker.bloodScale));
                        Ballistics.Drop d = new Ballistics.Drop(
                                entity.posX + (world.rand.nextDouble() - 0.5) * 0.28,
                                entity.posY + entity.height * 0.4 + (world.rand.nextDouble() - 0.5) * 0.2,
                                entity.posZ + (world.rand.nextDouble() - 0.5) * 0.28,
                                entity.motionX * 0.25 + (world.rand.nextDouble() - 0.5) * 0.09,
                                entity.motionY * 0.2 + (world.rand.nextDouble() - 0.5) * 0.06 - 0.02,
                                entity.motionZ * 0.25 + (world.rand.nextDouble() - 0.5) * 0.09,
                                volume);
                        d.pigment = (byte) tracker.pigment;
                        drops.add(d);
                    }
                    ClientBlood.spawnLocalDrops(drops);
                }
                tracker.lastMotionX = entity.motionX;
                tracker.lastMotionY = entity.motionY;
                tracker.lastMotionZ = entity.motionZ;
            } else {
                // Fallback landing detection for unmodified Gibbed.
                if (tracker.hooked) continue;
                tracker.hooked = true;
                tracker.landed = true;
                tracker.landedTick = now;
                float amount = landingAmount(tracker);
                PENDING.add(new BloodNetwork.GibHit(entity.posX, entity.posY + 0.02, entity.posZ,
                        (float) (tracker.lastMotionX * 0.25), (float) (tracker.lastMotionY * 0.2),
                        (float) (tracker.lastMotionZ * 0.25), amount, (byte) tracker.pigment));
                spawnLocalBurst(new Vec3d(entity.posX, entity.posY + 0.04, entity.posZ),
                        new Vec3d(tracker.lastMotionX * 0.35,
                                Math.min(0.12, Math.abs(tracker.lastMotionY) * 0.18),
                                tracker.lastMotionZ * 0.35), amount * 0.6f, tracker.pigment);
                if (PENDING.size() >= 12) flushPending();
            }
        }
        flushPending();
    }

    private static void flushPending() {
        if (PENDING.isEmpty()) return;
        List<BloodNetwork.GibHit> copy = new ArrayList<BloodNetwork.GibHit>(PENDING);
        PENDING.clear();
        BloodNetwork.sendToServer(new BloodNetwork.GibImpactMessage(copy));
    }

    private static void spawnLocalBurst(Vec3d pos, Vec3d velocity, float amount, int pigment) {
        WorldClient world = Minecraft.getMinecraft().world;
        if (world == null || amount <= 0.0f) return;
        int count = 6 + Math.min(6, (int) (amount * 0.8f));
        List<Ballistics.Drop> drops = new ArrayList<Ballistics.Drop>(count);
        for (int i = 0; i < count; ++i) {
            double ang = world.rand.nextDouble() * Math.PI * 2.0;
            double speed = 0.025 + world.rand.nextDouble() * 0.11;
            double up = 0.015 + world.rand.nextDouble() * 0.07;
            Ballistics.Drop d = new Ballistics.Drop(pos.x, pos.y, pos.z,
                    velocity.x * 0.3 + Math.cos(ang) * speed,
                    velocity.y * 0.2 + up,
                    velocity.z * 0.3 + Math.sin(ang) * speed,
                    amount / count);
            d.pigment = (byte) Math.max(0, Math.min(FluidPalette.COUNT - 1, pigment));
            drops.add(d);
        }
        ClientBlood.spawnLocalDrops(drops);
        ImpactMist.spawn(drops);
    }

    public static void clear() {
        TRACKERS.clear();
        PENDING.clear();
        hookBurstUntilTick = Long.MIN_VALUE;
    }

    private GibbedClient() {
    }

    private static final class Tracker {
        final float scale;
        final float particleScale;
        final int pigment;
        final float bloodScale;
        double lastMotionX;
        double lastMotionY;
        double lastMotionZ;
        boolean landed;
        boolean hooked;
        long landedTick;

        Tracker(float scale, float particleScale, int pigment, float bloodScale,
                double mx, double my, double mz) {
            this.scale = scale;
            this.particleScale = particleScale;
            this.pigment = pigment;
            this.bloodScale = bloodScale;
            this.lastMotionX = mx;
            this.lastMotionY = my;
            this.lastMotionZ = mz;
        }
    }
}
