package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Supplies world-space parallel sunlight to local flight without depending on the orbital layer. */
@FunctionalInterface
public interface ShipSunlight {
    @Nullable Vec3 direction(AssembledShipEntity ship, Vec3 center, double seconds);
}
