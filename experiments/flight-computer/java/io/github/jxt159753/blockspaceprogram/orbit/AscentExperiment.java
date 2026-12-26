package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ComputerControl;
import io.github.jxt159753.blockspaceprogram.assembly.ComputerFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.Telemetry;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import java.util.Map;
import org.joml.Vector3d;

public final class AscentExperiment {
    private ComputerOrbit orbit;
    private Telemetry status;
    private double heading;
    private String phase = "idle";
    private int readySince = -1;
    private int lastStage = -100;
    private double target;
    private double pressureLimit;
    private double accelerationLimit;
    private double pitch;
    private ComputerControl.Burn burn;
    private Vector3d direction;
    private double initialImpulse;
    private boolean unavailable;

    public ComputerOrbit orbit() {
        return orbit;
    }

    public String phase() {
        return phase;
    }

    public int readySince() {
        return readySince;
    }

    public String burnStatus() {
        return burn == null ? "none" : burn.status();
    }

    public Map<String, Object> telemetry() {
        if (orbit == null) return Map.of();
        return Map.ofEntries(Map.entry("altitude", orbit.altitude()), Map.entry("speed", status.velocity().length()),
                Map.entry("space", orbit.space()), Map.entry("ap", orbit.apoapsis()), Map.entry("stage", status.stage()),
                Map.entry("ready", readySince), Map.entry("last", lastStage), Map.entry("fuel", status.fuel()),
                Map.entry("burn", burnStatus()), Map.entry("unavailable", unavailable),
                Map.entry("timeToAp", phase.equals("coast") ? orbit.timeToApoapsis() : -1));
    }

    public void set(String next, double pitch, double target, double pressureLimit, double accelerationLimit) {
        this.phase = next;
        this.pitch = pitch;
        this.target = target;
        this.pressureLimit = pressureLimit;
        this.accelerationLimit = accelerationLimit;
    }

    public boolean stage(AssembledShipEntity ship, int tick) {
        if (readySince < 0 || tick - readySince < 10 || tick - lastStage < 20 || !ship.flightControl().requestStage()) {
            return false;
        }
        readySince = -1;
        lastStage = tick;
        return true;
    }

    public void step(AssembledShipEntity ship, int tick, double impulse, boolean manual) {
        var flight = ship.flightControl();
        status = flight.telemetry();
        orbit = ComputerOrbit.read(ship, status);
        if (manual) return;
        if (ComputerFlight.ready(ship, status)) {
            if (readySince < 0) readySince = tick;
        } else {
            readySince = -1;
        }
        unavailable = ship.damagedParts().get(0) || !status.enginesOn()
                || (status.fuel() > 0 && status.throttle() > 0 && status.availableThrust() <= 0 && readySince < 0);
        if (phase.equals("idle")) {
            heading = ComputerControl.heading(orbit.latitude(), 0);
            return;
        }
        var orientation = ship.activeFlight().motion().orientation();
        double acceleration = status.availableThrust() / status.mass();
        double ceiling = ComputerControl.limit(1, acceleration, accelerationLimit, ship.dynamicPressure() / 1000, pressureLimit);
        double throttle;
        switch (phase) {
            case "rise", "turn", "stage" -> {
                ComputerFlight.hold(ship, ComputerControl.horizon(orbit.frame(), heading, pitch, 0));
                double remaining = target - orbit.apoapsis();
                throttle = phase.equals("stage") ? ceiling : ceiling * Math.clamp(remaining / 250, 0, 1);
            }
            case "coast" -> {
                flight.setAttitudeMode(AttitudeMode.PROGRADE);
                throttle = 0;
            }
            case "circularize" -> {
                if (burn == null) {
                    var plan = orbit.circularize();
                    direction = plan.velocityChange();
                    burn = new ComputerControl.Burn(plan.seconds(), direction.length(), acceleration * ceiling);
                    direction.normalize();
                    initialImpulse = impulse;
                }
                var nose = orientation.transformPositiveY(new Vector3d());
                ComputerFlight.hold(ship, ComputerControl.align(orientation, direction));
                throttle = ComputerFlight.burn(burn, orbit.seconds(), nose.angle(direction), acceleration,
                        ceiling, impulse - initialImpulse);
            }
            case "hold" -> {
                if (status.attitudeMode() != AttitudeMode.HOLD) flight.setAttitudeMode(AttitudeMode.HOLD);
                throttle = 0;
            }
            default -> throw new IllegalArgumentException(phase);
        }
        flight.setThrottle(ThrottleMode.DIRECT, throttle);
    }
}
