package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import net.minecraft.server.level.ServerPlayer;

/** Optional passenger devices share the ordinary bus after remote control. */
public record SeatPower(double watts, DoubleConsumer accept) {
    public static final SeatPower NONE = new SeatPower(0, joules -> {});
    private static Device device = (passenger, seconds) -> NONE;

    @FunctionalInterface
    public interface Device {
        SeatPower demand(ServerPlayer passenger, double seconds);
    }

    public static void register(Device provider) {
        device = provider;
    }

    static SeatPower forPassengers(AssembledShipEntity ship, double seconds) {
        if (!ship.isVehicle()) return NONE;
        var devices = new ArrayList<SeatPower>();
        for (var passenger : ship.getPassengers()) {
            if (passenger instanceof ServerPlayer player && !ship.isProbePilot(player)) {
                var request = device.demand(player, seconds);
                if (request.watts > 0) devices.add(request);
            }
        }
        return combine(devices);
    }

    static SeatPower combine(List<SeatPower> devices) {
        if (devices.isEmpty()) return NONE;
        if (devices.size() == 1) return devices.getFirst();
        double total = devices.stream().mapToDouble(SeatPower::watts).sum();
        return new SeatPower(total, joules -> devices.forEach(load -> load.supply(joules / total)));
    }

    void supply(double poweredSeconds) {
        if (watts > 0 && poweredSeconds > 0) accept.accept(watts * poweredSeconds);
    }
}
