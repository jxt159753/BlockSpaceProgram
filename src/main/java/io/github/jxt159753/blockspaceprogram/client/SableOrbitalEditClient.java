package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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
            if (version < 0) return false;
            var held = game.player.getItemInHand(hand);
            PacketDistributor.sendToServer(new OrbitalEditNetworking.Intent(ship.getUUID(), version, pos, hit.getDirection(),
                    hand, Item.getId(held.getItem()), remove));
            return true;
        }
        return false;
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
