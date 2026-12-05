package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ParachuteDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.ParachuteDeployment.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.LandingLegStatus;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.assembly.SolarPanelDeployment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;

record FlightInstrumentSnapshot(ShipAttitudeHud.TrackingFrame tracking, boolean orbital, double altitude,
                                @Nullable OrbitalMapShip.Apsides apsides, Resources resources, Status status,
                                @Nullable Pilot pilot, @Nullable ClientRendezvous.HudReading rendezvous,
                                @Nullable FlightStagingReadouts staging) {
    static FlightInstrumentSnapshot capture(AssembledShipEntity ship, ClientLevel level, boolean isPilot, float partialTick) {
        var tracking = ShipAttitudeHud.trackingFrame(level, ship, partialTick);
        var design = ship.design();
        var staging = FlightStagingReadouts.capture(ship, level);
        double fuel = staging != null && Double.isFinite(staging.fuelFraction()) ? staging.fuelFraction()
                : design == null ? Double.NaN : FlightInstrumentReadouts.fraction(ship.fuel(), design.fuelCapacity());
        var resources = new Resources(ship.throttle() / 100.0, fuel,
                design == null ? Double.NaN : FlightInstrumentReadouts.fraction(ship.electric(), design.electricCapacity(ship.damagedParts())),
                ship.netPower());
        var panels = design == null ? null : SableSolarPanelRenderer.visuals(ship, design, partialTick);
        var status = new Status(ship.throttleMode(), ship.enginesOn(), ship.rcsEnabled(), ship.activeStage(),
                ship.reentryHeatRatio(), ship.damagedPartCount(), SableLandingLegRenderer.status(ship, design),
                Parachutes.from(ship.parachuteStates()),
                panels == null ? null : panels.status(ship.damagedParts(), SableSolarPanelRenderer.time()),
                !ship.brokenSolarPanels().isEmpty(), engineCount(ship, design));
        var pilot = isPilot ? pilot(ship, partialTick) : null;
        var rendezvous = ClientRendezvous.hudReading(ship, partialTick);
        boolean orbital = level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE);
        return new FlightInstrumentSnapshot(tracking, orbital, altitude(ship, level, orbital, partialTick),
                apsides(ship), resources, status, pilot, rendezvous, staging);
    }

    FlightInstrumentSnapshot withMotion(ShipAttitudeHud.TrackingFrame frame, boolean inOrbit, double altitude,
            Quaterniondc orientation) {
        var movingPilot = pilot == null ? null : new Pilot(pilot.mode(), pilot.reference(), orientation,
                pilot.maneuver() == null ? null : pilot.maneuver().withOrientation(orientation));
        return new FlightInstrumentSnapshot(frame, inOrbit, altitude, apsides, resources, status, movingPilot, rendezvous, staging);
    }

    private static Pilot pilot(AssembledShipEntity ship, float partialTick) {
        var orientation = SableShipCamera.pilotOrientation(ship, partialTick);
        int node = ship.controlReference();
        var reference = node < 0 ? null : ShipPanelScreen.nodeName(ship.design(), node);
        return new Pilot(ship.attitudeMode(), reference, orientation, ClientManeuver.hudReading(ship, partialTick, orientation));
    }

    static double altitude(AssembledShipEntity ship, ClientLevel level, boolean orbital, float partialTick) {
        if (orbital) {
            var orbit = OrbitalRegionClient.flightOrbit(level, ship.getUUID());
            return orbit == null ? Double.NaN : orbit.altitude();
        }
        var live = ClientOrbitalState.liveShip();
        var sample = live == null ? null : live.sample();
        if (sample != null && sample.ship().equals(ship.getUUID())
                && sample.center().equals(level.dimension().location())) {
            // The trajectory was sampled at the center of mass, before camera interpolation.
            var system = ClientOrbitalState.system();
            double radius = system.body(sample.center()).radius();
            var center = system.bodyState(sample.center(), sample.seconds()).position();
            return sample.state().position().distanceTo(center) - radius;
        }
        var center = SableShipCamera.shipCenter(ship, partialTick);
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        return center == null ? Double.NaN : center.y - (planet == null ? 0 : planet.seaLevel());
    }

    private static @Nullable OrbitalMapShip.Apsides apsides(AssembledShipEntity ship) {
        var live = ClientOrbitalState.liveShip();
        return live == null || !live.sample().ship().equals(ship.getUUID()) ? null
                : live.apsides(ClientOrbitalState.system().body(live.center()).radius());
    }

    private static @Nullable String engineCount(AssembledShipEntity ship, @Nullable ShipDesign design) {
        if (design == null) {
            return null;
        }
        var ignited = ship.ignitedNodes();
        ignited.andNot(ship.damagedParts());
        var settings = ship.engineSettings();
        int enabled = 0;
        int total = 0;
        for (int node = ignited.nextSetBit(0); node >= 0 && node < design.nodes().size(); node = ignited.nextSetBit(node + 1)) {
            int count = design.nodes().get(node).engines().size();
            total += count;
            for (int engine = 0; engine < count; engine++) {
                if (settings.get(node, engine).enabled()) {
                    enabled++;
                }
            }
        }
        return enabled < total ? enabled + "/" + total : null;
    }

    record Resources(double throttle, double fuel, double electric, double netPower) {}

    record Status(ThrottleMode throttleMode, boolean engines, boolean rcs, int stage, float heat, int damaged,
                  @Nullable LandingLegStatus legs, @Nullable Parachutes parachutes,
                  @Nullable SolarPanelDeployment.Status solarPanels, boolean brokenSolarPanels, @Nullable String engineCount) {}

    record Pilot(AttitudeMode mode, @Nullable Component reference, @Nullable Quaterniondc orientation,
                 @Nullable ClientManeuver.HudReading maneuver) {}

    record Parachutes(Phase fastest, boolean mixed) {
        static @Nullable Parachutes from(byte[] states) {
            if (states.length == 0) {
                return null;
            }
            Phase first = ParachuteDeployment.phase(states[0]);
            Phase fastest = first;
            boolean mixed = false;
            for (int i = 1; i < states.length; i++) {
                Phase phase = ParachuteDeployment.phase(states[i]);
                mixed |= phase != first;
                if (phase.ordinal() > fastest.ordinal()) {
                    fastest = phase;
                }
            }
            return new Parachutes(fastest, mixed);
        }
    }
}
