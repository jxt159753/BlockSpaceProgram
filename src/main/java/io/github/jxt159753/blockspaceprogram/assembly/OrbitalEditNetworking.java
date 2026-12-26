package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.OrbitalEditClient;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class OrbitalEditNetworking {
    private static final StreamCodec<RegistryFriendlyByteBuf, ShipDesign.Node> NODE =
            ByteBufCodecs.fromCodecWithRegistries(ShipDesign.Node.CODEC,
                    () -> NbtAccounter.create(64L * ShipDesign.MAX_FLIGHT_LAYOUT_BYTES));
    private static final int MAX_DELTA = 4096;
    private static final Map<AssembledShipEntity, Incoming> INCOMING = new WeakHashMap<>();
    private static final Map<ServerPlayer, Requests> REQUESTS = new WeakHashMap<>();

    private OrbitalEditNetworking() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "orbital_edit/" + path));
    }

    public record Intent(UUID ship, long version, BlockPos hit, Direction face, InteractionHand hand, int item,
                         boolean remove) implements CustomPacketPayload {
        static final Type<Intent> TYPE = id("intent");
        static final StreamCodec<FriendlyByteBuf, Intent> CODEC = StreamCodec.of((buf, intent) -> {
            buf.writeUUID(intent.ship);
            buf.writeLong(intent.version);
            buf.writeBlockPos(intent.hit);
            buf.writeEnum(intent.face);
            buf.writeEnum(intent.hand);
            buf.writeVarInt(intent.item);
            buf.writeBoolean(intent.remove);
        }, buf -> new Intent(buf.readUUID(), buf.readLong(), buf.readBlockPos(), buf.readEnum(Direction.class),
                buf.readEnum(InteractionHand.class), buf.readVarInt(), buf.readBoolean()));

        @Override public Type<Intent> type() { return TYPE; }
    }

    public record Pending(UUID ship, BlockPos cell, boolean show) implements CustomPacketPayload {
        static final Type<Pending> TYPE = id("pending");
        static final StreamCodec<FriendlyByteBuf, Pending> CODEC = StreamCodec.of((buf, pending) -> {
            buf.writeUUID(pending.ship);
            buf.writeBlockPos(pending.cell);
            buf.writeBoolean(pending.show);
        }, buf -> new Pending(buf.readUUID(), buf.readBlockPos(), buf.readBoolean()));

        @Override public Type<Pending> type() { return TYPE; }
    }

    private record Query(UUID ship, int node) implements CustomPacketPayload {
        static final Type<Query> TYPE = id("request");
        static final StreamCodec<FriendlyByteBuf, Query> CODEC = StreamCodec.of(
                (buf, q) -> buf.writeUUID(q.ship).writeVarInt(q.node), buf -> new Query(buf.readUUID(), readNode(buf)));

        @Override public Type<Query> type() { return TYPE; }
    }

    // The client has only ship-wide HUD values. Include the new totals so a tank edit and its
    // displayed fill level do not depend on the next entity metadata packet arriving in the same frame.
    private record Header(UUID ship, int entity, int node, long version, int checksum, double fuel, double electric,
                          double totalFuel, double totalElectric) {
        static Header of(AssembledShipEntity ship, ShipFlightState state, int node, long version, int checksum) {
            return new Header(ship.getUUID(), ship.getId(), node, version, checksum, state.nodeFuel(node),
                    state.nodeElectric(node), state.remainingFuel(), state.remainingElectric());
        }

        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(ship);
            buf.writeVarInt(entity);
            buf.writeVarInt(node);
            buf.writeLong(version).writeInt(checksum).writeDouble(fuel).writeDouble(electric);
            buf.writeDouble(totalFuel).writeDouble(totalElectric);
        }

        static Header decode(FriendlyByteBuf buf) {
            var h = new Header(buf.readUUID(), buf.readVarInt(), readNode(buf), buf.readLong(), buf.readInt(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble());
            if (h.version < 0 || !Double.isFinite(h.fuel) || !Double.isFinite(h.electric) || h.fuel < 0 || h.electric < 0
                    || !Double.isFinite(h.totalFuel) || !Double.isFinite(h.totalElectric)
                    || h.totalFuel < h.fuel || h.totalElectric < h.electric) {
                throw new DecoderException("Invalid orbital edit header");
            }
            return h;
        }

        boolean matches(ShipDesign.Node changed) {
            return changed.hull() != null && fuel <= StagePerformance.fuelCapacity(changed) + 1.0e-6
                    && electric <= StagePerformance.electricCapacity(changed) + 1.0e-6;
        }

        void apply(AssembledShipEntity entity, ShipDesign layout) {
            entity.applyHullEdit(layout, node, version);
            entity.setPropellant(totalFuel, totalElectric);
        }

        @Nullable AssembledShipEntity find(Level level) {
            return level.getEntity(entity) instanceof AssembledShipEntity found && found.getUUID().equals(ship)
                    && found.design() != null && node < found.design().nodes().size()
                    && found.design().nodes().get(node).hull() != null ? found : null;
        }
    }

    private static int readNode(FriendlyByteBuf buf) {
        int node = buf.readVarInt();
        if (node < 0 || node >= ShipDesign.MAX_MERGED_NODES) throw new DecoderException("Invalid orbital edit node");
        return node;
    }

    record Delta(Header header, long baseline, int previous, Map<BlockPos, BlockState> changes) implements CustomPacketPayload {
        static final Type<Delta> TYPE = id("delta");
        static final StreamCodec<FriendlyByteBuf, Delta> CODEC = StreamCodec.of((buf, delta) -> {
            delta.header.encode(buf);
            buf.writeLong(delta.baseline).writeInt(delta.previous);
            buf.writeVarInt(delta.changes.size());
            delta.changes.forEach((pos, state) -> buf.writeBlockPos(pos).writeVarInt(Block.getId(state)));
        }, buf -> {
            if (buf.readableBytes() > MAX_DELTA) throw new DecoderException("Oversize orbital edit");
            var header = Header.decode(buf);
            long baseline = buf.readLong();
            int previous = buf.readInt();
            int count = buf.readVarInt();
            if (!OrbitalEditRules.validDelta(baseline, header.version, count)) {
                throw new DecoderException("Invalid orbital edit version or count");
            }
            var changes = new LinkedHashMap<BlockPos, BlockState>();
            for (int i = 0; i < count; i++) {
                var pos = buf.readBlockPos();
                int id = buf.readVarInt();
                var state = Block.stateById(id);
                if (!cell(pos).inRange() || Block.getId(state) != id || changes.put(pos, state) != null) {
                    throw new DecoderException("Invalid orbital edit cell");
                }
            }
            return new Delta(header, baseline, previous, changes);
        });

        @Override public Type<Delta> type() { return TYPE; }
    }

    private record Slice(Header header, int total, int offset, byte[] bytes) implements CustomPacketPayload {
        static final Type<Slice> TYPE = id("snapshot");
        static final StreamCodec<FriendlyByteBuf, Slice> CODEC = StreamCodec.of((buf, part) -> {
            part.header.encode(buf);
            buf.writeVarInt(part.total);
            buf.writeVarInt(part.offset);
            buf.writeByteArray(part.bytes);
        }, buf -> {
            if (buf.readableBytes() >= 16 * 1024) throw new DecoderException("Oversize orbital edit snapshot");
            var header = Header.decode(buf);
            int total = buf.readVarInt(), offset = buf.readVarInt();
            var bytes = buf.readByteArray(OrbitalEditRules.SNAPSHOT_SLICE);
            if (!OrbitalSnapshot.validSlice(total, offset, bytes.length, ShipDesign.MAX_FLIGHT_LAYOUT_BYTES)) {
                throw new DecoderException("Invalid orbital edit snapshot range");
            }
            return new Slice(header, total, offset, bytes);
        });

        @Override public Type<Slice> type() { return TYPE; }
    }

    static OrbitalEditRules.Cell cell(BlockPos pos) {
        return new OrbitalEditRules.Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        if (!ModList.get().isLoaded("sable")) return;
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Intent.TYPE, Intent.CODEC, (intent, context) -> {
            if (context.player() instanceof ServerPlayer player && admit(player) && available(player.connection)) {
                SableOrbitalEdits.accept(player, intent);
            }
        });
        registrar.playToServer(Query.TYPE, Query.CODEC, (query, context) -> {
            if (context.player() instanceof ServerPlayer player && admit(player) && available(player.connection)
                    && player.serverLevel().getEntity(query.ship) instanceof AssembledShipEntity ship) {
                snapshot(player, ship, query.node);
            }
        });
        registrar.playToClient(Pending.TYPE, Pending.CODEC, (pending, context) -> OrbitalEditClient.pending(pending));
        registrar.playToClient(Delta.TYPE, Delta.CODEC, (delta, context) -> receive(context.player().level(), delta));
        registrar.playToClient(Slice.TYPE, Slice.CODEC, (slice, context) -> receive(context.player().level(), slice));
    }

    public static boolean available(ICommonPacketListener listener) {
        return NetworkRegistry.hasChannel(listener, Intent.TYPE.id()) && NetworkRegistry.hasChannel(listener, Delta.TYPE.id())
                && NetworkRegistry.hasChannel(listener, Query.TYPE.id()) && NetworkRegistry.hasChannel(listener, Slice.TYPE.id())
                && NetworkRegistry.hasChannel(listener, Pending.TYPE.id());
    }

    public static long versionAt(AssembledShipEntity ship, BlockPos local) {
        int index = nodeAt(ship.design(), local);
        return index < 0 ? -1 : ship.editVersion(index);
    }

    static int nodeAt(ShipDesign design, BlockPos local) {
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            if (node.hull() != null && node.hull().contains(local.subtract(node.hullOrigin()))) return i;
        }
        return -1;
    }

    private static byte[] encode(RegistryAccess registries, ShipDesign.Node node) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
        try {
            NODE.encode(buf, node);
            if (buf.readableBytes() > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) throw new IllegalArgumentException("Node too large");
            var bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return bytes;
        } finally {
            buf.release();
        }
    }

    private static int checksum(AssembledShipEntity ship, ShipDesign.Node node) {
        return OrbitalSnapshot.checksum(encode(ship.registryAccess(), node));
    }

    static @Nullable Delta prepare(AssembledShipEntity ship, ShipFlightState updated, int node, Map<BlockPos, BlockState> changes) {
        // A tank edit can also clamp a different node's reserve. A snapshot of just this hull
        // could then miss that change if a later edit has already restored the tank.
        if (changedOtherPlans(ship.design(), updated.layout(), node)) return null;
        var before = ship.design().nodes().get(node);
        var after = updated.layout().nodes().get(node);
        long baseline = ship.editVersion(node);
        var header = Header.of(ship, updated, node, baseline + 1, checksum(ship, after));
        return new Delta(header, baseline, checksum(ship, before), changes);
    }

    static void pending(ServerPlayer player, Pending message) {
        try {
            PacketDistributor.sendToPlayer(player, message);
        } catch (RuntimeException error) {
            LogUtils.getLogger().warn("Could not send edit preview to {}", player.getUUID(), error);
        }
    }

    static boolean changedOtherPlans(ShipDesign before, ShipDesign after, int node) {
        for (int i = 0; i < before.nodes().size(); i++) {
            if (i != node && !before.nodes().get(i).recovery().equals(after.nodes().get(i).recovery())) return true;
        }
        return false;
    }

    static void broadcast(AssembledShipEntity ship, @Nullable Delta delta) {
        // Payment and the plot have already committed. A broken connection cannot invalidate the edit
        // or prevent other observers from receiving it.
        for (var player : ship.observers()) {
            try {
                if (delta != null && available(player.connection)) PacketDistributor.sendToPlayer(player, delta);
                else ship.resendBlueprint(player);
            } catch (RuntimeException error) {
                LogUtils.getLogger().warn("Could not send orbital edit to {}", player.getUUID(), error);
            }
        }
    }

    // Snapshots are ordered and complete on the play channel. Queue distinct requests instead of losing
    // recovery for a second node when two edits are missed in the same tick.
    private static final class Requests {
        final LinkedHashSet<Query> nodes = new LinkedHashSet<>();
        int cooldown;
        int received;
    }

    private static boolean admit(ServerPlayer player) {
        var requests = REQUESTS.computeIfAbsent(player, ignored -> new Requests());
        return ++requests.received <= OrbitalEditRules.MAX_CHANGES;
    }

    static void snapshot(ServerPlayer player, AssembledShipEntity ship, int node) {
        if (!ship.observers().contains(player) || ship.design() == null || node < 0 || node >= ship.design().nodes().size()
                || ship.design().nodes().get(node).hull() == null) return;
        var requests = REQUESTS.computeIfAbsent(player, ignored -> new Requests());
        if (requests.nodes.size() < ShipDesign.MAX_MERGED_HULL_NODES) requests.nodes.add(new Query(ship.getUUID(), node));
    }

    static void sendSnapshots() {
        REQUESTS.entrySet().removeIf(entry -> {
            var player = entry.getKey();
            var requests = entry.getValue();
            if (player.hasDisconnected()) return true;
            requests.received = 0;
            if (requests.cooldown > 0) {
                requests.cooldown--;
                return false;
            }
            if (requests.nodes.isEmpty()) return true;
            var query = requests.nodes.removeFirst();
            if (player.serverLevel().getEntity(query.ship) instanceof AssembledShipEntity ship
                    && ship.observers().contains(player) && ship.design() != null && query.node < ship.design().nodes().size()
                    && ship.design().nodes().get(query.node).hull() != null && ship.activeFlight() != null) {
                try {
                    int bytes = sendSnapshot(player, ship, query.node, ship.activeFlight().editState());
                    requests.cooldown = Math.ceilDiv(bytes, 256 * 1024);
                } catch (RuntimeException error) {
                    LogUtils.getLogger().warn("Could not send ship snapshot to {}", player.getUUID(), error);
                }
            }
            return false;
        });
    }

    private static int sendSnapshot(ServerPlayer player, AssembledShipEntity ship, int node, ShipFlightState state) {
        var data = encode(ship.registryAccess(), ship.design().nodes().get(node));
        var h = Header.of(ship, state, node, ship.editVersion(node), OrbitalSnapshot.checksum(data));
        for (int offset = 0; offset < data.length; offset += OrbitalEditRules.SNAPSHOT_SLICE) {
            var slice = Arrays.copyOfRange(data, offset, Math.min(data.length, offset + OrbitalEditRules.SNAPSHOT_SLICE));
            PacketDistributor.sendToPlayer(player, new Slice(h, data.length, offset, slice));
        }
        return data.length;
    }

    private static void receive(Level level, Delta delta) {
        var h = delta.header;
        var ship = h.find(level);
        if (ship == null || ship.editVersion(h.node) > h.version) return;
        var design = ship.design();
        try {
            if (ship.editVersion(h.node) == delta.baseline && checksum(ship, design.nodes().get(h.node)) == delta.previous) {
                var layout = AssemblyHullEditor.editFlightNode(design, h.node, delta.changes);
                if (layout != null && h.matches(layout.nodes().get(h.node)) && checksum(ship, layout.nodes().get(h.node)) == h.checksum) {
                    h.apply(ship, layout);
                    return;
                }
            }
        } catch (RuntimeException error) {
            LogUtils.getLogger().warn("Could not apply orbital edit for {} node {}", h.ship, h.node, error);
        }
        PacketDistributor.sendToServer(new Query(h.ship, h.node));
    }

    private record Incoming(Header header, OrbitalSnapshot stream) {}

    private static void receive(Level level, Slice slice) {
        var h = slice.header;
        var ship = h.find(level);
        if (ship == null || ship.editVersion(h.node) > h.version) return;
        if (slice.offset == 0) INCOMING.put(ship, new Incoming(h, new OrbitalSnapshot(slice.total, h.checksum)));
        var incoming = INCOMING.get(ship);
        if (incoming == null || !incoming.header.equals(h)) return;
        try {
            var bytes = incoming.stream.append(slice.total, slice.offset, h.checksum, slice.bytes);
            if (bytes == null) return;
            INCOMING.remove(ship);
            var buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), ship.registryAccess(), ConnectionType.NEOFORGE);
            try {
                var node = NODE.decode(buf);
                var design = ship.design();
                var layout = design.replaceHull(h.node, node);
                if (buf.isReadable() || !h.matches(node) || !node.pose().equals(design.nodes().get(h.node).pose())
                        || !layout.isValidLayout()) throw new IllegalArgumentException("Invalid orbital edit node");
                h.apply(ship, layout);
            } finally {
                buf.release();
            }
        } catch (RuntimeException error) {
            INCOMING.remove(ship);
            LogUtils.getLogger().warn("Discarding invalid orbital snapshot for {} node {}", h.ship, h.node, error);
        }
    }
}
