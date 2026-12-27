package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import java.util.Locale;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class ShipEngineControl {
    private ShipEngineControl() {}

    public enum Target { ENGINE, NODE, SEGMENT }

    public enum Status {
        WORKING, OFF, WAITING, NO_FUEL, NO_POWER, DAMAGED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Engine and segment IDs start at one. Node indices start at zero. */
    public record Change(Target target, int id, @Nullable Boolean enabled, @Nullable Integer limit) {
        boolean valid() {
            return (enabled != null || limit != null) && (limit == null || limit >= 0 && limit <= 100);
        }

        ShipEngineSettings.Setting apply(ShipEngineSettings.Setting previous) {
            return new ShipEngineSettings.Setting(enabled == null ? previous.enabled() : enabled,
                    limit == null ? previous.limit() : limit);
        }
    }

    /** Thrust is the engine rating in newtons. Direction is in ship axes. */
    public record Engine(int number, int node, int segment, int stage, Status status,
                         ShipEngineSettings.Setting setting, double thrust, Vec3 direction, double gimbalDegrees) {}

    public record Reading(long layout, List<Engine> engines, Balance balance) {
        public Reading {
            engines = List.copyOf(engines);
        }
    }

    public record Balance(double thrust, double thrustToWeight, double angle, double imbalance) {
        static final Balance UNAVAILABLE = new Balance(Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    static Balance balance(Vector3dc thrust, Vector3dc torque, Quaterniondc pilotToShip, double mass, double gravity,
            double wheelTorque, AttitudeRateController.JetTorque jets) {
        double magnitude = thrust.length();
        double twr = mass > 0 && gravity > 0 ? magnitude / (mass * gravity) : Double.NaN;
        var pilotThrust = pilotToShip.transformInverse(thrust, new Vector3d());
        double angle = magnitude > 0 ? Math.toDegrees(Math.atan2(Math.hypot(pilotThrust.x, pilotThrust.z), pilotThrust.y))
                : Double.NaN;
        var pilotTorque = pilotToShip.transformInverse(torque, new Vector3d());
        double imbalance = 0;
        for (int axis = 0; axis < 3; axis++) {
            double component = pilotTorque.get(axis);
            if (Math.abs(component) > 1e-9) {
                var counter = pilotToShip.transform(new Vector3d().setComponent(axis, -Math.signum(component)));
                double available = wheelTorque + jets.along(counter);
                imbalance = Math.max(imbalance, Math.abs(component) / available);
            }
        }
        return new Balance(magnitude, twr, angle, imbalance);
    }
}
