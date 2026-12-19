package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodNetwork;
import dev.litewer.hematic.FluidTrace;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.SurfaceGeometry;
import dev.litewer.hematic.SurfaceKey;
import dev.litewer.hematic.core.Ballistics;
import dev.litewer.hematic.core.BloodCanvas;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/** Client-side mirror of surface films, droplets and coatings. */
public final class ClientBlood {
    public static final Map<SurfaceKey, BloodCanvas> FILMS = new HashMap<SurfaceKey, BloodCanvas>();
    private static final Map<SurfaceKey, byte[]> ENCODED = new HashMap<SurfaceKey, byte[]>();
    private static final Map<SurfaceKey, Support> SUPPORTS = new HashMap<SurfaceKey, Support>();
    public static final Map<Integer, Stain> COATS = new HashMap<Integer, Stain>();
    public static final List<Ballistics.Drop> DROPS = new ArrayList<Ballistics.Drop>();
    private static final Map<Ballistics.Drop, Integer> OWNERS = new IdentityHashMap<Ballistics.Drop, Integer>();
    private static int dimension = Integer.MIN_VALUE;
    public static boolean visible = true;

    private static boolean accepts(int dim) {
        WorldClient level = Minecraft.getMinecraft().world;
        if (level == null || level.provider.getDimension() != dim) return false;
        if (dim != dimension) {
            clear();
            dimension = dim;
        }
        return true;
    }

    public static void receive(BloodNetwork.FilmsMessage p) {
        if (!accepts(p.dimension)) return;
        if (p.reset) removeChunk(p.chunk);
        WorldClient level = Minecraft.getMinecraft().world;
        long now = level.getTotalWorldTime();
        for (BloodNetwork.FilmData entry : p.films) {
            if (entry.cells.length == 0) {
                FILMS.remove(entry.key);
                ENCODED.remove(entry.key);
                SUPPORTS.remove(entry.key);
                BloodMaterials.remove(entry.key);
                continue;
            }
            if (Arrays.equals(ENCODED.get(entry.key), entry.cells)) continue;
            BloodCanvas old = FILMS.get(entry.key);
            BloodCanvas f = old == null ? BloodCanvas.unpack(entry.cells) : old;
            if (old != null) BloodCanvas.readPacked(f, entry.cells);
            f.revision = old == null ? 1 : old.revision + 1;
            FILMS.put(entry.key, f);
            ENCODED.put(entry.key, entry.cells);
            SUPPORTS.remove(entry.key);
            f.lastTick = now;
            BloodAtlas.invalidate(entry.key);
        }
    }

    public static void receive(BloodNetwork.DropsMessage p) {
        if (!accepts(p.dimension) || !visible || !HematicConfig.visible) return;
        WorldClient level = Minecraft.getMinecraft().world;
        Entity source = findEntity(level, p.owner);
        for (Ballistics.Drop d : p.drops) {
            if (DROPS.size() >= HematicConfig.clientDrops) continue;
            if (p.followOwner && d.jet != 0L && source != null) {
                d.anchored = true;
                d.anchorX = d.x - source.posX;
                d.anchorY = d.y - source.posY;
                d.anchorZ = d.z - source.posZ;
            }
            DROPS.add(d);
            OWNERS.put(d, p.owner);
        }
        if (!p.followOwner) ImpactMist.spawn(p.drops);
    }

    public static void receive(BloodNetwork.CoatMessage p) {
        if (!accepts(p.dimension) || p.regions.length != 24) return;
        WorldClient level = Minecraft.getMinecraft().world;
        Entity entity = findEntity(level, p.entity);
        COATS.put(p.entity, new Stain(entity == null ? null : entity.getUniqueID(), p.regions));
    }

    public static void receive(BloodNetwork.DissolvesMessage p) {
        if (accepts(p.dimension) && visible && HematicConfig.visible) WaterBlood.receive(p);
    }

    public static byte[] regions(Entity e) {
        Stain s = COATS.get(e.getEntityId());
        return s != null && (s.uuid == null || s.uuid.equals(e.getUniqueID())) ? s.regions : null;
    }

    /** Client-only single drop without allocating a list. */
    public static void spawnLocalDrop(Ballistics.Drop d) {
        if (d == null || !d.finite() || d.volume <= 0.0f || !visible || !HematicConfig.visible) return;
        if (DROPS.size() >= HematicConfig.clientDrops) return;
        DROPS.add(d);
        OWNERS.put(d, -1);
    }

    /** Client-only droplets from Gibbed gibs or bloodied dropped items. */
    public static void spawnLocalDrops(List<Ballistics.Drop> drops) {
        if (drops == null || drops.isEmpty() || !visible || !HematicConfig.visible) return;
        int room = Math.max(0, HematicConfig.clientDrops - DROPS.size());
        for (int i = 0; i < drops.size() && i < room; ++i) {
            Ballistics.Drop d = drops.get(i);
            if (d == null || !d.finite() || d.volume <= 0.0f) continue;
            DROPS.add(d);
            OWNERS.put(d, -1);
        }
    }

    private static Entity findEntity(WorldClient world, int id) {
        if (world == null) return null;
        Entity e = world.getEntityByID(id);
        if (e != null) return e;
        for (Entity candidate : world.loadedEntityList) {
            if (candidate.getEntityId() == id) return candidate;
        }
        return null;
    }

    public static void tick() {
        WorldClient level = Minecraft.getMinecraft().world;
        if (level == null) {
            if (dimension != Integer.MIN_VALUE) clear();
            return;
        }
        if (dimension != Integer.MIN_VALUE && dimension != level.provider.getDimension()) {
            clear();
            return;
        }
        Iterator<Ballistics.Drop> it = DROPS.iterator();
        while (it.hasNext()) {
            Ballistics.Drop d = it.next();
            if (d.delay >= 1.0f) {
                d.delay -= 1.0f;
                continue;
            }
            double tickStep = 1.0f - d.delay;
            d.delay = 0.0f;
            if (d.age == 0 && d.anchored) {
                Integer owner = OWNERS.get(d);
                Entity source = owner == null ? null : findEntity(level, owner);
                if (source != null) {
                    d.x = d.ox = source.posX + d.anchorX;
                    d.y = d.oy = source.posY + d.anchorY;
                    d.z = d.oz = source.posZ + d.anchorZ;
                }
            }
            if (++d.age > 100) {
                OWNERS.remove(d);
                it.remove();
                continue;
            }
            double ox = d.x;
            double oy = d.y;
            double oz = d.z;
            d.advance(tickStep);
            FluidTrace.Contact hit = FluidTrace.trace(level, new Vec3d(d.ox, d.oy, d.oz), new Vec3d(d.x, d.y, d.z));
            boolean dead = hit.hit.typeOfHit == RayTraceResult.Type.BLOCK;
            d.ox = ox;
            d.oy = oy;
            d.oz = oz;
            if (!dead) continue;
            OWNERS.remove(d);
            it.remove();
        }
        if (level.getTotalWorldTime() % 40L == 0L) {
            Iterator<Map.Entry<Integer, Stain>> ci = COATS.entrySet().iterator();
            while (ci.hasNext()) {
                Map.Entry<Integer, Stain> e = ci.next();
                Entity entity = findEntity(level, e.getKey());
                if (entity == null || e.getValue().uuid != null && !entity.getUniqueID().equals(e.getValue().uuid)) {
                    ci.remove();
                }
            }
        }
        WaterBlood.tick();
        ImpactMist.tick();
    }

    public static void refreshVisibleGeometry(List<SurfaceKey> keys) {
        WorldClient level = Minecraft.getMinecraft().world;
        if (level == null) return;
        for (SurfaceKey key : keys) {
            BloodCanvas canvas = FILMS.get(key);
            if (canvas == null || !level.isBlockLoaded(key.pos(), false)) continue;
            IBlockState state = level.getBlockState(key.pos());
            Support previous = SUPPORTS.get(key);
            if (previous != null && previous.state == state) continue;
            boolean clipped = SurfaceGeometry.refresh(level, key, canvas);
            if (clipped) {
                ++canvas.revision;
                ENCODED.put(key, canvas.packed());
            }
            SUPPORTS.put(key, new Support(state, canvas.total() > 1.0E-4,
                    SurfaceGeometry.faces(level, key)));
            if (clipped || previous == null || previous.state != state) BloodAtlas.invalidateGeometry(key);
        }
    }

    public static List<SurfaceGeometry.Rect> faces(SurfaceKey key) {
        Support support = SUPPORTS.get(key);
        return support == null ? java.util.Collections.<SurfaceGeometry.Rect>emptyList() : support.faces;
    }

    public static boolean snow(SurfaceKey key) {
        Support support = SUPPORTS.get(key);
        if (support != null) return dev.litewer.hematic.SnowSupport.isSnow(support.state);
        WorldClient level = Minecraft.getMinecraft().world;
        return level != null && dev.litewer.hematic.SnowSupport.isSnow(level.getBlockState(key.pos()));
    }

    public static boolean surfaceVisible(SurfaceKey key) {
        Support support = SUPPORTS.get(key);
        return support == null || support.ink;
    }

    public static void removeChunk(long chunk) {
        Iterator<SurfaceKey> it = FILMS.keySet().iterator();
        while (it.hasNext()) {
            SurfaceKey k = it.next();
            if (k.chunk() != chunk) continue;
            BloodMaterials.remove(k);
            ENCODED.remove(k);
            SUPPORTS.remove(k);
            it.remove();
        }
    }

    public static byte[] encoded(SurfaceKey key) {
        return ENCODED.get(key);
    }

    public static void clear() {
        ImpactMist.clear();
        LiquidMesh.clear();
        WaterBlood.clear();
        FILMS.clear();
        ENCODED.clear();
        SUPPORTS.clear();
        COATS.clear();
        DROPS.clear();
        OWNERS.clear();
        BloodMaterials.clear();
        dimension = Integer.MIN_VALUE;
    }

    private ClientBlood() {
    }

    public static final class Stain {
        public final UUID uuid;
        public final byte[] regions;

        public Stain(UUID uuid, byte[] regions) {
            this.uuid = uuid;
            this.regions = regions;
        }
    }

    private static final class Support {
        final IBlockState state;
        final boolean ink;
        final List<SurfaceGeometry.Rect> faces;

        Support(IBlockState state, boolean ink, List<SurfaceGeometry.Rect> faces) {
            this.state = state;
            this.ink = ink;
            this.faces = faces;
        }
    }
}
