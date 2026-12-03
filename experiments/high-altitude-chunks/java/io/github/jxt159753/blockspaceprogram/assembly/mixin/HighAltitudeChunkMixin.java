package io.github.jxt159753.blockspaceprogram.assembly.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.assembly.HighAltitudeChunkConfig;
import io.github.jxt159753.blockspaceprogram.assembly.SableHighAltitudeChunks;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager", remap = false)
abstract class HighAltitudeChunkMixin {
    @WrapOperation(method = "inhabitChunk", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)"
                    + "Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess bsp$deferHighAltitudeChunk(ServerLevel level, int x, int z, ChunkStatus status, boolean create,
            Operation<ChunkAccess> original, @Local(argsOnly = true) UUID subLevelId) {
        if (HighAltitudeChunkConfig.defersChunks() && SableHighAltitudeChunks.aboveTerrainSections(level, subLevelId)) {
            // Both tickets are already registered and Sable discards the return value.
            return null;
        }
        return original.call(level, x, z, status, create);
    }
}
