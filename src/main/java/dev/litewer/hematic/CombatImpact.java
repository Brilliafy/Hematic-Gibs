package dev.litewer.hematic;

import dev.litewer.hematic.core.CombatPattern;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;

/** Converts a 1.12.2 DamageSource into blood spray origin/direction. */
public final class CombatImpact {
    public final CombatPattern.Kind kind;
    public final Vec3d origin;
    public final Vec3d direction;
    public final Vec3d tangent;

    public CombatImpact(CombatPattern.Kind kind, Vec3d origin, Vec3d direction, Vec3d tangent) {
        this.kind = kind;
        this.origin = origin;
        this.direction = direction;
        this.tangent = tangent;
    }

    public CombatPattern.Kind kind() { return this.kind; }
    public Vec3d origin() { return this.origin; }
    public Vec3d direction() { return this.direction; }
    public Vec3d tangent() { return this.tangent; }

    public static CombatImpact resolve(EntityLivingBase victim, DamageSource source, float damage, Vec3d epicentre) {
        CombatPattern.Kind kind = CombatPattern.Kind.IMPACT;
        Entity attacker = source.getTrueSource();
        Entity direct = source.getImmediateSource();
        boolean melee = direct instanceof EntityLivingBase && direct == attacker;
        if (source.isExplosion()) {
            kind = CombatPattern.Kind.EXPLOSION;
        } else if (source == DamageSource.FALL || "fall".equals(source.getDamageType())) {
            kind = CombatPattern.Kind.FALL;
        } else if (source.isProjectile() || direct instanceof EntityArrow) {
            kind = CombatPattern.Kind.PROJECTILE;
        } else if (melee) {
            EntityLivingBase livingAttacker = (EntityLivingBase) direct;
            ItemStack held = livingAttacker.getHeldItemMainhand();
            if (held.getItem() instanceof ItemSword) {
                kind = CombatPattern.Kind.SLASH;
            } else if (held.getItem() instanceof ItemAxe || damage >= 6.0f) {
                kind = CombatPattern.Kind.HEAVY;
            }
            if (held.isEmpty() && victim.posY + victim.height * 0.72 <= livingAttacker.posY + livingAttacker.getEyeHeight()) {
                kind = CombatPattern.Kind.PUNCH;
            }
        }
        Vec3d center = new Vec3d(
                (victim.getEntityBoundingBox().minX + victim.getEntityBoundingBox().maxX) * 0.5,
                (victim.getEntityBoundingBox().minY + victim.getEntityBoundingBox().maxY) * 0.5,
                (victim.getEntityBoundingBox().minZ + victim.getEntityBoundingBox().maxZ) * 0.5);
        Vec3d sourcePos = null;
        if (kind == CombatPattern.Kind.EXPLOSION && epicentre != null) {
            sourcePos = epicentre;
        } else if (direct != null) {
            sourcePos = new Vec3d(direct.posX, direct.posY + direct.getEyeHeight(), direct.posZ);
        } else if (attacker != null) {
            sourcePos = new Vec3d(attacker.posX, attacker.posY + attacker.getEyeHeight(), attacker.posZ);
        }
        Vec3d direction = sourcePos != null ? center.subtract(sourcePos)
                : new Vec3d(-victim.getLookVec().x, 0.1, -victim.getLookVec().z);
        if (kind == CombatPattern.Kind.PROJECTILE && direct != null
                && (direct.motionX * direct.motionX + direct.motionY * direct.motionY + direct.motionZ * direct.motionZ) > 1.0E-4) {
            direction = new Vec3d(direct.motionX, direct.motionY, direct.motionZ);
        }
        if (!Double.isFinite(direction.length()) || direction.length() < 1.0E-4) {
            direction = new Vec3d(0.0, 0.1, 1.0);
        }
        direction = direction.normalize();
        Vec3d tangent;
        if (attacker instanceof EntityLivingBase) {
            Vec3d look = attacker.getLookVec();
            tangent = new Vec3d(look.z, 0.0, -look.x);
        } else {
            tangent = direction.crossProduct(new Vec3d(0.0, 1.0, 0.0));
        }
        Vec3d origin = new Vec3d(victim.posX, victim.posY + victim.height * 0.58, victim.posZ);
        if (kind == CombatPattern.Kind.FALL) {
            origin = new Vec3d(victim.posX, victim.posY + 0.06, victim.posZ);
            direction = new Vec3d(0.0, -1.0, 0.0);
        } else if (kind == CombatPattern.Kind.PROJECTILE && direct != null) {
            AxisAlignedBB box = victim.getEntityBoundingBox().grow(0.05);
            origin = new Vec3d((box.minX + box.maxX) * 0.5, (box.minY + box.maxY) * 0.5, (box.minZ + box.maxZ) * 0.5)
                    .add(direction.scale(-victim.width * 0.23));
        } else {
            origin = origin.add(direction.scale(victim.width * 0.23));
        }
        return new CombatImpact(kind, origin, direction, tangent);
    }
}
