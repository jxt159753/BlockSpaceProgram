package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class JointNetworking {
    private static final Logger LOGGER = LogUtils.getLogger();

    private JointNetworking() {}

    public enum Action { TARGET, SPEED, SPIN, STOP, PRESET, RESET_ALL, TOGGLE_GROUP }

    public record Command(int shipId, Action action, int number, double value) implements CustomPacketPayload {
        static final Type<Command> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "joint_command"));
        static final StreamCodec<FriendlyByteBuf, Command> CODEC = StreamCodec.of(
                (buf, c) -> buf.writeVarInt(c.shipId).writeEnum(c.action).writeVarInt(c.number).writeDouble(c.value),
                buf -> new Command(buf.readVarInt(), buf.readEnum(Action.class), buf.readVarInt(), buf.readDouble()));
        @Override public Type<Command> type() { return TYPE; }
    }

    public record Settings(int container, int revision, int number, double target, double speed,
                           int group, double rpm) implements CustomPacketPayload {
        static final Type<Settings> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "joint_settings"));
        static final StreamCodec<FriendlyByteBuf, Settings> CODEC = StreamCodec.of((buf, s) -> {
            buf.writeVarInt(s.container).writeVarInt(s.revision).writeVarInt(s.number);
            buf.writeDouble(s.target);
            buf.writeDouble(s.speed);
            buf.writeVarInt(s.group).writeDouble(s.rpm);
        }, buf -> new Settings(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readDouble(),
                buf.readDouble(), buf.readVarInt(), buf.readDouble()));
        @Override public Type<Settings> type() { return TYPE; }
    }

    record Update(int shipId, boolean replace, List<ShipJoints.Reading> changes) implements CustomPacketPayload {
        static final Type<Update> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "joint_update"));
        static final StreamCodec<FriendlyByteBuf, Update> CODEC = StreamCodec.of((buf, update) -> {
            buf.writeVarInt(update.shipId);
            buf.writeBoolean(update.replace);
            buf.writeVarInt(update.changes.size());
            for (var r : update.changes) {
                buf.writeVarInt(r.number());
                buf.writeDouble(r.position()).writeDouble(r.target()).writeDouble(r.speed()).writeDouble(r.rpm());
                buf.writeBoolean(r.moving()).writeBoolean(r.locked());
            }
        }, buf -> {
            int ship = buf.readVarInt();
            boolean replace = buf.readBoolean();
            int size = buf.readVarInt();
            if (size < 0 || size > ShipDesign.MAX_MERGED_NODES) throw new DecoderException("Invalid joint count");
            var entries = new ArrayList<ShipJoints.Reading>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new ShipJoints.Reading(buf.readVarInt(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readBoolean()));
            }
            return new Update(ship, replace, List.copyOf(entries));
        });
        @Override public Type<Update> type() { return TYPE; }
    }

    public static boolean available(ICommonPacketListener listener) {
        return NetworkRegistry.hasChannel(listener, Command.TYPE.id()) && NetworkRegistry.hasChannel(listener, Update.TYPE.id());
    }

    public static boolean canEdit(ICommonPacketListener listener) {
        return NetworkRegistry.hasChannel(listener, Settings.TYPE.id());
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Command.TYPE, Command.CODEC, (command, context) -> {
            if (context.player() instanceof ServerPlayer player && !handle(player, command)) {
                LOGGER.debug("Ignored joint command from {} for ship {}", player.getUUID(), command.shipId);
            }
        });
        registrar.playToServer(Settings.TYPE, Settings.CODEC, (settings, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof AssemblyMenu menu
                    && menu.containerId == settings.container) menu.editJoint(player, settings);
        });
        registrar.playToClient(Update.TYPE, Update.CODEC, (update, context) -> {
            if (context.player().level().getEntity(update.shipId) instanceof AssembledShipEntity ship) {
                ship.updateJoints(update);
            }
        });
    }

    private static boolean handle(ServerPlayer player, Command command) {
        if (!player.isAlive() || player.isSpectator() || !Double.isFinite(command.value)
                || !(player.getVehicle() instanceof AssembledShipEntity ship) || ship.getId() != command.shipId) return false;
        var flight = ship.activeFlight();
        if (flight == null || flight.isWrenchCarried() || flight.isDebris() || !ship.canSelectFlightMode(player, flight)) {
            return false;
        }
        int number = command.number;
        return switch (command.action) {
            case TARGET -> flight.commandJoint(number, "target", command.value);
            case SPEED -> flight.commandJoint(number, "speed", command.value);
            case SPIN -> flight.commandJoint(number, "spin", command.value);
            case STOP -> flight.commandJoint(number, "stop", 0);
            case PRESET -> {
                var links = flight.jointConnections();
                yield number > 0 && number <= links.size()
                        && flight.commandJoint(number, "target", links.get(number - 1).joint().target());
            }
            case RESET_ALL -> {
                boolean accepted = false;
                for (var entry : flight.jointConnections()) accepted |= flight.commandJoint(entry.number(), "target", 0);
                yield accepted;
            }
            case TOGGLE_GROUP -> flight.setJointGroup(number, null);
        };
    }

    static Update changes(int ship, List<ShipJoints.Reading> previous, List<ShipJoints.Reading> current) {
        if (current.size() != previous.size()) return new Update(ship, true, current);
        var changed = new ArrayList<ShipJoints.Reading>();
        for (int i = 0; i < current.size(); i++) {
            if (!current.get(i).equals(previous.get(i))) changed.add(current.get(i));
        }
        return new Update(ship, false, List.copyOf(changed));
    }

    static void send(ServerPlayer player, Update update) {
        if (NetworkRegistry.hasChannel(player.connection, Update.TYPE.id())) PacketDistributor.sendToPlayer(player, update);
    }
}
