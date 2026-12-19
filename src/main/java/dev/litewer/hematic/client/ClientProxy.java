package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodNetwork;
import dev.litewer.hematic.BrushItem;
import dev.litewer.hematic.CommonProxy;
import dev.litewer.hematic.Hematic;
import dev.litewer.hematic.HematicConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.color.IItemColor;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;

/** Client side proxy: registers receivers, item tint and render/tick hooks. */
public final class ClientProxy extends CommonProxy {
    @Override
    public void preInit() {
        ClientRegistry.registerKeyBinding(ClientEvents.TOGGLE);
        MinecraftForge.EVENT_BUS.register(new BloodItemModels());
        ModelLoader.setCustomModelResourceLocation(Hematic.BRUSH, 0,
                new ModelResourceLocation(Hematic.BRUSH.getRegistryName(), "inventory"));
    }

    @Override
    public void init() {
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
        MinecraftForge.EVENT_BUS.register(new BloodCoatRenderer());
        MinecraftForge.EVENT_BUS.register(new BloodArmorRenderer());
        MinecraftForge.EVENT_BUS.register(new BloodHudOverlay());
        Minecraft.getMinecraft().getItemColors().registerItemColorHandler(new IItemColor() {
            @Override
            public int colorMultiplier(ItemStack stack, int tintIndex) {
                if (tintIndex != 0 || !HematicConfig.itemStains) return 0xFFFFFF;
                return BrushItem.tint(stack);
            }
        }, Hematic.BRUSH);
        PuddleAppearance.refresh();
    }

    private static void onClientThread(Runnable task) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        if (mc.isCallingFromMinecraftThread()) {
            task.run();
        } else {
            mc.addScheduledTask(task);
        }
    }

    @Override
    public void onFilms(final BloodNetwork.FilmsMessage message) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                ClientBlood.receive(message);
            }
        });
    }

    @Override
    public void onDrops(final BloodNetwork.DropsMessage message) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                ClientBlood.receive(message);
            }
        });
    }

    @Override
    public void onCoat(final BloodNetwork.CoatMessage message) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                ClientBlood.receive(message);
            }
        });
    }

    @Override
    public void onDissolves(final BloodNetwork.DissolvesMessage message) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                ClientBlood.receive(message);
            }
        });
    }

    @Override
    public void onGore(final BloodNetwork.GoreMessage message) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                GoreClient.receive(message);
            }
        });
    }

    @Override
    public void onSplatter(final BloodNetwork.SplatterMessage message) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                BloodHudOverlay.triggerSplatter(message);
            }
        });
    }

    @Override
    public void onGibsCreated(final net.minecraft.entity.EntityLivingBase entity, final int gibCount,
                              final boolean explosion, final float particleScale) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                GibbedClient.onGibsCreated(entity, gibCount, explosion, particleScale);
            }
        });
    }

    @Override
    public void onGibLanded(final net.minecraft.entity.Entity gib) {
        onClientThread(new Runnable() {
            @Override
            public void run() {
                GibbedClient.onExternalLanding(gib);
            }
        });
    }
}
