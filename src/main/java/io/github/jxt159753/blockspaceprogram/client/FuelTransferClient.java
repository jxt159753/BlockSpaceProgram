package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

public final class FuelTransferClient {
    private FuelTransferClient() {}

    public static void receive(FuelTransferNetworking.Snapshot snapshot) {
        ClientManeuver.receiveFuel(snapshot);
        var current = Minecraft.getInstance().screen;
        if (current instanceof FuelTransferScreen screen && screen.ship.getId() == snapshot.shipId() && screen.hasCurrentDesign()) {
            screen.update(snapshot.reading());
        } else if (current instanceof OrbitalMapScreen screen) {
            screen.receiveFuel(snapshot);
        }
    }

    static void requestReading(AssembledShipEntity ship) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null && FuelTransferNetworking.available(listener)) {
            PacketDistributor.sendToServer(new FuelTransferNetworking.Request(ship.getId(),
                    FuelTransferNetworking.Action.READ, 0, 0, 0));
        }
    }

}
