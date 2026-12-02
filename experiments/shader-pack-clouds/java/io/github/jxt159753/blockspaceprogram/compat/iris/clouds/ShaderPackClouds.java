package io.github.jxt159753.blockspaceprogram.compat.iris.clouds;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public final class ShaderPackClouds {
    public static final double HIDDEN_CLOUD_HEIGHT = readCloudHeight();

    private ShaderPackClouds() {
    }

    public static boolean canOverrideCloudHeight(@Nullable ClientLevel level) {
        ResourceLocation airless = airlessDimension(level);
        if (airless == null) return false;
        Map<?, ?> dimensions = IrisDimensions.current();
        return dimensions != null && !dimensions.containsKey(IrisDimensions.id(airless));
    }

    public static boolean canUseEndProgram(@Nullable ClientLevel level) {
        // Iris has already returned if the pack defines an exact mapping for this level.
        if (airlessDimension(level) == null) return false;
        Map<?, ?> dimensions = IrisDimensions.current();
        return dimensions != null && dimensions.containsKey(IrisDimensions.END);
    }

    private static double readCloudHeight() {
        try (var resource = ShaderPackClouds.class.getResourceAsStream("/bsp_shader_pack_cloud_height.txt")) {
            if (resource == null) throw new IllegalStateException("Missing experimental shader cloud height");
            return Double.parseDouble(new String(resource.readAllBytes(), StandardCharsets.UTF_8).strip());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the experimental shader cloud height", e);
        }
    }

    private static @Nullable ResourceLocation airlessDimension(@Nullable ClientLevel level) {
        if (level == null) return null;
        ResourceLocation dimension = level.dimension().location();
        PlanetFlightProperties planet = PlanetFlightProperties.clientIn(dimension);
        return planet != null && !planet.hasAtmosphere() ? dimension : null;
    }

    private static final class IrisDimensions {
        private static final Method GET_CURRENT_PACK;
        private static final Method GET_DIMENSION_MAP;
        private static final Constructor<?> DIMENSION_ID;
        private static final Object END;

        static {
            try {
                GET_CURRENT_PACK = Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPack");
                GET_DIMENSION_MAP = Class.forName("net.irisshaders.iris.shaderpack.ShaderPack")
                        .getMethod("getDimensionMap");
                DIMENSION_ID = Class.forName("net.irisshaders.iris.shaderpack.materialmap.NamespacedId")
                        .getConstructor(String.class, String.class);
                END = id(Level.END.location());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not access Iris dimension mappings", e);
            }
        }

        private static @Nullable Map<?, ?> current() {
            try {
                var pack = (Optional<?>) GET_CURRENT_PACK.invoke(null);
                return pack.isPresent() ? (Map<?, ?>) GET_DIMENSION_MAP.invoke(pack.get()) : null;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not read Iris dimension mappings", e);
            }
        }

        private static Object id(ResourceLocation dimension) {
            try {
                return DIMENSION_ID.newInstance(dimension.getNamespace(), dimension.getPath());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not create Iris dimension ID for " + dimension, e);
            }
        }
    }
}
