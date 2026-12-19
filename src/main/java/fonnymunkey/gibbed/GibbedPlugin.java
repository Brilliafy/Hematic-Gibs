package fonnymunkey.gibbed;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import zone.rong.mixinbooter.Context;
import zone.rong.mixinbooter.IEarlyMixinLoader;

/**
 * MixinBooter early-mixin entry point for the Gibbed code bundled inside Hematic.
 * Replaces Gibbed's standalone FermiumBooter core plugin so no separate Gibbed
 * JAR is required. Early loading is necessary because vanilla EntityLivingBase
 * and other mixin targets are loaded before late/@MixinLoader configs are queued.
 * Optional compatibility configs are queued only when their target mod is present.
 */
@IFMLLoadingPlugin.MCVersion("1.12.2")
public final class GibbedPlugin implements IFMLLoadingPlugin, IEarlyMixinLoader {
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

    @Override
    public String[] getASMTransformerClass() {
        return new String[0];
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {
    }

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
