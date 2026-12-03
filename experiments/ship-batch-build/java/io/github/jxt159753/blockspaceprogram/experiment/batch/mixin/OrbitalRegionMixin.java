package io.github.jxt159753.blockspaceprogram.experiment.batch.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.experiment.batch.ShipBuildTrace;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import net.minecraft.world.level.Level;
import org.joml.Quaterniondc;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion", remap = false)
abstract class OrbitalRegionMixin {
    @WrapMethod(method = "enter")
    private boolean bsp$overworldEntry(OrbitalSavedData data, AssembledShipEntity ship, Orbit orbit, Motion motion,
            Quaterniondc rotation, Operation<Boolean> original) {
        if (!ship.level().dimension().equals(Level.OVERWORLD)) {
            return original.call(data, ship, orbit, motion, rotation);
        }
        return ShipBuildTrace.overworldEntry(ship.getUUID(), () -> original.call(data, ship, orbit, motion, rotation));
    }
}
