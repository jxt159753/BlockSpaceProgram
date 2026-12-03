package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import io.github.jxt159753.blockspaceprogram.client.AscentSky;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class WeatherRendererMixin {
    @Shadow private ClientLevel level;
    @Unique private boolean bsp$aboveClouds;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void bsp$skipPrecipitationAboveClouds(LightTexture light, float partialTick, double x, double y, double z,
                                                 CallbackInfo callback, @Share("cloudCeiling") LocalFloatRef ceiling) {
        double distanceBelowClouds = PlanetSkyClient.weatherCloudBase(level) - y;
        if (distanceBelowClouds <= 0) {
            callback.cancel();
        } else {
            ceiling.set((float) distanceBelowClouds);
        }
    }

    @ModifyExpressionValue(method = "renderSnowAndRain", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float bsp$fadePrecipitation(float rain, @Share("cloudCeiling") LocalFloatRef ceiling) {
        if (rain <= 0) return rain;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return rain * AscentSky.precipitationWeight(-ceiling.get()) * PlanetSkyClient.precipitationSpeedWeight(camera);
    }

    @ModifyArg(method = "renderSnowAndRain", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/vertex/BufferBuilder;addVertex(FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), index = 1)
    private float bsp$clipPrecipitationAtCloudBase(float y, @Share("cloudCeiling") LocalFloatRef ceiling,
                                                  @Share("clippedHeight") LocalFloatRef clipped) {
        float clippedY = Math.min(y, ceiling.get());
        clipped.set(y - clippedY);
        return clippedY;
    }

    @ModifyArg(method = "renderSnowAndRain", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/vertex/VertexConsumer;setUv(FF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), index = 1)
    private float bsp$preservePrecipitationTexture(float v, @Share("clippedHeight") LocalFloatRef clipped) {
        // Vanilla's V increases downward by a quarter of a texture per block.
        return v + clipped.get() * 0.25F;
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void bsp$stopRainAboveClouds(Camera camera, CallbackInfo callback, @Share("cloudBase") LocalDoubleRef base) {
        double cloudBase = PlanetSkyClient.weatherCloudBase(level);
        if (camera.getPosition().y < cloudBase) {
            bsp$aboveClouds = false;
            base.set(cloudBase);
            return;
        }
        if (!bsp$aboveClouds) {
            var sounds = Minecraft.getInstance().getSoundManager();
            sounds.stop(SoundEvents.WEATHER_RAIN.getLocation(), SoundSource.WEATHER);
            sounds.stop(SoundEvents.WEATHER_RAIN_ABOVE.getLocation(), SoundSource.WEATHER);
            bsp$aboveClouds = true;
        }
        callback.cancel();
    }

    @ModifyExpressionValue(method = "tickRain", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float bsp$fadeRainEffects(float rain, @Local(argsOnly = true) Camera camera,
                                      @Share("cloudBase") LocalDoubleRef base) {
        return rain * AscentSky.precipitationWeight(camera.getPosition().y - base.get());
    }

    @WrapOperation(method = "tickRain", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation bsp$clipRainSplashes(Biome biome, BlockPos position, Operation<Biome.Precipitation> weather,
                                                     @Share("cloudBase") LocalDoubleRef base) {
        return position.getY() >= base.get() ? Biome.Precipitation.NONE : weather.call(biome, position);
    }

    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float bsp$fadeRainInSky(float rain, @Local(argsOnly = true) Camera camera) {
        return rain * PlanetSkyClient.weatherWeight(level, camera.getPosition().y);
    }
}
