package dev.litewer.hematic;

import dev.litewer.hematic.core.FluidPalette;
import java.util.List;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/** The cleaning brush: hold right click and sweep to scrub blood; shift+right-click water to rinse. */
public final class BrushItem extends Item {
    public static final double REACH = 3.5;

    public BrushItem() {
        this.setMaxStackSize(1);
        this.setMaxDamage(384);
        this.setTranslationKey("hematic.brush");
        this.setRegistryName(Hematic.ID, "brush");
        this.setCreativeTab(CreativeTabs.TOOLS);
    }

    private static NBTTagCompound tag(ItemStack stack, boolean create) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null && create) {
            tag = new NBTTagCompound();
            stack.setTagCompound(tag);
        }
        return tag;
    }

    public static float load(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        float value = tag == null ? 0.0f : tag.getFloat("hematic_brush_load");
        return Float.isFinite(value) ? MathHelper.clamp(value, 0.0f, 24.0f) : 0.0f;
    }

    public static void absorb(ItemStack stack, float amount, EntityPlayer player, int pigment) {
        if (amount > load(stack) * 0.35f) {
            tag(stack, true).setByte("hematic_brush_fluid", (byte) pigment);
        }
        absorb(stack, amount, player);
    }

    public static void absorb(ItemStack stack, float amount, EntityPlayer player) {
        NBTTagCompound tag = tag(stack, true);
        float wear = tag.getFloat("hematic_brush_wear") + amount;
        int damage = (int) (wear / 0.25f);
        float next = Math.min(24.0f, load(stack) + amount);
        tag.setFloat("hematic_brush_load", next);
        tag.setFloat("hematic_brush_wear", wear - damage * 0.25f);
        if (damage > 0 && player != null) {
            stack.damageItem(damage, player);
        }
    }

    public static int pigment(ItemStack stack) {
        return stack.hasTagCompound() ? stack.getTagCompound().getByte("hematic_brush_fluid") : 0;
    }

    public static float rinse(ItemStack stack, boolean submerged) {
        float held = load(stack);
        if (held <= 0.0f) return 0.0f;
        float next = submerged ? held * 0.4f - 0.2f : held * 0.85f - 0.05f;
        if (next < 0.05f) next = 0.0f;
        tag(stack, true).setFloat("hematic_brush_load", next);
        return held - next;
    }

    public static int tint(ItemStack stack) {
        float t = load(stack) / 24.0f;
        int fluid = stack.hasTagCompound() ? stack.getTagCompound().getByte("hematic_brush_fluid") : 0;
        if (fluid != 0) {
            int rgb = FluidPalette.of(fluid).rgb;
            int color = 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) {
                int channel = (rgb >>> shift & 0xFF);
                color |= (int) (255.0f + (channel - 255) * t) << shift;
            }
            return color & 0xFFFFFF;
        }
        int r = (int) (255.0f - 120.0f * t);
        int g = (int) (255.0f - 222.0f * t);
        int b = (int) (255.0f - 212.0f * t);
        return (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF);
    }

    private boolean rinseCheck(World level, EntityPlayer player, ItemStack stack, EnumHand hand) {
        Vec3d eye = player.getPositionEyes(1.0f);
        Vec3d look = player.getLook(1.0f);
        FluidTrace.Contact contact = FluidTrace.trace(level, eye, eye.add(look.scale(REACH)));
        if (player.isInWater() || (contact.hit.typeOfHit == net.minecraft.util.math.RayTraceResult.Type.BLOCK && contact.water)) {
            if (!level.isRemote) {
                tag(stack, true).setFloat("hematic_brush_load", 0.0f);
                BrushController.stop(player.getUniqueID());
                player.sendStatusMessage(new TextComponentTranslation("brush.hematic.rinsed"), true);
            }
            return true;
        }
        return false;
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World level, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (player.isSneaking() && this.rinseCheck(level, player, stack, hand)) {
            return new ActionResult<ItemStack>(EnumActionResult.SUCCESS, stack);
        }
        player.setActiveHand(hand);
        return new ActionResult<ItemStack>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    public int getMaxItemUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public EnumAction getItemUseAction(ItemStack stack) {
        return EnumAction.NONE;
    }

    @Override
    public void onUsingTick(ItemStack stack, EntityLivingBase entity, int count) {
        if (!entity.world.isRemote && entity instanceof EntityPlayerMP) {
            BrushController.tick((EntityPlayerMP) entity, stack);
        }
    }

    @Override
    public void onPlayerStoppedUsing(ItemStack stack, World level, EntityLivingBase entity, int timeLeft) {
        if (!level.isRemote) BrushController.stop(entity.getUniqueID());
    }

    @Override
    public void addInformation(ItemStack stack, World level, List<String> lines, ITooltipFlag flag) {
        lines.add(net.minecraft.util.text.TextFormatting.GRAY + net.minecraft.util.text.translation.I18n.translateToLocal("brush.hematic.controls"));
        lines.add(net.minecraft.util.text.TextFormatting.DARK_RED + net.minecraft.util.text.translation.I18n.translateToLocalFormatted("brush.hematic.dirt",
                Math.round(load(stack) / 24.0f * 100.0f)));
        lines.add(net.minecraft.util.text.TextFormatting.DARK_GRAY + net.minecraft.util.text.translation.I18n.translateToLocal("brush.hematic.rinse"));
    }
}
