package io.github.jxt159753.blockspaceprogram.compat.iris;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

public final class IrisCloudHeight {
    private static final double HIDDEN_CLOUD_HEIGHT = -100_000.0;
    private static @Nullable Map<?, ?> cachedMappings;
    private static @Nullable ResourceLocation cachedDimension;
    private static @Nullable PlanetFlightProperties cachedPlanet;
    private static boolean hideClouds;

    private IrisCloudHeight() {
    }

    public static void install() {
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> refresh(cachedMappings));
    }

    public static DoubleSupplier wrap(DoubleSupplier original) {
        // Iris destroys the old suppliers on reload and registers new ones for the loaded pack.
        var mappings = IrisDimensions.currentMappings();
        if (mappings == null) return original;
        refresh(mappings);
        return () -> hideClouds ? HIDDEN_CLOUD_HEIGHT : original.getAsDouble();
    }

    private static void refresh(@Nullable Map<?, ?> mappings) {
        if (mappings == null) return;
        var level = Minecraft.getInstance().level;
        var dimension = level == null ? null : level.dimension().location();
        // The ship_flight payload can arrive after Iris has built the pipeline for this dimension.
        var planet = dimension == null ? null : PlanetFlightProperties.clientIn(dimension);
        if (mappings == cachedMappings && Objects.equals(dimension, cachedDimension) && planet == cachedPlanet) return;

        cachedMappings = mappings;
        cachedDimension = dimension;
        cachedPlanet = planet;
        hideClouds = planet != null && !planet.hasAtmosphere() && !IrisDimensions.contains(mappings, dimension);
    }

    private static final class IrisDimensions {
        private static final Method GET_CURRENT_PACK;
        private static final Method GET_DIMENSION_MAP;
        private static final Constructor<?> DIMENSION_ID;

        static {
            try {
                GET_CURRENT_PACK = Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPack");
                GET_DIMENSION_MAP = Class.forName("net.irisshaders.iris.shaderpack.ShaderPack")
                        .getMethod("getDimensionMap");
                DIMENSION_ID = Class.forName("net.irisshaders.iris.shaderpack.materialmap.NamespacedId")
                        .getConstructor(String.class, String.class);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not access Iris dimension mappings", e);
            }
        }

        private static @Nullable Map<?, ?> currentMappings() {
            try {
                var pack = (Optional<?>) GET_CURRENT_PACK.invoke(null);
                return pack.isPresent() ? (Map<?, ?>) GET_DIMENSION_MAP.invoke(pack.get()) : null;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not read the current Iris dimension mappings", e);
            }
        }

        private static boolean contains(Map<?, ?> mappings, ResourceLocation dimension) {
            try {
                return mappings.containsKey(DIMENSION_ID.newInstance(dimension.getNamespace(), dimension.getPath()));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not construct the Iris dimension ID", e);
            }
        }
    }
}
