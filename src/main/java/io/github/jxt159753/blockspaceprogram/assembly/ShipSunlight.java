package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Supplies a world-space vector toward the star, scaled by relative irradiance, or null in shadow. */
@FunctionalInterface
public interface ShipSunlight {
    @Nullable Vec3 direction(AssembledShipEntity ship, Vec3 center, double seconds);
}
