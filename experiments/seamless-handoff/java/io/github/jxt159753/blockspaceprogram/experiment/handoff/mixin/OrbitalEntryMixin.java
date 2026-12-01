package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffServerTrace;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import org.joml.Quaterniondc;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(OrbitalRegion.class)
abstract class OrbitalEntryMixin {
    @WrapMethod(method = "enter")
    private boolean bsp$measureEntry(OrbitalSavedData data, AssembledShipEntity ship, Orbit orbit, Motion motion,
            Quaterniondc rotation, Operation<Boolean> original) {
        HandoffServerTrace.beginEntry();
        try {
            return original.call(data, ship, orbit, motion, rotation);
        } finally {
            HandoffServerTrace.endEntry();
        }
    }
}
