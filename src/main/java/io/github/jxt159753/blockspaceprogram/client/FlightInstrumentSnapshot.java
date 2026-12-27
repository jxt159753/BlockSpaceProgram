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
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.orbit.ApsisTimes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

record FlightInstrumentSnapshot(ShipAttitudeHud.TrackingFrame tracking, Navigation navigation, Resources resources, Status status,
                                @Nullable Pilot pilot, @Nullable ClientRendezvous.HudReading rendezvous,
                                @Nullable FlightStagingReadouts staging, @Nullable Landing landing) {
    static FlightInstrumentSnapshot capture(AssembledShipEntity ship, ClientLevel level, boolean isPilot, float partialTick) {
        var tracking = ShipAttitudeHud.trackingFrame(level, ship, partialTick);
        var design = ship.design();
        var staging = FlightStagingReadouts.capture(ship, level);
        double fuel = staging != null && Double.isFinite(staging.fuelFraction()) ? staging.fuelFraction()
                : design == null ? Double.NaN : FlightInstrumentReadouts.fraction(ship.fuel(), design.fuelCapacity());
        var resources = new Resources(ship.throttle() / 100.0, fuel, ship.fuel(),
                design == null ? Double.NaN : FlightInstrumentReadouts.fraction(ship.electric(), design.electricCapacity(ship.damagedParts())),
                ship.netPower(), ship.onLaunchPad() && design != null
                        ? new Pad(design.fuelCapacity(ship.damagedParts()), ship.fuelingRate()) : null);
        var panels = design == null ? null : SableSolarPanelRenderer.visuals(ship, design, partialTick);
        var status = new Status(ship.throttleMode(), ship.enginesOn(), ship.rcsEnabled(), ship.activeStage(),
                ship.reentryHeatRatio(), ship.damagedPartCount(), SableLandingLegRenderer.status(ship, design),
                Parachutes.from(ship.parachuteStates()),
                panels == null ? null : panels.status(ship.damagedParts(), SableSolarPanelRenderer.time()),
                !ship.brokenSolarPanels().isEmpty(), engineCount(ship, design));
        var rendezvous = ClientRendezvous.hudReading(ship, partialTick);
        var pilot = isPilot ? pilot(ship, rendezvous == null ? null : rendezvous.target(), partialTick) : null;
        boolean orbital = level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE);
        boolean celestialSurface = !orbital && (PlanetFlightProperties.clientIn(level.dimension().location()) != null
                || ClientOrbitalState.system().bodyInDimension(level.dimension().location()) != null);
        var navigation = new Navigation(orbital, altitude(ship, level, orbital, partialTick),
                celestialSurface ? tracking.horizontalSpeed() : Double.NaN,
                celestialSurface ? SableShipCamera.heightAboveGround(level, ship, partialTick) : Double.NaN,
                FlightAcceleration.read(ship), ship.relativeAirDensity() > 0 ? ship.dynamicPressure() / 1000.0 : Double.NaN,
                orbitReadings(ship, partialTick));
        return new FlightInstrumentSnapshot(tracking, navigation, resources, status, pilot, rendezvous, staging,
                landing(ship, level, navigation, tracking.verticalSpeed(), staging));
    }

    FlightInstrumentSnapshot withMotion(ShipAttitudeHud.TrackingFrame frame, boolean inOrbit, double altitude,
            Quaterniondc orientation) {
        var movingPilot = pilot == null ? null : new Pilot(pilot.mode(), pilot.reference(), orientation, pilot.dockingDirection(),
                pilot.maneuver() == null ? null : pilot.maneuver().withOrientation(orientation));
        var motion = new Navigation(inOrbit, altitude, inOrbit ? Double.NaN : frame.horizontalSpeed(), Double.NaN,
                navigation.acceleration(), inOrbit ? Double.NaN : navigation.dynamicPressure(), navigation.orbit());
        return new FlightInstrumentSnapshot(frame, motion, resources, status, movingPilot, rendezvous, staging, null);
    }

    private static @Nullable Landing landing(AssembledShipEntity ship, ClientLevel level, Navigation navigation,
            double vertical, @Nullable FlightStagingReadouts staging) {
        if (navigation.orbital() || !(vertical < 0) || !(navigation.heightAboveGround() <= 10_000)) return null;
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        if (planet == null) return null;
        double gravity = planet.gravityAt(planet.seaLevel() + navigation.altitude());
        double ratio = Double.NaN;
        if (!ship.enginesOn() || ship.activeStage() < 0) {
            ratio = 0;
        } else if (staging != null && !staging.stages().isEmpty()) {
            var available = staging.stages().getFirst().performance();
            if (available != null) ratio = available.thrustToWeight(gravity);
        }
        double height = FlightInstrumentReadouts.ignitionHeight(vertical, ratio, gravity);
        var report = ship.landingReport();
        var offset = report == null || report.target() == null ? null
                : WorldWrapping.in(level).delta(report.impact(), report.target());
        return new Landing(offset, report == null ? Double.NaN : report.remaining(level.getGameTime()),
                report != null && report.estimated(), height, navigation.heightAboveGround() < height);
    }

    record Landing(@Nullable Vec3 offset, double seconds, boolean estimated, double height, boolean warning) {
        int rows() {
            return 1 + (offset == null ? 0 : 1) + (Double.isFinite(seconds) ? 1 : 0);
        }
    }

    private static Pilot pilot(AssembledShipEntity ship, @Nullable ClientRendezvous.Reading target, float partialTick) {
        var orientation = SableShipCamera.pilotOrientation(ship, partialTick);
        int node = ship.controlReference();
        var reference = node < 0 ? null : ShipPanelScreen.nodeName(ship.design(), node);
        var mode = ship.attitudeMode();
        Vec3 dockingDirection = null;
        if (mode == AttitudeMode.ALIGN_DOCKING_PORT && target != null && target.docking() != null) {
            var nose = target.docking().ownHeading().mul(ship.pilotToShipRotation(), new Quaterniond()).transformPositiveY(new Vector3d());
            dockingDirection = new Vec3(nose.x, nose.y, nose.z);
        }
        return new Pilot(mode, reference, orientation, dockingDirection, ClientManeuver.hudReading(ship, partialTick, orientation));
    }

    static double altitude(AssembledShipEntity ship, ClientLevel level, boolean orbital, float partialTick) {
        if (orbital) {
            var orbit = OrbitalRegionClient.flightOrbit(level, ship.getUUID());
            return orbit == null ? Double.NaN : orbit.altitude();
        }
        var live = liveShip(ship);
        var sample = live == null ? null : live.sample();
        var system = ClientOrbitalState.system();
        var body = system.bodyInDimension(level.dimension().location());
        if (sample != null && body != null && sample.center().equals(body.id())) {
            // The trajectory was sampled at the center of mass, before camera interpolation.
            var center = system.bodyState(sample.center(), sample.seconds()).position();
            return sample.state().position().distanceTo(center) - body.radius();
        }
        var center = SableShipCamera.shipCenter(ship, partialTick);
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        return center == null ? Double.NaN : center.y - (planet == null ? 0 : planet.seaLevel());
    }

    static @Nullable OrbitalMapShip liveShip(AssembledShipEntity ship) {
        var live = ClientOrbitalState.liveShip();
        return live != null && live.sample() != null && live.sample().ship().equals(ship.getUUID()) ? live : null;
    }

    private static @Nullable OrbitReadings orbitReadings(AssembledShipEntity ship, float partialTick) {
        var live = liveShip(ship);
        var orbit = live == null ? null : live.orbit();
        if (orbit == null) {
            return null;
        }
        var body = ClientOrbitalState.system().body(orbit.center());
        var elements = orbit.elements();
        double mu = body.gravitationalParameter();
        double now = Math.max(live.sample().seconds(), ClientOrbitalState.orbitSeconds(partialTick));
        return new OrbitReadings(elements.apoapsis() - body.radius(), elements.periapsis() - body.radius(), ApsisTimes.from(elements, mu, now),
                elements.inclination(), elements.period(mu));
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

    record Pad(double capacity, float rate) {}

    record Resources(double throttle, double fuel, double totalFuel, double electric, double netPower, @Nullable Pad pad) {}

    record Navigation(boolean orbital, double altitude, double horizontalSpeed, double heightAboveGround,
                      double acceleration, double dynamicPressure, @Nullable OrbitReadings orbit) {}

    record OrbitReadings(double apoapsis, double periapsis, ApsisTimes times, double inclination, double period) {}

    record Status(ThrottleMode throttleMode, boolean engines, boolean rcs, int stage, float heat, int damaged,
                  @Nullable LandingLegStatus legs, @Nullable Parachutes parachutes,
                  @Nullable SolarPanelDeployment.Status solarPanels, boolean brokenSolarPanels, @Nullable String engineCount) {}

    record Pilot(AttitudeMode mode, @Nullable Component reference, @Nullable Quaterniondc orientation, @Nullable Vec3 dockingDirection,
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
