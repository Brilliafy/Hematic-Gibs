package dev.litewer.hematic.client;

import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.SurfaceKey;
import dev.litewer.hematic.core.CompatibleMaterial;
import dev.litewer.hematic.core.SurfaceField;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * 1.12.2 dynamic atlas: each visible surface gets a 28x28 cell (24 core cells
 * plus 2px halo). Pixels are coloured by CompatibleMaterial and uploaded via
 * DynamicTexture, replacing the 1.20 custom shader/atlas pipeline.
 */
public final class BloodAtlas {
    private static final LinkedHashMap<SurfaceKey, Slot> SLOTS =
            new LinkedHashMap<SurfaceKey, Slot>(64, 0.75f, true);
    private static final Set<SurfaceKey> DIRTY = new HashSet<SurfaceKey>();
    private static final Set<SurfaceKey> GEOMETRY = new HashSet<SurfaceKey>();
    private static DynamicTexture current;
    private static ResourceLocation currentId;
    private static int capacity;
    private static int grid;
    private static int side;
    public static double lastUploadMillis;
    public static int lastUpdated;
    public static long uploadCount;

    private static void create() {
        capacity = Math.min(512, HematicConfig.renderFilms) + 16;
        int cellsPerSide = (int) Math.ceil(Math.sqrt(capacity));
        int needed = cellsPerSide * 28;
        // 1.12 + FoamFix/OptiFine are much happier with power-of-two dynamic textures.
        int pot = 1;
        while (pot < needed) pot <<= 1;
        side = pot;
        grid = side / 28;
        capacity = Math.min(capacity, grid * grid);
        current = new DynamicTexture(side, side);
        Minecraft mc = Minecraft.getMinecraft();
        currentId = mc.getTextureManager().getDynamicTextureLocation("hematic_canvas_atlas", current);
        java.util.Arrays.fill(current.getTextureData(), 0);
        current.updateDynamicTexture();
        applyTextureParameters();
    }

    private static void applyTextureParameters() {
        if (current == null) return;
        GlStateManager.bindTexture(current.getGlTextureId());
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
    }

    public static void prepare(List<SurfaceKey> visible, double time) {
        if (current == null || capacity != Math.min(512, HematicConfig.renderFilms) + 16) {
            clear();
            create();
        }
        for (SurfaceKey key : visible) {
            if (SLOTS.containsKey(key)) continue;
            int index = SLOTS.size();
            if (index >= capacity) {
                Iterator<Map.Entry<SurfaceKey, Slot>> it = SLOTS.entrySet().iterator();
                Map.Entry<SurfaceKey, Slot> old = it.next();
                index = old.getValue().index;
                DIRTY.remove(old.getKey());
                GEOMETRY.remove(old.getKey());
                it.remove();
            }
            SLOTS.put(key, new Slot(index));
            DIRTY.add(key);
            DIRTY.add(key.neighbor(-1, 0));
            DIRTY.add(key.neighbor(1, 0));
            DIRTY.add(key.neighbor(0, -1));
            DIRTY.add(key.neighbor(0, 1));
        }
        if (DIRTY.isEmpty()) return;
        long timer = System.nanoTime();
        int changed = 0;
        boolean pixel = HematicConfig.style == HematicConfig.BloodStyle.PIXEL;
        int[] data = current.getTextureData();
        for (SurfaceKey key : DIRTY) {
            Slot slot = SLOTS.get(key);
            if (slot == null) continue;
            int ox = slot.index % grid * 28;
            int oy = slot.index / grid * 28;
            int[] pixels = SurfaceField.packedPixels(
                    (u, v) -> ClientBlood.encoded(key.neighbor(u, v)),
                    (u, v) -> ClientBlood.snow(key.neighbor(u, v)));
            for (int y = 0; y < 28; ++y) {
                for (int x = 0; x < 28; ++x) {
                    int packed = pixels[x + y * 28];
                    int abgr = CompatibleMaterial.pixel(0, packed, 255, pixel);
                    int a = (abgr >>> 24) & 0xFF;
                    int b = (abgr >>> 16) & 0xFF;
                    int g = (abgr >>> 8) & 0xFF;
                    int r = abgr & 0xFF;
                    data[(ox + x) + (oy + y) * side] = (a << 24) | (r << 16) | (g << 8) | b;
                }
            }
            slot.ready = true;
            ++changed;
        }
        current.updateDynamicTexture();
        applyTextureParameters();
        lastUpdated = changed;
        uploadCount += 2L;
        lastUploadMillis = (System.nanoTime() - timer) / 1000000.0;
        DIRTY.clear();
        GEOMETRY.clear();
    }

    public static ResourceLocation textureId() {
        return currentId;
    }

    public static float blend(double time) {
        return 1.0f;
    }

    public static float u(SurfaceKey key, double u) {
        Slot slot = SLOTS.get(key);
        if (slot == null) return 0.0f;
        return (float) (((slot.index % grid * 28 + 2) + u * 24.0) / side);
    }

    public static float v(SurfaceKey key, double v) {
        Slot slot = SLOTS.get(key);
        if (slot == null) return 0.0f;
        return (float) (((slot.index / grid * 28 + 2) + v * 24.0) / side);
    }

    public static boolean ready(SurfaceKey key) {
        Slot slot = SLOTS.get(key);
        return slot != null && slot.ready;
    }

    public static int grid() {
        return grid;
    }

    public static double memoryMiB() {
        return side == 0 ? 0.0 : (double) side * side * 4.0 / 1048576.0;
    }

    public static void invalidate(SurfaceKey key) {
        for (int v = -1; v <= 1; ++v) {
            for (int u = -1; u <= 1; ++u) {
                SurfaceKey neighbor = key.neighbor(u, v);
                if (SLOTS.containsKey(neighbor)) DIRTY.add(neighbor);
            }
        }
    }

    public static void invalidateGeometry(SurfaceKey key) {
        for (int v = -1; v <= 1; ++v) {
            for (int u = -1; u <= 1; ++u) {
                SurfaceKey neighbor = key.neighbor(u, v);
                if (!SLOTS.containsKey(neighbor)) continue;
                DIRTY.add(neighbor);
                GEOMETRY.add(neighbor);
            }
        }
    }

    public static void clear() {
        if (current != null && currentId != null) {
            Minecraft.getMinecraft().getTextureManager().deleteTexture(currentId);
        }
        current = null;
        currentId = null;
        SLOTS.clear();
        DIRTY.clear();
        GEOMETRY.clear();
    }

    private BloodAtlas() {
    }

    private static final class Slot {
        final int index;
        boolean ready;

        Slot(int index) {
            this.index = index;
        }
    }
}
