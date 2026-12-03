package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortKey;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortPair;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;

public record ShipFlightModeSelect(int shipId, Category category, String modeId, @Nullable UUID target,
                                   @Nullable PortPair ports) implements CustomPacketPayload {
    public enum Category { ATTITUDE, THROTTLE }

    private static final Type<ShipFlightModeSelect> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "flight_mode_select"));
    static final StreamCodec<FriendlyByteBuf, ShipFlightModeSelect> CODEC = StreamCodec.of(
            (buf, selection) -> selection.write(buf), ShipFlightModeSelect::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(shipId);
        buf.writeEnum(category);
        buf.writeUtf(modeId, 32);
        var mode = category == Category.ATTITUDE ? attitudeMode(modeId) : null;
        if (mode != null && mode.needsTarget()) {
            buf.writeNullable(target, (out, id) -> out.writeUUID(id));
            buf.writeNullable(ports, (out, pair) -> {
                out.writeVarInt(pair.own().node());
                out.writeVarInt(pair.own().marker());
                out.writeVarInt(pair.target().node());
                out.writeVarInt(pair.target().marker());
            });
        }
    }

    private static ShipFlightModeSelect read(FriendlyByteBuf buf) {
        int shipId = buf.readVarInt();
        var category = buf.readEnum(Category.class);
        String id = buf.readUtf(32);
        var mode = category == Category.ATTITUDE ? attitudeMode(id) : null;
        if (mode != null && mode.needsTarget()) {
            return new ShipFlightModeSelect(shipId, category, id, buf.readNullable(in -> in.readUUID()),
                    buf.readNullable(in -> new PortPair(new PortKey(in.readVarInt(), in.readVarInt()),
                            new PortKey(in.readVarInt(), in.readVarInt()))));
        }
        return new ShipFlightModeSelect(shipId, category, id, null, null);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (selection, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && player.getVehicle() instanceof AssembledShipEntity ship && ship.getId() == selection.shipId) {
                ship.acceptFlightMode(player, selection);
            }
        });
    }

    @Nullable
    AttitudeMode attitudeMode() {
        return attitudeMode(modeId);
    }

    @Nullable
    private static AttitudeMode attitudeMode(String id) {
        for (var mode : AttitudeMode.values()) {
            if (mode.id().equals(id)) {
                return mode;
            }
        }
        return null;
    }

    @Nullable
    ThrottleMode throttleMode() {
        for (var mode : ThrottleMode.values()) {
            if (mode.id().equals(modeId)) {
                return mode;
            }
        }
        return null;
    }

    @Override
    public Type<ShipFlightModeSelect> type() {
        return TYPE;
    }
}
