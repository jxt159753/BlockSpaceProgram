package io.github.jxt159753.blockspaceprogram.experiment.timewarp.mixin;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalTimeWarp;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = OrbitalTimeWarp.class, remap = false)
public interface OrbitalTimeWarpAccess {
    @Accessor("RATES")
    static int[] bspTrialRates() {
        throw new AssertionError();
    }

    @Accessor("gear")
    int bspTrialGear();

    @Accessor("gear")
    void bspTrialSetGear(int gear);
}
