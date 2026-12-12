package io.github.jxt159753.blockspaceprogram.part;

import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Rated thrust (N), specific impulses (s) and the gimbal cone half-angle (degrees). */
public record EnginePerformance(double thrust, double vacuumSpecificImpulse, double seaLevelSpecificImpulse,
                                double gimbalDegrees) {
    public EnginePerformance(double thrust, double vacuumSpecificImpulse, double seaLevelSpecificImpulse) {
        this(thrust, vacuumSpecificImpulse, seaLevelSpecificImpulse, 0);
    }

    public double lateralThrust() {
        return thrust * Math.sin(Math.toRadians(gimbalDegrees));
    }

    /** Combines rated thrust and mass flows for the part tooltip. */
    public static EnginePerformance combine(List<EnginePerformance> engines) {
        if (engines.size() == 1) {
            return engines.getFirst();
        }
        double thrust = 0;
        double vacuumFlow = 0;
        double seaLevelFlow = 0;
        double gimbal = Double.POSITIVE_INFINITY;
        for (EnginePerformance engine : engines) {
            if (engine.thrust > 0) {
                thrust += engine.thrust;
                gimbal = Math.min(gimbal, engine.gimbalDegrees);
                vacuumFlow += engine.thrust / engine.vacuumSpecificImpulse;
                seaLevelFlow += engine.thrust / engine.seaLevelSpecificImpulse;
            }
        }
        return new EnginePerformance(thrust, vacuumFlow == 0 ? 0 : thrust / vacuumFlow,
                seaLevelFlow == 0 ? 0 : thrust / seaLevelFlow, thrust > 0 ? gimbal : 0);
    }

    static Vector3d outletCenter(List<? extends Vector3dc> segmentOutlets) {
        var total = new Vector3d();
        segmentOutlets.forEach(total::add);
        return total.div(segmentOutlets.size());
    }
}
