package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.SolarPanelModel.Visuals;
import io.github.jxt159753.blockspaceprogram.client.SolarPanelModel.Wing;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

final class SableSolarPanelRenderer {
    private static final double DEBRIS_LIFE = 2;
    private static final Map<AssembledShipEntity, Visuals> SHIPS = new IdentityHashMap<>();
    private static final List<Debris> DEBRIS = new ArrayList<>();
    private static long previousFrame;
    private static double time;

    private SableSolarPanelRenderer() {}

    static void beginFrame(boolean paused) {
        long now = System.nanoTime();
        if (!paused && previousFrame != 0) {
            time += (now - previousFrame) * 1.0e-9;
        }
        previousFrame = now;
    }

    static double time() {
        return time;
    }

    static void remove(AssembledShipEntity ship) {
        SHIPS.remove(ship);
    }

    static void clear() {
        SHIPS.clear();
        DEBRIS.clear();
    }

    static boolean isPlotBlock(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        return level != null && Sable.HELPER.getContaining(level, pos) instanceof ClientSubLevel;
    }

    static void render(AssembledShipEntity ship, ShipDesign design, float partialTick, PoseStack stack, MultiBufferSource buffers,
            int light) {
        var visuals = visuals(ship, design, partialTick);
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot != null && !visuals.wings.isEmpty()) {
            var damage = ship.damagedParts();
            var vertices = buffers.getBuffer(SolarPanelModel.SOLID);
            for (var wing : visuals.wings) {
                var root = SableShipRendering.world(ship, wing.panel.node(), partialTick,
                        wing.panel.root().relative(wing.panel.facing(), 0.125));
                int wingLight = PartRenderingClient.partLight(ship.level(), BlockPos.containing(root), light);
                stack.pushPose();
                SableShipRendering.transform(ship, wing.panel.node(), partialTick, stack);
                wing.render(visuals.broken, damage, time, stack, vertices, wingLight);
                stack.popPose();
            }
        }
    }

    static Visuals visuals(AssembledShipEntity ship, ShipDesign design, float partialTick) {
        var deployed = ship.deployedSolarPanels();
        var broken = ship.brokenSolarPanels();
        var visuals = SHIPS.get(ship);
        if (visuals == null || visuals.design != design) {
            visuals = new Visuals(design, deployed, broken, time);
            SHIPS.put(ship, visuals);
        } else {
            for (var wing : visuals.wings) {
                int index = wing.panel.index();
                if (broken.get(index) && !visuals.broken.get(index)) {
                    shed(ship, wing, partialTick);
                }
                wing.target(deployed.get(wing.panel.node()), time);
            }
            visuals.broken = broken;
        }
        return visuals;
    }

    static AABB cullingBounds(AssembledShipEntity ship, ShipDesign design, AABB bounds) {
        var visuals = SHIPS.get(ship);
        return visuals != null && visuals.design == design && !visuals.wings.isEmpty() ? visuals.bounds : bounds;
    }

    static boolean hasWings(AssembledShipEntity ship) {
        var visuals = SHIPS.get(ship);
        return visuals != null && !visuals.wings.isEmpty();
    }

    private static void shed(AssembledShipEntity ship, Wing wing, float partialTick) {
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot == null || !plot.isFinalized()) {
            return;
        }
        var craft = SableShipCamera.dockingCraft(ship, partialTick);
        var velocity = craft == null ? Vec3.ZERO : craft.velocity();
        var pose = plot.renderPose(partialTick);
        var origin = ship.getPosition(partialTick);
        var push = rotate(pose.orientation(), wing.panel.extension()).scale(3);
        var random = ship.level().random;
        for (var part : SolarPanelModel.pieces(wing.panel, wing.progress(time))) {
            Vec3 center = pose.transformPosition(origin.add(part.center()));
            var piece = new SolarPanelModel.Piece(center, rotate(pose.orientation(), part.forward()),
                    rotate(pose.orientation(), part.normal()), part.length(), part.width(), part.thickness());
            DEBRIS.add(new Debris(piece, velocity.add(push).add(randomAxis(random)), randomAxis(random),
                    Math.PI * random.nextDouble(), time));
        }
    }

    static void renderDebris(RenderLevelStageEvent event) {
        if (DEBRIS.isEmpty() || BlockSpaceProgram.isIrisShadowPass()) {
            return;
        }
        DEBRIS.removeIf(piece -> time - piece.started() >= DEBRIS_LIFE);
        var game = Minecraft.getInstance();
        var buffers = game.renderBuffers().bufferSource();
        var vertices = buffers.getBuffer(SolarPanelModel.DEBRIS);
        Vec3 camera = event.getCamera().getPosition();
        for (var debris : DEBRIS) {
            double elapsed = time - debris.started();
            var start = debris.piece();
            Vec3 center = start.center().add(debris.velocity().scale(elapsed));
            Vec3 axis = debris.axis();
            var tumble = new Quaterniond().rotationAxis(elapsed * debris.angularSpeed(), axis.x, axis.y, axis.z);
            var piece = new SolarPanelModel.Piece(center.subtract(camera), rotate(tumble, start.forward()),
                    rotate(tumble, start.normal()), start.length(), start.width(), start.thickness());
            int color = ((int) (255 * (1 - elapsed / DEBRIS_LIFE)) << 24) | 0xFFFFFF;
            int light = LevelRenderer.getLightColor(game.level, BlockPos.containing(center));
            SolarPanelModel.render(piece, vertices, event.getPoseStack().last(), light, color, false);
        }
        buffers.endBatch(SolarPanelModel.DEBRIS);
    }

    private static Vec3 randomAxis(RandomSource random) {
        double z = 2 * random.nextDouble() - 1;
        double azimuth = 2 * Math.PI * random.nextDouble();
        double radius = Math.sqrt(1 - z * z);
        return new Vec3(radius * Math.cos(azimuth), radius * Math.sin(azimuth), z);
    }

    private static Vec3 rotate(Quaterniondc rotation, Vec3 vector) {
        var point = rotation.transform(new Vector3d(vector.x, vector.y, vector.z));
        return new Vec3(point.x, point.y, point.z);
    }

    private record Debris(SolarPanelModel.Piece piece, Vec3 velocity, Vec3 axis, double angularSpeed, double started) {}
}
