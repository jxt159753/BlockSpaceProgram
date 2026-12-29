package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.LoadedSurface;
import io.github.jxt159753.blockspaceprogram.client.OrbitalEditClient;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.client.ShipWrenchClient;
import io.github.jxt159753.blockspaceprogram.client.WorldHullShells;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.NozzleSegmentBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.LevelTimeAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin implements LevelTimeAccess {
    @Shadow @Final private LevelRenderer levelRenderer;

    // A matching server state need not dirty the block, but it still confirms the prediction.
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void bsp$verifyPlacement(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        OrbitalEditClient.verified(pos);
    }

    @Inject(method = "setBlocksDirty", at = @At("TAIL"))
    private void bsp$onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        var level = (ClientLevel) (Object) this;
        LoadedSurface.blockChanged(level, pos);
        if (oldState != newState) {
            ShipWrenchClient.blockChanged(level, pos);
            WorldHullShells.blockChanged(level, pos, oldState, newState);
        }
    }

    @Inject(method = "unload", at = @At("TAIL"))
    private void bsp$unloadWorldTanks(LevelChunk chunk, CallbackInfo ci) {
        WorldHullShells.unloaded((ClientLevel) (Object) this, chunk.getPos());
    }

    @Inject(method = "setBlocksDirty", at = @At("TAIL"))
    private void bsp$updateContextModels(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (!bsp$crossesSecondNeighbor(x) && !bsp$crossesSecondNeighbor(y) && !bsp$crossesSecondNeighbor(z)) {
            return;
        }
        if (oldState.getBlock() instanceof NozzleSegmentBlock || newState.getBlock() instanceof NozzleSegmentBlock
                || ModularEngines.isChamber(oldState) || ModularEngines.isChamber(newState)) {
            // Vanilla and Sodium pad block ranges differently. Mark the affected sections directly.
            for (int sx = (x - 2) >> 4; sx <= (x + 2) >> 4; sx++) {
                for (int sy = (y - 2) >> 4; sy <= (y + 2) >> 4; sy++) {
                    for (int sz = (z - 2) >> 4; sz <= (z + 2) >> 4; sz++) {
                        levelRenderer.setSectionDirty(sx, sy, sz);
                    }
                }
            }
        }
    }

    private static boolean bsp$crossesSecondNeighbor(int coordinate) {
        int local = coordinate & 15;
        return local == 1 || local == 14;
    }

    // Vanilla uses the cosine of this angle for its lightmap, cloud color, and fog.
    @Override
    public float getTimeOfDay(float partialTick) {
        return PlanetSkyClient.solarTime((ClientLevel) (Object) this, partialTick);
    }

    // Iris reads getDayTime for worldTime; dayTime remains the synchronized vanilla clock.
    public long getDayTime() {
        return PlanetSkyClient.shaderDayTime((ClientLevel) (Object) this);
    }

    @ModifyExpressionValue(method = "getSkyColor", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F")
    })
    private float bsp$fadeSkyWeather(float strength, @Local(argsOnly = true) Vec3 position) {
        return strength * PlanetSkyClient.weatherWeight((ClientLevel) (Object) this, position.y);
    }

    @ModifyConstant(method = "getSkyColor", constant = @Constant(floatValue = 0.45F))
    private float bsp$fadeSkyFlash(float strength, @Local(argsOnly = true) Vec3 position) {
        return strength * PlanetSkyClient.weatherWeight((ClientLevel) (Object) this, position.y);
    }

    @Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true)
    private void bsp$vacuumSkyColor(Vec3 position, float partialTick, CallbackInfoReturnable<Vec3> callback) {
        if (BlockSpaceProgram.isIrisShaderPackInUse() && PlanetSkyClient.vacuum((ClientLevel) (Object) this, position.y)) {
            callback.setReturnValue(Vec3.ZERO);
        }
    }
}
