package io.github.jxt159753.blockspaceprogram.compat.iris.clouds.mixin;

import io.github.jxt159753.blockspaceprogram.compat.iris.clouds.ShaderPackClouds;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.IrisExclusiveUniforms$WorldInfoUniforms", remap = false)
abstract class IrisCloudHeightMixin {
    @ModifyArgs(method = "addWorldInfoUniforms", at = @At(value = "INVOKE", target =
            "Lnet/irisshaders/iris/gl/uniform/UniformHolder;uniform1f(Lnet/irisshaders/iris/gl/uniform/UniformUpdateFrequency;Ljava/lang/String;Ljava/util/function/DoubleSupplier;)Lnet/irisshaders/iris/gl/uniform/UniformHolder;"))
    private static void bsp$cloudHeight(Args args) {
        if (!"cloudHeight".equals(args.get(1))) return;

        DoubleSupplier original = args.get(2);
        DoubleSupplier height = () -> ShaderPackClouds.canOverrideCloudHeight(Minecraft.getInstance().level)
                ? ShaderPackClouds.HIDDEN_CLOUD_HEIGHT : original.getAsDouble();
        args.set(2, height);
    }
}
