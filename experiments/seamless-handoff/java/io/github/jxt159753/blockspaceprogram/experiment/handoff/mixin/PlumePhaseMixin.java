package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "io.github.jxt159753.blockspaceprogram.client.EnginePlumeRenderer")
abstract class PlumePhaseMixin {
    @ModifyExpressionValue(method = "renderPlumes", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;tickCount:I"))
    private static int bsp$continuePhase(int tick, @Local(argsOnly = true) AssembledShipEntity ship) {
        return LiveHandoff.plumeTick(ship, tick);
    }

    @ModifyExpressionValue(method = "renderPlumes", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;getId()I"))
    private static int bsp$keepAnimationSeed(int id, @Local(argsOnly = true) AssembledShipEntity ship) {
        return LiveHandoff.plumeId(ship, id);
    }

    @ModifyExpressionValue(method = "renderPlumes", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;relativeAirDensity()F"))
    private static float bsp$blendAirDensity(float density, @Local(argsOnly = true) AssembledShipEntity ship) {
        return LiveHandoff.plumeDensity(ship, density);
    }
}
