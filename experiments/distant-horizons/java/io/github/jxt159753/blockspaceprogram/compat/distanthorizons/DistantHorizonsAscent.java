package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeDeferredRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeFogRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericObjectRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.client.AscentSky;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.util.Objects;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

final class DistantHorizonsAscent {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CONFIG_OWNER = "BlockSpaceProgram";
    private Integer appliedCurvature;
    private Boolean appliedClouds;

    static void install(IEventBus modBus) {
        if ("off".equalsIgnoreCase(System.getProperty("blockspaceprogram.distantHorizons"))) return;
        if (DhApi.getApiMajorVersion() != 7 || DhApi.getApiMinorVersion() < 2) {
            LOGGER.warn("The Distant Horizons experiment requires DH API 7.2 or later in the 7.x series");
            return;
        }
        var ascent = new DistantHorizonsAscent();
        var blend = new DistantSkyBlend();
        modBus.addListener(blend::registerShader);
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> blend.close());
        PlanetSkyClient.setDistantTerrain(DistantHorizonsAscent::visibleDistance, event -> {
            var planet = currentPlanet();
            int distance = renderDistance();
            return planet != null && distance > 0 && blend.compose(event, opacity(planet, event.getCamera(), distance));
        });
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> ascent.updateOverrides(currentPlanet()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ascent.updateOverrides(null));

        DhApi.events.bind(DhApiBeforeRenderEvent.class, new DhApiBeforeRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                cancelAboveCutoff(event);
            }
        });
        DhApi.events.bind(DhApiBeforeDeferredRenderEvent.class, new DhApiBeforeDeferredRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                cancelAboveCutoff(event);
            }
        });
        DhApi.events.bind(DhApiBeforeFogRenderEvent.class, new DhApiBeforeFogRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<EventParam> event) {
                moveFog(event.value);
            }
        });
        DhApi.events.bind(DhApiBeforeGenericObjectRenderEvent.class, new DhApiBeforeGenericObjectRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<EventParam> event) {
                var level = Minecraft.getInstance().level;
                // DH can still draw its cloud boxes in the empty orbital dimension.
                if (level != null && level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)
                        && "DistantHorizons".equalsIgnoreCase(event.value.resourceLocationNamespace)
                        && "Clouds".equalsIgnoreCase(event.value.resourceLocationPath)) {
                    event.cancelEvent();
                }
            }
        });
        LOGGER.info("Enabled the Distant Horizons sky crossfade experiment");
    }

    private static void cancelAboveCutoff(DhApiCancelableEventParam<DhApiRenderParam> event) {
        var planet = currentPlanet();
        int distance = renderDistance();
        if (planet != null && distance > 0 && opacity(planet, activeCamera(), distance) >= 1) event.cancelEvent();
    }

    @Nullable
    private static PlanetFlightProperties currentPlanet() {
        var level = Minecraft.getInstance().level;
        if (level == null || level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) return null;
        return PlanetFlightProperties.clientIn(level.dimension().location());
    }

    @Nullable
    private static IDhApiGraphicsConfig graphics() {
        var configs = DhApi.Delayed.configs;
        return configs == null ? null : configs.graphics();
    }

    private void updateOverrides(@Nullable PlanetFlightProperties planet) {
        if (planet == null && appliedCurvature == null && appliedClouds == null) return;
        var graphics = graphics();
        if (graphics == null) return;
        var curvature = graphics.earthCurvatureRatio();
        int ratio = planet == null ? 0 : DistantTerrainTransition.curvatureRatio(planet.radius(), curvature.getMaxValue());
        appliedCurvature = override(curvature, appliedCurvature, ratio == 0 ? null : ratio);
        var camera = activeCamera();
        boolean hideClouds = planet != null && (!planet.hasAtmosphere() || camera != null
                && PlanetSkyClient.cloudOpacity(Minecraft.getInstance().level, camera.getPosition().y) == 0);
        appliedClouds = override(graphics.genericRendering().cloudRenderingEnabled(),
                appliedClouds, hideClouds ? Boolean.FALSE : null);
    }

    @Nullable
    private static <T> T override(IDhApiConfigValue<T> config, @Nullable T applied, @Nullable T wanted) {
        // DH's API has one override slot. Leave another mod's override in place.
        if (!Objects.equals(applied, config.getApiValue())) return null;
        if (Objects.equals(applied, wanted)) return applied;
        boolean changed = wanted == null ? config.clearValue() : config.setValue(wanted, CONFIG_OWNER);
        return changed ? wanted : applied;
    }

    private static int renderDistance() {
        var graphics = graphics();
        return graphics != null && graphics.renderingEnabled().getValue() ? 16 * graphics.chunkRenderDistance().getValue() : 0;
    }

    private static int visibleDistance() {
        var planet = currentPlanet();
        int distance = renderDistance();
        if (planet == null || distance <= 0) return 0;
        int vanilla = 16 * Minecraft.getInstance().options.getEffectiveRenderDistance();
        return Mth.lerpInt(opacity(planet, activeCamera(), distance), Math.max(distance, vanilla), vanilla);
    }

    private static void moveFog(DhApiBeforeFogRenderEvent.EventParam event) {
        var planet = currentPlanet();
        var camera = activeCamera();
        int distance = renderDistance();
        if (planet == null || camera == null || distance <= 0) return;
        double altitude = camera.getPosition().y - planet.seaLevel();
        if (altitude <= 0) return;

        var fog = event.getFogRenderParam();
        float shift = planet.hasAtmosphere() ? AscentSky.fogOffset(altitude, distance, planet.atmosphereTop()) / distance : 4;
        fog.setFarFogStartPercent(fog.getFarFogStartPercent() + shift);
        fog.setFarFogEndPercent(fog.getFarFogEndPercent() + shift);
        // Nonzero minimum thickness and height fog can still darken a frame after moving the far planes.
        var color = fog.getFogColor();
        int brightest = Math.max(color.getRed(), Math.max(color.getGreen(), color.getBlue()));
        float weight = Mth.clamp((brightest - 40) / 24.0F, 0, 1);
        fog.setFarFogMinThickness(fog.getFarFogMinThickness() * weight);
        fog.setFarFogMaxThickness(fog.getFarFogMaxThickness() * weight);
        fog.setHeightFogMinThickness(fog.getHeightFogMinThickness() * weight);
        fog.setHeightFogMaxThickness(fog.getHeightFogMaxThickness() * weight);
    }

    @Nullable
    private static Camera activeCamera() {
        var game = Minecraft.getInstance();
        var camera = game.gameRenderer.getMainCamera();
        return camera.isInitialized() && camera.getEntity().level() == game.level ? camera : null;
    }

    private static float opacity(PlanetFlightProperties planet, @Nullable Camera camera, int distance) {
        if (camera == null) return 0;
        return DistantTerrainTransition.fade(camera.getPosition().y - planet.seaLevel(), distance, planet.radius(),
                planet.hasAtmosphere() ? planet.atmosphereTop() : 0);
    }
}
