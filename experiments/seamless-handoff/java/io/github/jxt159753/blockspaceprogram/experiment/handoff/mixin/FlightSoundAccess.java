package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.client.ShipSoundClient;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ShipSoundClient.class)
public interface FlightSoundAccess {
    @Accessor("FLIGHTS")
    static Map<AssembledShipEntity, Object> bsp$flights() {
        throw new AssertionError();
    }
}
