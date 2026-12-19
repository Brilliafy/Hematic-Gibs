package dev.litewer.hematic;

import dev.litewer.hematic.core.FluidPalette;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.MathHelper;

/** Blood stored on item stacks + a persistent 16x16 per-pixel blood map. */
public final class ItemBlood {
    private static final String KEY = "hematic_item_blood";
    private static final String FLUID = "hematic_item_blood_fluid";
    private static final String MAP = "hematic_item_blood_map";
    private static final String SEED = "hematic_item_blood_seed";
    public static final int MAP_SIZE = 256;

    public static float load(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) return 0.0f;
        float v = stack.getTagCompound().getFloat(KEY);
        return Float.isFinite(v) ? MathHelper.clamp(v, 0.0f, 12.0f) : 0.0f;
    }

    public static int pigment(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) return 0;
        return stack.getTagCompound().getByte(FLUID) & 0xFF;
    }

    /** 16x16 byte-intensity blood map (row-major, y*16+x), or null if absent. */
    public static byte[] map(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) return null;
        byte[] map = stack.getTagCompound().getByteArray(MAP);
        return map != null && map.length == MAP_SIZE ? map : null;
    }

    public static boolean hasMapBlood(ItemStack stack) {
        byte[] map = map(stack);
        if (map == null) return false;
        for (byte b : map) if ((b & 0xFF) != 0) return true;
        return false;
    }

    public static int mapHash(byte[] map) {
        if (map == null) return -1;
        int h = 1;
        for (byte b : map) h = 31 * h + b;
        return h;
    }

    public static boolean isBloodKey(String key) {
        return KEY.equals(key) || FLUID.equals(key) || MAP.equals(key) || SEED.equals(key);
    }

    /** True if any stack tag carries Hematic item blood data. */
    public static boolean hasBloodTag(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) return false;
        NBTTagCompound t = stack.getTagCompound();
        return t.hasKey(KEY) || t.hasKey(FLUID) || t.hasKey(MAP) || t.hasKey(SEED);
    }

    /**
     * True when two stacks are identical for vanilla stacking purposes except
     * for Hematic's blood keys (same item, metadata, and all other NBT).
     */
    public static boolean sameExceptBlood(ItemStack a, ItemStack b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        if (a == b) return true;
        if (a.getItem() != b.getItem() || a.getMetadata() != b.getMetadata()) return false;
        if (!a.isStackable() || !b.isStackable()) return false;
        NBTTagCompound ta = a.getTagCompound();
        NBTTagCompound tb = b.getTagCompound();
        if (!otherTagsEqual(ta, tb)) return false;
        return a.areCapsCompatible(b);
    }

    private static boolean otherTagsEqual(NBTTagCompound a, NBTTagCompound b) {
        int countA = 0;
        if (a != null) {
            for (String key : a.getKeySet()) {
                if (isBloodKey(key)) continue;
                ++countA;
                if (b == null || !b.hasKey(key)) return false;
                NBTBase va = a.getTag(key);
                NBTBase vb = b.getTag(key);
                if (va == null || vb == null || !va.equals(vb)) return false;
            }
        }
        int countB = 0;
        if (b != null) {
            for (String key : b.getKeySet()) {
                if (!isBloodKey(key)) ++countB;
            }
        }
        return countA == countB;
    }

    /** Union blood state from {@code source} into {@code dest} (blood prevails). */
    public static boolean mergeBlood(ItemStack dest, ItemStack source) {
        if (dest == null || dest.isEmpty() || source == null || source.isEmpty()) return false;
        if (!hasBloodTag(source) && load(source) <= 0.0f && pigment(source) == 0) return false;
        float srcAmount = load(source);
        float dstAmount = load(dest);
        int srcPigment = pigment(source);
        int dstPigment = pigment(dest);
        byte[] srcMap = map(source);
        byte[] dstMap = map(dest);
        if (!hasBloodTag(source) && srcMap == null && srcAmount <= 0.0f) return false;
        NBTTagCompound t = tag(dest, true);
        if (t == null) return false;
        float combined = Math.min(12.0f, dstAmount + srcAmount);
        if (combined > 0.0f) t.setFloat(KEY, combined);
        if (srcAmount >= dstAmount && srcPigment != 0) {
            t.setByte(FLUID, (byte) srcPigment);
        } else if (dstAmount <= 0.0f && !t.hasKey(FLUID)) {
            t.setByte(FLUID, (byte) srcPigment);
        }
        if (srcMap != null && srcMap.length == MAP_SIZE) {
            if (dstMap == null || dstMap.length != MAP_SIZE) {
                dstMap = new byte[MAP_SIZE];
            } else {
                byte[] copy = new byte[MAP_SIZE];
                System.arraycopy(dstMap, 0, copy, 0, MAP_SIZE);
                dstMap = copy;
            }
            for (int i = 0; i < MAP_SIZE; ++i) {
                int a = dstMap[i] & 0xFF;
                int b = srcMap[i] & 0xFF;
                if (b > 0) dstMap[i] = (byte) Math.min(255, Math.max(a, b) + Math.min(a, b) / 4);
            }
            t.setByteArray(MAP, dstMap);
        }
        if (!t.hasKey(SEED)) {
            NBTTagCompound st = source.getTagCompound();
            if (st != null && st.hasKey(SEED)) t.setLong(SEED, st.getLong(SEED));
        }
        return true;
    }

    /** Removes only Hematic blood keys, preserving unrelated item NBT. */
    public static void removeBlood(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) return;
        NBTTagCompound t = stack.getTagCompound();
        t.removeTag(KEY);
        t.removeTag(FLUID);
        t.removeTag(MAP);
        t.removeTag(SEED);
        if (t.isEmpty()) stack.setTagCompound(null);
    }

    private static NBTTagCompound tag(ItemStack stack, boolean create) {
        if (stack == null) return null;
        NBTTagCompound root = stack.getTagCompound();
        if (root == null && create) {
            root = new NBTTagCompound();
            stack.setTagCompound(root);
        }
        return root;
    }

    public static float stain(ItemStack stack, float amount, int pigment) {
        if (stack == null || stack.isEmpty() || !Float.isFinite(amount) || amount <= 0.0f) return 0.0f;
        float before = load(stack);
        float accepted = Math.min(12.0f - before, amount);
        if (accepted <= 0.0f) return 0.0f;
        NBTTagCompound t = tag(stack, true);
        if (accepted > before * 0.35f || before <= 0.0f) {
            t.setByte(FLUID, (byte) FluidPalette.of(pigment).ordinal());
        }
        t.setFloat(KEY, before + accepted);
        // Persistent per-pixel map: blood splatters stay on the same texture pixels
        // across saves/rejoins and are eroded by washing.
        byte[] map = t.getByteArray(MAP);
        if (map == null || map.length != MAP_SIZE) map = new byte[MAP_SIZE];
        long seed = t.getLong(SEED);
        if (seed == 0L) {
            seed = ((long) stack.getItem().getClass().getName().hashCode() << 32)
                    ^ ((long) stack.getMetadata() * 0x9E3779B97F4A7C15L)
                    ^ ((long) stack.getDisplayName().hashCode() * 0xBF58476D1CE4E5B9L)
                    ^ (accepted > 0.0f ? 0x94D049BB133111EBL : 1L);
            if (seed == 0L) seed = 1L;
            t.setLong(SEED, seed);
        }
        long state = seed ^ ((long) Float.floatToIntBits(before) * 0x9E3779B97F4A7C15L)
                ^ ((long) Float.floatToIntBits(before + accepted) * 0xBF58476D1CE4E5B9L);
        // More generous pixel coverage per stain so swords/armor visibly gore up
        // over a fight instead of needing dozens of hits for a few pixels.
        int pixels = (int) Math.max(8, Math.min(160, Math.ceil(accepted * 90.0)));
        int added = 0;
        for (int i = 0; i < pixels * 5 && added < pixels; ++i) {
            state = state * 6364136223846793005L + 1442695040888963407L;
            int idx = (int) ((state >>> 33) & 0xFF);
            int current = map[idx] & 0xFF;
            if (i < pixels * 2 && current > 200) continue;
            int add = 85 + (int) ((state >>> 21) & 0x5F);
            map[idx] = (byte) Math.min(255, current + add);
            ++added;
        }
        t.setByteArray(MAP, map);
        return accepted;
    }

    public static float wash(ItemStack stack, boolean submerged) {
        float held = load(stack);
        if (held <= 0.0f) return 0.0f;
        float next = submerged ? held * 0.55f - 0.1f : held * 0.9f - 0.05f;
        if (next < 0.05f) next = 0.0f;
        NBTTagCompound t = tag(stack, next > 0.0f);
        if (t == null) return held;
        if (next <= 0.0f) {
            t.removeTag(KEY);
            t.removeTag(FLUID);
            t.removeTag(MAP);
            t.removeTag(SEED);
        } else {
            t.setFloat(KEY, next);
            byte[] map = t.getByteArray(MAP);
            if (map != null && map.length == MAP_SIZE) {
                int left = 0;
                for (int i = 0; i < MAP_SIZE; ++i) {
                    int v = map[i] & 0xFF;
                    if (v <= 0) continue;
                    int washed = submerged ? (int) (v * 0.42f - 6.0f) : (int) (v * 0.84f - 3.0f);
                    if (washed < 8) washed = 0;
                    map[i] = (byte) washed;
                    if (washed > 0) ++left;
                }
                if (left == 0) {
                    t.removeTag(MAP);
                    t.removeTag(SEED);
                } else {
                    t.setByteArray(MAP, map);
                }
            }
        }
        if (t.isEmpty()) stack.setTagCompound(null);
        return held - next;
    }

    /** Same 24-byte coating layout used for entity coatings. */
    public static byte[] regions(ItemStack stack) {
        float amount = load(stack);
        if (amount <= 0.001f) return null;
        byte[] out = new byte[24];
        byte mass = (byte) Math.round(Math.min(1.0f, amount / 8.0f) * 255.0f);
        byte wet = (byte) 180;
        for (int i = 0; i < 8; ++i) {
            out[i] = mass;
            out[i + 8] = wet;
            out[i + 16] = (byte) FluidPalette.of(pigment(stack)).ordinal();
        }
        return out;
    }

    private ItemBlood() {
    }
}
