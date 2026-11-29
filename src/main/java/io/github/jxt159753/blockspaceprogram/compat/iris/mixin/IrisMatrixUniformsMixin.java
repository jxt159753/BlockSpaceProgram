package io.github.jxt159753.blockspaceprogram.compat.iris.mixin;

import io.github.jxt159753.blockspaceprogram.compat.iris.IrisCompat;
import java.util.function.Supplier;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.MatrixUniforms", remap = false)
abstract class IrisMatrixUniformsMixin {
    // Packs also construct sun and up vectors themselves from the columns of gbufferModelView.
    // Wrap its source so Iris derives the inverse and previous matrices in the same frame.
    @ModifyArg(method = "addMatrixUniforms", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/irisshaders/iris/uniforms/MatrixUniforms;addMatrix(Lnet/irisshaders/iris/gl/uniform/UniformHolder;Ljava/lang/String;Ljava/util/function/Supplier;)V"), index = 2)
    private static Supplier<Matrix4fc> bsp$surfaceModelView(Supplier<Matrix4fc> source) {
        return () -> IrisCompat.surfaceModelView(source.get());
    }
}
