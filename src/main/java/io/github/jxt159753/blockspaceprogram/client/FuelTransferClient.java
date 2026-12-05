package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransfer;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public final class FuelTransferClient {
    private static final long REQUEST_INTERVAL_MS = 1_000;
    private static @Nullable ClientPacketListener connection;
    private static long nextRequest;
    private static @Nullable Reading latest;

    private FuelTransferClient() {}

    public static void receive(FuelTransferNetworking.Snapshot snapshot) {
        var game = Minecraft.getInstance();
        if (game.player != null && game.player.getVehicle() instanceof AssembledShipEntity ship
                && ship.getId() == snapshot.shipId() && ship.design() != null) {
            latest = new Reading(ship, ship.design(), snapshot.reading());
        }
        ClientManeuver.receiveFuel(snapshot);
        var current = game.screen;
        if (current instanceof FuelTransferScreen screen && screen.ship.getId() == snapshot.shipId() && screen.hasCurrentDesign()) {
            screen.update(snapshot.reading());
        } else if (current instanceof OrbitalMapScreen screen) {
            screen.receiveFuel(snapshot);
        }
    }

    static @Nullable FuelTransfer.Reading reading(AssembledShipEntity ship) {
        var sample = latest;
        if (sample == null) {
            return null;
        }
        boolean sameLayout = sample.ship() == ship && sample.design() == ship.design();
        boolean transferred = sample.ship().level() != ship.level() && sample.ship().getUUID().equals(ship.getUUID())
                && sample.design().equals(ship.design());
        if (sameLayout || transferred) {
            return sample.fuel();
        }
        return null;
    }

    static void requestReading(AssembledShipEntity ship) {
        var game = Minecraft.getInstance();
        var listener = game.getConnection();
        if (listener == null || game.isPaused() || game.player == null || !game.player.isAlive()
                || game.player.isSpectator() || game.player.getVehicle() != ship || !FuelTransferNetworking.available(listener)) {
            return;
        }
        long now = Util.getMillis();
        if (listener == connection && now < nextRequest) {
            return;
        }
        connection = listener;
        nextRequest = now + REQUEST_INTERVAL_MS;
        PacketDistributor.sendToServer(new FuelTransferNetworking.Request(ship.getId(),
                FuelTransferNetworking.Action.READ, 0, 0, 0));
    }

    static void clearReading() {
        latest = null;
    }

    static void disconnect() {
        clearReading();
        connection = null;
    }

    private record Reading(AssembledShipEntity ship, ShipDesign design, FuelTransfer.Reading fuel) {}
}
