package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking.Pending;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class OrbitalEditClient {
    private static final Map<Pending, Long> PENDING = new HashMap<>();

    static final Predictions PREDICTIONS = new Predictions();

    record Placement(UUID ship, UUID plot, BlockState before, BlockState placed, long version, long expiresAt) {
        boolean canRollback(UUID currentPlot, BlockState current) {
            return plot.equals(currentPlot) && current == placed;
        }
    }

    static final class Predictions {
        private final Map<BlockPos, Placement> cells = new HashMap<>();

        boolean add(BlockPos cell, Placement placement) {
            return cells.putIfAbsent(cell, placement) == null;
        }

        long versionAt(BlockPos cell, UUID ship, UUID plot) {
            var placement = cells.get(cell);
            return placement != null && placement.ship().equals(ship) && placement.plot().equals(plot)
                    ? placement.version() : -1;
        }

        @Nullable Placement finish(BlockPos cell, UUID ship) {
            var placement = cells.get(cell);
            return placement != null && placement.ship().equals(ship) ? cells.remove(cell) : null;
        }

        void verified(BlockPos cell) {
            cells.remove(cell);
        }

        void expire(long now, BiConsumer<BlockPos, Placement> rollback) {
            cells.entrySet().removeIf(entry -> {
                if (entry.getValue().expiresAt() > now) return false;
                rollback.accept(entry.getKey(), entry.getValue());
                return true;
            });
        }
    }

    private OrbitalEditClient() {}

    private static boolean available(Minecraft game) {
        return game.player != null && game.level != null && !game.player.isSpectator()
                && ModList.get().isLoaded("sable") && OrbitalEditNetworking.available(game.player.connection);
    }

    @SubscribeEvent
    public static void place(InputEvent.InteractionKeyMappingTriggered event) {
        var game = Minecraft.getInstance();
        if (!event.isUseItem() || !available(game) || !(game.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !game.player.isShiftKeyDown()
                && HullAssembly.isInteractive(game.level.getBlockState(hit.getBlockPos()))) return;
        var hand = event.getHand();
        if (hand == InteractionHand.MAIN_HAND && game.player.getMainHandItem().isEmpty()) hand = InteractionHand.OFF_HAND;
        if (game.player.getItemInHand(hand).getItem() instanceof BlockItem
                && SableOrbitalEditClient.send(game, hit, hand, false)) {
            event.setCanceled(true);
            if (hand != event.getHand()) {
                event.setSwingHand(false);
                game.player.swing(hand);
            }
        }
    }

    @SubscribeEvent
    public static void mine(PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getLevel().isClientSide || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        var game = Minecraft.getInstance();
        if (available(game) && game.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(event.getPos())) {
            SableOrbitalEditClient.send(game, hit, InteractionHand.MAIN_HAND, true);
        }
    }

    public static void pending(Pending pending) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (pending.show()) {
            PENDING.put(pending, level.getGameTime() + 120);
        } else {
            PENDING.remove(new Pending(pending.ship(), pending.cell(), true));
            // Successful edits send the authoritative block first. Only a rejected prediction remains.
            var placement = PREDICTIONS.finish(pending.cell(), pending.ship());
            if (placement != null) SableOrbitalEditClient.rollback(level, pending.cell(), placement);
        }
    }

    public static void verified(BlockPos cell) {
        if (!PREDICTIONS.cells.isEmpty()) PREDICTIONS.verified(cell);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (PREDICTIONS.cells.isEmpty() && PENDING.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        PENDING.values().removeIf(expiry -> expiry <= now);
        PREDICTIONS.expire(now, (cell, placement) -> SableOrbitalEditClient.rollback(level, cell, placement));
    }

    @SubscribeEvent
    public static void clear(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            PENDING.clear();
            PREDICTIONS.cells.clear();
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (PENDING.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || BlockSpaceProgram.isIrisShadowPass()) return;
        var game = Minecraft.getInstance();
        if (available(game)) SableOrbitalEditClient.draw(game, event, PENDING.keySet());
    }
}
