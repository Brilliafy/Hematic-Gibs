package dev.litewer.hematic;

import dev.litewer.hematic.core.SurfaceFlow;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

/** /hematic status | demo | coat | clear <radius> */
public final class CommandHematic extends CommandBase {
    @Override
    public String getName() {
        return "hematic";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/hematic <status|demo|coat|clear <radius>>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public List<String> getAliases() {
        return Collections.singletonList("hem");
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        World world = sender.getEntityWorld();
        if (!(world instanceof WorldServer)) {
            sender.sendMessage(new TextComponentString("Hematic: server world only"));
            return;
        }
        WorldServer level = (WorldServer) world;
        BloodWorld w = BloodWorld.get(level);
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status":
                sender.sendMessage(new TextComponentString("Hematic | surfaces: " + w.store.films.size()
                        + " | samples: " + w.dropletCount()
                        + " | active spills: " + w.activeFlows()
                        + String.format(Locale.ROOT, " | blood tick: %.3f ms", w.lastTickMillis)));
                break;
            case "demo": {
                if (!(sender instanceof EntityPlayerMP)) throw new CommandException("Player only");
                EntityPlayerMP p = (EntityPlayerMP) sender;
                Vec3d look = p.getLookVec();
                w.burst(p.getPositionEyes(1.0f).add(look.scale(0.65)), look, 12.0f,
                        p.getEntityId(), level.rand.nextLong());
                break;
            }
            case "coat": {
                if (!(sender instanceof EntityPlayerMP)) throw new CommandException("Player only");
                EntityPlayerMP p = (EntityPlayerMP) sender;
                AxisAlignedBB b = p.getEntityBoundingBox();
                w.coat(p, new Vec3d((b.minX + b.maxX) * 0.5, (b.minY + b.maxY) * 0.5, (b.minZ + b.maxZ) * 0.5), 8.0f);
                break;
            }
            case "clear": {
                if (args.length < 2) throw new CommandException("Usage: /hematic clear <radius>");
                int radius = parseInt(args[1], 1, 128);
                Vec3d center = sender.getPositionVector();
                int before = w.store.films.size();
                double rr = (double) radius * radius;
                java.util.Iterator<SurfaceFlow> it = w.store.flows.iterator();
                while (it.hasNext()) {
                    SurfaceFlow f = it.next();
                    if (f.key.point(f.u, f.v).squareDistanceTo(center) <= rr) it.remove();
                }
                List<SurfaceKey> keys = new ArrayList<SurfaceKey>(w.store.films.keySet());
                for (SurfaceKey key : keys) {
                    BlockPos pos = key.pos();
                    double dx = pos.getX() + 0.5 - center.x;
                    double dy = pos.getY() + 0.5 - center.y;
                    double dz = pos.getZ() + 0.5 - center.z;
                    if (dx * dx + dy * dy + dz * dz <= rr) w.store.remove(key);
                }
                int removed = before - w.store.films.size();
                sender.sendMessage(new TextComponentString("Hematic: cleared " + removed + " surfaces"));
                break;
            }
            default:
                throw new CommandException("Usage: /hematic <status|demo|coat|clear <radius>>");
        }
    }
}
