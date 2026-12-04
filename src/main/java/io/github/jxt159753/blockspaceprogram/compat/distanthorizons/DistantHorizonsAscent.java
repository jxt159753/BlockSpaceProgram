package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiAfterRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeDeferredRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeFogRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericObjectRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.client.AscentSky;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState;
import io.github.jxt159753.blockspaceprogram.client.DistantTerrain;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.util.Objects;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.slf4j.Logger;

public final class DistantHorizonsAscent implements DistantTerrain {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CONFIG_OWNER = "BlockSpaceProgram";
    private static final float AIRLESS_FOG_SHIFT = 4;
    private final DistantSkyBlend blend = new DistantSkyBlend();
    private Integer appliedCurvature;
    private Boolean appliedClouds;
    private boolean renderedDistantTerrain;
    @Nullable private Matrix4f distantClipToWorld;

    private DistantHorizonsAscent() {}

    @Nullable
    public static DistantTerrain install(IEventBus modBus) {
        int major = DhApi.getApiMajorVersion();
        int minor = DhApi.getApiMinorVersion();
        if (major != 7 || minor < 2) {
            LOGGER.warn("Distant Horizons integration requires API 7.2 or later in the 7.x series (found {}.{})", major, minor);
            return null;
        }
        var ascent = new DistantHorizonsAscent();
        modBus.addListener(ascent.blend::registerShader);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> {
            ascent.renderedDistantTerrain = false;
            ascent.distantClipToWorld = null;
            ascent.updateOverrides(currentPlanet());
        });
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> {
            ascent.updateOverrides(null);
            ascent.blend.close();
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ascent.updateOverrides(null));

        DhApi.events.bind(DhApiBeforeRenderEvent.class, new DhApiBeforeRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                ascent.beforeTerrainRender(event, true);
            }
        });
        DhApi.events.bind(DhApiBeforeDeferredRenderEvent.class, new DhApiBeforeDeferredRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                ascent.beforeTerrainRender(event, false);
            }
        });
        DhApi.events.bind(DhApiAfterRenderEvent.class, new DhApiAfterRenderEvent() {
            @Override
            public void afterRender(DhApiEventParam<Void> event) {
                if (!BlockSpaceProgram.isIrisShadowPass()) ascent.renderedDistantTerrain = true;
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
        LOGGER.info("Enabled the Distant Horizons integration (API {}.{})", major, minor);
        return ascent;
    }

    private void beforeTerrainRender(DhApiCancelableEventParam<DhApiRenderParam> event, boolean captureProjection) {
        var planet = currentPlanet();
        int distance = renderDistance();
        if (planet == null || distance <= 0) return;
        if (opacity(planet, activeCamera(), distance) >= 1) {
            event.cancelEvent();
        } else if (captureProjection && !BlockSpaceProgram.isIrisShadowPass()) {
            var render = event.value;
            if (BlockSpaceProgram.isIrisShaderPackInUse()) {
                var projection = new Matrix4f().setTransposed(render.mcProjectionMatrix.getValuesAsArray());
                var modelView = new Matrix4f().setTransposed(render.mcModelViewMatrix.getValuesAsArray());
                distantClipToWorld = DistantTerrainTransition.irisClipToWorld(projection, modelView,
                        render.nearClipPlane, render.farClipPlane);
            } else {
                distantClipToWorld = new Matrix4f().setTransposed(render.dhInverseMvmProjectionMatrix.getValuesAsArray());
            }
        }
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

    @Override
    public int viewDistanceBlocks() {
        var planet = currentPlanet();
        int distance = renderDistance();
        if (planet == null || distance <= 0) return 0;
        int vanilla = 16 * Minecraft.getInstance().options.getEffectiveRenderDistance();
        return Mth.lerpInt(opacity(planet, activeCamera(), distance), Math.max(distance, vanilla), vanilla);
    }

    @Override
    public boolean composeSky(RenderLevelStageEvent event) {
        // DH retains its texture between frames, including when its render pass is cancelled.
        if (!renderedDistantTerrain) return false;
        var planet = currentPlanet();
        int distance = renderDistance();
        if (planet == null || distance <= 0) return false;
        float opacity = opacity(planet, event.getCamera(), distance);
        if (opacity >= 1) return false;

        float horizonY = 1;
        if (BlockSpaceProgram.isIrisShaderPackInUse()) {
            var dimension = Minecraft.getInstance().level.dimension().location();
            var body = ClientOrbitalState.system().bodyInDimension(dimension);
            double radius = body == null ? planet.radius() : body.radius();
            double altitude = event.getCamera().getPosition().y - planet.seaLevel();
            horizonY = DistantTerrainTransition.horizonY(radius, altitude);
        }
        return blend.compose(event, opacity, distance, distantClipToWorld, horizonY);
    }

    private static void moveFog(DhApiBeforeFogRenderEvent.EventParam event) {
        var planet = currentPlanet();
        var camera = activeCamera();
        int distance = renderDistance();
        if (planet == null || camera == null || distance <= 0) return;
        double altitude = camera.getPosition().y - planet.seaLevel();
        if (altitude <= 0) return;

        var fog = event.getFogRenderParam();
        float shift = planet.hasAtmosphere() ? AscentSky.fogOffset(altitude, distance, planet.atmosphereTop()) / distance
                : AIRLESS_FOG_SHIFT;
        fog.setFarFogStartPercent(fog.getFarFogStartPercent() + shift);
        fog.setFarFogEndPercent(fog.getFarFogEndPercent() + shift);
        // Nonzero minimum thickness and height fog can still darken a frame after moving the far planes.
        var color = fog.getFogColor();
        int brightest = Math.max(color.getRed(), Math.max(color.getGreen(), color.getBlue()));
        float weight = DistantTerrainTransition.fogThicknessWeight(brightest);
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
