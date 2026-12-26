package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Status;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.Telemetry;
import java.util.List;
import org.joml.Quaterniondc;
import net.minecraft.server.level.ServerPlayer;

public final class ComputerFlight {
    private ComputerFlight() {}

    public static void hold(AssembledShipEntity ship, Quaterniondc target) {
        var controls = ship.flightControls();
        controls.useComputerAttitude();
        controls.setAttitudeMode(AttitudeMode.HOLD, target);
    }

    public static void align(AssembledShipEntity ship, ServerPlayer pilot, AssembledShipEntity target, ShipDocking.PortPair pair) {
        var request = new ShipFlightModeSelect(ship.getId(), ShipFlightModeSelect.Category.ATTITUDE,
                AttitudeMode.ALIGN_DOCKING_PORT.id(), target.getUUID(), pair);
        ship.activeFlight().selectFlightMode(pilot, request);
        if (ship.flightControl().telemetry().attitudeMode() != AttitudeMode.ALIGN_DOCKING_PORT) {
            throw new IllegalStateException("Docking mode rejected");
        }
    }

    public static double burn(ComputerControl.Burn program, double now, double angle, double acceleration,
            double ceiling, double impulse) {
        double ignite = Math.toRadians(ShipServerConfig.MANEUVER_IGNITION_DEGREES.get());
        double burn = Math.max(ignite, Math.toRadians(ShipServerConfig.MANEUVER_BURN_DEGREES.get()));
        return program.step(now, angle, acceleration, ceiling, impulse, ignite, burn);
    }

    public static boolean ready(AssembledShipEntity ship, Telemetry status) {
        var flight = ship.flightControl();
        var design = ship.design();
        int next = status.stage() + 1;
        if (next >= design.stageCount() || next <= 0) return false;
        boolean hasChute = design.nodes().stream().anyMatch(n -> n.parachuteStage() == next);
        if (hasChute) return false;
        var segments = flight.fuelStatus().segments();
        var engines = flight.engineReading().engines();
        boolean later = engines.stream().anyMatch(e -> e.stage() >= next && e.status() == Status.WAITING
                && e.setting().enabled() && e.setting().limit() > 0 && fueled(segments, e.node()));
        int detached = 0;
        int spent = 0;
        for (var segment : segments) {
            if (segment.separationStage() != next) continue;
            detached++;
            if (segment.fuel() <= 0 && engines.stream().anyMatch(e -> segment.nodes().contains(e.node()))) spent++;
        }
        return ComputerControl.canSeparate(hasChute, later, status.thrust() > 0 || status.availableThrust() > 0,
                status.throttle(), detached, spent);
    }

    private static boolean fueled(List<FuelTransfer.Segment> segments, int node) {
        return segments.stream().anyMatch(s -> s.nodes().contains(node) && s.fuel() > 0);
    }
}
