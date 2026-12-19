package dev.litewer.hematic;

import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Hematic 0.14.1 port for Minecraft 1.12.2 (Forge + Cleanroom).
 * Focuses on blood physics, surface stains, water cleaning and the cleaning brush.
 */
@Mod(modid = Hematic.ID, name = "Hematic Gibs", version = Hematic.VERSION,
        acceptedMinecraftVersions = "[1.12.2]",
        dependencies = "after:forge@[14.23.5.2859,);after:mixinbooter")
@Mod.EventBusSubscriber(modid = Hematic.ID)
public final class Hematic {
    public static final String ID = "hematic";
    public static final String VERSION = "0.14.1";
    public static final Logger LOGGER = LogManager.getLogger(ID);

    public static final BrushItem BRUSH = new BrushItem();
    public static final SoundEvent BRUSH_SOUND = new SoundEvent(new ResourceLocation(Hematic.ID, "brush"))
            .setRegistryName(Hematic.ID, "brush");

    @SidedProxy(clientSide = "dev.litewer.hematic.client.ClientProxy",
            serverSide = "dev.litewer.hematic.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        HematicConfig.load(event.getSuggestedConfigurationFile());
        BloodNetwork.register();
        proxy.preInit();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init();
        LOGGER.info("Hematic ported to 1.12.2: blood physics, water cleaning and brush ready.");
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandHematic());
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        BrushController.clear();
        BloodStacking.clear();
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        event.getRegistry().register(BRUSH);
    }

    @SubscribeEvent
    public static void registerSounds(RegistryEvent.Register<SoundEvent> event) {
        event.getRegistry().register(BRUSH_SOUND);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(ID, path);
    }
}
