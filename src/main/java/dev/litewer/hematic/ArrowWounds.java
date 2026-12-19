package dev.litewer.hematic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

/**
 * Handles arrow hits: blood spray plus a streaming puncture wound. In 1.12
 * there is no arrow-count stat, so streaming begins immediately and persists
 * for the configured bleed duration.
 */
public final class ArrowWounds {
    private final Map<UUID, List<Puncture>> targets = new LinkedHashMap<UUID, List<Puncture>>();
    private final WorldServer level;
    private final BloodWorld world;

    ArrowWounds(WorldServer level, BloodWorld world) {
        this.level = level;
        this.world = world;
    }

    public boolean hit(EntityLivingBase victim, DamageSource source, CombatImpact impact, float amount, int pigment) {
        if (!Float.isFinite(amount) || amount <= 0.0f) return false;
        Entity entity = source.getImmediateSource();
        if (!(entity instanceof EntityArrow)) return false;
        EntityArrow arrow = (EntityArrow) entity;
        if (arrow.arrowShake > 0) return false;
        float splash = Math.min(1.4f, amount * 0.16f);
        float coat = Math.min(0.65f, amount * 0.09f);
        this.world.coat(victim, impact.origin(), coat / EntityBlood.stainScale(victim), pigment);
        BloodedEquipment.stainWearer(victim, amount * 0.035f, pigment);
        this.world.combat(impact, splash, 0.16f, victim.getEntityId(), this.level.rand.nextLong(), pigment);
        List<Puncture> wounds = this.targets.get(victim.getUniqueID());
        if (wounds == null) {
            if (this.targets.size() >= 128) return true;
            wounds = new ArrayList<Puncture>();
            this.targets.put(victim.getUniqueID(), wounds);
        }
        if (wounds.size() < 8) {
            long now = this.level.getTotalWorldTime();
            float reserve = Math.min(12.0f, amount * 0.48f);
            Vec3d hit = impact.origin();
            Vec3d outward = impact.direction().scale(-1.0);
            wounds.add(new Puncture(now, hit, outward, reserve, pigment));
            this.world.arrowBleed(victim, reserve, hit, outward, pigment);
        }
        return true;
    }

    void tick() {
        if (this.targets.isEmpty()) return;
        long now = this.level.getTotalWorldTime();
        java.util.Iterator<Map.Entry<UUID, List<Puncture>>> it = this.targets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, List<Puncture>> entry = it.next();
            List<Puncture> list = entry.getValue();
            list.removeIf(p -> now - p.tick > 200L);
            if (list.isEmpty()) it.remove();
        }
    }

    public int tracked() {
        int n = 0;
        for (List<Puncture> list : this.targets.values()) n += list.size();
        return n;
    }

    public int tracked(EntityLivingBase entity) {
        List<Puncture> wounds = this.targets.get(entity.getUniqueID());
        return wounds == null ? 0 : wounds.size();
    }

    public void clear() {
        this.targets.clear();
    }

    private static final class Puncture {
        final long tick;
        final Vec3d offset;
        final Vec3d outward;
        final float reserve;
        final int pigment;

        Puncture(long tick, Vec3d offset, Vec3d outward, float reserve, int pigment) {
            this.tick = tick;
            this.offset = offset;
            this.outward = outward;
            this.reserve = reserve;
            this.pigment = pigment;
        }
    }
}
