package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties.Appearance;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties.Color;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSunlight;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class PlanetSkyClient {
    private static final int BACKGROUND = 0;
    // Tilt the galactic equator relative to the orbital plane. Both layers share this frame.
    private static final Matrix4f GALAXY_TO_INERTIAL = new Matrix4f()
            .rotationZ((float) Math.toRadians(-36)).rotateX((float) Math.toRadians(43));
    private static final int ROCKY_BODY = 1;
    private static final int ATMOSPHERIC_BODY = 2;
    private static final int STAR = 3;
    private static final int LOCAL_ATMOSPHERIC_GLOBE = 4;
    private static final int LOCAL_AIRLESS_GLOBE = 5;
    private static final int MAP_STAR = 6;
    private static final int MAP_BACKGROUND = 7;
    // DrySurface in planet_sky.fsh. Data packs retain the wet and rocky palette defaults.
    private static final int OCEAN_SURFACE = 0;
    private static final int ROCK_SURFACE = 1;
    private static final int RIME_SURFACE = 2;
    private static final int CINDER_SURFACE = 3;
    private static final double CLOUD_REVOLUTION_SECONDS = 72_000;
    private static final Vec3 NADIR = new Vec3(0, -1, 0);
    private static Map<ResourceLocation, Appearance> appearances = Map.of();
    private static ClientLevel orbitalLevel;
    private static OrbitalView orbitalView;
    private static LightingSample lightingSample;
    private static ShaderInstance shader;
    private static DistantTerrain distantTerrain;

    private PlanetSkyClient() {}

    public static void setDistantTerrain(@Nullable DistantTerrain terrain) {
        distantTerrain = terrain;
    }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws IOException {
        var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "planet_sky");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION),
                loaded -> shader = loaded);
        PlanetStarRenderer.registerShader(event);
    }

    public static void receiveAtmospheres(Map<ResourceLocation, PlanetFlightProperties> received) {
        PlanetFlightProperties.setClientProperties(received);
    }

    public static void receiveAppearances(Map<ResourceLocation, Appearance> received) {
        appearances = Map.copyOf(received);
    }

    public static void receiveOrbitalView(OrbitalView received) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && level.dimension().location().equals(received.dimension())) {
            orbitalView = received.reference().isPresent() ? received : null;
            orbitalLevel = orbitalView == null ? null : level;
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        PlanetFlightProperties.setClientProperties(Map.of());
        appearances = Map.of();
        orbitalView = null;
        orbitalLevel = null;
        lightingSample = null;
    }

    @SubscribeEvent
    public static void close(GameShuttingDownEvent event) {
        PlanetStarRenderer.close();
    }

    public static boolean vacuum(ClientLevel level, double cameraY) {
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        return orbitalViewIn(level) != null || planet != null && planet.relativeDensityAt(cameraY) == 0;
    }

    public static boolean aboveSurface(ClientLevel level, double cameraY) {
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        return planet != null && cameraY > planet.seaLevel();
    }

    @Nullable
    static OrbitalView orbitalViewIn(ClientLevel level) {
        if (orbitalLevel != level) {
            orbitalLevel = null;
            orbitalView = null;
        }
        return orbitalView;
    }

    @SubscribeEvent
    public static void renderFog(ViewportEvent.RenderFog event) {
        var camera = event.getCamera();
        if (!clearAir(camera)) return;
        var level = (ClientLevel) camera.getEntity().level();
        double y = camera.getPosition().y;
        if (vacuum(level, y)) {
            event.setNearPlaneDistance(Float.MAX_VALUE);
            event.setFarPlaneDistance(Float.MAX_VALUE);
            event.setCanceled(true);
        } else if (event.getMode() == FogRenderer.FogMode.FOG_TERRAIN) {
            var planet = PlanetFlightProperties.clientIn(level.dimension().location());
            if (planet != null && y > planet.seaLevel()) {
                float offset = AscentSky.fogOffset(y - planet.seaLevel(), ascentViewDistance(), planet.atmosphereTop());
                event.setNearPlaneDistance(event.getNearPlaneDistance() + offset);
                event.setFarPlaneDistance(event.getFarPlaneDistance() + offset);
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor event) {
        var camera = event.getCamera();
        if (!clearAir(camera)) return;
        var level = (ClientLevel) camera.getEntity().level();
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        if (planet == null && orbitalViewIn(level) == null) return;
        double y = camera.getPosition().y;
        float weight = vacuum(level, y) ? 0 : AscentSky.fogColorWeight(y - planet.seaLevel(), planet.atmosphereTop());
        event.setRed(event.getRed() * weight);
        event.setGreen(event.getGreen() * weight);
        event.setBlue(event.getBlue() * weight);
    }

    private static boolean clearAir(Camera camera) {
        return camera.isInitialized() && camera.getFluidInCamera() == FogType.NONE && !skyBlocked(camera)
                && camera.getEntity().level() instanceof ClientLevel;
    }

    private static int viewDistance() {
        return Minecraft.getInstance().options.getEffectiveRenderDistance() * 16;
    }

    private static int ascentViewDistance() {
        return Math.max(viewDistance(), distantTerrain == null ? 0 : distantTerrain.viewDistanceBlocks());
    }

    public static float cloudOpacity(ClientLevel level, double y) {
        if (orbitalViewIn(level) != null) return 0;
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        if (planet == null) return 1;
        return planet.hasAtmosphere() ? AscentSky.cloudOpacity(y - planet.seaLevel(),
                level.effects().getCloudHeight() - planet.seaLevel(), ascentViewDistance(), planet.atmosphereTop()) : 0;
    }

    public static double weatherCloudBase(ClientLevel level) {
        float height = level.effects().getCloudHeight();
        var planet = PlanetFlightProperties.clientIn(level.dimension().location());
        return Float.isFinite(height) && (planet == null || planet.hasAtmosphere()) && orbitalViewIn(level) == null
                ? height : Double.NEGATIVE_INFINITY;
    }

    public static float weatherWeight(ClientLevel level, double cameraY) {
        return AscentSky.weatherWeight(cameraY - weatherCloudBase(level));
    }

    public static float precipitationSpeedWeight(Camera camera) {
        if (!camera.isInitialized()) return 1;
        var subject = camera.getEntity();
        var vehicle = subject.getVehicle();
        if (vehicle instanceof AssembledShipEntity ship && ship.isFlyingShip() && ModList.get().isLoaded("sable")) {
            return AscentSky.precipitationSpeedWeight(SableShipCamera.linearVelocity(ship).length());
        }
        var movingEntity = vehicle == null ? subject : vehicle;
        return AscentSky.precipitationSpeedWeight(movingEntity.getDeltaMovement().length() * SharedConstants.TICKS_PER_SECOND);
    }

    private static boolean skyBlocked(Camera camera) {
        return camera.getEntity() instanceof LivingEntity entity
                && (entity.hasEffect(MobEffects.BLINDNESS) || entity.hasEffect(MobEffects.DARKNESS));
    }

    public static float solarTime(ClientLevel level, float partialTick) {
        Vec3 sun = localSun(level, partialTick);
        long time = level.dayTime();
        return level.dimensionType().timeOfDay(sun == null ? time : PlanetSkyProjection.vanillaDayTime(time, sun));
    }

    public static long shaderDayTime(ClientLevel level) {
        long dayTime = level.dayTime();
        if (!BlockSpaceProgram.isIrisShaderPackInUse()) {
            return dayTime;
        }
        Vec3 sun = localSun(level, 0);
        return sun == null ? dayTime : PlanetSkyProjection.vanillaDayTime(dayTime, sun);
    }

    @Nullable
    private static Vec3 localSun(ClientLevel level, float partialTick) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (!ClientOrbitalState.hasClock() || !camera.isInitialized() || camera.getEntity().level() != level) {
            return null;
        }
        var lighting = orbitalLighting(level, camera, partialTick);
        if (lighting != null) return lighting.localSun();
        var dimension = level.dimension().location();
        var properties = PlanetFlightProperties.clientIn(dimension);
        var system = ClientOrbitalState.system();
        var body = system.bodyInDimension(dimension);
        if (properties == null || body == null) {
            return null;
        }
        double seconds = ClientOrbitalState.orbitSeconds(partialTick);
        var observer = PlanetSkyProjection.onSurface(system, body, properties, camera.getPosition(), seconds);
        return observer.toLocal(OrbitalSunlight.at(system, observer.position(), seconds).direction());
    }

    @Nullable
    public static Quaternionfc surfaceToOrbitLighting() {
        var game = Minecraft.getInstance();
        var camera = game.gameRenderer.getMainCamera();
        if (game.level == null || !camera.isInitialized() || camera.getEntity().level() != game.level
                || !ClientOrbitalState.hasClock()) return null;
        var lighting = orbitalLighting(game.level, camera, game.getTimer().getGameTimeDeltaPartialTick(false));
        return lighting == null ? null : lighting.surfaceToOrbit();
    }

    private record LightingSample(OrbitalView view, OrbitalSystem system, Vec3 position, double seconds,
                                  PlanetSkyProjection.OrbitalLighting lighting) {}

    @Nullable
    private static PlanetSkyProjection.OrbitalLighting orbitalLighting(ClientLevel level, Camera camera, float partialTick) {
        var view = orbitalViewIn(level);
        if (view == null) return null;
        var system = ClientOrbitalState.system();
        Vec3 position = camera.getPosition();
        double seconds = ClientOrbitalState.orbitSeconds(partialTick);
        // Iris evaluates several matrix suppliers per frame. Propagate the reference orbit once per sample.
        if (lightingSample == null || lightingSample.view != view || lightingSample.system != system
                || !lightingSample.position.equals(position) || lightingSample.seconds != seconds) {
            lightingSample = new LightingSample(view, system, position, seconds,
                    PlanetSkyProjection.orbitalLighting(system, view, position, seconds));
        }
        return lightingSample.lighting;
    }

    public static boolean render(ClientLevel level, Camera camera, float partialTick, Matrix4f view,
                                 Matrix4f projection, boolean isFoggy) {
        return !BlockSpaceProgram.isIrisShaderPackInUse()
                && render(level, camera, partialTick, view, projection, isFoggy, false);
    }

    @SubscribeEvent
    public static void renderAfterShaderPack(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        boolean composed = distantTerrain != null && distantTerrain.composeSky(event);
        if (!BlockSpaceProgram.isIrisShaderPackInUse()) return;
        if (!composed) renderPostSky(event, true);
        // The post-composition sky covers pixels with no world depth. Draw flight effects over it.
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix().mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        try {
            ExhaustParticle.drawAfterSky(event.getCamera(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
            EnginePlumeRenderer.drawAfterSky();
            ReentryFlameRenderer.drawAfterSky();
        } finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** Draw the full sky to the current target, optionally masking it with the world's depth. */
    public static boolean renderPostSky(RenderLevelStageEvent event, boolean maskWithWorldDepth) {
        var game = Minecraft.getInstance();
        var level = game.level;
        if (level == null) return false;
        var camera = event.getCamera();
        var position = camera.getBlockPosition();
        boolean isFoggy = level.effects().isFoggyAt(position.getX(), position.getY())
                || game.gui.getBossOverlay().shouldCreateWorldFog();
        return render(level, camera, event.getPartialTick().getGameTimeDeltaPartialTick(false), event.getModelViewMatrix(),
                event.getProjectionMatrix(), isFoggy, maskWithWorldDepth);
    }

    private static boolean render(ClientLevel level, Camera camera, float partialTick, Matrix4f view,
                                  Matrix4f projection, boolean isFoggy, boolean afterShaderPack) {
        var dimension = level.dimension().location();
        var planet = PlanetFlightProperties.clientIn(dimension);
        var region = orbitalViewIn(level);
        if (shader == null || planet == null && region == null
                || camera.getFluidInCamera() != FogType.NONE || skyBlocked(camera)) {
            return false;
        }

        Vec3 position = camera.getPosition();
        var system = ClientOrbitalState.system();
        var home = planet == null ? null : system.bodyInDimension(dimension);
        double seconds = ClientOrbitalState.orbitSeconds(partialTick);
        PlanetSkyProjection.Observer observer = null;
        if (ClientOrbitalState.hasClock()) {
            if (region != null) {
                observer = PlanetSkyProjection.inOrbit(system, region, position, seconds);
            } else if (home != null) {
                observer = PlanetSkyProjection.onSurface(system, home, planet, position, seconds);
            }
            observer = LiveShipHandoff.correctSky(observer);
        }
        float density = region == null
                ? AscentSky.atmosphericDensity(planet.relativeDensityAt(position.y), planet.seaLevelDensity()) : 0;
        if (density > 0 && (isFoggy || observer == null)) {
            return false;
        }
        double altitude = planet == null ? 0 : position.y - planet.seaLevel();
        boolean hasAtmosphere = planet != null && planet.hasAtmosphere();
        double cloudAltitude = hasAtmosphere ? level.effects().getCloudHeight() - planet.seaLevel() : 0;
        int distanceInBlocks = viewDistance();
        float globeOpacity = planet == null ? 0 : AscentSky.globeOpacity(altitude, distanceInBlocks, cloudAltitude, hasAtmosphere);
        float nadirOpacity = planet == null ? 0 : AscentSky.nadirOpacity(altitude, distanceInBlocks, hasAtmosphere);
        double radius = home != null ? home.radius() : planet == null ? 0 : planet.radius();
        double distance = radius + Math.max(altitude, 0);
        double ratio = planet == null ? 0 : radius / distance;
        float horizon = region != null ? -1.0F : AscentSky.horizonY(ratio);
        Vec3 sun;
        if (observer == null) {
            double angle = level.getSunAngle(partialTick);
            sun = new Vec3(-Math.sin(angle), Math.cos(angle), 0);
        } else {
            sun = observer.toLocal(OrbitalSunlight.at(system, observer.position(), seconds).direction());
        }
        Vec3 pole = observer == null ? new Vec3(0, 0, -1) : observer.toLocal(PlanetSkyProjection.NORTH_POLE);
        float weatherWeight = weatherWeight(level, position.y);
        float weather = level.getRainLevel(partialTick) * weatherWeight;
        float lightning = 0.45F * Mth.clamp(level.getSkyFlashTime() - partialTick, 0, 1) * weatherWeight;
        var target = Minecraft.getInstance().getMainRenderTarget();
        // Let the globe's shell take over from the ground gradient as the air thins.
        float skyDensity = AscentSky.skyDensity(density, globeOpacity);
        var clipToWorld = new Matrix4f(view).invert().mul(new Matrix4f(projection).invert());
        float starBrightness = setView(clipToWorld,
                target.width, target.height, sun, pole, seconds, density, skyDensity, weather, lightning, horizon);
        var appearance = appearance(dimension);
        var air = appearance.atmosphere();
        setColor("AmbientExtinction", air.extinction());
        setColor("SkyTint", air.limbDayColor());
        shader.safeGetUniform("LunarHaloStrength").set(air.halo());
        // The DH compositor owns tinting while integrated, including the fade to zero when it stops drawing.
        float tint = afterShaderPack && distantTerrain == null && region == null && globeOpacity > 0
                && ShaderPackTint.available() ? appearance.shaderPackTint() : 0;
        if (tint > 0) {
            ShaderPackTint.bindVanillaLayer(target);
        } else if (afterShaderPack) {
            // Shader packs can replace sky colors during composition. The main target still has world depth.
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            GL11.glDepthRange(1, 1);
        }
        RenderSystem.depthMask(false);
        try {
            var galaxyToLocal = observer == null ? GALAXY_TO_INERTIAL : observer.starsToLocal().mul(GALAXY_TO_INERTIAL);
            shader.safeGetUniform("GalaxyToLocal").set(galaxyToLocal);
            draw(BACKGROUND, Vec3.ZERO, 0, Vec3.ZERO, 0);
            if (starBrightness > 0) {
                PlanetStarRenderer.draw(new Matrix4f(view).mul(galaxyToLocal), projection, target.width, target.height, starBrightness);
            }
            // Disks cover stars, and the halo adds light outside the disk with zero opacity.
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            if (observer == null || system.sun() == null) {
                shader.safeGetUniform("SolarColor").set(1.0F, 0.97F, 0.79F);
                draw(STAR, sun, Math.sin(Math.toRadians(1.5)), Vec3.ZERO, 0);
            }
            if (observer != null) {
                // The projection keeps the apparent sky at sea level underground.
                // The map blend uses the physical camera position even there.
                Vec3 eye = region == null && altitude < 0
                        ? observer.position().add(observer.up().scale(altitude)) : observer.position();
                renderBodies(system, observer, eye, seconds, region == null ? dimension : null, globeOpacity, nadirOpacity, horizon);
            } else if (globeOpacity > 0) {
                shader.safeGetUniform("BodyOpacity").set(globeOpacity, nadirOpacity);
                shader.safeGetUniform("Horizon").set(-1.0F);
                drawBody(new Disc(hasAtmosphere ? LOCAL_ATMOSPHERIC_GLOBE : LOCAL_AIRLESS_GLOBE, NADIR,
                        new Vec3(0, 1, 0), radius, distance, altitude, dimension, planet, 0, sun, null), false);
            }
            if (tint > 0) {
                ShaderPackTint.composeVanilla(target, clipToWorld, horizon, tint);
            }
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            if (tint > 0) {
                target.bindWrite(true);
                RenderSystem.enableDepthTest();
            }
            if (afterShaderPack) {
                GL11.glDepthRange(0, 1);
            }
        }
        return true;
    }

    private static float setView(Matrix4f clipToWorld, int width, int height, Vec3 sun, Vec3 pole, double seconds,
                                 float density, float skyDensity, float weather, float lightning, float horizon) {
        float daylight = Mth.clamp(((float) sun.y + 0.18F) / 0.33F, 0, 1);
        float starBrightness = 0.8F * (1 - density * daylight) * (1 - density * weather);
        shader.safeGetUniform("ClipToWorld").set(clipToWorld);
        shader.safeGetUniform("PixelPadding").set(4.0F / width, 4.0F / height);
        shader.safeGetUniform("Density").set(density);
        shader.safeGetUniform("SkyDensity").set(skyDensity);
        shader.safeGetUniform("Weather").set(weather);
        shader.safeGetUniform("LightningFlash").set(lightning);
        shader.safeGetUniform("StarBrightness").set(starBrightness);
        shader.safeGetUniform("Horizon").set(horizon);
        shader.safeGetUniform("BodyOpacity").set(1.0F, 1.0F);
        shader.safeGetUniform("NightSideBrightness").set(0.0F);
        shader.safeGetUniform("MapRim").set(0.0F);
        shader.safeGetUniform("SkySunDirection").set(sun.toVector3f());
        shader.safeGetUniform("BodyPole").set(pole.toVector3f());
        double cloudAngle = (seconds % CLOUD_REVOLUTION_SECONDS) * (2 * Math.PI / CLOUD_REVOLUTION_SECONDS);
        shader.safeGetUniform("CloudRotation").set((float) Math.cos(cloudAngle), (float) Math.sin(cloudAngle));
        shader.setSampler("SurfaceMap", null);
        shader.setSampler("LoadedSurface", null);
        shader.setSampler("LoadedSurfaceFade", null);
        shader.safeGetUniform("SurfaceCircumference").set(0.0F);
        return starBrightness;
    }

    static Appearance appearance(ResourceLocation dimension) {
        return appearances.getOrDefault(dimension, Appearance.DEFAULT);
    }

    /** Set up a vacuum view in inertial axes. The caller owns the framebuffer and depth state. */
    static boolean beginMapBodies(OrbitalMapViewport view, double seconds, float nightSideBrightness) {
        if (shader == null) {
            return false;
        }
        setView(view.clipToWorld(), view.width(), view.height(), Vec3.ZERO, PlanetSkyProjection.NORTH_POLE,
                seconds, 0, 0, 0, 0, -1);
        shader.safeGetUniform("GalaxyToLocal").set(GALAXY_TO_INERTIAL);
        draw(MAP_BACKGROUND, Vec3.ZERO, 0, Vec3.ZERO, 0);
        PlanetStarRenderer.draw(view.starView().mul(GALAXY_TO_INERTIAL), view.starProjection(),
                view.width(), view.height(), 0.50f);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        shader.safeGetUniform("NightSideBrightness").set(nightSideBrightness);
        return true;
    }

    static void drawMapBody(CelestialBody body, double displayRadius, Vec3 displacement, Vec3 primeMeridian, Vec3 light) {
        // Match the minimum disc used by depth and picking without changing atmospheric proportions.
        double radius = body.radius();
        double scale = radius / displayRadius;
        double distance = displacement.length() * scale;
        if (distance <= radius) {
            return;
        }
        var dimension = body.dimension();
        var properties = dimension == null ? null : PlanetFlightProperties.clientIn(dimension);
        boolean atmospheric = properties != null && properties.hasAtmosphere();
        int mode = body.star() != null ? MAP_STAR : atmospheric ? ATMOSPHERIC_BODY : ROCKY_BODY;
        shader.safeGetUniform("MapRim").set((float) (1 - scale));
        drawBody(new Disc(mode, displacement.normalize(), primeMeridian, radius, distance, distance - radius,
                dimension, properties, 0, light, body.star()), false);
    }

    private static void renderBodies(OrbitalSystem system, PlanetSkyProjection.Observer observer, Vec3 eye, double seconds,
                                     @Nullable ResourceLocation localDimension, float globeOpacity, float nadirOpacity, float horizon) {
        var visible = new ArrayList<Disc>();
        for (var body : system.bodies()) {
            boolean local = localDimension != null && localDimension.equals(body.dimension());
            if (local && globeOpacity == 0) {
                continue;
            }
            Vec3 center = system.bodyState(body.id(), seconds).position();
            Vec3 displacement = center.subtract(observer.position());
            double distance = displacement.length();
            var properties = body.dimension() == null ? null : PlanetFlightProperties.clientIn(body.dimension());
            boolean atmospheric = properties != null && properties.hasAtmosphere();
            boolean localAirless = local && !atmospheric;
            // An observer at or below sea level is projected onto the body's surface.
            if (distance > body.radius() || localAirless) {
                int mode = body.star() != null ? STAR : atmospheric ? (local ? LOCAL_ATMOSPHERIC_GLOBE : ATMOSPHERIC_BODY)
                        : (localAirless ? LOCAL_AIRLESS_GLOBE : ROCKY_BODY);
                Vec3 direction = observer.toLocal(displacement.scale(1 / distance));
                Vec3 primeMeridian = observer.toLocal(PlanetFrame.primeMeridian(system, body, seconds));
                double altitude = (eye == observer.position() ? distance : eye.distanceTo(center)) - body.radius();
                double globeDistance = localAirless ? Math.max(distance, body.radius()) : distance;
                var light = observer.toLocal(OrbitalSunlight.at(system, center, seconds).direction());
                visible.add(new Disc(mode, direction, primeMeridian, body.radius(), globeDistance, altitude, body.dimension(),
                        properties, local || localDimension == null ? PlanetFrame.worldWidth(body) : 0, light, body.star()));
            }
        }
        visible.sort(Comparator.comparingDouble(Disc::distance).reversed());
        for (var disc : visible) {
            boolean local = localDimension != null && localDimension.equals(disc.dimension());
            shader.safeGetUniform("BodyOpacity").set(local ? globeOpacity : 1.0F, local ? nadirOpacity : 1.0F);
            // Only the local surface can lie below the geometric horizon.
            shader.safeGetUniform("Horizon").set(local ? -1.0F : horizon);
            drawBody(disc, true);
        }
    }

    private record Disc(int mode, Vec3 direction, Vec3 primeMeridian, double radius, double distance, double altitude,
                        @Nullable ResourceLocation dimension, @Nullable PlanetFlightProperties properties, double surfaceWidth,
                        Vec3 light, @Nullable CelestialBody.Star star) {}

    private static void drawBody(Disc disc, boolean useSurfaceMap) {
        shader.safeGetUniform("SurfaceCircumference").set(0.0F);
        shader.safeGetUniform("SurfaceTileFading").set(0);
        shader.setSampler("LoadedSurface", null);
        shader.setSampler("LoadedSurfaceFade", null);
        double relativeRadius = disc.radius() / disc.distance();
        if (disc.star() != null) {
            var color = disc.star().color();
            float scale = disc.star().brightness();
            shader.safeGetUniform("SolarColor").set(color.red() * scale, color.green() * scale, color.blue() * scale);
            draw(disc.mode(), disc.direction(), relativeRadius, disc.primeMeridian(), 0);
            return;
        }
        shader.safeGetUniform("LightDirection").set(disc.light().toVector3f());
        var appearance = appearance(disc.dimension());
        if (disc.mode() == LOCAL_AIRLESS_GLOBE) {
            // Compute the cutoff before rounding the radius ratio for the shader.
            shader.safeGetUniform("Horizon").set(AscentSky.horizonY(relativeRadius));
        }
        setColor("HighlandColor", appearance.moonSurface().highlandColor());
        setColor("MareColor", appearance.moonSurface().mareColor());
        if (disc.mode() != ROCKY_BODY && disc.mode() != LOCAL_AIRLESS_GLOBE) {
            var properties = disc.properties();
            float height = 0;
            float scale = 0;
            float edgeDensity = 0;
            if (properties != null) {
                height = (float) (properties.atmosphereTop() / disc.distance());
                scale = (float) (properties.scaleHeight() / disc.distance());
                edgeDensity = (float) Math.exp(-properties.atmosphereTop() / properties.scaleHeight());
            }
            shader.safeGetUniform("BodyAtmosphere").set((float) relativeRadius + height, scale, edgeDensity);
            shader.safeGetUniform("TerrainClip").set(disc.mode() == LOCAL_ATMOSPHERIC_GLOBE
                    ? (float) (4.0 * viewDistance() / disc.distance()) : 0.0F);
            setColor("LimbDayColor", appearance.atmosphere().limbDayColor());
            setColor("LimbTwilightColor", appearance.atmosphere().limbTwilightColor());
            setColor("ShellExtinction", appearance.atmosphere().extinction());
            shader.safeGetUniform("DrySurface").set(drySurface(disc.dimension(), appearance));
            shader.safeGetUniform("CloudOpacity").set(appearance.cloudOpacity());
            shader.safeGetUniform("WaterGlintStrength").set(appearance.waterGlintStrength());
        }
        shader.safeGetUniform("SurfaceDetailStrength").set(appearance.surfaceDetailStrength());
        var map = appearance.surfaceMap();
        if (useSurfaceMap && disc.surfaceWidth() > 0) {
            var level = Minecraft.getInstance().level;
            float opacity = level != null && level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)
                    ? 1 - SurfaceMapBlend.proceduralWeight(disc.altitude(), map.blendStart(), map.blendEnd()) : 1;
            LoadedSurface.bind(shader, disc.dimension(), disc.surfaceWidth(), opacity);
        }
        var texture = useSurfaceMap && map.enabled() ? SurfaceMapClient.texture(disc.dimension()) : null;
        float weight = texture == null ? 0 : 1 - SurfaceMapBlend.proceduralWeight(
                disc.altitude(), map.blendStart(), map.blendEnd());
        shader.safeGetUniform("SurfaceMapWeight").set(weight);
        if (weight > 0) {
            float width = texture.width();
            shader.safeGetUniform("SurfaceMapSampling").set((float) (width / (2 * Math.PI)), 4 / (width * width));
            shader.safeGetUniform("SurfaceMapEdgeWarp").set(map.edgeWarp());
            shader.setSampler("SurfaceMap", texture.id());
        } else {
            shader.setSampler("SurfaceMap", null);
        }
        draw(disc.mode(), disc.direction(), relativeRadius, disc.primeMeridian(),
                PlanetSkyProjection.surfaceSeed(disc.dimension().toString()));
    }

    private static int drySurface(@Nullable ResourceLocation dimension, Appearance appearance) {
        if (appearance.moonSurface().equals(Appearance.DEFAULT.moonSurface())) {
            return OCEAN_SURFACE;
        }
        if (OrbitalSystem.RIME.equals(dimension)) {
            return RIME_SURFACE;
        }
        return OrbitalSystem.CINDER.equals(dimension) ? CINDER_SURFACE : ROCK_SURFACE;
    }

    private static void setColor(String name, Color color) {
        shader.safeGetUniform(name).set(color.red(), color.green(), color.blue());
    }

    private static void draw(int mode, Vec3 direction, double relativeRadius, Vec3 primeMeridian, int seed) {
        shader.safeGetUniform("Mode").set(mode);
        shader.safeGetUniform("BodyDirection").set(direction.toVector3f());
        shader.safeGetUniform("Radius").set((float) relativeRadius);
        shader.safeGetUniform("PrimeMeridian").set(primeMeridian.toVector3f());
        shader.safeGetUniform("SurfaceSeed").set(seed);
        RenderSystem.setShader(() -> shader);
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        buffer.addVertex(-1, -1, 0.9999F);
        buffer.addVertex(1, -1, 0.9999F);
        buffer.addVertex(1, 1, 0.9999F);
        buffer.addVertex(-1, 1, 0.9999F);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }
}
