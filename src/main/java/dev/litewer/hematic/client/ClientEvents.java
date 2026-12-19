package dev.litewer.hematic.client;

import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.ItemBlood;
import dev.litewer.hematic.core.Ballistics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

/** Client tick, world render, key toggle and diagnostics overlay. */
public final class ClientEvents {
    public static final KeyBinding TOGGLE = new KeyBinding("key.hematic.toggle", Keyboard.KEY_H, "key.categories.hematic");

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) return;
        ClientBlood.tick();
        GibbedClient.tick();
        tickBloodyItems(mc);
        GoreClient.tick();
        while (TOGGLE.isPressed()) {
            ClientBlood.visible = !ClientBlood.visible;
            if (mc.player != null) {
                mc.player.sendStatusMessage(new TextComponentTranslation(ClientBlood.visible
                        ? "message.hematic.visible" : "message.hematic.hidden"), true);
            }
        }
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        if (Minecraft.getMinecraft().world == null) return;
        BloodRenderer.render(event);
        WaterBlood.render(event);
    }

    @SubscribeEvent
    public void diagnostics(RenderGameOverlayEvent.Post event) {
        if (!HematicConfig.diagnostics || event.getType() != RenderGameOverlayEvent.ElementType.TEXT) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.gameSettings.showDebugInfo) return;
        ScaledResolution res = event.getResolution();
        FontRenderer font = mc.fontRenderer;
        int y = res.getScaledHeight() - 43;
        net.minecraft.client.gui.Gui.drawRect(5, y - 4, 278, y + 29, 0xBF0F1410);
        font.drawStringWithShadow("HEMATIC / " + ClientBlood.FILMS.size() + " surfaces / "
                + ClientBlood.DROPS.size() + " drops", 10, y, 0xD5B7E6);
        font.drawStringWithShadow(String.format(Locale.ROOT, "Atlas: %.1f MiB | upload %.2f ms | %d updated",
                BloodAtlas.memoryMiB(), BloodAtlas.lastUploadMillis, BloodAtlas.lastUpdated), 10, y + 13, 0x89A288);
    }

    @SubscribeEvent
    public void chunkUnload(ChunkEvent.Unload event) {
        if (event.getChunk().getWorld().isRemote) {
            ClientBlood.removeChunk(ChunkPos.asLong(event.getChunk().x, event.getChunk().z));
        }
    }

    private static void tickBloodyItems(Minecraft mc) {
        if (!HematicConfig.itemStains || !ClientBlood.visible || mc.world == null) return;
        if (mc.world.getTotalWorldTime() % 8L != 0L) return;
        int budget = 8;
        for (Entity e : mc.world.loadedEntityList) {
            if (budget <= 0) break;
            if (!(e instanceof EntityItem) || e.isDead) continue;
            ItemStack stack = ((EntityItem) e).getItem();
            float blood = ItemBlood.load(stack);
            if (blood <= 0.05f) continue;
            if (mc.world.rand.nextFloat() > 0.12f) continue;
            Ballistics.Drop d = new Ballistics.Drop(
                    e.posX + (mc.world.rand.nextDouble() - 0.5) * 0.25,
                    e.posY + e.height * 0.5,
                    e.posZ + (mc.world.rand.nextDouble() - 0.5) * 0.25,
                    0.0, -0.005, 0.0, 0.04f + mc.world.rand.nextFloat() * 0.08f);
            d.pigment = (byte) ItemBlood.pigment(stack);
            ClientBlood.spawnLocalDrop(d);
            --budget;
        }
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) {
            ClientBlood.clear();
            GibbedClient.clear();
            GoreClient.clear();
            BloodHudOverlay.reset();
            BloodArmorRenderer.clear();
            BloodCoatRenderer.clear();
            BloodItemModels.clearCache();
            BloodRenderer.clear();
        }
    }
}
