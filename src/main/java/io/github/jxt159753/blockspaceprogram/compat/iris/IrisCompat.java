package io.github.jxt159753.blockspaceprogram.compat.iris;

import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class IrisCompat {
    private static final BooleanSupplier SHADER_PACK_IN_USE = shaderPackQuery();

    private IrisCompat() {
    }

    public static boolean isShaderPackInUse() {
        return SHADER_PACK_IN_USE.getAsBoolean();
    }

    public static Matrix4fc surfaceModelView(Matrix4fc orbitalView) {
        var rotation = PlanetSkyClient.surfaceToOrbitLighting();
        return rotation == null ? orbitalView : orbitalView.rotate(rotation, new Matrix4f());
    }

    private static BooleanSupplier shaderPackQuery() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            Method query = api.getMethod("isShaderPackInUse");
            return () -> {
                try {
                    return (boolean) query.invoke(instance);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Could not query the Iris shader pack state", e);
                }
            };
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not access the Iris shader pack API", e);
        }
    }
}
