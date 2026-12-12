package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;

/** Renders the selected node bounds in the moving Sable plot. */
final class ShipPanelOutline {
    private ShipPanelOutline() {}

    static void render(RenderLevelStageEvent event, ShipPanelScreen screen) {
        var game = Minecraft.getInstance();
        var ship = screen.ship;
        var design = ship.design();
        if (design == null || !screen.hasCurrentDesign() || game.player == null || game.player.getVehicle() != ship) {
            return;
        }
        var container = SubLevelContainer.getContainer(game.level);
        var plot = container == null ? null : container.getPlot(ship.chunkPosition());
        if (plot == null || !(plot.getSubLevel() instanceof ClientSubLevel subLevel)) {
            return;
        }
        var source = screen.highlightedNodes();
        var target = screen.targetNodes();
        if (source.isEmpty() && target.isEmpty()) {
            return;
        }
        var pose = subLevel.renderPose(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        var offset = pose.transformPosition(Vec3.atLowerCornerOf(ship.blockPosition())).subtract(event.getCamera().getPosition());
        var scale = pose.scale();
        var poses = event.getPoseStack();
        var buffers = game.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(RenderType.lines());
        poses.pushPose();
        poses.translate(offset.x, offset.y, offset.z);
        poses.mulPose(new Quaternionf(pose.orientation()));
        poses.scale((float) scale.x(), (float) scale.y(), (float) scale.z());
        if (screen instanceof JointPanelScreen joints && joints.hoveredJoint() != null) {
            var frames = io.github.jxt159753.blockspaceprogram.assembly.JointControl.nodeFrames(design, ship.jointReadings());
            for (int node : source) {
                poses.pushPose();
                AssemblyViewport.transform(poses, frames[node]);
                draw(poses, lines, design, List.of(node), 0.25F, 0.83F, 1.0F);
                poses.popPose();
            }
            var connection = joints.hoveredJoint();
            poses.pushPose();
            AssemblyViewport.transform(poses, frames[connection.base()]);
            for (var block : connection.joint().blocks()) {
                LevelRenderer.renderLineBox(poses, lines, new net.minecraft.world.phys.AABB(block).inflate(0.025),
                        1.0F, 0.67F, 0.26F, 1.0F);
            }
            poses.popPose();
        } else {
            draw(poses, lines, design, source, 0.25F, 0.83F, 1.0F);
        }
        draw(poses, lines, design, target, 1.0F, 0.67F, 0.26F);
        poses.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void draw(PoseStack poses, VertexConsumer lines,
            ShipDesign design, List<Integer> nodes, float red, float green, float blue) {
        for (int node : nodes) {
            if (node >= 0 && node < design.nodes().size()) {
                LevelRenderer.renderLineBox(poses, lines, design.nodes().get(node).bounds().inflate(0.02),
                        red, green, blue, 1.0F);
            }
        }
    }
}
