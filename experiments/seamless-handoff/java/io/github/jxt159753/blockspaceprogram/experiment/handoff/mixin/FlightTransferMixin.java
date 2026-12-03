package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.HandoffRegion;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.HandoffState;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.BuildMode;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffServerTrace;
import java.util.List;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SableShipFlight.class)
abstract class FlightTransferMixin {
    private static final boolean BSP_AUDIT = Boolean.getBoolean("bsp.handoff.audit");

    @Shadow @Final private AssembledShipEntity ship;

    @WrapMethod(method = "transfer")
    private AssembledShipEntity bsp$measureTransfer(ServerLevel target, Motion after, Quaterniondc rotation,
            boolean reentry, long ticks, HandoffRegion region, Vec3 acceleration, BuildMode buildMode,
            Operation<AssembledShipEntity> original) {
        var trace = HandoffServerTrace.beginTransfer();
        var source = ship.level().dimension().location();
        var design = ship.design();
        var propellant = BSP_AUDIT ? ship.propellant() : null;
        int stage = ship.activeStage();
        var passengers = BSP_AUDIT ? ship.getPassengers().stream().map(Entity::getUUID).toList() : List.of();
        AssembledShipEntity result = null;
        try {
            result = original.call(target, after, rotation, reentry, ticks, region, acceleration, buildMode);
            if (BSP_AUDIT && result != null) {
                var motion = result.activeFlight().motion();
                double angle = Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(after.orientation().dot(motion.orientation())))));
                HandoffExperiment.LOGGER.info(
                        "handoff314 audit ship={} position_delta={} velocity_delta={} angle_delta_degrees={} "
                                + "angular_velocity_delta={} propellant_equal={} stage_equal={} passengers_equal={}",
                        ship.getUUID(), after.center().distanceTo(motion.center()), after.velocity().distanceTo(motion.velocity()),
                        angle, after.angularVelocity().distanceTo(motion.angularVelocity()), propellant.equals(result.propellant()),
                        stage == result.activeStage(), passengers.equals(result.getPassengers().stream().map(Entity::getUUID).toList()));
            }
            return result;
        } finally {
            trace.finish(ship.getUUID(), source, target.dimension().location(), design.nodes().size(),
                    design.hullBlockCount(), result != null);
        }
    }

    @WrapOperation(method = "transfer", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;restoreHandoff(Lnet/minecraft/server/level/ServerLevel;Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;Lio/github/jxt159753/blockspaceprogram/assembly/SableShipFlight$Motion;ZLio/github/jxt159753/blockspaceprogram/collision/ShipCollisionBody$BuildMode;)Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;"))
    private AssembledShipEntity bsp$measureRestore(ServerLevel level, AssembledShipEntity source, Motion motion,
            boolean reentry, BuildMode buildMode, Operation<AssembledShipEntity> original) {
        long start = System.nanoTime();
        try {
            return original.call(level, source, motion, reentry, buildMode);
        } finally {
            HandoffServerTrace.restored(start);
        }
    }

    @WrapOperation(method = "movePlayer", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerPlayer;changeDimension(Lnet/minecraft/world/level/portal/DimensionTransition;)Lnet/minecraft/world/entity/Entity;"))
    private static net.minecraft.world.entity.Entity bsp$measureCrew(ServerPlayer player, DimensionTransition transition,
            Operation<net.minecraft.world.entity.Entity> original) {
        long start = System.nanoTime();
        try {
            return original.call(player, transition);
        } finally {
            HandoffServerTrace.moved(start);
        }
    }

    @WrapOperation(method = "moveCrew", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/SableShipFlight;movePlayer(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;FF)Z"))
    private boolean bsp$stallAfterRespawn(ServerPlayer player, ServerLevel level, Vec3 position, Vec3 velocity,
            float yaw, float pitch, Operation<Boolean> original) {
        boolean moved = original.call(player, level, position, velocity, yaw, pitch);
        long stallMillis = Boolean.getBoolean("bsp.handoff.fixture") ? Long.getLong("bsp.handoff.stallMillis", 0) : 0;
        if (moved && stallMillis > 0) {
            try {
                TimeUnit.MILLISECONDS.sleep(stallMillis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        return moved;
    }

    @WrapOperation(method = "transfer", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/assembly/SableShipFlight;removeForOrbit()V"))
    private void bsp$measureRemoval(SableShipFlight flight, Operation<Void> original) {
        long start = System.nanoTime();
        try {
            original.call(flight);
        } finally {
            HandoffServerTrace.removed(start);
        }
    }

    @Mixin(AssemblyNetworking.class)
    abstract static class Network {
        @ModifyVariable(method = "sendHandoff", at = @At("HEAD"), argsOnly = true)
        private static HandoffState bsp$selectProtocol(HandoffState state) {
            return HandoffExperiment.LIVE ? state : null;
        }
    }
}
