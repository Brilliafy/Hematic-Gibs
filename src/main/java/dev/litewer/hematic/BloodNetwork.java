package dev.litewer.hematic;

import dev.litewer.hematic.core.Ballistics;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/** Network channel and packets for syncing blood films, droplets, coats, dissolves, gore and Gibbed impacts. */
public final class BloodNetwork {
    public static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(Hematic.ID);
    private static int nextId;

    public static void register() {
        CHANNEL.registerMessage(FilmsHandler.class, FilmsMessage.class, nextId++, Side.CLIENT);
        CHANNEL.registerMessage(DropsHandler.class, DropsMessage.class, nextId++, Side.CLIENT);
        CHANNEL.registerMessage(CoatHandler.class, CoatMessage.class, nextId++, Side.CLIENT);
        CHANNEL.registerMessage(DissolvesHandler.class, DissolvesMessage.class, nextId++, Side.CLIENT);
        CHANNEL.registerMessage(GoreHandler.class, GoreMessage.class, nextId++, Side.CLIENT);
        CHANNEL.registerMessage(SplatterHandler.class, SplatterMessage.class, nextId++, Side.CLIENT);
        CHANNEL.registerMessage(GibImpactHandler.class, GibImpactMessage.class, nextId++, Side.SERVER);
    }

    public static void sendToPlayer(EntityPlayerMP player, IMessage message) {
        if (player != null && message != null) CHANNEL.sendTo(message, player);
    }

    public static void sendToServer(IMessage message) {
        if (message != null) CHANNEL.sendToServer(message);
    }

    public static void sendToPlayersNear(WorldServer level, double x, double y, double z, double range, IMessage message) {
        CHANNEL.sendToAllAround(message, new NetworkRegistry.TargetPoint(level.provider.getDimension(), x, y, z, range));
    }

    public static void sendToTrackingAndSelf(Entity entity, IMessage message) {
        if (!(entity.world instanceof WorldServer)) return;
        WorldServer level = (WorldServer) entity.world;
        Set<? extends EntityPlayer> trackers = level.getEntityTracker().getTrackingPlayers(entity);
        for (EntityPlayer p : trackers) {
            if (p instanceof EntityPlayerMP) sendToPlayer((EntityPlayerMP) p, message);
        }
        if (entity instanceof EntityPlayerMP) sendToPlayer((EntityPlayerMP) entity, message);
    }

    public static void sendToTrackingChunk(WorldServer level, ChunkPos pos, IMessage message) {
        for (EntityPlayer p : level.playerEntities) {
            if (p instanceof EntityPlayerMP
                    && level.getPlayerChunkMap().isPlayerWatchingChunk((EntityPlayerMP) p, pos.x, pos.z)) {
                sendToPlayer((EntityPlayerMP) p, message);
            }
        }
    }

    public static final class FilmData {
        public final SurfaceKey key;
        public final byte[] cells;

        public FilmData(SurfaceKey key, byte[] cells) {
            this.key = key;
            this.cells = cells;
        }
    }

    public static final class WaterHit {
        public final Vec3d position;
        public final Vec3d momentum;
        public final float amount;
        public final long seed;
        public final boolean surface;
        public final byte pigment;

        public WaterHit(Vec3d position, Vec3d momentum, float amount, long seed, boolean surface, byte pigment) {
            this.position = position;
            this.momentum = momentum;
            this.amount = amount;
            this.seed = seed;
            this.surface = surface;
            this.pigment = pigment;
        }

        public WaterHit(Vec3d position, Vec3d momentum, float amount, long seed, boolean surface) {
            this(position, momentum, amount, seed, surface, (byte) 0);
        }

        public Vec3d position() { return this.position; }
        public Vec3d momentum() { return this.momentum; }
        public float amount() { return this.amount; }
        public long seed() { return this.seed; }
        public boolean surface() { return this.surface; }
        public byte pigment() { return this.pigment; }
    }

    public static final class FilmsMessage implements IMessage {
        public int dimension;
        public boolean reset;
        public long chunk;
        public List<FilmData> films = new ArrayList<FilmData>();

        public FilmsMessage() {
        }

        public FilmsMessage(int dimension, boolean reset, long chunk, List<FilmData> films) {
            this.dimension = dimension;
            this.reset = reset;
            this.chunk = chunk;
            this.films = films;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.dimension = buf.readInt();
            this.reset = buf.readBoolean();
            this.chunk = buf.readLong();
            int count = buf.readInt();
            if (count < 0 || count > 128) throw new IllegalArgumentException("Invalid film count");
            for (int i = 0; i < count; ++i) {
                BlockPos pos = BlockPos.fromLong(buf.readLong());
                int face = buf.readUnsignedByte();
                int plane = buf.readUnsignedShort();
                if (face > 5 || plane > 256) throw new IllegalArgumentException("Invalid surface key");
                int len = buf.readInt();
                if (len != 0 && len != 1728) throw new IllegalArgumentException("Invalid film size");
                byte[] cells = new byte[len];
                if (len > 0) buf.readBytes(cells);
                this.films.add(new FilmData(new SurfaceKey(pos, EnumFacing.byIndex(face), plane), cells));
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(this.dimension);
            buf.writeBoolean(this.reset);
            buf.writeLong(this.chunk);
            buf.writeInt(this.films.size());
            for (FilmData f : this.films) {
                buf.writeLong(f.key.pos().toLong());
                buf.writeByte(f.key.face().getIndex());
                buf.writeShort(f.key.plane());
                buf.writeInt(f.cells.length);
                if (f.cells.length > 0) buf.writeBytes(f.cells);
            }
        }
    }

    public static final class DropsMessage implements IMessage {
        public int dimension;
        public int owner;
        public boolean followOwner;
        public List<Ballistics.Drop> drops = new ArrayList<Ballistics.Drop>();

        public DropsMessage() {
        }

        public DropsMessage(int dimension, int owner, List<Ballistics.Drop> drops, boolean followOwner) {
            this.dimension = dimension;
            this.owner = owner;
            this.drops = drops;
            this.followOwner = followOwner;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.dimension = buf.readInt();
            this.owner = buf.readInt();
            int count = buf.readInt();
            if (count < 0 || count > 192) throw new IllegalArgumentException("Invalid drop count");
            for (int i = 0; i < count; ++i) {
                Ballistics.Drop d = new Ballistics.Drop(buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
                d.jet = buf.readLong();
                d.link = buf.readInt() - 1;
                d.delay = buf.readFloat();
                d.pigment = (byte) buf.readUnsignedByte();
                if (!Float.isFinite(d.delay) || d.delay < 0.0f || d.delay > 20.0f) throw new IllegalArgumentException("Invalid delay");
                if (!d.finite() || !Float.isFinite(d.volume) || d.volume <= 0.0f || d.volume > 1024.0f) throw new IllegalArgumentException("Invalid drop");
                this.drops.add(d);
            }
            this.followOwner = buf.readBoolean();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(this.dimension);
            buf.writeInt(this.owner);
            buf.writeInt(this.drops.size());
            for (Ballistics.Drop d : this.drops) {
                buf.writeDouble(d.x);
                buf.writeDouble(d.y);
                buf.writeDouble(d.z);
                buf.writeFloat((float) d.vx);
                buf.writeFloat((float) d.vy);
                buf.writeFloat((float) d.vz);
                buf.writeFloat(d.volume);
                buf.writeLong(d.jet);
                buf.writeInt(Math.max(0, d.link + 1));
                buf.writeFloat(d.delay);
                buf.writeByte(d.pigment);
            }
            buf.writeBoolean(this.followOwner);
        }
    }

    public static final class CoatMessage implements IMessage {
        public int dimension;
        public int entity;
        public byte[] regions = new byte[24];

        public CoatMessage() {
        }

        public CoatMessage(int dimension, int entity, byte[] regions) {
            this.dimension = dimension;
            this.entity = entity;
            this.regions = regions;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.dimension = buf.readInt();
            this.entity = buf.readInt();
            this.regions = new byte[24];
            buf.readBytes(this.regions);
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(this.dimension);
            buf.writeInt(this.entity);
            buf.writeBytes(this.regions);
        }
    }

    public static final class DissolvesMessage implements IMessage {
        public int dimension;
        public List<WaterHit> hits = new ArrayList<WaterHit>();

        public DissolvesMessage() {
        }

        public DissolvesMessage(int dimension, List<WaterHit> hits) {
            this.dimension = dimension;
            this.hits = hits;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.dimension = buf.readInt();
            int count = buf.readInt();
            if (count < 0 || count > 6) throw new IllegalArgumentException("Invalid water hit count");
            for (int i = 0; i < count; ++i) {
                Vec3d pos = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
                Vec3d motion = new Vec3d(buf.readFloat(), buf.readFloat(), buf.readFloat());
                float amount = buf.readFloat();
                long seed = buf.readLong();
                boolean surface = buf.readBoolean();
                byte pigment = (byte) buf.readUnsignedByte();
                if (!Double.isFinite(pos.length()) || !Double.isFinite(motion.length())
                        || motion.length() > 16.0 || !Float.isFinite(amount) || amount <= 0.0f || amount > 128.0f) {
                    throw new IllegalArgumentException("Invalid dissolve payload");
                }
                this.hits.add(new WaterHit(pos, motion, amount, seed, surface, pigment));
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(this.dimension);
            buf.writeInt(this.hits.size());
            for (WaterHit h : this.hits) {
                buf.writeDouble(h.position.x);
                buf.writeDouble(h.position.y);
                buf.writeDouble(h.position.z);
                buf.writeFloat((float) h.momentum.x);
                buf.writeFloat((float) h.momentum.y);
                buf.writeFloat((float) h.momentum.z);
                buf.writeFloat(h.amount);
                buf.writeLong(h.seed);
                buf.writeBoolean(h.surface);
                buf.writeByte(h.pigment);
            }
        }
    }

    public static final class GoreMessage implements IMessage {
        public int dimension;
        public byte kind;
        public Vec3d origin = Vec3d.ZERO;
        public Vec3d direction = new Vec3d(0, 1, 0);
        public float strength;
        public float scale;
        public long seed;
        public byte pigment;

        public GoreMessage() {
        }

        public GoreMessage(int dimension, byte kind, Vec3d origin, Vec3d direction,
                           float strength, float scale, long seed, byte pigment) {
            this.dimension = dimension;
            this.kind = kind;
            this.origin = origin;
            this.direction = direction;
            this.strength = strength;
            this.scale = scale;
            this.seed = seed;
            this.pigment = pigment;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.dimension = buf.readInt();
            this.kind = buf.readByte();
            this.origin = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            this.direction = new Vec3d(buf.readFloat(), buf.readFloat(), buf.readFloat());
            this.strength = buf.readFloat();
            this.scale = buf.readFloat();
            this.seed = buf.readLong();
            this.pigment = buf.readByte();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(this.dimension);
            buf.writeByte(this.kind);
            buf.writeDouble(this.origin.x);
            buf.writeDouble(this.origin.y);
            buf.writeDouble(this.origin.z);
            buf.writeFloat((float) this.direction.x);
            buf.writeFloat((float) this.direction.y);
            buf.writeFloat((float) this.direction.z);
            buf.writeFloat(this.strength);
            buf.writeFloat(this.scale);
            buf.writeLong(this.seed);
            buf.writeByte(this.pigment);
        }
    }

    /** Server -> Client: first-person kill blood splatter flash / run-down. */
    public static final class SplatterMessage implements IMessage {
        public int dimension;
        public float intensity;
        public int pigment;
        public long seed;

        public SplatterMessage() {
        }

        public SplatterMessage(int dimension, float intensity, int pigment, long seed) {
            this.dimension = dimension;
            this.intensity = intensity;
            this.pigment = pigment & 0xFF;
            this.seed = seed;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.dimension = buf.readInt();
            this.intensity = buf.readFloat();
            this.pigment = buf.readUnsignedByte();
            this.seed = buf.readLong();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(this.dimension);
            buf.writeFloat(this.intensity);
            buf.writeByte(this.pigment);
            buf.writeLong(this.seed);
        }
    }

    /** Client -> Server: Gibbed client-only gibs landed at these positions. */
    public static final class GibImpactMessage implements IMessage {
        public List<GibHit> hits = new ArrayList<GibHit>();

        public GibImpactMessage() {
        }

        public GibImpactMessage(List<GibHit> hits) {
            this.hits = hits;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            int count = buf.readInt();
            if (count < 0 || count > 32) throw new IllegalArgumentException("Invalid gib impact count");
            for (int i = 0; i < count; ++i) {
                double x = buf.readDouble();
                double y = buf.readDouble();
                double z = buf.readDouble();
                float vx = buf.readFloat();
                float vy = buf.readFloat();
                float vz = buf.readFloat();
                float amount = buf.readFloat();
                byte pigment = (byte) buf.readUnsignedByte();
                if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                        || !Float.isFinite(vx) || !Float.isFinite(vy) || !Float.isFinite(vz)
                        || !Float.isFinite(amount) || amount <= 0.0f || amount > 16.0f) continue;
                this.hits.add(new GibHit(x, y, z, vx, vy, vz, amount, pigment));
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            int n = Math.min(this.hits.size(), 32);
            buf.writeInt(n);
            for (int i = 0; i < n; ++i) {
                GibHit h = this.hits.get(i);
                buf.writeDouble(h.x);
                buf.writeDouble(h.y);
                buf.writeDouble(h.z);
                buf.writeFloat(h.vx);
                buf.writeFloat(h.vy);
                buf.writeFloat(h.vz);
                buf.writeFloat(h.amount);
                buf.writeByte(h.pigment);
            }
        }
    }

    public static final class GibHit {
        public final double x, y, z;
        public final float vx, vy, vz;
        public final float amount;
        public final byte pigment;

        public GibHit(double x, double y, double z, float vx, float vy, float vz, float amount, byte pigment) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.amount = amount;
            this.pigment = pigment;
        }
    }

    public static final class FilmsHandler implements IMessageHandler<FilmsMessage, IMessage> {
        @Override
        public IMessage onMessage(FilmsMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) Hematic.proxy.onFilms(message);
            return null;
        }
    }

    public static final class DropsHandler implements IMessageHandler<DropsMessage, IMessage> {
        @Override
        public IMessage onMessage(DropsMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) Hematic.proxy.onDrops(message);
            return null;
        }
    }

    public static final class CoatHandler implements IMessageHandler<CoatMessage, IMessage> {
        @Override
        public IMessage onMessage(CoatMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) Hematic.proxy.onCoat(message);
            return null;
        }
    }

    public static final class DissolvesHandler implements IMessageHandler<DissolvesMessage, IMessage> {
        @Override
        public IMessage onMessage(DissolvesMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) Hematic.proxy.onDissolves(message);
            return null;
        }
    }

    public static final class GoreHandler implements IMessageHandler<GoreMessage, IMessage> {
        @Override
        public IMessage onMessage(GoreMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) Hematic.proxy.onGore(message);
            return null;
        }
    }

    public static final class SplatterHandler implements IMessageHandler<SplatterMessage, IMessage> {
        @Override
        public IMessage onMessage(SplatterMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) Hematic.proxy.onSplatter(message);
            return null;
        }
    }

    public static final class GibImpactHandler implements IMessageHandler<GibImpactMessage, IMessage> {
        @Override
        public IMessage onMessage(final GibImpactMessage message, MessageContext ctx) {
            if (ctx.side != Side.SERVER) return null;
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) return null;
            final WorldServer level = player.getServerWorld();
            Runnable task = new Runnable() {
                @Override
                public void run() {
                    BloodWorld.get(level).gibImpacts(player, message.hits);
                }
            };
            if (level.isCallingFromMinecraftThread()) task.run();
            else level.addScheduledTask(task);
            return null;
        }
    }

    private BloodNetwork() {
    }
}
