package dev.litewer.hematic;

import dev.litewer.hematic.core.CombatPattern;
import dev.litewer.hematic.core.GorePattern;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.event.world.ExplosionEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Forge 1.12.2 event bridge for blood physics, cleaning and brush control. */
@Mod.EventBusSubscriber(modid = Hematic.ID)
public final class BloodEvents {
    @SubscribeEvent
    public static void brushBlock(PlayerInteractEvent.RightClickBlock e) {
        if (e.getItemStack().getItem() instanceof BrushItem) {
            e.setUseBlock(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public static void brushLeave(PlayerEvent.PlayerLoggedOutEvent e) {
        BrushController.stop(e.player.getUniqueID());
        BloodStacking.remove(e.player.getUniqueID());
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (!HematicConfig.itemStackMergeFix) return;
        if (e.player instanceof EntityPlayerMP && !e.player.world.isRemote) {
            BloodStacking.tick((EntityPlayerMP) e.player);
        }
    }

    @SubscribeEvent
    public static void brushDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        BrushController.stop(e.player.getUniqueID());
    }

    @SubscribeEvent
    public static void broken(BlockEvent.BreakEvent e) {
        World world = e.getWorld();
        if (!(world instanceof WorldServer)) return;
        final WorldServer level = (WorldServer) world;
        final BlockPos pos = e.getPos();
        if (!BloodWorld.defer(level, () -> BloodWorld.get(level).supportChanged(pos, true))) {
            BloodWorld.get(level).supportChanged(pos, true);
        }
    }

    @SubscribeEvent
    public static void changed(BlockEvent.NeighborNotifyEvent e) {
        World world = e.getWorld();
        if (!(world instanceof WorldServer)) return;
        final WorldServer level = (WorldServer) world;
        final BlockPos pos = e.getPos();
        if (!BloodWorld.defer(level, () -> BloodWorld.get(level).queueSupportChange(pos))) {
            BloodWorld.get(level).queueSupportChange(pos);
        }
    }

    @SubscribeEvent
    public static void explosion(ExplosionEvent.Detonate event) {
        World world = event.getWorld();
        if (!(world instanceof WorldServer)) return;
        final WorldServer level = (WorldServer) world;
        final Vec3d center = event.getExplosion().getPosition();
        final List<Entity> hit = new ArrayList<Entity>(event.getAffectedEntities());
        if (!BloodWorld.defer(level, () -> BloodWorld.get(level).rememberExplosion(center, hit))) {
            BloodWorld.get(level).rememberExplosion(center, hit);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        EntityLivingBase e = event.getEntityLiving();
        float damage = event.getAmount();
        if (!(e.world instanceof WorldServer)) return;
        WorldServer level = (WorldServer) e.world;
        if (!(damage > 0.0f) || !Float.isFinite(damage) || EntityBlood.bloodless(e)) return;
        boolean lethal = e.getHealth() - event.getAmount() <= 0.0f;
        DamageSource source = event.getSource();
        if (!BloodWorld.defer(level, () -> bleed(level, e, source, damage, lethal))) {
            bleed(level, e, source, damage, lethal);
        }
    }

    private static void bleed(WorldServer level, EntityLivingBase e, DamageSource source, float damage, boolean lethal) {
        float brutal = (float) HematicConfig.brutality;
        float kindScale = 1.0f;
        // Resolve early for damage-kind volume multipliers.
        CombatImpact preImpact = CombatImpact.resolve(e, source, damage, source.isExplosion()
                ? BloodWorld.get(level).explosionCenter(e.getEntityId()) : null);
        CombatPattern.Kind preKind = preImpact.kind();
        if (preKind == CombatPattern.Kind.EXPLOSION) kindScale = 1.35f;
        else if (preKind == CombatPattern.Kind.HEADSHOT) kindScale = 1.3f;
        else if (preKind == CombatPattern.Kind.HEAVY) kindScale = 1.2f;
        else if (preKind == CombatPattern.Kind.SLASH) kindScale = 1.15f;
        else if (preKind == CombatPattern.Kind.PROJECTILE) kindScale = 1.1f;
        float amount = (float) MathHelper.clamp(damage * HematicConfig.amount * brutal * kindScale * EntityBlood.volumeScale(e), 0.0, 160.0);
        if (amount <= 0.0f) return;
        // Stronger blows also throw blood wider/faster and leave larger stains.
        float strengthScale = MathHelper.clamp(damage / 8.0f, 0.15f, 1.0f);
        BloodWorld world = BloodWorld.get(level);
        Vec3d epicentre = source.isExplosion() ? world.explosionCenter(e.getEntityId()) : null;
        CombatImpact impact = preImpact;
        int pigment = EntityBlood.profile(e).ordinal();
        BloodSounds.impact(level, impact.origin(), damage, lethal, pigment);
        CombatPattern.Kind kind = impact.kind();
        if (kind == CombatPattern.Kind.EXPLOSION && lethal) {
            world.blastDeath(e, epicentre, Math.min(160.0f, amount * 1.5f), pigment);
            return;
        }
        if (kind != CombatPattern.Kind.FALL && kind != CombatPattern.Kind.EXPLOSION
                && impact.origin().y >= e.posY + e.height * 0.76
                && (damage >= 8.0f || lethal && damage >= 4.0f)) {
            world.gore(GorePattern.Kind.HEAD, impact.origin(), impact.direction(),
                    Math.min(1.0f, damage / 12.0f),
                    (float) Math.sqrt(e.width * e.height / 1.08), pigment);
            impact = new CombatImpact(CombatPattern.Kind.HEADSHOT, impact.origin(),
                    impact.direction(), impact.tangent());
        }
        // Blood from a hit always reaches the floor and begins pooling/spreading.
        if (kind != CombatPattern.Kind.FALL) {
            world.groundSplash(e, impact.origin(), amount * 0.26f, pigment);
        }
        if (world.arrows.hit(e, source, impact, amount, pigment)) return;
        float weapon = 0.0f;
        Entity direct = source.getImmediateSource();
        EntityLivingBase attacker = null;
        if (direct instanceof EntityLivingBase) attacker = (EntityLivingBase) direct;
        else if (source.getTrueSource() instanceof EntityLivingBase) attacker = (EntityLivingBase) source.getTrueSource();
        if (attacker != null) {
            ItemStack held = attacker.getHeldItemMainhand();
            if (WeaponBlood.accepts(held)) {
                weapon = WeaponBlood.stain(held, amount * 0.1f, pigment);
            }
            if (direct == attacker) WeaponBlood.flingAfterHit(attacker, EnumHand.MAIN_HAND);
            // Only the held item gets blood at range; close melee range (<= 2 blocks)
            // also splashes the attacker's armor, but distant hits leave armor clean.
            BloodedEquipment.stainHands(attacker, amount * 0.06f, pigment);
            if (attacker != e && attacker.getDistanceSq(e) <= 4.0D) {
                BloodedEquipment.stainArmor(attacker, amount * 0.035f, pigment);
            }
            if (lethal && HematicConfig.killScreenSplatter && attacker instanceof EntityPlayerMP && attacker != e
                    && attacker.getDistanceSq(e) <= 36.0D) {
                float dist = (float) Math.sqrt(attacker.getDistanceSq(e));
                float power = MathHelper.clamp(0.55f + amount / 50.0f, 0.55f, 1.0f)
                        * MathHelper.clamp(1.2f - dist / 8.0f, 0.45f, 1.0f);
                BloodNetwork.sendToPlayer((EntityPlayerMP) attacker,
                        new BloodNetwork.SplatterMessage(level.provider.getDimension(),
                                MathHelper.clamp(power, 0.2f, 1.0f), pigment, level.rand.nextLong()));
            }
        }
        float reserve = amount * (impact.kind() == CombatPattern.Kind.FALL ? 0.14f
                : (impact.kind() == CombatPattern.Kind.EXPLOSION ? 0.18f : 0.26f));
        // Blood-bathe the victim + their own gear.
        world.coat(e, impact.origin(), amount * 0.28f / EntityBlood.stainScale(e), pigment);
        world.coatSplash(e, amount * 0.08f, pigment);
        BloodedEquipment.stainWearer(e, amount * 0.045f, pigment);
        world.combat(impact, amount * 0.82f - reserve - weapon,
                strengthScale,
                e.getEntityId(), level.rand.nextLong(), pigment);
        world.wound(e, reserve, impact.origin(), pigment);
        if (lethal && HematicConfig.gore && !source.isExplosion() && !GibbedCompat.willGib(e, false)) {
            world.gore(GorePattern.Kind.BLAST, impact.origin(), impact.direction(),
                    Math.min(1.0f, 0.45f + damage / 30.0f),
                    (float) Math.sqrt(e.width * e.height / 1.08), pigment);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        final EntityLivingBase e = event.getEntityLiving();
        if (e == null || !(e.world instanceof WorldServer)) return;
        if (!HematicConfig.gibbedIntegration || !GibbedCompat.isEnabled()) return;
        if (EntityBlood.bloodless(e)) return;
        final WorldServer level = (WorldServer) e.world;
        final boolean explosion = event.getSource() != null && event.getSource().isExplosion();
        if (!GibbedCompat.willGib(e, explosion)) return;
        // Queue to end-of-tick inbox so death drops already exist and can be stained too.
        BloodWorld.get(level).later(() -> BloodWorld.get(level).gibDeath(e, explosion));
    }

    @SubscribeEvent
    public static void levelTick(TickEvent.WorldTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.world instanceof WorldServer) {
            BloodWorld.get((WorldServer) event.world).tick();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void entityTick(LivingEvent.LivingUpdateEvent event) {
        EntityLivingBase e = event.getEntityLiving();
        if (!(e.world instanceof WorldServer)) return;
        final WorldServer level = (WorldServer) e.world;
        final BloodWorld w = BloodWorld.get(level);
        if (!w.shouldTick(e)) return;
        if (level.isCallingFromMinecraftThread()) {
            w.entityTick(e);
        } else {
            w.later(() -> w.entityTick(e));
        }
    }

    @SubscribeEvent
    public static void unload(WorldEvent.Unload event) {
        if (event.getWorld() instanceof WorldServer) {
            BloodWorld.unload((WorldServer) event.getWorld());
        }
    }

    @SubscribeEvent
    public static void watch(ChunkWatchEvent.Watch event) {
        final EntityPlayerMP player = event.getPlayer();
        if (player == null) return;
        final WorldServer level = player.getServerWorld();
        final ChunkPos pos = event.getChunk();
        if (!BloodWorld.defer(level, () -> BloodWorld.get(level).sendChunk(player, pos))) {
            BloodWorld.get(level).sendChunk(player, pos);
        }
    }

    @SubscribeEvent
    public static void tracking(net.minecraftforge.event.entity.player.PlayerEvent.StartTracking event) {
        EntityPlayer player = event.getEntityPlayer();
        if (!(player instanceof EntityPlayerMP)) return;
        Entity target = event.getTarget();
        if (!(target instanceof EntityLivingBase)) return;
        final EntityPlayerMP p = (EntityPlayerMP) player;
        final EntityLivingBase e = (EntityLivingBase) target;
        if (!(e.world instanceof WorldServer)) return;
        final WorldServer level = (WorldServer) e.world;
        final BloodNetwork.CoatMessage msg = new BloodNetwork.CoatMessage(level.provider.getDimension(),
                e.getEntityId(), BloodWorld.get(level).coating(e).packed());
        if (!BloodWorld.defer(level, () -> BloodNetwork.sendToPlayer(p, msg))) {
            BloodNetwork.sendToPlayer(p, msg);
        }
    }

    @SubscribeEvent
    public static void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP p = (EntityPlayerMP) event.player;
        BloodWorld w = BloodWorld.get(p.getServerWorld());
        w.syncCoat(p, w.coating(p));
    }

    private BloodEvents() {
    }
}
