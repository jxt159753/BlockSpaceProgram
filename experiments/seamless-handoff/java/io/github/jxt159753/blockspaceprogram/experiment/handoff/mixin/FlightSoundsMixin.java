package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.jxt159753.blockspaceprogram.client.FlightSoundsAccess;
import net.minecraft.client.sounds.SoundManager;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "io.github.jxt159753.blockspaceprogram.client.ShipSoundClient$FlightSounds")
abstract class FlightSoundsMixin implements FlightSoundsAccess {
    @Unique private int bsp$tickOffset;
    @Shadow abstract void stop(SoundManager sounds);

    @Override
    public void bsp$rebase(int sourceTick, int targetTick) {
        bsp$tickOffset += sourceTick - targetTick;
    }

    @Override
    public void bsp$stop(SoundManager sounds) {
        stop(sounds);
    }

    @ModifyExpressionValue(method = "update", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;tickCount:I"))
    private int bsp$continuousAge(int tick) {
        return tick + bsp$tickOffset;
    }
}
