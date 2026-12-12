package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record ShipFlightInput(int shipId, int keys) implements CustomPacketPayload {
    public static final int PITCH_UP = 1;
    public static final int PITCH_DOWN = 1 << 1;
    public static final int YAW_LEFT = 1 << 2;
    public static final int YAW_RIGHT = 1 << 3;
    public static final int ROLL_LEFT = 1 << 4;
    public static final int ROLL_RIGHT = 1 << 5;
    public static final int THROTTLE_UP = 1 << 6;
    public static final int THROTTLE_DOWN = 1 << 7;
    public static final int CUTOFF = 1 << 8;
    public static final int STAGE = 1 << 9;
    public static final int TRANSLATE_LEFT = 1 << 12;
    public static final int TRANSLATE_RIGHT = 1 << 13;
    public static final int TRANSLATE_UP = 1 << 14;
    public static final int TRANSLATE_DOWN = 1 << 15;
    public static final int TRANSLATE_FORWARD = 1 << 16;
    public static final int TRANSLATE_BACK = 1 << 17;
    public static final int TOGGLE_RCS = 1 << 18;
    public static final int TOGGLE_LANDING_LEGS = 1 << 19;
    public static final int ALIGN_MANEUVER = 1 << 20;
    public static final int TOGGLE_ENGINES = 1 << 21;
    public static final int THROTTLE_UP_PRESS = 1 << 22;
    public static final int THROTTLE_DOWN_PRESS = 1 << 23;
    public static final int TOGGLE_SOLAR_PANELS = 1 << 24;
    static final int THROTTLE_HELD = THROTTLE_UP | THROTTLE_DOWN;
    static final int THROTTLE_PRESSES = THROTTLE_UP_PRESS | THROTTLE_DOWN_PRESS;
    static final int TRANSLATION_KEYS = TRANSLATE_LEFT | TRANSLATE_RIGHT | TRANSLATE_UP | TRANSLATE_DOWN
            | TRANSLATE_FORWARD | TRANSLATE_BACK;
    private static final int KEY_MASK = PITCH_UP | PITCH_DOWN | YAW_LEFT | YAW_RIGHT | ROLL_LEFT | ROLL_RIGHT
            | THROTTLE_HELD | CUTOFF | STAGE | TRANSLATION_KEYS | TOGGLE_RCS | TOGGLE_LANDING_LEGS | ALIGN_MANEUVER
            | TOGGLE_ENGINES | THROTTLE_PRESSES | TOGGLE_SOLAR_PANELS;
    private static final Type<ShipFlightInput> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "ship_flight_input"));
    private static final StreamCodec<FriendlyByteBuf, ShipFlightInput> CODEC = StreamCodec.of((buf, input) -> {
        buf.writeVarInt(input.shipId);
        buf.writeInt(input.keys);
    }, buf -> new ShipFlightInput(buf.readVarInt(), buf.readInt()));

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (input, context) -> {
            if ((input.keys & ~KEY_MASK) == 0 && context.player() instanceof ServerPlayer player
                    && player.getVehicle() instanceof AssembledShipEntity ship && ship.getId() == input.shipId) {
                ship.acceptFlightInput(player, input.keys);
            }
        });
    }

    static int axis(int keys, int positive, int negative) {
        return Integer.bitCount(keys & positive) - Integer.bitCount(keys & negative);
    }

    static int releaseHeldKeys(int keys) {
        // Keep edge-triggered keys latched to avoid replaying them when packets resume.
        return keys & (STAGE | TOGGLE_RCS | TOGGLE_LANDING_LEGS | ALIGN_MANEUVER | TOGGLE_ENGINES | TOGGLE_SOLAR_PANELS);
    }

    @Override
    public Type<ShipFlightInput> type() {
        return TYPE;
    }
}
