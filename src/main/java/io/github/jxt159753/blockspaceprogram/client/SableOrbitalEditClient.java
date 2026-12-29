package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

final class SableOrbitalEditClient {
    private SableOrbitalEditClient() {}

    static boolean send(Minecraft game, BlockHitResult hit, InteractionHand hand, boolean remove) {
        var pos = hit.getBlockPos();
        if (!(Sable.HELPER.getContaining(game.level, pos) instanceof ClientSubLevel plot)) return false;
        for (var entity : game.level.entitiesForRendering()) {
            if (!(entity instanceof AssembledShipEntity ship) || !ship.isFlyingShip() || ship.design() == null) continue;
            var origin = ship.blockPosition();
            if (Sable.HELPER.getContainingClient(ship) != plot) {
                int segment = 1;
                while (ship.jointPlotId(segment) != null && !plot.getUniqueId().equals(ship.jointPlotId(segment))) segment++;
                if (ship.jointPlotId(segment) == null) continue;
                var center = plot.getPlot().getCenterBlock();
                origin = center.atY(ship.jointOriginY(segment, center.getY()));
            }
            long version = OrbitalEditNetworking.versionAt(ship, pos.subtract(origin));
            // A second click can hit the predicted block before the first delta reaches us.
            if (version < 0) version = OrbitalEditClient.PREDICTIONS.versionAt(pos, ship.getUUID(), plot.getUniqueId());
            if (version < 0) continue;
            var held = game.player.getItemInHand(hand);
            // Capture the item before the predicted use can empty the stack.
            var intent = new OrbitalEditNetworking.Intent(ship.getUUID(), version, pos, hit.getDirection(),
                    hand, Item.getId(held.getItem()), remove);
            if (!remove && held.getItem() instanceof BlockItem item) {
                var cell = pos.relative(hit.getDirection());
                if (OrbitalEditClient.PREDICTIONS.versionAt(cell, ship.getUUID(), plot.getUniqueId()) >= 0) return true;
                if (hand == InteractionHand.MAIN_HAND) {
                    game.player.connection.send(new ServerboundSetCarriedItemPacket(game.player.getInventory().selected));
                }
                predict(game, ship, plot, cell, item, new BlockPlaceContext(game.player, hand, held, hit), version);
            }
            PacketDistributor.sendToServer(intent);
            return true;
        }
        return false;
    }

    private static final int PREDICTION_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE | Block.UPDATE_KNOWN_SHAPE;

    private static void predict(Minecraft game, AssembledShipEntity ship, ClientSubLevel plot, BlockPos cell,
                                BlockItem item, BlockPlaceContext context, long version) {
        var level = game.level;
        if (!cell.equals(context.getClickedPos()) || Sable.HELPER.getContaining(level, cell) != plot
                || !level.getBlockState(cell).isAir() || !game.player.mayBuild() || !item.isEnabled(level.enabledFeatures())) return;
        var state = item.getBlock().getStateForPlacement(context);
        if (state == null || state.getBlock().asItem() != item || !HullAssembly.canEditBlock(level, cell, state)
                || !state.canSurvive(level, cell)
                || !level.isUnobstructed(state, cell, CollisionContext.of(game.player))) return;
        var placement = new OrbitalEditClient.Placement(ship.getUUID(), plot.getUniqueId(), level.getBlockState(cell),
                state, version + 1, level.getGameTime() + 120);
        if (!OrbitalEditClient.PREDICTIONS.add(cell, placement)) return;
        // Keep the design and mass authoritative. Only the client plot and held stack are predicted.
        if (!level.setBlock(cell, state, PREDICTION_FLAGS)) {
            OrbitalEditClient.PREDICTIONS.finish(cell, ship.getUUID());
            return;
        }
        context.getItemInHand().consume(1, game.player);
        game.gameRenderer.itemInHandRenderer.itemUsed(context.getHand());
        var sound = state.getSoundType(level, cell, game.player);
        level.playSound(game.player, cell, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
    }

    static void rollback(ClientLevel level, BlockPos cell, OrbitalEditClient.Placement prediction) {
        if (Sable.HELPER.getContaining(level, cell) instanceof ClientSubLevel plot
                && prediction.canRollback(plot.getUniqueId(), level.getBlockState(cell))) {
            level.setBlock(cell, prediction.before(), PREDICTION_FLAGS);
        }
    }

    static void draw(Minecraft game, RenderLevelStageEvent event, Set<OrbitalEditNetworking.Pending> pending) {
        var buffers = game.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(RenderType.lines());
        var poses = event.getPoseStack();
        for (var change : pending) {
            var cell = change.cell();
            if (!(Sable.HELPER.getContaining(game.level, cell) instanceof ClientSubLevel plot)) continue;
            var pose = plot.renderPose(event.getPartialTick().getGameTimeDeltaPartialTick(false));
            var offset = pose.transformPosition(Vec3.atLowerCornerOf(cell)).subtract(event.getCamera().getPosition());
            var scale = pose.scale();
            poses.pushPose();
            poses.translate(offset.x, offset.y, offset.z);
            poses.mulPose(new Quaternionf(pose.orientation()));
            poses.scale((float) scale.x(), (float) scale.y(), (float) scale.z());
            LevelRenderer.renderLineBox(poses, lines, new AABB(0, 0, 0, 1, 1, 1).inflate(0.003), 1F, 0.72F, 0.20F, 1F);
            poses.popPose();
        }
        buffers.endBatch(RenderType.lines());
    }
}
