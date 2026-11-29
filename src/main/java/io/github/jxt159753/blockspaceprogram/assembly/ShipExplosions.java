package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

final class ShipExplosions {
    private ShipExplosions() {}

    static void explode(ServerLevel level, Vec3 position, float strength, float density,
            Predicate<BlockPos> protectedBlock) {
        var payload = new AssemblyNetworking.ShipExplosion(position, strength, density);
        AssemblyNetworking.sendShipExplosion(level, payload);

        boolean damageEntities = ShipServerConfig.EXPLOSION_DAMAGE_ENTITIES.get();
        boolean breakBlocks = ShipServerConfig.EXPLOSION_BREAK_BLOCKS.get();
        if (!damageEntities && !breakBlocks) {
            return;
        }

        var interaction = Explosion.BlockInteraction.KEEP;
        if (breakBlocks) {
            interaction = level.getGameRules().getBoolean(GameRules.RULE_TNT_EXPLOSION_DROP_DECAY)
                    ? Explosion.BlockInteraction.DESTROY_WITH_DECAY : Explosion.BlockInteraction.DESTROY;
        }
        var calculator = new ExplosionDamageCalculator() {
            @Override
            public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter reader,
                    BlockPos pos, BlockState state, FluidState fluid) {
                // Sable can apply a rigid-body impulse when a plot block stops a blast ray.
                if ((!state.isAir() || !fluid.isEmpty()) && protectedBlock.test(pos)) {
                    return Optional.empty();
                }
                return super.getBlockExplosionResistance(explosion, reader, pos, state, fluid);
            }

            @Override
            public boolean shouldBlockExplode(Explosion explosion, BlockGetter reader, BlockPos pos,
                    BlockState state, float power) {
                return breakBlocks;
            }

            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                return damageEntities;
            }

            @Override
            public float getKnockbackMultiplier(Entity entity) {
                return damageEntities ? super.getKnockbackMultiplier(entity) : 0;
            }
        };
        var explosion = new Explosion(level, null, null, calculator, position.x, position.y, position.z,
                payload.radius(), false, interaction, ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER,
                Holder.direct(SoundEvents.EMPTY));
        // ServerLevel.explode sends a vanilla explosion packet. Run only the server-side phases.
        if (EventHooks.onExplosionStart(level, explosion)) {
            return;
        }
        explosion.explode();
        if (breakBlocks) {
            explosion.getToBlow().removeIf(protectedBlock);
            explosion.finalizeExplosion(false);
        }
    }
}
