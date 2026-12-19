package dev.litewer.hematic;

import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.FluidPalette;
import dev.litewer.hematic.core.SurfaceFlow;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTBase;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/** Per-dimension saved storage for surface blood films and active flows. */
public final class BloodStore extends WorldSavedData {
    public static final String DATA_NAME = "hematic_films";
    public final LinkedHashMap<SurfaceKey, BloodCanvas> films = new LinkedHashMap<SurfaceKey, BloodCanvas>();
    public final ArrayDeque<SurfaceFlow> flows = new ArrayDeque<SurfaceFlow>();
    public final ArrayDeque<SurfaceKey> workQueue = new ArrayDeque<SurfaceKey>();
    public final Map<Long, LinkedHashSet<SurfaceKey>> chunks = new HashMap<Long, LinkedHashSet<SurfaceKey>>();
    public final Set<SurfaceKey> dirty = new LinkedHashSet<SurfaceKey>();
    public final Set<SurfaceKey> removed = new LinkedHashSet<SurfaceKey>();

    public BloodStore(String name) {
        super(name);
    }

    public BloodStore() {
        super(DATA_NAME);
    }

    public static BloodStore get(World level) {
        MapStorage storage = level.getPerWorldStorage();
        WorldSavedData data = storage.getOrLoadData(BloodStore.class, DATA_NAME);
        if (data == null) {
            BloodStore created = new BloodStore();
            storage.setData(DATA_NAME, created);
            return created;
        }
        return (BloodStore) data;
    }

    public BloodCanvas getOrCreate(World level, SurfaceKey key) {
        BloodCanvas f = this.films.get(key);
        if (f != null) return f;
        LinkedHashSet<SurfaceKey> inChunk = this.chunks.get(key.chunk());
        if (inChunk == null) {
            inChunk = new LinkedHashSet<SurfaceKey>();
            this.chunks.put(key.chunk(), inChunk);
        }
        if (inChunk.size() >= HematicConfig.perChunk) {
            this.remove(inChunk.iterator().next());
        }
        if (this.films.size() >= HematicConfig.maxFilms) {
            this.remove(this.films.keySet().iterator().next());
        }
        f = new BloodCanvas();
        long now = level.getTotalWorldTime();
        f.lastPaintTick = f.lastMaintenance = now;
        f.lastTick = f.lastMaintenance;
        SurfaceGeometry.refresh(level, key, f);
        this.films.put(key, f);
        this.workQueue.addLast(key);
        this.chunks.computeIfAbsent(key.chunk(), k -> new LinkedHashSet<SurfaceKey>()).add(key);
        this.touch(key);
        return f;
    }

    public BloodCanvas install(World level, SurfaceKey key, BloodCanvas checked) {
        BloodCanvas found = this.films.get(key);
        if (found != null) return found;
        LinkedHashSet<SurfaceKey> chunk = this.chunks.get(key.chunk());
        if (chunk != null && chunk.size() >= HematicConfig.perChunk) {
            this.remove(chunk.iterator().next());
        }
        if (this.films.size() >= HematicConfig.maxFilms) {
            this.remove(this.films.keySet().iterator().next());
        }
        long now = level.getTotalWorldTime();
        checked.lastPaintTick = checked.lastMaintenance = now;
        checked.lastTick = checked.lastMaintenance;
        this.films.put(key, checked);
        this.workQueue.addLast(key);
        this.chunks.computeIfAbsent(key.chunk(), k -> new LinkedHashSet<SurfaceKey>()).add(key);
        this.touch(key);
        return checked;
    }

    public void touch(SurfaceKey key) {
        this.removed.remove(key);
        this.dirty.add(key);
        this.markDirty();
    }

    public void remove(SurfaceKey key) {
        if (this.films.remove(key) == null) return;
        this.workQueue.remove(key);
        LinkedHashSet<SurfaceKey> set = this.chunks.get(key.chunk());
        if (set != null) {
            set.remove(key);
            if (set.isEmpty()) this.chunks.remove(key.chunk());
        }
        this.dirty.remove(key);
        this.removed.add(key);
        this.markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound root) {
        NBTTagList list = root.getTagList("surfaces", 10);
        int limit = Math.min(list.tagCount(), HematicConfig.maxFilms);
        for (int s = 0; s < limit; ++s) {
            NBTTagCompound t = list.getCompoundTagAt(s);
            int dir = t.getByte("face");
            int plane = t.getInteger("plane");
            if (dir < 0 || dir > 5 || plane < 0 || plane > 256) continue;
            SurfaceKey key = new SurfaceKey(BlockPos.fromLong(t.getLong("pos")), EnumFacing.byIndex(dir), plane);
            int[] solids = t.getIntArray("mass");
            int[] wet = t.getIntArray("liquid");
            if (solids.length != 576 && solids.length != 1024 && solids.length != 2304) continue;
            if (wet.length != solids.length) continue;
            BloodCanvas f = BloodCanvas.restore(floats(solids), floats(wet));
            byte[] pigments = t.getByteArray("pigments");
            if (pigments.length == 576) {
                for (int i = 0; i < pigments.length; ++i) {
                    f.pigments[i] = (byte) FluidPalette.of(pigments[i] & 0xFF).ordinal();
                }
            } else if (t.hasKey("pigments")) {
                // preserve stored byte ids when old width
                for (int i = 0; i < Math.min(576, pigments.length); ++i) {
                    f.pigments[i] = (byte) FluidPalette.of(pigments[i] & 0xFF).ordinal();
                }
            }
            f.lastTick = t.getLong("time");
            f.lastPaintTick = t.hasKey("paintTime") ? t.getLong("paintTime") : f.lastTick;
            f.lastMaintenance = t.hasKey("weatherTime") ? t.getLong("weatherTime") : f.lastTick;
            this.films.put(key, f);
            this.workQueue.addLast(key);
            this.chunks.computeIfAbsent(key.chunk(), k -> new LinkedHashSet<SurfaceKey>()).add(key);
        }
        NBTTagList flows = root.getTagList("flows", 10);
        for (int i = 0; i < flows.tagCount(); ++i) {
            if (this.flows.size() >= 96) break;
            NBTTagCompound t = flows.getCompoundTagAt(i);
            int face = t.getByte("face");
            float volume = t.getFloat("reserve");
            if (face < 0 || face > 5 || !Float.isFinite(volume) || volume <= 0.0f || volume > 128.0f) continue;
            SurfaceKey key = new SurfaceKey(BlockPos.fromLong(t.getLong("pos")), EnumFacing.byIndex(face), t.getInteger("plane"));
            SurfaceFlow flow = new SurfaceFlow(key, t.getDouble("u"), t.getDouble("v"),
                    t.getDouble("vu"), t.getDouble("vv"), t.getDouble("radius"),
                    volume, t.getFloat("wet"), t.getLong("seed"));
            flow.age = t.getInteger("age");
            flow.pigment = (byte) FluidPalette.of(t.getByte("pigment") & 0xFF).ordinal();
            if (!Double.isFinite(flow.u + flow.v + flow.vu + flow.vv + flow.radius)
                    || !(flow.radius > 0.0) || !(flow.radius < 3.0)
                    || flow.age < 0 || flow.age >= 40) continue;
            this.flows.add(flow);
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound root) {
        NBTTagList list = new NBTTagList();
        for (Map.Entry<SurfaceKey, BloodCanvas> entry : this.films.entrySet()) {
            SurfaceKey key = entry.getKey();
            BloodCanvas f = entry.getValue();
            NBTTagCompound t = new NBTTagCompound();
            t.setLong("pos", key.pos().toLong());
            t.setByte("face", (byte) key.face().getIndex());
            t.setInteger("plane", key.plane());
            t.setLong("time", f.lastTick);
            t.setLong("paintTime", f.lastPaintTick);
            t.setLong("weatherTime", f.lastMaintenance);
            int[] m = new int[576];
            int[] w = new int[576];
            for (int i = 0; i < 576; ++i) {
                m[i] = Float.floatToRawIntBits(f.mass[i]);
                w[i] = Float.floatToRawIntBits(f.liquid[i]);
            }
            t.setByteArray("pigments", f.pigments);
            t.setIntArray("mass", m);
            t.setIntArray("liquid", w);
            list.appendTag(t);
        }
        NBTTagList moving = new NBTTagList();
        for (SurfaceFlow f : this.flows) {
            NBTTagCompound t = new NBTTagCompound();
            t.setLong("pos", f.key.pos().toLong());
            t.setByte("face", (byte) f.key.face().getIndex());
            t.setInteger("plane", f.key.plane());
            t.setDouble("u", f.u);
            t.setDouble("v", f.v);
            t.setDouble("vu", f.vu);
            t.setDouble("vv", f.vv);
            t.setDouble("radius", f.radius);
            t.setFloat("reserve", f.reserve);
            t.setFloat("wet", f.wet);
            t.setLong("seed", f.seed);
            t.setInteger("age", f.age);
            t.setByte("pigment", f.pigment);
            moving.appendTag(t);
        }
        root.setInteger("version", 5);
        root.setInteger("resolution", 24);
        root.setTag("surfaces", list);
        root.setTag("flows", moving);
        return root;
    }

    private static float[] floats(int[] bits) {
        float[] f = new float[bits.length];
        for (int i = 0; i < bits.length; ++i) f[i] = Float.intBitsToFloat(bits[i]);
        return f;
    }
}
