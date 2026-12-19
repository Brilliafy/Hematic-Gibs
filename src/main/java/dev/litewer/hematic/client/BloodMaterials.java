package dev.litewer.hematic.client;

import dev.litewer.hematic.SurfaceKey;

/** Compatibility facade for surface-material invalidation. */
public final class BloodMaterials {
    public static void remove(SurfaceKey key) {
        BloodAtlas.invalidate(key);
    }

    public static void clear() {
        BloodAtlas.clear();
    }

    private BloodMaterials() {
    }
}
