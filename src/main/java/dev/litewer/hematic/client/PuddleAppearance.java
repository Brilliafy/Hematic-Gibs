package dev.litewer.hematic.client;

import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.BloodAppearance;

/** Keeps puddle appearance config synchronized with the core material cache. */
public final class PuddleAppearance {
    private static boolean initialized;
    private static double opacity;
    private static double softness;
    private static String bloodColor;
    private static String outlineColor;
    private static double outlineStrength;

    public static void refresh() {
        if (initialized && opacity == HematicConfig.opacity && softness == HematicConfig.edgeSoftness
                && outlineStrength == HematicConfig.outlineStrength
                && (bloodColor == null ? HematicConfig.bloodColor == null : bloodColor.equals(HematicConfig.bloodColor))
                && (outlineColor == null ? HematicConfig.outlineColor == null : outlineColor.equals(HematicConfig.outlineColor))) {
            return;
        }
        initialized = true;
        opacity = HematicConfig.opacity;
        softness = HematicConfig.edgeSoftness;
        outlineStrength = HematicConfig.outlineStrength;
        bloodColor = HematicConfig.bloodColor;
        outlineColor = HematicConfig.outlineColor;
        BloodAppearance.configure(HematicConfig.opacity, HematicConfig.edgeSoftness,
                HematicConfig.bloodColor, HematicConfig.outlineColor, HematicConfig.outlineStrength);
        BloodMaterials.clear();
    }

    private PuddleAppearance() {
    }
}
