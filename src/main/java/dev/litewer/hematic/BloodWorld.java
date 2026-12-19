package dev.litewer.hematic;

import dev.litewer.hematic.core.Ballistics;
import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.BrushScrub;
import dev.litewer.hematic.core.CombatPattern;
import dev.litewer.hematic.core.GorePattern;
import dev.litewer.hematic.core.MopScrub;
import dev.litewer.hematic.core.Splatter;
import dev.litewer.hematic.core.SurfaceFlow;
import dev.litewer.hematic.core.SurfaceWash;
import dev.litewer.hematic.core.Vec;
import java.util.AbstractMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemShield;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

/**
 * Server-authoritative blood simulation: droplets, surface films, spill flows,
 * water dissolution, footsteps/transfer and brush scrubbing.
 */
public final class BloodWorld {
    private static final Map<WorldServer, BloodWorld> WORLDS = new WeakHashMap<WorldServer, BloodWorld>();
    private final ConcurrentLinkedQueue<Runnable> inbox = new ConcurrentLinkedQueue<Runnable>();
    private boolean inboxFailed;
    private final WorldServer level;
    public final ArrowWounds arrows;
    public final BloodStore store;
    private final ArrayDeque<Flying> flying = new ArrayDeque<Flying>();
    private final List<Flying> pending = new ArrayList<Flying>();
    private final List<BloodNetwork.WaterHit> waterHits = new ArrayList<BloodNetwork.WaterHit>();
    private List<BloodNetwork.WaterHit> lastDissolves = new ArrayList<BloodNetwork.WaterHit>();
    private long footTick = Long.MIN_VALUE;
    private int footWork;
    private long dripTick = Long.MIN_VALUE;
    private int dripWork;
    private final Map<UUID, Coating> coatings = new ConcurrentHashMap<UUID, Coating>();
    private final Map<UUID, GibBudget> gibBudgets = new HashMap<UUID, GibBudget>();
    private long gibDeathTick = Long.MIN_VALUE;
    private int gibDeathsThisTick;
    private final Map<SurfaceKey, IBlockState> geometry = new HashMap<SurfaceKey, IBlockState>();
    private final Map<SurfaceKey, Long> lastSent = new HashMap<SurfaceKey, Long>();
    private final Set<BlockPos> changedSupports = new LinkedHashSet<BlockPos>();
    private final Set<BlockPos> movingSupports = new LinkedHashSet<BlockPos>();
    private final Map<UUID, Wound> wounds = new HashMap<UUID, Wound>();
    private final Map<Integer, Blast> blasts = new HashMap<Integer, Blast>();
    private final EdgeSpill.Terrain terrain;
    private long mopTick = Long.MIN_VALUE;
    private int mopWork;
    public int lastBrushPigment;
    private long brushTick = Long.MIN_VALUE;
    private int brushWork;
    private final Set<SurfaceKey> ceilings = new HashSet<SurfaceKey>();
    private boolean ceilingsScanned;
    private boolean raining;
    private long rainEpoch;
    public double lastSimulationMillis;
    public int lastSimulated;
    public double lastTickMillis;
    public long networkBytes;

    public static synchronized BloodWorld get(WorldServer l) {
        BloodWorld w = WORLDS.get(l);
        if (w == null) {
            w = new BloodWorld(l);
            WORLDS.put(l, w);
        }
        return w;
    }

    public static boolean defer(WorldServer l, Runnable task) {
        if (l == null || l.isCallingFromMinecraftThread()) return false;
        BloodWorld.get(l).later(task);
        return true;
    }

    public void later(Runnable task) {
        this.inbox.add(task);
    }

    private void drainInbox() {
        Runnable task;
        while ((task = this.inbox.poll()) != null) {
            try {
                task.run();
            } catch (RuntimeException error) {
                if (this.inboxFailed) continue;
                this.inboxFailed = true;
                Hematic.LOGGER.warn("Hematic: deferred blood task failed", error);
            }
        }
    }

    private static boolean bloodyHands(EntityLivingBase e) {
        EnumHand[] hands = EnumHand.values();
        for (EnumHand hand : hands) {
            ItemStack stack = e.getHeldItem(hand);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof BrushItem ? BrushItem.load(stack) > 0.0f
                    : WeaponBlood.accepts(stack) && WeaponBlood.load(stack) > 0.0f) return true;
        }
        return false;
    }

    public boolean wantsTick(EntityLivingBase e) {
        if (this.coatings.containsKey(e.getUniqueID())
                || e.ticksExisted % 20 == 0 && e.getEntityData().hasKey("hematic")) return true;
        if (e.ticksExisted % 10 != 5) return false;
        return bloodyHands(e) || BloodedEquipment.hasBlood(e);
    }

    /** Cheap pre-check used by the Forge entity tick event to avoid work for unstained mobs. */
    public boolean shouldTick(EntityLivingBase e) {
        if (this.wantsTick(e)) return true;
        if (!HematicConfig.transfer || e.ticksExisted % 3 != 0 || !e.onGround || e.isInWater()) return false;
        int cx = ((int) Math.floor(e.posX)) >> 4;
        int cz = ((int) Math.floor(e.posZ)) >> 4;
        return this.store.chunks.containsKey(ChunkPos.asLong(cx, cz));
    }

    public static synchronized void unload(WorldServer l) {
        WORLDS.remove(l);
        BrushController.clear();
    }

    public List<BloodNetwork.WaterHit> dissolveSnapshot() {
        return new ArrayList<BloodNetwork.WaterHit>(this.waterHits);
    }

    public List<BloodNetwork.WaterHit> lastDissolveSnapshot() {
        return this.lastDissolves;
    }

    private void dissolve(Vec3d point, Vec3d momentum, float amount, boolean surface) {
        this.dissolve(point, momentum, amount, surface, 0);
    }

    private void dissolve(Vec3d point, Vec3d momentum, float amount, boolean surface, int pigment) {
        if (!(amount > 0.001f) || !Float.isFinite(amount)) return;
        amount = Math.min(128.0f, amount);
        if (momentum.length() > 1.0) momentum = momentum.normalize();
        for (int i = 0; i < this.waterHits.size(); ++i) {
            BloodNetwork.WaterHit old = this.waterHits.get(i);
            if (old.pigment() != pigment || !(old.position().squareDistanceTo(point) < 0.36)) continue;
            float total = old.amount() + amount;
            Vec3d velocity = old.momentum().scale(old.amount() / total)
                    .add(momentum.scale(amount / total));
            this.waterHits.set(i, new BloodNetwork.WaterHit(old.position(), velocity,
                    Math.min(128.0f, total), old.seed(), old.surface(), old.pigment()));
            return;
        }
        if (this.waterHits.size() < 6) {
            this.waterHits.add(new BloodNetwork.WaterHit(point, momentum, amount,
                    this.level.rand.nextLong(), surface, (byte) pigment));
        }
    }

    private void flushDissolves() {
        this.lastDissolves = new ArrayList<BloodNetwork.WaterHit>(this.waterHits);
        for (BloodNetwork.WaterHit hit : this.waterHits) {
            Vec3d p = hit.position();
            List<BloodNetwork.WaterHit> one = new ArrayList<BloodNetwork.WaterHit>(1);
            one.add(hit);
            BloodNetwork.sendToPlayersNear(this.level, p.x, p.y, p.z, 72.0,
                    new BloodNetwork.DissolvesMessage(this.level.provider.getDimension(), one));
        }
        this.waterHits.clear();
    }

    public int queuedSupportChanges() {
        return this.changedSupports.size() + this.movingSupports.size();
    }

    public void queueSupportChange(BlockPos pos) {
        if (this.store.films.isEmpty() && this.store.flows.isEmpty()) return;
        this.queueSupportPosition(pos, false);
        for (EnumFacing face : EnumFacing.values()) {
            this.queueSupportPosition(pos.offset(face), false);
        }
    }

    public void queueMovingSupportChange(BlockPos pos) {
        if (this.store.films.isEmpty() && this.store.flows.isEmpty()) return;
        this.queueSupportPosition(pos, true);
        this.queueSupportPosition(pos.up(), true);
        this.queueSupportPosition(pos.down(), true);
    }

    private void queueSupportPosition(BlockPos pos, boolean moving) {
        if (this.movingSupports.contains(pos)) return;
        LinkedHashSet<SurfaceKey> keys = this.store.chunks.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        boolean stained = false;
        if (keys != null) {
            for (SurfaceKey key : keys) {
                if (!key.pos().equals(pos)) continue;
                stained = true;
                break;
            }
        }
        if (!stained) {
            for (SurfaceFlow flow : this.store.flows) {
                if (!flow.key.pos().equals(pos)) continue;
                stained = true;
                break;
            }
        }
        if (!stained) return;
        if (moving && this.movingSupports.size() < 64) {
            this.changedSupports.remove(pos);
            if (this.queuedSupportChanges() >= 256 && !this.changedSupports.isEmpty()) {
                Iterator<BlockPos> oldest = this.changedSupports.iterator();
                oldest.next();
                oldest.remove();
            }
            if (this.queuedSupportChanges() < 256) {
                this.movingSupports.add(new BlockPos(pos));
            }
        } else if (this.queuedSupportChanges() < 256) {
            this.changedSupports.add(new BlockPos(pos));
        }
    }

    private int updateSupportQueue(Set<BlockPos> positions, int budget) {
        if (positions.isEmpty()) return budget;
        Iterator<BlockPos> it = positions.iterator();
        while (it.hasNext() && budget > 0) {
            BlockPos pos = it.next();
            it.remove();
            --budget;
            if (!this.level.isBlockLoaded(pos, false)) continue;
            this.supportChanged(pos, false);
        }
        return budget;
    }

    private void updateChangedSupports() {
        int remaining = this.updateSupportQueue(this.movingSupports, 32);
        if (remaining > 0) this.updateSupportQueue(this.changedSupports, remaining);
    }

    public int dropletCount() {
        return this.flying.size() + this.pending.size();
    }

    public int remainingDropCapacity() {
        int cap = Math.min(160, Math.max(96, HematicConfig.maxDrops));
        return Math.max(0, cap - this.dropletCount());
    }

    public void rememberExplosion(Vec3d center, List<Entity> affected) {
        long tick = this.level.getTotalWorldTime();
        Iterator<Map.Entry<Integer, Blast>> it = this.blasts.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().tick != tick) it.remove();
        }
        for (Entity entity : affected) {
            if (!(entity instanceof EntityLivingBase)) continue;
            if (this.blasts.size() >= 128 && !this.blasts.containsKey(entity.getEntityId())) continue;
            this.blasts.put(entity.getEntityId(), new Blast(center, tick));
        }
    }

    public Vec3d explosionCenter(int entity) {
        Blast b = this.blasts.remove(entity);
        return b != null && b.tick == this.level.getTotalWorldTime() ? b.center : null;
    }

    public void gore(GorePattern.Kind kind, Vec3d origin, Vec3d direction, float strength,
                     float scale, int pigment) {
        if (origin == null || !Double.isFinite(origin.length())) return;
        Vec3d d = direction == null || !Double.isFinite(direction.length()) || direction.length() < 1.0E-6
                ? new Vec3d(0.0, 0.2, 1.0) : direction.normalize();
        BloodNetwork.sendToPlayersNear(this.level, origin.x, origin.y, origin.z, 64.0,
                new BloodNetwork.GoreMessage(this.level.provider.getDimension(),
                        (byte) kind.ordinal(), origin, d,
                        MathHelper.clamp(strength, 0.0f, 1.0f),
                        MathHelper.clamp(scale, 0.5f, 1.8f),
                        this.level.rand.nextLong(), (byte) pigment));
    }

    public void blastDeath(EntityLivingBase e, Vec3d epicentre, float amount, int pigment) {
        AxisAlignedBB bb = e.getEntityBoundingBox();
        Vec3d center = new Vec3d((bb.minX + bb.maxX) * 0.5, (bb.minY + bb.maxY) * 0.5, (bb.minZ + bb.maxZ) * 0.5);
        Vec3d away = epicentre == null ? new Vec3d(0.0, 1.0, 0.0) : center.subtract(epicentre);
        away = away.length() < 1.0E-4 ? new Vec3d(0.0, 1.0, 0.0) : away.normalize();
        float scale = (float) MathHelper.clamp(Math.sqrt(e.width * e.height / 1.08), 0.5, 1.8);
        long seed = this.level.rand.nextLong();
        float painted = amount * 0.45f;
        double reach = 2.2 + scale * 1.6;
        for (int i = 0; i < 10; ++i) {
            Vec3d dir = new Vec3d(this.level.rand.nextGaussian(), this.level.rand.nextGaussian() * 0.7,
                    this.level.rand.nextGaussian());
            dir = dir.length() < 1.0E-6 ? away
                    : dir.normalize().add(away.scale(0.85)).add(0.0, -0.15, 0.0);
            if (dir.length() < 1.0E-6) dir = away;
            dir = dir.normalize();
            FluidTrace.Contact contact = FluidTrace.trace(this.level, center, center.add(dir.scale(reach)));
            RayTraceResult hit = contact.hit;
            if (hit.typeOfHit != RayTraceResult.Type.BLOCK) continue;
            double falloff = 1.0 - 0.55 * hit.hitVec.distanceTo(center) / reach;
            this.deposit(hit, (float) ((painted / 10.0) * falloff * (0.6 + this.level.rand.nextDouble() * 0.8)),
                    dir.scale(0.45), seed + i * 7919L, pigment);
        }
        RayTraceResult floor = FluidTrace.trace(this.level, center, center.add(0.0, -2.5, 0.0)).hit;
        if (floor.typeOfHit == RayTraceResult.Type.BLOCK) {
            this.deposit(floor, amount * 0.18f, new Vec3d(0.0, -0.05, 0.0), seed ^ 0x9E37L, pigment);
        }
        // Nearby entities only get blood from actual flying droplets/pools below,
        // never from a blanket radius coat.
        BloodSounds.impact(this.level, center, 12.0f, true, pigment);
        this.combat(new CombatImpact(CombatPattern.Kind.EXPLOSION, center, away,
                away.crossProduct(new Vec3d(0.0, 1.0, 0.0))), amount * 0.37f, 1.0f,
                e.getEntityId(), seed, pigment);
        this.gore(GorePattern.Kind.BLAST, center, away, Math.min(1.0f, amount / 30.0f), scale, pigment);
    }

    /**
     * Gibbed integration: a gibbed death paints a wide radial burst on nearby
     * walls/floors, sprays droplets, soaks nearby mobs and stains nearby items.
     */
    public void gibDeath(EntityLivingBase e, boolean explosion) {
        if (e == null) return;
        int pigment = EntityBlood.profile(e).ordinal();
        AxisAlignedBB bb = e.getEntityBoundingBox();
        Vec3d center = new Vec3d((bb.minX + bb.maxX) * 0.5, (bb.minY + bb.maxY) * 0.5, (bb.minZ + bb.maxZ) * 0.5);
        float scale = (float) MathHelper.clamp(Math.sqrt(e.width * e.height / 1.08), 0.5, 1.8);
        float volume = EntityBlood.volumeScale(e);
        float base = (float) MathHelper.clamp((26.0 + e.getMaxHealth() * 1.6) * volume
                * HematicConfig.brutality * HematicConfig.gibbedBloodScale, 24.0, 240.0);
        long seed = this.level.rand.nextLong();
        BloodSounds.gib(this.level, center, scale);
        long deathTick = this.level.getTotalWorldTime();
        if (this.gibDeathTick != deathTick) {
            this.gibDeathTick = deathTick;
            this.gibDeathsThisTick = 0;
        }
        int deathIndex = ++this.gibDeathsThisTick;
        if (deathIndex > 12) return;
        boolean throttled = deathIndex > 3;

        // Airborne gore spray in several directions.
        int bursts = throttled ? 1 : (explosion ? 5 : 4);
        for (int i = 0; i < bursts; ++i) {
            double ang = this.level.rand.nextDouble() * Math.PI * 2.0;
            double up = explosion ? 0.15 + this.level.rand.nextDouble() * 0.75
                    : 0.05 + this.level.rand.nextDouble() * 0.55;
            Vec3d dir = new Vec3d(Math.cos(ang) * (0.45 + this.level.rand.nextDouble() * 0.5),
                    up, Math.sin(ang) * (0.45 + this.level.rand.nextDouble() * 0.5)).normalize();
            this.burst(center, dir, base * 0.12f, -1, seed + i * 5171L);
        }

        // Radial surface splashes (walls, ceilings, floor all get painted + runoff).
        int rays = throttled ? 8 : (16 + Math.round(scale * 7.0f) + (explosion ? 5 : 0));
        float sprayBudget = base * 0.78f;
        double reach = 2.2 + scale * 1.4;
        for (int i = 0; i < rays; ++i) {
            double yaw = this.level.rand.nextDouble() * Math.PI * 2.0;
            double pitch = (this.level.rand.nextDouble() - 0.45) * Math.PI;
            Vec3d dir = new Vec3d(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch),
                    Math.sin(yaw) * Math.cos(pitch)).normalize();
            FluidTrace.Contact contact = FluidTrace.trace(this.level, center, center.add(dir.scale(reach)));
            RayTraceResult hit = contact.hit;
            if (hit.typeOfHit != RayTraceResult.Type.BLOCK) continue;
            double falloff = 1.0 - 0.45 * hit.hitVec.distanceTo(center) / reach;
            float part = (float) (sprayBudget / rays * falloff
                    * (0.55 + this.level.rand.nextDouble() * 0.9));
            this.deposit(hit, part, dir.scale(0.6), seed + i * 7919L, pigment);
        }

        // Big floor pool around the corpse/gibs.
        int pools = throttled ? 2 : (explosion ? 6 : 5);
        for (int i = 0; i < pools; ++i) {
            double ox = (this.level.rand.nextDouble() - 0.5) * 1.8;
            double oz = (this.level.rand.nextDouble() - 0.5) * 1.8;
            Vec3d start = new Vec3d(center.x + ox, center.y + 0.4, center.z + oz);
            RayTraceResult floor = FluidTrace.trace(this.level, start, start.add(0.0, -3.5, 0.0)).hit;
            if (floor.typeOfHit != RayTraceResult.Type.BLOCK) continue;
            this.deposit(floor, base * 0.075f, new Vec3d(ox * 0.06, -0.05, oz * 0.06),
                    seed ^ (0x9E37L + i * 31L), pigment);
        }

        // Splash nearby dropped items; nearby living entities are only soaked by
        // real droplets/ground blood paths (see stepFlying/footprints), not radius.
        AxisAlignedBB area = bb.grow(3.0);
        for (EntityItem item : this.level.getEntitiesWithinAABB(EntityItem.class, area)) {
            this.stainItem(item, (float) (0.5 + this.level.rand.nextDouble() * 1.6), pigment);
        }

        this.combat(new CombatImpact(CombatPattern.Kind.EXPLOSION, center,
                new Vec3d(this.level.rand.nextGaussian(), 0.5 + this.level.rand.nextDouble(),
                        this.level.rand.nextGaussian()).normalize(), new Vec3d(1.0, 0.0, 0.0)),
                base * 0.18f, 1.0f, e.getEntityId(), seed, pigment);
        this.gore(GorePattern.Kind.BLAST, center, new Vec3d(0.0, 0.6, 1.0),
                1.0f, Math.min(1.8f, scale * 1.25f), pigment);
        if (explosion) {
            this.gore(GorePattern.Kind.HEAD, center, new Vec3d(0.0, 0.7, -1.0),
                    1.0f, Math.min(1.8f, scale * 1.15f), pigment);
        }
    }

    /** Client Gibbed gibs landed; paint persistent blood on the surface they hit. */
    public void gibImpacts(EntityPlayerMP player, List<BloodNetwork.GibHit> hits) {
        if (hits == null || hits.isEmpty() || player == null) return;
        long now = this.level.getTotalWorldTime();
        UUID pid = player.getUniqueID();
        GibBudget budget = this.gibBudgets.get(pid);
        if (budget == null || budget.tick != now) {
            budget = new GibBudget(now);
            this.gibBudgets.put(pid, budget);
        }
        Vec3d soundPos = null;
        float soundAmount = 0.0f;
        for (BloodNetwork.GibHit h : hits) {
            if (h == null) continue;
            if (!Double.isFinite(h.x) || !Double.isFinite(h.y) || !Double.isFinite(h.z)) continue;
            if (!Float.isFinite(h.vx) || !Float.isFinite(h.vy) || !Float.isFinite(h.vz)) continue;
            double dx = h.x - player.posX;
            double dy = h.y - player.posY;
            double dz = h.z - player.posZ;
            if (dx * dx + dy * dy + dz * dz > 96.0 * 96.0) continue;
            if (!Float.isFinite(h.amount) || h.amount <= 0.0f || h.amount > 16.0f) continue;
            if (budget.hits >= 64 || budget.amount >= 150.0f) break;
            float amount = Math.min(h.amount, 150.0f - budget.amount);
            if (amount <= 0.0f) break;
            budget.hits++;
            budget.amount += amount;
            Vec3d start = new Vec3d(h.x, h.y + 0.35, h.z);
            RayTraceResult hit = FluidTrace.trace(this.level, start, start.add(0.0, -1.5, 0.0)).hit;
            if (hit.typeOfHit != RayTraceResult.Type.BLOCK) {
                Vec3d vel = new Vec3d(h.vx, h.vy, h.vz);
                if (vel.length() < 1.0E-4) vel = new Vec3d(0.0, -1.0, 0.0);
                hit = FluidTrace.trace(this.level, new Vec3d(h.x, h.y + 0.2, h.z),
                        new Vec3d(h.x, h.y + 0.2, h.z).add(vel.normalize().scale(0.8))).hit;
            }
            if (hit.typeOfHit != RayTraceResult.Type.BLOCK) continue;
            int pigment = h.pigment & 0xFF;
            float scale = (float) MathHelper.clamp(HematicConfig.brutality, 0.5, 3.0);
            this.deposit(hit, amount * (0.8f + 0.45f * scale),
                    new Vec3d(h.vx, h.vy, h.vz), this.level.rand.nextLong(), pigment);
            this.stainItemsNear(hit.hitVec, 0.8, amount * 0.2f, pigment);
            if (soundPos == null) soundPos = hit.hitVec;
            soundAmount += amount;
        }
        if (soundPos != null) BloodSounds.landing(this.level, soundPos, soundAmount);
        if (this.gibBudgets.size() > 16) {
            Iterator<Map.Entry<UUID, GibBudget>> it = this.gibBudgets.entrySet().iterator();
            while (it.hasNext()) {
                if (it.next().getValue().tick != now) it.remove();
            }
        }
    }

    public void stainItem(EntityItem item, float amount, int pigment) {
        if (item == null || item.isDead) return;
        ItemStack stack = item.getItem();
        if (stack == null || stack.isEmpty()) return;
        float accepted = ItemBlood.stain(stack, amount, pigment);
        if (accepted > 0.0f) {
            item.setItem(stack);
            if (item.onGround && !item.isInWater() && accepted > 0.05f
                    && this.level.rand.nextFloat() < 0.3f) {
                Vec3d start = new Vec3d(item.posX, item.posY + 0.15, item.posZ);
                RayTraceResult ground = FluidTrace.trace(this.level, start,
                        start.add(0.0, -0.75, 0.0)).hit;
                if (ground.typeOfHit == RayTraceResult.Type.BLOCK) {
                    this.deposit(ground, Math.min(1.4f, accepted * 0.55f),
                            new Vec3d(0.0, -0.04, 0.0), this.level.rand.nextLong(), pigment);
                }
            }
        }
    }

    /** Ensures melee/arrow hits always drop a small spreading pool on the ground. */
    public void groundSplash(EntityLivingBase victim, Vec3d origin, float amount, int pigment) {
        if (victim == null || !(amount > 0.001f)) return;
        int puddles = 3;
        double spread = Math.max(0.32, victim.width * 0.85 + 0.2);
        double startY = Math.max(victim.posY + 0.1, origin == null ? victim.posY : origin.y);
        for (int i = 0; i < puddles; ++i) {
            double ang = this.level.rand.nextDouble() * Math.PI * 2.0;
            double dist = i == 0 ? 0.0 : spread * (0.35 + this.level.rand.nextDouble() * 0.9);
            double x = victim.posX + Math.cos(ang) * dist;
            double z = victim.posZ + Math.sin(ang) * dist;
            Vec3d start = new Vec3d(x, startY + 0.25, z);
            RayTraceResult hit = FluidTrace.trace(this.level, start,
                    start.add(0.0, -(victim.height + 2.2), 0.0)).hit;
            if (hit.typeOfHit != RayTraceResult.Type.BLOCK) continue;
            float part = amount / puddles * (i == 0 ? 1.2f : 0.65f + this.level.rand.nextFloat() * 0.55f);
            this.deposit(hit, part, new Vec3d(Math.cos(ang) * dist * 0.06, -0.08, Math.sin(ang) * dist * 0.06),
                    this.level.rand.nextLong(), pigment);
        }
    }

    private void stainItemsNear(Vec3d center, double radius, float amount, int pigment) {
        AxisAlignedBB box = new AxisAlignedBB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        for (EntityItem item : this.level.getEntitiesWithinAABB(EntityItem.class, box)) {
            this.stainItem(item, amount * (0.5f + this.level.rand.nextFloat()), pigment);
        }
    }

    private void tickItems(long now) {
        List<Entity> entities = new ArrayList<Entity>(this.level.loadedEntityList);
        for (Entity entity : entities) {
            if (!(entity instanceof EntityItem)) continue;
            EntityItem item = (EntityItem) entity;
            if (item.isDead) continue;
            ItemStack stack = item.getItem();
            if (stack == null || stack.isEmpty()) continue;
            float blood = ItemBlood.load(stack);
            if (blood > 0.0f) {
                boolean water = item.isInWater();
                boolean rain = !water && this.level.isRainingAt(new BlockPos(item.posX, item.posY + 0.2, item.posZ));
                if (water || rain) {
                    int pigment = ItemBlood.pigment(stack);
                    float washed = ItemBlood.wash(stack, water);
                    if (washed > 0.0f) {
                        item.setItem(stack);
                        if (water) {
                            this.dissolve(new Vec3d(item.posX, item.posY + 0.05, item.posZ),
                                    Vec3d.ZERO, washed * 0.5f, false, pigment);
                        }
                    }
                }
            } else if (item.onGround && this.level.rand.nextFloat() < 0.2f) {
                BlockPos below = new BlockPos(item.posX, item.posY - 0.1, item.posZ);
                SurfaceKey key = new SurfaceKey(below, EnumFacing.UP, 256);
                BloodCanvas canvas = this.store.films.get(key);
                if (canvas != null && canvas.total() > 0.05f) {
                    this.stainItem(item, 0.06f + this.level.rand.nextFloat() * 0.12f,
                            canvas.dominantPigment());
                }
            }
        }
    }

    public void combat(CombatImpact impact, float amount, float strength, int owner, long seed) {
        this.combat(impact, amount, strength, owner, seed, 0);
    }

    public void combat(CombatImpact impact, float amount, float strength, int owner, long seed, int pigment) {
        if (this.remainingDropCapacity() == 0) return;
        boolean arcade = HematicConfig.spatter == HematicConfig.SpatterStyle.ARCADE;
        if (arcade) amount = Math.min(96.0f, amount * 1.4f);
        List<Ballistics.Drop> drops = CombatPattern.emit(impact.kind, impact.origin, impact.direction,
                impact.tangent, amount, strength, seed, arcade);
        for (Ballistics.Drop d : drops) d.pigment = (byte) pigment;
        this.spawnImpact(drops, owner, impact.origin);
    }

    public List<Ballistics.Drop> flightSnapshot(int owner) {
        Stream<Flying> stream = Stream.concat(this.flying.stream(), this.pending.stream());
        return stream.filter(f -> f.owner == owner).map(f -> {
            Ballistics.Drop d = f.drop.snapshot();
            d.age = f.drop.age;
            d.anchored = f.drop.anchored;
            d.ox = f.drop.ox;
            d.oy = f.drop.oy;
            d.oz = f.drop.oz;
            return d;
        }).collect(Collectors.toList());
    }

    private BloodWorld(WorldServer l) {
        this.level = l;
        this.store = BloodStore.get(l);
        this.arrows = new ArrowWounds(l, this);
        this.terrain = EdgeSpill.of(l);
    }

    public Coating coating(EntityLivingBase e) {
        Coating c = this.coatings.get(e.getUniqueID());
        if (c == null) {
            c = new Coating(e);
            this.coatings.put(e.getUniqueID(), c);
        }
        return c;
    }

    public void coat(EntityLivingBase e, Vec3d hit, float amount) {
        this.coat(e, hit, amount, 0);
    }

    public void coat(EntityLivingBase e, Vec3d hit, float amount, int pigment) {
        Coating c = this.coating(e);
        int region = this.bodyRegion(e, hit);
        int below = regionBelow(region, e, hit);
        c.add(region, amount * 0.7f, 1.0f, pigment);
        c.add(below < 0 ? region : below, amount * 0.12f, 1.0f, pigment);
        c.add(7, amount * 0.18f, 1.0f, pigment);
        c.lastTick = this.level.getTotalWorldTime();
        c.save(e);
        this.syncCoat(e, c);
    }

    /** Extra random soaked patches across the whole body (for brutal splashes). */
    public void coatSplash(EntityLivingBase e, float amount, int pigment) {
        if (e == null || amount <= 0.0f) return;
        Coating c = this.coating(e);
        AxisAlignedBB bb = e.getEntityBoundingBox();
        int spots = 4;
        for (int i = 0; i < spots; ++i) {
            Vec3d p = new Vec3d(bb.minX + this.level.rand.nextDouble() * (bb.maxX - bb.minX),
                    bb.minY + this.level.rand.nextDouble() * (bb.maxY - bb.minY),
                    bb.minZ + this.level.rand.nextDouble() * (bb.maxZ - bb.minZ));
            int region = this.bodyRegion(e, p);
            c.add(region, amount * 0.25f, 1.0f, pigment);
        }
        c.add(7, amount * 0.35f, 1.0f, pigment);
        c.lastTick = this.level.getTotalWorldTime();
        c.save(e);
        this.syncCoat(e, c);
    }

    private static double[] bodyFrame(EntityLivingBase e, Vec3d hit) {
        double yaw = Math.toRadians(e.renderYawOffset);
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double rx = -Math.cos(yaw);
        double rz = -Math.sin(yaw);
        double dx = hit.x - e.posX;
        double dz = hit.z - e.posZ;
        double half = Math.max(0.05, e.width * 0.5);
        return new double[]{(hit.y - e.posY) / Math.max(0.1, e.height),
                (dx * rx + dz * rz) / half, (dx * fx + dz * fz) / half};
    }

    private int bodyRegion(EntityLivingBase e, Vec3d hit) {
        double[] b = bodyFrame(e, hit);
        if (b[0] > 0.77) return 0;
        if (b[0] < 0.42) {
            return b[1] > 0.12 ? 4 : (b[1] < -0.12 ? 5 : (this.level.rand.nextBoolean() ? 4 : 5));
        }
        if (Math.abs(b[1]) > 0.62) return b[1] > 0.0 ? 2 : 3;
        return b[2] < -0.25 ? 6 : 1;
    }

    private static int regionBelow(int region, EntityLivingBase e, Vec3d hit) {
        double[] b = bodyFrame(e, hit);
        switch (region) {
            case 0:
                return b[2] < -0.25 ? 6 : 1;
            case 1:
            case 6:
                return b[1] >= 0.0 ? 4 : 5;
            default:
                return -1;
        }
    }

    public void syncCoat(EntityLivingBase e, Coating c) {
        BloodNetwork.sendToTrackingAndSelf(e,
                new BloodNetwork.CoatMessage(this.level.provider.getDimension(), e.getEntityId(), c.packed()));
        c.dirty = false;
    }

    public void burst(Vec3d origin, Vec3d direction, float amount, int owner, long seed) {
        this.spawn(Ballistics.burst(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z,
                amount, seed), owner, origin);
    }

    public void wound(EntityLivingBase e, float reserve) {
        this.wound(e, reserve, new Vec3d(e.posX, e.posY + e.height * 0.35, e.posZ),
                EntityBlood.profile(e).ordinal());
    }

    public void wound(EntityLivingBase e, float reserve, Vec3d hit, int pigment) {
        if (!Float.isFinite(reserve) || reserve <= 0.0f || hit == null || !Double.isFinite(hit.length())) return;
        UUID id = e.getUniqueID();
        if (this.wounds.size() >= 32 && !this.wounds.containsKey(id)) return;
        Wound wound = this.wounds.get(id);
        if (wound == null) {
            wound = new Wound(0.0f, new Vec3d(e.posX, e.posY + e.height * 0.35, e.posZ), e.getEntityId());
            this.wounds.put(id, wound);
        }
        wound.remaining = Math.min(96.0f, wound.remaining + reserve);
        wound.offset = hit.subtract(e.posX, e.posY, e.posZ);
        wound.yaw = e.renderYawOffset;
        wound.pigment = pigment;
    }

    public float woundReserve(EntityLivingBase entity) {
        Wound wound = this.wounds.get(entity.getUniqueID());
        return wound == null ? 0.0f : wound.remaining;
    }

    public void arrowBleed(EntityLivingBase entity, float reserve, Vec3d hit, Vec3d outward, int pigment) {
        this.wound(entity, reserve, hit, pigment);
        Wound wound = this.wounds.get(entity.getUniqueID());
        if (wound == null) return;
        wound.streamUntil = this.level.getTotalWorldTime() + 36L;
        wound.next = this.level.getTotalWorldTime();
        wound.outward = outward.normalize().scale(0.035);
    }

    private Entity findEntity(UUID id) {
        Entity e = this.level.getEntityFromUuid(id);
        if (e != null) return e;
        for (Entity candidate : this.level.loadedEntityList) {
            if (id.equals(candidate.getUniqueID())) return candidate;
        }
        return null;
    }

    private Entity findEntity(int id) {
        if (id < 0) return null;
        Entity entity = this.level.getEntityByID(id);
        if (entity != null) return entity;
        for (Entity candidate : this.level.loadedEntityList) {
            if (candidate.getEntityId() == id) return candidate;
        }
        return null;
    }

    private void tickWounds() {
        Iterator<Map.Entry<UUID, Wound>> it = this.wounds.entrySet().iterator();
        long now = this.level.getTotalWorldTime();
        while (it.hasNext()) {
            Map.Entry<UUID, Wound> entry = it.next();
            Wound wound = entry.getValue();
            Entity e = this.findEntity(entry.getKey());
            // A dead/removed mob must stop bleeding immediately; lingering post-death
            // streams looked like blood lines falling from the sky long after a kill.
            if (!(e instanceof EntityLivingBase)) {
                it.remove();
                continue;
            }
            EntityLivingBase living = (EntityLivingBase) e;
            if (living.isDead || living.getHealth() <= 0.0f || living.deathTime > 0) {
                it.remove();
                continue;
            }
            Vec3d offset = Vec.yRot(wound.offset, (float) Math.toRadians(wound.yaw - living.renderYawOffset));
            wound.position = new Vec3d(e.posX, e.posY, e.posZ).add(offset);
            if (now < wound.next) continue;
            boolean narrow = now < wound.streamUntil;
            wound.next = now + (narrow ? 2 : 4);
            float amount = Math.min(wound.remaining,
                    Math.max(narrow ? 0.025f : 0.08f, wound.remaining * (narrow ? 0.075f : 0.13f)));
            wound.remaining -= amount;
            double jitter = narrow ? 0.018 : 0.18;
            Vec3d p = wound.position.add((this.level.rand.nextDouble() - 0.5) * jitter, 0.0,
                    (this.level.rand.nextDouble() - 0.5) * jitter);
            Vec3d velocity = e != null ? new Vec3d(e.motionX, e.motionY, e.motionZ).scale(0.45) : Vec3d.ZERO;
            if (narrow) {
                Vec3d out = e instanceof EntityLivingBase
                        ? Vec.yRot(wound.outward, (float) Math.toRadians(wound.yaw - ((EntityLivingBase) e).renderYawOffset))
                        : wound.outward;
                velocity = velocity.add(out);
            }
            if (this.level.isBlockLoaded(new BlockPos(p), false)) {
                List<Ballistics.Drop> drips = Ballistics.stream(p.x, p.y, p.z,
                        velocity.x, -0.085 + (narrow ? velocity.y : 0.0), velocity.z,
                        amount, this.level.rand.nextLong(), 3.9f);
                for (Ballistics.Drop d : drips) d.pigment = (byte) wound.pigment;
                this.spawn(drips, wound.owner, p);
            }
            if (wound.remaining < 0.001) it.remove();
        }
    }

    public void spawn(List<Ballistics.Drop> drops, int owner, Vec3d origin) {
        this.spawn(drops, owner, origin, true);
    }

    public void spawnImpact(List<Ballistics.Drop> drops, int owner, Vec3d origin) {
        this.spawn(drops, owner, origin, false);
    }

    private void spawn(List<Ballistics.Drop> drops, int owner, Vec3d origin, boolean followOwner) {
        int room = this.remainingDropCapacity();
        if (room <= 0) return;
        if (drops.size() > room) {
            ArrayList<Ballistics.Drop> limited = new ArrayList<Ballistics.Drop>(drops.subList(0, room));
            for (int i = room; i < drops.size(); ++i) {
                limited.get((i - room) % room).volume += drops.get(i).volume;
            }
            drops = limited;
        }
        Entity source = this.findEntity(owner);
        for (Ballistics.Drop drop : drops) {
            if (followOwner && drop.jet != 0L && source != null) {
                drop.anchored = true;
                drop.anchorX = drop.x - source.posX;
                drop.anchorY = drop.y - source.posY;
                drop.anchorZ = drop.z - source.posZ;
            }
            this.pending.add(new Flying(drop, owner, this.level.getTotalWorldTime() - 1L));
        }
        List<Ballistics.Drop> snapshot = new ArrayList<Ballistics.Drop>(drops.size());
        for (Ballistics.Drop d : drops) snapshot.add(d.snapshot());
        BloodNetwork.sendToPlayersNear(this.level, origin.x, origin.y, origin.z, 72.0,
                new BloodNetwork.DropsMessage(this.level.provider.getDimension(), owner, snapshot, followOwner));
    }

    public float bloodNear(Vec3d center, double radius) {
        float total = 0.0f;
        double rr = radius * radius;
        for (Map.Entry<SurfaceKey, BloodCanvas> entry : this.nearby(center, radius)) {
            SurfaceKey key = entry.getKey();
            if (!mopTile(key, center, center, radius)) continue;
            BloodCanvas c = entry.getValue();
            double u = key.u(center);
            double v = key.v(center);
            int x0 = Math.max(0, (int) Math.floor((u - radius) * 24.0));
            int x1 = Math.min(23, (int) Math.floor((u + radius) * 24.0));
            int y0 = Math.max(0, (int) Math.floor((v - radius) * 24.0));
            int y1 = Math.min(23, (int) Math.floor((v + radius) * 24.0));
            for (int y = y0; y <= y1; ++y) {
                double dz = (y + 0.5) / 24.0 - v;
                for (int x = x0; x <= x1; ++x) {
                    double dx = (x + 0.5) / 24.0 - u;
                    if (dx * dx + dz * dz <= rr) total += c.mass[x + y * 24];
                }
            }
        }
        for (SurfaceFlow f : this.store.flows) {
            if (f.key.face() != EnumFacing.UP
                    || !(Math.abs(f.key.pos().getY() + f.key.plane() / 256.0 - center.y) < 0.05)
                    || !(f.key.point(f.u, f.v).squareDistanceTo(center) <= rr)) continue;
            total += f.reserve;
        }
        return total;
    }

    private static boolean mopTile(SurfaceKey key, Vec3d a, Vec3d b, double radius) {
        BlockPos pos = key.pos();
        return key.face() == EnumFacing.UP
                && Math.abs(pos.getY() + key.plane() / 256.0 - b.y) < 0.05
                && pos.getX() + 1 >= Math.min(a.x, b.x) - radius
                && pos.getX() <= Math.max(a.x, b.x) + radius
                && pos.getZ() + 1 >= Math.min(a.z, b.z) - radius
                && pos.getZ() <= Math.max(a.z, b.z) + radius;
    }

    public float mopScrub(Vec3d from, Vec3d to, float rhythm, boolean pressure, float saturation) {
        long now = this.level.getTotalWorldTime();
        if (this.mopTick != now) {
            this.mopTick = now;
            this.mopWork = 0;
        }
        if (this.mopWork++ >= 12) return 0.0f;
        double length = from.distanceTo(to);
        if (length < 0.008 || length > 0.9) return 0.0f;
        Iterator<SurfaceFlow> flows = this.store.flows.iterator();
        while (flows.hasNext()) {
            SurfaceFlow f = flows.next();
            Vec3d p = f.key.point(f.u, f.v);
            if (f.key.face() != EnumFacing.UP || !(Math.abs(p.y - to.y) < 0.05)
                    || !(MopScrub.segmentDistance(p.x, p.z, from.x, from.z, to.x, to.z) < 0.19)) continue;
            this.paint(f.key, f.shape(), f.reserve, f.wet, 0.0, 0.0, f.pigment);
            flows.remove();
            this.store.markDirty();
        }
        float moved = 0.0f;
        float water = 0.0f;
        SurfaceKey target = null;
        for (Map.Entry<SurfaceKey, BloodCanvas> entry : this.nearby(to, length + 0.19)) {
            SurfaceKey key = entry.getKey();
            if (!mopTile(key, from, to, 0.19)) continue;
            BloodCanvas c = entry.getValue();
            c.age(now, HematicConfig.drySeconds * 20);
            MopScrub.Cut cut = MopScrub.cut(c, key.u(from), key.v(from), key.u(to), key.v(to), rhythm, pressure);
            if (cut.mass() > 0.0f) {
                moved += cut.mass();
                water += cut.liquid();
                this.store.touch(key);
            }
            if (key.u(to) >= 0.0 && key.u(to) < 1.0 && key.v(to) >= 0.0 && key.v(to) < 1.0) target = key;
        }
        if (moved <= 0.0f) return 0.0f;
        if (target == null) {
            RayTraceResult floor = FluidTrace.trace(this.level, to.add(0.0, 0.2, 0.0), to.add(0.0, -0.3, 0.0)).hit;
            if (floor.typeOfHit == RayTraceResult.Type.BLOCK && floor.sideHit == EnumFacing.UP
                    && Math.abs(floor.hitVec.y - to.y) < 0.05) target = SurfaceKey.of(floor);
        }
        float uptake = MathHelper.clamp(0.62f + rhythm * 0.2f - saturation * 0.24f, 0.3f, 0.85f);
        float picked = moved * uptake;
        float remaining = moved - picked;
        if (target != null && remaining > 0.0f) {
            Vec3d direction = to.subtract(from).normalize();
            Vec3d point = to.add(direction.scale(0.06));
            float returned = this.paint(target,
                    new Splatter(target.u(point), target.v(point), 0.2, 0.085,
                            Math.atan2(direction.z, direction.x), 0.0, 521L, Splatter.Kind.SMEAR),
                    remaining, Math.min(1.0f, water / moved + 0.18f), 0.0, 0.0);
            picked += remaining - returned;
        } else {
            picked += remaining;
        }
        return picked;
    }

    private List<Map.Entry<SurfaceKey, BloodCanvas>> nearby(Vec3d center, double radius) {
        ArrayList<Map.Entry<SurfaceKey, BloodCanvas>> list = new ArrayList<Map.Entry<SurfaceKey, BloodCanvas>>();
        int x0 = (int) Math.floor((center.x - radius - 1.0) / 16.0);
        int x1 = (int) Math.floor((center.x + radius + 1.0) / 16.0);
        int z0 = (int) Math.floor((center.z - radius - 1.0) / 16.0);
        int z1 = (int) Math.floor((center.z + radius + 1.0) / 16.0);
        for (int z = z0; z <= z1; ++z) {
            for (int x = x0; x <= x1; ++x) {
                LinkedHashSet<SurfaceKey> keys = this.store.chunks.get(ChunkPos.asLong(x, z));
                if (keys == null) continue;
                for (SurfaceKey k : keys) {
                    BloodCanvas c = this.store.films.get(k);
                    if (c != null) list.add(new AbstractMap.SimpleImmutableEntry<SurfaceKey, BloodCanvas>(k, c));
                }
            }
        }
        return list;
    }

    public float brushScrub(RayTraceResult previous, RayTraceResult hit, float rhythm,
                            boolean pressure, float saturation) {
        this.lastBrushPigment = 0;
        SurfaceKey base = SurfaceKey.of(hit);
        Vec3d from = previous.hitVec;
        Vec3d to = hit.hitVec;
        double length = from.distanceTo(to);
        if (length < 0.008 || length > 0.65 || !BrushController.coplanar(base, SurfaceKey.of(previous))) return 0.0f;
        long now = this.level.getTotalWorldTime();
        if (this.brushTick != now) {
            this.brushTick = now;
            this.brushWork = 0;
        }
        if (this.brushWork++ >= 12) return 0.0f;
        Iterator<SurfaceFlow> fronts = this.store.flows.iterator();
        while (fronts.hasNext()) {
            SurfaceFlow f = fronts.next();
            Vec3d p = f.key.point(f.u, f.v);
            if (!BrushController.coplanar(f.key, base)
                    || !(MopScrub.segmentDistance(base.u(p), base.v(p),
                    base.u(from), base.v(from), base.u(to), base.v(to)) < 0.2)) continue;
            this.paint(f.key, f.shape(), f.reserve, f.wet, 0.0, 0.0, f.pigment);
            fronts.remove();
            this.store.markDirty();
        }
        float moved = 0.0f;
        float water = 0.0f;
        int pigment = 0;
        float strongest = 0.0f;
        for (Map.Entry<SurfaceKey, BloodCanvas> entry : this.nearby(to, length + 0.2)) {
            SurfaceKey key = entry.getKey();
            if (!BrushController.coplanar(key, base)) continue;
            double au = key.u(from);
            double av = key.v(from);
            double bu = key.u(to);
            double bv = key.v(to);
            double r = 0.2;
            if (Math.max(au, bu) + r < 0.0 || Math.min(au, bu) - r > 1.0
                    || Math.max(av, bv) + r < 0.0 || Math.min(av, bv) - r > 1.0) continue;
            BloodCanvas canvas = entry.getValue();
            byte color = canvas.dominantPigment();
            canvas.age(now, HematicConfig.drySeconds * 20);
            BrushScrub.Cut cut = BrushScrub.cut(canvas, au, av, bu, bv, rhythm, pressure);
            if (!(cut.mass() > 0.0f)) continue;
            if (cut.mass() > strongest) {
                strongest = cut.mass();
                pigment = color;
            }
            moved += cut.mass();
            water += cut.liquid();
            this.store.touch(key);
        }
        if (moved <= 0.0f) return 0.0f;
        this.lastBrushPigment = pigment;
        float picked = moved * 0.9f;
        float remainder = moved - picked;
        Vec3d direction = to.subtract(from).normalize();
        Vec3d point = to.add(direction.scale(0.12));
        double du = base.u(to) - base.u(from);
        double dv = base.v(to) - base.v(from);
        float returned = this.paint(base,
                new Splatter(base.u(point), base.v(point), 0.15, 0.04,
                        Math.atan2(dv, du), 0.0, 819L, Splatter.Kind.SMEAR),
                remainder, Math.min(1.0f, water / moved + 0.15f), 0.0, 0.0, pigment);
        return picked + remainder - returned;
    }

    public void supportChanged(BlockPos pos, boolean breaking) {
        if (!breaking && !this.store.films.isEmpty()
                && this.level.getBlockState(pos).getMaterial() == Material.WATER) {
            for (EnumFacing face : EnumFacing.values()) {
                this.dissolveCovered(new SurfaceKey(pos.offset(face.getOpposite()), face,
                        face.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? 256 : 0));
                for (int plane = 0; plane <= 256; plane += 128) {
                    this.dissolveCovered(new SurfaceKey(pos, face, plane));
                }
            }
        }
        LinkedHashSet<SurfaceKey> keys = this.store.chunks.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (keys != null) {
            for (SurfaceKey key : new ArrayList<SurfaceKey>(keys)) {
                if (!key.pos().equals(pos)) continue;
                BloodCanvas c = this.store.films.get(key);
                if (c == null) continue;
                if (breaking) {
                    this.store.remove(key);
                    continue;
                }
                SurfaceKey snowKey = SnowSupport.reseat(this.level, this.store, key, c);
                if (!snowKey.equals(key)) {
                    this.geometry.remove(key);
                    continue;
                }
                if (this.dissolveCovered(key) || this.geometry.get(key) == this.level.getBlockState(pos)) continue;
                SurfaceGeometry.refresh(this.level, key, c);
                ++c.revision;
                if (c.total() < 1.0E-4) this.store.remove(key);
                else this.store.touch(key);
                this.geometry.put(key, this.level.getBlockState(pos));
            }
        }
        Iterator<SurfaceFlow> it = this.store.flows.iterator();
        boolean removed = false;
        while (it.hasNext()) {
            SurfaceFlow f = it.next();
            if (f.key.pos().equals(pos)
                    && (breaking || !SurfaceGeometry.supports(this.level, f.key, f.u, f.v))) {
                it.remove();
                removed = true;
            }
        }
        if (removed) this.store.markDirty();
    }

    public void deposit(RayTraceResult hit, float amount, Vec3d velocity, long seed) {
        this.deposit(hit, amount, velocity, seed, 0);
    }

    public void deposit(RayTraceResult hit, float amount, Vec3d velocity, long seed, int pigment) {
        if (amount < 1.0E-4 || hit.typeOfHit != RayTraceResult.Type.BLOCK
                || !this.level.isBlockLoaded(hit.getBlockPos(), false)) return;
        Vec3d wet = hit.hitVec.add(hit.sideHit.getXOffset() * 0.02,
                hit.sideHit.getYOffset() * 0.02, hit.sideHit.getZOffset() * 0.02);
        if (FluidTrace.inWater(this.level, wet)) {
            this.dissolve(wet, velocity, amount, false, pigment);
            return;
        }
        if (this.level.getBlockState(hit.getBlockPos().offset(hit.sideHit)).getMaterial().isLiquid()) return;
        SurfaceKey key = SurfaceKey.of(hit);
        double tangentU = key.face().getAxis() == EnumFacing.Axis.X ? velocity.z : velocity.x;
        double tangentV = key.face().getAxis() == EnumFacing.Axis.Y ? velocity.z : velocity.y;
        double normal = Math.abs(velocity.dotProduct(key.normal()));
        double tangent = Math.hypot(tangentU, tangentV);
        double radius = MathHelper.clamp(0.04 + Math.sqrt(amount) * 0.20, 0.04, 0.68);
        boolean snow = SnowSupport.isSnow(this.level.getBlockState(key.pos()));
        if (snow) radius *= 1.2;
        double stretch = 1.0 + Math.min(1.8, tangent / (normal + 0.04) * 0.6);
        double angle = tangent > 0.015 ? Math.atan2(tangentV, tangentU) : this.level.rand.nextDouble() * 6.28;
        Splatter shape = new Splatter(key.u(hit.hitVec), key.v(hit.hitVec),
                radius * stretch, radius * 0.8, angle,
                Math.min(1.0, velocity.length() * 2.0), seed,
                amount > 0.035 ? Splatter.Kind.IMPACT : Splatter.Kind.POOL);
        // More of a heavy hit becomes spill/side-wall runoff instead of only a flat stamp.
        float reserve = !snow && amount > 0.02 ? amount * (key.wall() ? 0.62f : 0.42f) : 0.0f;
        float accepted = this.paint(key, shape, amount - reserve, snow ? 0.35f : 1.0f,
                0.0, 0.0, pigment);
        if (accepted > 0.0f && reserve > 0.0f) {
            // Push fresh spill outward from the impact point so it spreads before settling.
            double du = key.u(hit.hitVec) - 0.5;
            double dv = key.v(hit.hitVec) - 0.5;
            double dl = Math.hypot(du, dv);
            if (dl < 0.06) {
                double a = this.level.rand.nextDouble() * Math.PI * 2.0;
                du = Math.cos(a);
                dv = Math.sin(a);
            } else {
                du /= dl;
                dv /= dl;
            }
            double spread = 0.03 + 0.02 * Math.min(1.0, amount / 2.5);
            double fu = MathHelper.clamp(tangentU * 0.20 + du * spread, -0.05, 0.05);
            double fv = MathHelper.clamp(tangentV * 0.20 + dv * spread, -0.05, 0.05);
            if (key.wall()) fv = Math.min(fv, -0.02);
            this.wetFront(key, shape, reserve, 1.0f, fu, fv, pigment);
        }
    }

    private boolean dissolveCovered(SurfaceKey key) {
        BloodCanvas canvas = this.store.films.get(key);
        if (canvas == null) return false;
        Vec3d sample = key.point(0.5, 0.5).add(key.normal().scale(0.02));
        BlockPos pos = new BlockPos(sample);
        List<AxisAlignedBB> volumes = FluidTrace.waterVolumes(this.level, pos);
        if (volumes.isEmpty()) return false;
        byte pigment = canvas.dominantPigment();
        SurfaceWash.Result wash = SurfaceWash.wash(canvas, key, volumes);
        float amount = wash.amount();
        Vec3d point = wash.point();
        boolean empty = canvas.total() < 1.0E-4;
        Iterator<SurfaceFlow> it = this.store.flows.iterator();
        while (it.hasNext()) {
            SurfaceFlow flow = it.next();
            if (!flow.key.equals(key)) continue;
            Vec3d front = key.point(flow.u, flow.v).add(key.normal().scale(0.02));
            if (!empty && !SurfaceWash.contains(volumes, front)) continue;
            amount += flow.reserve;
            it.remove();
            if (point == null && SurfaceWash.contains(volumes, front)) point = front;
        }
        if (amount <= 0.0f) return false;
        if (empty) this.store.remove(key);
        else this.store.touch(key);
        if (point != null) this.dissolve(point, Vec3d.ZERO, amount, false, pigment);
        return empty;
    }

    private float paint(SurfaceKey base, Splatter shape, float amount, float wet,
                        double unusedU, double unusedV) {
        return this.paint(base, shape, amount, wet, unusedU, unusedV, 0);
    }

    private float paint(SurfaceKey base, Splatter shape, float amount, float wet,
                        double unusedU, double unusedV, int pigment) {
        if (!(amount > 0.0f)) return 0.0f;
        ArrayList<Target> targets = new ArrayList<Target>(4);
        double sum = 0.0;
        double bound = shape.bound();
        int minU = Math.max(-3, (int) Math.floor(shape.u - bound));
        int maxU = Math.min(3, (int) Math.floor(shape.u + bound));
        int minV = Math.max(-3, (int) Math.floor(shape.v - bound));
        int maxV = Math.min(3, (int) Math.floor(shape.v + bound));
        for (int v = minV; v <= maxV; ++v) {
            for (int u = minU; u <= maxU; ++u) {
                SurfaceKey key = base.neighbor(u, v);
                if (!this.level.isBlockLoaded(key.pos(), false)
                        || this.level.getBlockState(key.pos().offset(key.face())).getMaterial().isLiquid()) continue;
                BloodCanvas canvas = this.store.films.get(key);
                IBlockState state = this.level.getBlockState(key.pos());
                if (state.getBlock().isAir(state, this.level, key.pos())) continue;
                if (canvas == null) {
                    canvas = new BloodCanvas();
                    SurfaceGeometry.refresh(this.level, key, canvas);
                } else if (this.geometry.get(key) != state) {
                    SurfaceGeometry.refresh(this.level, key, canvas);
                    this.geometry.put(key, state);
                }
                double[] weights = canvas.weights(shape, u, v);
                double weight = 0.0;
                for (double value : weights) weight += value;
                if (weight <= 1.0E-9) continue;
                targets.add(new Target(key, canvas, weights, weight));
                sum += weight;
            }
        }
        if (sum == 0.0) return 0.0f;
        float accepted = 0.0f;
        for (Target t : targets) {
            if (t.key.face() == EnumFacing.DOWN) this.ceilings.add(t.key);
            BloodCanvas canvas = this.store.install(this.level, t.key, t.canvas);
            long now = this.level.getTotalWorldTime();
            canvas.age(now, HematicConfig.drySeconds * 20);
            canvas.lastPaintTick = canvas.lastMaintenance = now;
            canvas.paintPigment = (byte) pigment;
            accepted += canvas.apply(t.weights, t.weight, (float) (amount * t.weight / sum), wet);
            this.store.touch(t.key);
            this.geometry.put(t.key, this.level.getBlockState(t.key.pos()));
        }
        return accepted;
    }

    private void ceilingDrips(long now) {
        if (!this.ceilingsScanned) {
            for (SurfaceKey key : this.store.films.keySet()) {
                if (key.face() == EnumFacing.DOWN) this.ceilings.add(key);
            }
            this.ceilingsScanned = true;
        }
        if (this.ceilings.isEmpty()) return;
        int budget = Math.min(4, this.remainingDropCapacity());
        if (budget <= 0) return;
        int dryTicks = HematicConfig.drySeconds * 20;
        Iterator<SurfaceKey> it = this.ceilings.iterator();
        while (it.hasNext() && budget > 0) {
            SurfaceKey key = it.next();
            BloodCanvas canvas = this.store.films.get(key);
            if (canvas == null) {
                it.remove();
                continue;
            }
            if (!this.level.isBlockLoaded(key.pos(), false)) continue;
            // Only fresh ceiling splats drip; old stains stop dripping instead of
            // raining forever from a long-dead mob's kill spot.
            if (now - canvas.lastPaintTick > 140L) {
                it.remove();
                continue;
            }
            canvas.age(now, dryTicks);
            int best = -1;
            float most = 0.0f;
            for (int i = 0; i < 576; ++i) {
                if (canvas.liquid[i] > most) {
                    most = canvas.liquid[i];
                    best = i;
                }
            }
            if (best < 0 || most < 0.006f) {
                if (most < 5.0E-4f) it.remove();
                continue;
            }
            if (this.level.rand.nextFloat() > Math.min(0.85f, most * 14.0f)) continue;
            float take = Math.min(most * 0.6f, 0.045f);
            canvas.mass[best] -= take;
            canvas.liquid[best] -= take;
            ++canvas.revision;
            this.store.touch(key);
            double u = ((best % 24) + 0.5) / 24.0;
            double v = ((best / 24) + 0.5) / 24.0;
            Vec3d p = key.point(u, v).add(key.normal().scale(0.03));
            Ballistics.Drop drop = new Ballistics.Drop(p.x, p.y, p.z,
                    (this.level.rand.nextFloat() - 0.5) * 0.002, -0.01,
                    (this.level.rand.nextFloat() - 0.5) * 0.002, take);
            drop.pigment = canvas.pigments[best];
            ArrayList<Ballistics.Drop> one = new ArrayList<Ballistics.Drop>(1);
            one.add(drop);
            this.spawn(one, -1, p);
            --budget;
        }
    }

    public void tick() {
        long tickStart = System.nanoTime();
        this.drainInbox();
        if (!this.blasts.isEmpty()) {
            long now = this.level.getTotalWorldTime();
            Iterator<Map.Entry<Integer, Blast>> it = this.blasts.entrySet().iterator();
            while (it.hasNext()) {
                if (it.next().getValue().tick < now) it.remove();
            }
        }
        this.arrows.tick();
        this.tickWounds();
        this.flying.addAll(this.pending);
        this.pending.clear();
        long flightDeadline = System.nanoTime() + 750000L;
        long flightTick = this.level.getTotalWorldTime();
        int parcels = this.flying.size();
        int steps = 0;
        while (parcels-- > 0 && steps < 96 && System.nanoTime() < flightDeadline) {
            Flying f = this.flying.removeFirst();
            boolean dead = false;
            int due = (int) MathHelper.clamp(flightTick - f.simulatedTick, 0L, 4L);
            while (due-- > 0 && steps < 96 && !dead) {
                ++f.simulatedTick;
                ++steps;
                dead = this.stepFlying(f);
            }
            if (!dead) this.flying.addLast(f);
        }
        long now = this.level.getTotalWorldTime();
        this.evolve(now);
        if (now % 8L == 0L) this.ceilingDrips(now);
        this.flushDissolves();
        this.flush();
        if (now % 20L == 0L) this.tickItems(now);
        if (now % 200L == 0L) {
            Iterator<Map.Entry<UUID, Coating>> ci = this.coatings.entrySet().iterator();
            while (ci.hasNext()) {
                if (!(this.findEntity(ci.next().getKey()) instanceof EntityLivingBase)) ci.remove();
            }
            this.geometry.keySet().removeIf(key -> !this.store.films.containsKey(key));
            this.lastSent.keySet().removeIf(key -> !this.store.films.containsKey(key));
        }
        this.lastTickMillis = (System.nanoTime() - tickStart) / 1000000.0;
    }

    private boolean stepFlying(Flying f) {
        Ballistics.Drop d = f.drop;
        if (d.delay >= 1.0f) {
            d.delay -= 1.0f;
            return false;
        }
        double tickStep = 1.0f - d.delay;
        d.delay = 0.0f;
        if (d.age == 0 && d.anchored) {
            Entity source = this.findEntity(f.owner);
            if (source != null) {
                d.x = d.ox = source.posX + d.anchorX;
                d.y = d.oy = source.posY + d.anchorY;
                d.z = d.oz = source.posZ + d.anchorZ;
            }
        }
        if (++d.age > 100 || !d.finite() || d.y < -8) return true;
        d.advance(tickStep);
        Vec3d from = new Vec3d(d.ox, d.oy, d.oz);
        Vec3d to = new Vec3d(d.x, d.y, d.z);
        if (!this.level.isBlockLoaded(new BlockPos(to), false)) return true;
        FluidTrace.Contact medium = FluidTrace.trace(this.level, from, to);
        RayTraceResult block = medium.hit;
        double closest = block.typeOfHit == RayTraceResult.Type.BLOCK
                ? from.squareDistanceTo(block.hitVec) : Double.MAX_VALUE;
        EntityLivingBase victim = null;
        EntityItem itemVictim = null;
        Vec3d contact = null;
        ItemStack shield = ItemStack.EMPTY;
        AxisAlignedBB area = new AxisAlignedBB(from.x, from.y, from.z, to.x, to.y, to.z).grow(0.7);
        for (Entity e2 : this.level.getEntitiesWithinAABB(EntityLivingBase.class, area)) {
            if (e2.isDead || (e2.getEntityId() == f.owner && d.age <= 5) || EntityBlood.bloodless(e2)) continue;
            EntityLivingBase living = (EntityLivingBase) e2;
            AxisAlignedBB box = living.getEntityBoundingBox().grow(0.01);
            RayTraceResult hit = box.calculateIntercept(from, to);
            if (hit == null) continue;
            double dist = from.squareDistanceTo(hit.hitVec);
            if (!(dist < closest)) continue;
            victim = living;
            itemVictim = null;
            contact = hit.hitVec;
            shield = ItemStack.EMPTY;
            closest = dist;
        }
        for (EntityItem item : this.level.getEntitiesWithinAABB(EntityItem.class, area)) {
            if (item.isDead || (item.getEntityId() == f.owner && d.age <= 5)) continue;
            RayTraceResult hit = item.getEntityBoundingBox().grow(0.06).calculateIntercept(from, to);
            if (hit == null) continue;
            double dist = from.squareDistanceTo(hit.hitVec);
            if (!(dist < closest)) continue;
            itemVictim = item;
            victim = null;
            contact = hit.hitVec;
            closest = dist;
        }
        if (itemVictim != null) {
            this.stainItem(itemVictim, d.volume * 0.8f, d.pigment);
            return true;
        }
        if (victim != null) {
            if (victim instanceof EntityPlayer && victim.isHandActive()) {
                ItemStack active = victim.getActiveItemStack();
                if (!active.isEmpty() && active.getItem() instanceof ItemShield) {
                    WeaponBlood.stain(active, d.volume, d.pigment);
                    return true;
                }
            }
            this.coat(victim, contact, d.volume / EntityBlood.stainScale(victim), d.pigment);
            BloodedEquipment.stainWearer(victim, Math.max(0.65f, d.volume * 1.4f), d.pigment & 0xFF);
            return true;
        }
        if (block.typeOfHit == RayTraceResult.Type.BLOCK) {
            if (medium.water) {
                Vec3d at = block.hitVec.subtract(block.sideHit.getXOffset() * 0.014,
                        block.sideHit.getYOffset() * 0.014, block.sideHit.getZOffset() * 0.014);
                this.dissolve(at, new Vec3d(d.vx, d.vy, d.vz), d.volume,
                        block.sideHit == EnumFacing.UP, d.pigment);
            } else if (!medium.liquid) {
                this.deposit(block, d.volume, new Vec3d(d.vx, d.vy, d.vz),
                        Double.doubleToLongBits(d.x + d.z), d.pigment);
            }
        }
        return true;
    }

    private void evolve(long now) {
        long start = System.nanoTime();
        this.lastSimulated = 0;
        this.updateChangedSupports();
        int work = Math.min(this.store.flows.size(), Math.min(48, Math.max(16, HematicConfig.simSurfaces)));
        long deadline = start + (long) (Math.min(1.0, Math.max(0.75, HematicConfig.simBudget)) * 1000000.0);
        while (work-- > 0 && System.nanoTime() < deadline) {
            SurfaceFlow flow = this.store.flows.removeFirst();
            if (!this.level.isBlockLoaded(flow.key.pos(), false)) {
                this.store.flows.addLast(flow);
                continue;
            }
            if (!flow.key.wall()) EdgeSpill.pull(this.terrain, flow);
            flow.advance();
            if (EdgeSpill.covered(this.terrain, flow.key, flow.u, flow.v)) {
                Vec3d p = flow.key.point(flow.u - flow.vu, flow.v - flow.vv)
                        .add(flow.key.normal().scale(0.06));
                Vec3d outward = flow.key.normal().scale(0.01).add(0.0, -0.03, 0.0);
                Ballistics.Drop drop = new Ballistics.Drop(p.x, p.y, p.z,
                        outward.x, outward.y, outward.z, flow.reserve);
                drop.pigment = flow.pigment;
                ArrayList<Ballistics.Drop> one = new ArrayList<Ballistics.Drop>(1);
                one.add(drop);
                this.spawn(one, -1, p);
                flow.reserve = 0.0f;
                this.store.markDirty();
                continue;
            }
            float amount = flow.portion();
            Splatter shape = flow.shape();
            float accepted = this.paint(flow.key, shape, amount, flow.wet, 0.0, 0.0, flow.pigment);
            flow.reserve -= accepted;
            ++this.lastSimulated;
            if (accepted < amount * 0.1f) {
                Vec3d p = flow.key.point(flow.u, flow.v).add(flow.key.normal().scale(0.025));
                if (flow.key.wall()) {
                    Ballistics.Drop drop = new Ballistics.Drop(p.x, p.y, p.z, 0.0, -0.06, 0.0, flow.reserve);
                    drop.pigment = flow.pigment;
                    ArrayList<Ballistics.Drop> one = new ArrayList<Ballistics.Drop>(1);
                    one.add(drop);
                    this.spawn(one, -1, p);
                }
                if (!flow.key.wall()) {
                    SurfaceFlow run = this.store.flows.size() < Math.min(96, Math.max(44, HematicConfig.maxFlows))
                            ? EdgeSpill.over(this.terrain, flow, flow.reserve * 0.85f) : null;
                    this.paint(flow.key, new Splatter(
                                    MathHelper.clamp(flow.u, 0.04, 0.96),
                                    MathHelper.clamp(flow.v, 0.04, 0.96),
                                    flow.radius, flow.radius, 0.0, 0.0, flow.seed, Splatter.Kind.POOL),
                            run == null ? flow.reserve : flow.reserve - run.reserve,
                            flow.wet, 0.0, 0.0, flow.pigment);
                    if (run != null) this.store.flows.addLast(run);
                }
                flow.reserve = 0.0f;
            }
            if (flow.finished()) {
                if (flow.reserve > 1.0E-4) {
                    this.paint(flow.key, flow.shape(), flow.reserve, flow.wet, 0.0, 0.0, flow.pigment);
                }
            } else {
                this.store.flows.addLast(flow);
            }
            this.store.markDirty();
        }
        this.maintainSurfaces(now);
        this.lastSimulationMillis = (System.nanoTime() - start) / 1000000.0;
    }

    private void maintainSurfaces(long now) {
        boolean rain = HematicConfig.rainWash && this.level.isRaining();
        if (rain && !this.raining) this.rainEpoch = now;
        this.raining = rain;
        int candidates = Math.min(32, this.store.workQueue.size());
        int changes = 0;
        int fade = HematicConfig.fadeSeconds;
        if (!rain && fade == 0 && now % 5L != 0L) return;
        if (!rain && fade == 0) candidates = Math.min(candidates, 2);
        while (candidates-- > 0 && changes < 6 && !this.store.workQueue.isEmpty()) {
            SurfaceKey key = this.store.workQueue.removeFirst();
            BloodCanvas canvas = this.store.films.get(key);
            if (canvas == null) continue;
            this.store.workQueue.addLast(key);
            if (!this.level.isBlockLoaded(key.pos(), false)) {
                canvas.lastMaintenance = now;
                continue;
            }
            if (this.dissolveCovered(key)) {
                ++changes;
                continue;
            }
            SurfaceKey snowKey = SnowSupport.reseat(this.level, this.store, key, canvas);
            if (!snowKey.equals(key)) {
                this.geometry.remove(key);
                ++changes;
                continue;
            }
            IBlockState state = this.level.getBlockState(key.pos());
            boolean changed = false;
            if (this.geometry.get(key) != state) {
                SurfaceGeometry.refresh(this.level, key, canvas);
                this.geometry.put(key, state);
                ++canvas.revision;
                changed = true;
            }
            long previous = canvas.lastMaintenance;
            canvas.lastMaintenance = now;
            double keep = 1.0;
            if (rain && key.face() != EnumFacing.DOWN
                    && this.level.canSeeSky(key.pos().offset(key.face()))) {
                keep *= Math.exp(-Math.max(0L, now - Math.max(previous, this.rainEpoch)) * 9.0
                        / (HematicConfig.rainSeconds * 20.0));
            }
            if (fade > 0) {
                long end = canvas.lastPaintTick + (long) fade * 20L;
                keep *= Math.max(0.0, Math.min(1.0, (double) (end - now) / Math.max(1L, end - previous)));
            }
            if (keep < 1.0) {
                canvas.age(now, HematicConfig.drySeconds * 20);
                canvas.wash((float) keep);
                changed = true;
            }
            if (!changed) continue;
            if (canvas.total() < 1.0E-4) this.store.remove(key);
            else this.store.touch(key);
            ++changes;
        }
    }

    public int activeFlows() {
        return this.store.flows.size();
    }

    private void wetFront(SurfaceKey key, Splatter shape, float reserve, float wet,
                          double vu, double vv) {
        this.wetFront(key, shape, reserve, wet, vu, vv, 0);
    }

    private void wetFront(SurfaceKey key, Splatter shape, float reserve, float wet,
                          double vu, double vv, int pigment) {
        for (SurfaceFlow f : this.store.flows) {
            if (f.pigment != pigment || !f.key.equals(key)
                    || !(Math.hypot(f.u - shape.u, f.v - shape.v) < 0.15)
                    || !(f.reserve < 48.0f)) continue;
            f.reserve += reserve;
            f.radius = Math.min(0.75, Math.max(f.radius, shape.ru) * 1.04);
            f.age = Math.min(f.age, 10);
            this.store.markDirty();
            return;
        }
        if (this.store.flows.size() < Math.min(96, Math.max(44, HematicConfig.maxFlows))) {
            SurfaceFlow flow = new SurfaceFlow(key, shape.u, shape.v, vu,
                    key.wall() ? Math.min(-0.03, vv) : vv,
                    MathHelper.clamp(shape.rv, 0.06, 0.4), reserve, wet, shape.seed);
            flow.pigment = (byte) pigment;
            this.store.flows.add(flow);
            this.store.markDirty();
        } else {
            this.paint(key, shape, reserve, wet, 0.0, 0.0, pigment);
        }
    }

    private void flush() {
        LinkedHashMap<Long, List<BloodNetwork.FilmData>> updates = new LinkedHashMap<Long, List<BloodNetwork.FilmData>>();
        int budget = 6;
        Iterator<SurfaceKey> deleted = this.store.removed.iterator();
        while (deleted.hasNext() && budget-- > 0) {
            SurfaceKey key = deleted.next();
            List<BloodNetwork.FilmData> list = updates.get(key.chunk());
            if (list == null) {
                list = new ArrayList<BloodNetwork.FilmData>();
                updates.put(key.chunk(), list);
            }
            list.add(new BloodNetwork.FilmData(key, new byte[0]));
            deleted.remove();
        }
        Iterator<SurfaceKey> changed = this.store.dirty.iterator();
        while (changed.hasNext() && budget > 0) {
            SurfaceKey key = changed.next();
            long sent = this.lastSent.containsKey(key) ? this.lastSent.get(key) : -100L;
            if (this.level.getTotalWorldTime() - sent < 4L) continue;
            BloodCanvas f = this.store.films.get(key);
            changed.remove();
            if (f == null) continue;
            List<BloodNetwork.FilmData> list = updates.get(key.chunk());
            if (list == null) {
                list = new ArrayList<BloodNetwork.FilmData>();
                updates.put(key.chunk(), list);
            }
            list.add(new BloodNetwork.FilmData(key, this.packed(key, f)));
            this.lastSent.put(key, this.level.getTotalWorldTime());
            --budget;
        }
        for (Map.Entry<Long, List<BloodNetwork.FilmData>> entry : updates.entrySet()) {
            long chunkLong = entry.getKey();
            ChunkPos pos = new ChunkPos((int) chunkLong, (int) (chunkLong >> 32));
            BloodNetwork.sendToTrackingChunk(this.level, pos,
                    new BloodNetwork.FilmsMessage(this.level.provider.getDimension(), false,
                            chunkLong, entry.getValue()));
        }
    }

    private byte[] packed(SurfaceKey key, BloodCanvas f) {
        f.age(this.level.getTotalWorldTime(), HematicConfig.drySeconds * 20);
        byte[] bytes = f.packed();
        this.networkBytes += bytes.length;
        return bytes;
    }

    public void sendChunk(EntityPlayerMP player, ChunkPos chunk) {
        long chunkLong = ChunkPos.asLong(chunk.x, chunk.z);
        LinkedHashSet<SurfaceKey> keys = this.store.chunks.get(chunkLong);
        if (keys == null) keys = new LinkedHashSet<SurfaceKey>();
        ArrayList<BloodNetwork.FilmData> list = new ArrayList<BloodNetwork.FilmData>();
        boolean reset = true;
        for (SurfaceKey key : keys) {
            BloodCanvas f = this.store.films.get(key);
            if (f == null) continue;
            list.add(new BloodNetwork.FilmData(key, this.packed(key, f)));
            if (list.size() == 8) {
                BloodNetwork.sendToPlayer(player, new BloodNetwork.FilmsMessage(
                        this.level.provider.getDimension(), reset, chunkLong,
                        new ArrayList<BloodNetwork.FilmData>(list)));
                list.clear();
                reset = false;
            }
        }
        BloodNetwork.sendToPlayer(player, new BloodNetwork.FilmsMessage(
                this.level.provider.getDimension(), reset, chunkLong, list));
    }

    public void entityTick(EntityLivingBase e) {
        Coating c = this.coatings.get(e.getUniqueID());
        if (c == null && e.ticksExisted % 20 == 0 && e.getEntityData().hasKey("hematic")) {
            c = this.coating(e);
        }
        if (e.ticksExisted % 20 == 0 && c != null) {
            c.age(e);
            c.save(e);
            if (c.dirty) this.syncCoat(e, c);
        }
        if (e.ticksExisted % 10 == 5 && (bloodyHands(e) || BloodedEquipment.hasBlood(e))) {
            boolean water = e.isInWater();
            boolean rain = !water && this.level.isRainingAt(new BlockPos(e.posX, e.posY + e.height, e.posZ));
            if (water || rain) {
                float off = 0.0f;
                int pigment = 0;
                for (EnumHand hand : EnumHand.values()) {
                    ItemStack stack = e.getHeldItem(hand);
                    boolean brush = stack.getItem() instanceof BrushItem;
                    float handOff = brush ? BrushItem.rinse(stack, water) : WeaponBlood.wash(stack, water);
                    if (handOff > 0.0f) {
                        off += handOff;
                        pigment = brush ? BrushItem.pigment(stack) : WeaponBlood.pigment(stack);
                    }
                }
                off += BloodedEquipment.wash(e, water);
                if (off > 0.0f && water) {
                    Vec3d p = new Vec3d(e.posX, e.posY + e.height * 0.45, e.posZ);
                    if (FluidTrace.inWater(this.level, p)) {
                        this.dissolve(p, new Vec3d(e.motionX, e.motionY, e.motionZ), off, false, pigment);
                    }
                }
            }
        }
        if (c != null) this.dripBlood(e, c);
        if (HematicConfig.transfer && c != null && e.ticksExisted % 10 == 0 && c.total() > 0.02) {
            int contacts = 0;
            AxisAlignedBB box = e.getEntityBoundingBox().grow(0.025);
            for (EntityLivingBase other : this.level.getEntitiesWithinAABB(EntityLivingBase.class, box)) {
                if (other == e || other.isDead) continue;
                if (++contacts > 4) break;
                Coating target = this.coating(other);
                if (target.total() >= c.total()) continue;
                for (int i = 0; i < 8; ++i) {
                    if (!(c.mass[i] > 0.005) || !(c.wet[i] > 0.001)) continue;
                    float ratio = c.wet[i] / c.mass[i];
                    float m = c.mass[i] * ratio * 0.02f;
                    float accepted = target.add(7, m, ratio, c.pigments[i]);
                    c.mass[i] -= accepted;
                    c.wet[i] -= accepted * ratio;
                }
                target.save(other);
                this.syncCoat(other, target);
                c.dirty = true;
                c.save(e);
            }
        }
        if (!HematicConfig.transfer || e.ticksExisted % 3 != 0 || !e.onGround || e.isInWater()) return;
        long chunk = ChunkPos.asLong(((int) Math.floor(e.posX)) >> 4, ((int) Math.floor(e.posZ)) >> 4);
        if (c == null && !this.store.chunks.containsKey(chunk)) return;
        if (c == null) c = this.coating(e);
        Vec3d now = new Vec3d(e.posX, e.posY, e.posZ);
        if (c.lastStep == null) {
            c.lastStep = now;
            return;
        }
        double distance = Vec.horizontalDistance(now, c.lastStep);
        if (distance < Math.max(0.28, e.width * 0.6)) return;
        long tick = this.level.getTotalWorldTime();
        if (this.footTick != tick) {
            this.footTick = tick;
            this.footWork = 0;
        }
        if (this.footWork >= 8) return;
        ++this.footWork;
        Vec3d direction = new Vec3d(now.x - c.lastStep.x, 0.0, now.z - c.lastStep.z).normalize();
        c.lastStep = now;
        double stepSpeed = distance / Math.max(1L, Math.min(40L, tick - c.lastStepTick));
        c.lastStepTick = tick;
        if (distance > 4.0) return;
        int sideSign = (c.foot++ % 2 == 0 ? 1 : -1);
        Vec3d side = new Vec3d(-direction.z, 0.0, direction.x).scale(sideSign * e.width * 0.23);
        Vec3d foot = now.add(side).add(0.0, 0.16, 0.0);
        RayTraceResult ground = FluidTrace.trace(this.level, foot, foot.add(0.0, -0.38, 0.0)).hit;
        if (ground.typeOfHit != RayTraceResult.Type.BLOCK || ground.sideHit != EnumFacing.UP) return;
        SurfaceKey key = SurfaceKey.of(ground);
        BloodCanvas f = this.store.films.get(key);
        float heldBefore = c.sole;
        if (f != null) {
            long worldTick = this.level.getTotalWorldTime();
            f.age(worldTick, HematicConfig.drySeconds * 20);
            float u = (float) key.u(ground.hitVec);
            float v = (float) key.v(ground.hitVec);
            double drag = MathHelper.clamp(distance * 0.25, 0.08, 0.24);
            BloodCanvas.Removed smeared = f.stroke(
                    u - direction.x * drag, v - direction.z * drag,
                    u + direction.x * 0.06, v + direction.z * 0.06, 0.105, 0.0f);
            if (smeared.mass() > c.sole * 0.35) c.solePigment = smeared.pigment();
            c.sole += smeared.mass();
            c.soleWet += smeared.liquid();
            BloodCanvas.Removed pick = f.extract(key.u(ground.hitVec), key.v(ground.hitVec),
                    MathHelper.clamp(e.width * 0.23, 0.09, 0.22), 0.42f, true);
            if (pick.mass() > c.sole * 0.35) c.solePigment = pick.pigment();
            c.sole += pick.mass();
            c.soleWet += pick.liquid();
            if (pick.mass() > 0.0f) {
                this.store.touch(key);
                float ratio = pick.liquid() / pick.mass();
                float onLeg = c.add(c.foot % 2 == 0 ? 4 : 5, pick.mass() * 0.08f, ratio, pick.pigment());
                c.sole -= onLeg;
                c.soleWet -= onLeg * ratio;
                BloodedEquipment.stainBoots(e, Math.min(1.2f, pick.mass() * 0.45f), pick.pigment() & 0xFF);
            }
        }
        if (heldBefore > 0.012 && c.soleWet > 0.002) {
            float amount = Math.min(c.sole * 0.24f, 1.6f);
            float wet = c.sole > 0.0f ? c.soleWet / c.sole : 0.0f;
            float deposited = this.footprint(e, key, ground.hitVec, direction, amount, wet,
                    c.foot, c.solePigment, stepSpeed);
            c.sole -= deposited;
            c.soleWet = Math.max(0.0f, c.soleWet - deposited * wet);
        }
        c.save(e);
    }

    private void dripBlood(EntityLivingBase e, Coating c) {
        if (!HematicConfig.entityDripping || e.ticksExisted % 3 != 0) return;
        long tick = this.level.getTotalWorldTime();
        if (this.dripTick != tick) {
            this.dripTick = tick;
            this.dripWork = 0;
        }
        if (this.dripWork >= 4 || this.remainingDropCapacity() <= 0) return;
        int best = -1;
        float bestWet = 0.0f;
        float wetSum = 0.0f;
        for (int i = 0; i < 8; ++i) {
            float wet = c.wet[i];
            if (!(wet > 0.0f)) continue;
            wetSum += wet;
            if (wet > bestWet) {
                bestWet = wet;
                best = i;
            }
        }
        if (best < 0 || bestWet < 0.025f || this.level.rand.nextFloat() > Math.min(0.72f, wetSum * 0.26f)) return;
        ++this.dripWork;
        float amount = MathHelper.clamp(bestWet * 0.07f, 0.03f, 0.26f);
        float take = Math.min(c.mass[best], amount * 0.22f);
        c.wet[best] = Math.max(0.0f, c.wet[best] - amount);
        c.mass[best] = Math.max(0.0f, c.mass[best] - take);
        if (c.mass[best] < 0.001f) c.wet[best] = 0.0f;
        c.dirty = true;
        Vec3d p = new Vec3d(
                e.posX + (this.level.rand.nextDouble() - 0.5) * Math.max(0.12, e.width * 0.7),
                e.posY + e.height * (0.08 + this.level.rand.nextDouble() * 0.34),
                e.posZ + (this.level.rand.nextDouble() - 0.5) * Math.max(0.12, e.width * 0.7));
        if (!this.level.isBlockLoaded(new BlockPos(p), false) || FluidTrace.inWater(this.level, p)) return;
        Ballistics.Drop drop = new Ballistics.Drop(p.x, p.y, p.z,
                (this.level.rand.nextDouble() - 0.5) * 0.025,
                -0.035 - this.level.rand.nextDouble() * 0.025,
                (this.level.rand.nextDouble() - 0.5) * 0.025, amount);
        drop.pigment = c.pigments[best];
        ArrayList<Ballistics.Drop> one = new ArrayList<Ballistics.Drop>(1);
        one.add(drop);
        this.spawn(one, e.getEntityId(), p);
    }

    private float footprint(EntityLivingBase e, SurfaceKey key, Vec3d p, Vec3d direction,
                            float amount, float wet, int seed, int pigment, double speed) {
        boolean paw = e.height < e.width * 1.6;
        double scale = Math.max(0.55, Math.min(2.2, e.width / (paw ? 0.9 : 0.6)));
        double slide = Math.max(0.0, Math.min(1.0, (speed - 0.17) / 0.18));
        double length = (paw ? 0.1 : 0.15) * scale * (1.0 + slide * 0.45);
        double width = (paw ? 0.09 : 0.073) * scale;
        Splatter shape = new Splatter(key.u(p), key.v(p), length, width,
                Math.atan2(direction.z, direction.x), slide, (long) seed * 41L,
                paw ? Splatter.Kind.PAW : Splatter.Kind.FOOT);
        return this.paint(key, shape, amount, wet, direction.x * 0.002, direction.z * 0.002, pigment);
    }

    private static final class Target {
        final SurfaceKey key;
        final BloodCanvas canvas;
        final double[] weights;
        final double weight;

        Target(SurfaceKey key, BloodCanvas canvas, double[] weights, double weight) {
            this.key = key;
            this.canvas = canvas;
            this.weights = weights;
            this.weight = weight;
        }
    }

    private static final class Blast {
        final Vec3d center;
        final long tick;

        Blast(Vec3d center, long tick) {
            this.center = center;
            this.tick = tick;
        }
    }

    private static final class GibBudget {
        final long tick;
        int hits;
        float amount;

        GibBudget(long tick) {
            this.tick = tick;
        }
    }

    private static final class Wound {
        float remaining;
        float yaw;
        Vec3d position;
        Vec3d offset;
        long next;
        long streamUntil;
        Vec3d outward = Vec3d.ZERO;
        int owner;
        int pigment;

        Wound(float m, Vec3d p, int owner) {
            this.remaining = m;
            this.position = p;
            this.owner = owner;
        }
    }

    private static final class Flying {
        final Ballistics.Drop drop;
        final int owner;
        long simulatedTick;

        Flying(Ballistics.Drop drop, int owner, long tick) {
            this.drop = drop;
            this.owner = owner;
            this.simulatedTick = tick;
        }
    }
}
