package io.github.jxt159753.blockspaceprogram.compat.iris;

import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class IrisCompat {
    private static final BooleanSupplier SHADER_PACK_IN_USE = irisQuery("isShaderPackInUse");
    private static final BooleanSupplier SHADOW_PASS = irisQuery("isRenderingShadowPass");

    private IrisCompat() {
    }

    public static boolean isShaderPackInUse() {
        return SHADER_PACK_IN_USE.getAsBoolean();
    }

    public static boolean isRenderingShadowPass() {
        return SHADOW_PASS.getAsBoolean();
    }

    public static @Nullable Object currentPack() {
        try {
            return ((Optional<?>) CurrentPack.GET.invoke(null)).orElse(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read the current Iris shader pack", e);
        }
    }

    public static Matrix4fc surfaceModelView(Matrix4fc orbitalView) {
        var rotation = PlanetSkyClient.surfaceToOrbitLighting();
        return rotation == null ? orbitalView : orbitalView.rotate(rotation, new Matrix4f());
    }

    private static BooleanSupplier irisQuery(String method) {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            Method query = api.getMethod(method);
            return () -> {
                try {
                    return (boolean) query.invoke(instance);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Could not query Iris: " + method, e);
                }
            };
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not access the Iris shader pack API", e);
        }
    }

    private static final class CurrentPack {
        private static final Method GET;

        static {
            try {
                GET = Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPack");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not access the current Iris shader pack", e);
            }
        }
    }
}
