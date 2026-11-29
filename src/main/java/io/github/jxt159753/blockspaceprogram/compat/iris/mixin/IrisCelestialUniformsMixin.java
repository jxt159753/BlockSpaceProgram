package io.github.jxt159753.blockspaceprogram.compat.iris.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.compat.iris.IrisCompat;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CelestialUniforms", remap = false)
abstract class IrisCelestialUniformsMixin {
    @ModifyExpressionValue(method = "getUpPosition", at = @At(value = "INVOKE", target =
            "Lnet/irisshaders/iris/uniforms/CapturedRenderingState;getGbufferModelView()Lorg/joml/Matrix4fc;"))
    private static Matrix4fc bsp$localUp(Matrix4fc view) {
        return IrisCompat.surfaceModelView(view);
    }

    @ModifyExpressionValue(method = "getCelestialPosition", at = @At(value = "INVOKE", target =
            "Lnet/irisshaders/iris/uniforms/CapturedRenderingState;getGbufferModelView()Lorg/joml/Matrix4fc;"))
    private Matrix4fc bsp$localSunAndMoon(Matrix4fc view) {
        return IrisCompat.surfaceModelView(view);
    }

    @ModifyReturnValue(method = "getShadowLightPositionInWorldSpace", at = @At("RETURN"))
    private Vector4f bsp$shadowFrustumLight(Vector4f light) {
        var rotation = PlanetSkyClient.surfaceToOrbitLighting();
        return rotation == null ? light : light.rotate(rotation);
    }
}
