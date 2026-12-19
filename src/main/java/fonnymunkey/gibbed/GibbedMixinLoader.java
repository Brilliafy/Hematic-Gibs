package fonnymunkey.gibbed;

import java.util.Arrays;
import java.util.List;
import zone.rong.mixinbooter.Context;
import zone.rong.mixinbooter.ILateMixinLoader;
import zone.rong.mixinbooter.MixinLoader;

/**
 * MixinBooter late-mixin entry point for the Gibbed code bundled inside Hematic.
 * Replaces Gibbed's standalone FermiumBooter core plugin so no separate Gibbed
 * JAR or coremod manifest is required. Optional compatibility mixin configs are
 * queued only when their target mod is present.
 */
@MixinLoader
public final class GibbedMixinLoader implements ILateMixinLoader {
    @Override
    public List<String> getMixinConfigs() {
        return Arrays.asList(
                "mixins.gibbed.vanilla.json",
                "mixins.gibbed.llibrary.json",
                "mixins.gibbed.mobends.json",
                "mixins.gibbed.lycanites.json",
                "mixins.gibbed.geckolib.json",
                "mixins.gibbed.geckolib.vanilla.json",
                "mixins.gibbed.azurelib.json");
    }

    @Override
    public boolean shouldMixinConfigQueue(Context context) {
        if (context == null) return true;
        String config = context.mixinConfig();
        if ("mixins.gibbed.llibrary.json".equals(config)) {
            return context.isModPresent("llibrary");
        }
        if ("mixins.gibbed.mobends.json".equals(config)) {
            return context.isModPresent("mobends");
        }
        if ("mixins.gibbed.lycanites.json".equals(config)) {
            return context.isModPresent("lycanitesmobs");
        }
        if ("mixins.gibbed.geckolib.json".equals(config)
                || "mixins.gibbed.geckolib.vanilla.json".equals(config)) {
            return context.isModPresent("geckolib3");
        }
        if ("mixins.gibbed.azurelib.json".equals(config)) {
            return context.isModPresent("azurelib");
        }
        return true;
    }
}
