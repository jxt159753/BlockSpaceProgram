package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeDeferredRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeFogRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

final class DistantHorizonsAscent {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CONFIG_OWNER = "BlockSpaceProgram";
    private Integer appliedCurvature;

    private enum FadeMode { OFF, CUT, FOG }

    static void install() {
        var mode = FadeMode.valueOf(System.getProperty("blockspaceprogram.distantHorizons", "cut").toUpperCase(Locale.ROOT));
        if (mode == FadeMode.OFF) return;
        if (DhApi.getApiMajorVersion() != 7 || DhApi.getApiMinorVersion() < 2) {
            LOGGER.warn("The Distant Horizons experiment requires DH API 7.2 or later in the 7.x series");
            return;
        }
        var ascent = new DistantHorizonsAscent();
        PlanetSkyClient.setDistantTerrainDistance(DistantHorizonsAscent::visibleDistance);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> ascent.updateCurvature(currentPlanet()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ascent.updateCurvature(null));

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
        if (mode == FadeMode.FOG) {
            DhApi.events.bind(DhApiBeforeFogRenderEvent.class, new DhApiBeforeFogRenderEvent() {
                @Override
                public void beforeRender(DhApiCancelableEventParam<EventParam> event) {
                    float fade = fadeProgress(renderDistance());
                    if (fade > 0) {
                        var fog = event.value.getFogRenderParam();
                        fog.setFarFogMinThickness(Mth.lerp(fade, fog.getFarFogMinThickness(), 1));
                        fog.setFarFogMaxThickness(Mth.lerp(fade, fog.getFarFogMaxThickness(), 1));
                    }
                }
            });
        }
        LOGGER.info("Enabled the Distant Horizons experiment with {} fade", mode.name().toLowerCase(Locale.ROOT));
    }

    private static void cancelAboveCutoff(DhApiCancelableEventParam<DhApiRenderParam> event) {
        if (fadeProgress(renderDistance()) >= 1) event.cancelEvent();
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

    private void updateCurvature(@Nullable PlanetFlightProperties planet) {
        if (planet == null && appliedCurvature == null) return;
        var graphics = graphics();
        if (graphics == null) return;
        var curvature = graphics.earthCurvatureRatio();
        int ratio = planet == null ? 0 : DistantTerrainTransition.curvatureRatio(planet.radius(), curvature.getMaxValue());
        Integer wanted = ratio == 0 ? null : ratio;
        if (Objects.equals(appliedCurvature, wanted)) return;

        // DH's API has one override slot. Leave another mod's override in place.
        if (!Objects.equals(appliedCurvature, curvature.getApiValue())) {
            appliedCurvature = null;
        } else if (wanted != null && curvature.setValue(wanted, CONFIG_OWNER)) {
            appliedCurvature = wanted;
        } else if (appliedCurvature != null && curvature.clearValue()) {
            appliedCurvature = null;
        }
    }

    private static int renderDistance() {
        var graphics = graphics();
        return graphics != null && graphics.renderingEnabled().getValue() ? 16 * graphics.chunkRenderDistance().getValue() : 0;
    }

    private static int visibleDistance() {
        if (currentPlanet() == null) return 0;
        int distance = renderDistance();
        return fadeProgress(distance) < 1 ? distance : 0;
    }

    private static float fadeProgress(int distance) {
        if (distance <= 0) return 0;
        var planet = currentPlanet();
        var game = Minecraft.getInstance();
        var camera = game.gameRenderer.getMainCamera();
        if (planet == null || !camera.isInitialized() || camera.getEntity().level() != game.level) return 0;
        return DistantTerrainTransition.fade(camera.getPosition().y - planet.seaLevel(), distance, planet.radius(),
                planet.hasAtmosphere() ? planet.atmosphereTop() : 0);
    }
}
