package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.LandingLegDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.LandingLegStatus;
import io.github.jxt159753.blockspaceprogram.assembly.ShipLandingLeg;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3d;
import org.jetbrains.annotations.Nullable;

final class SableLandingLegRenderer {
    private static final RenderType METAL = RenderType.entitySolid(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "textures/entity/landing_leg.png"));
    private static final int SIDES = 12;
    private static final double MAX_PAD_ANGLE = Math.toRadians(20);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Map<AssembledShipEntity, Legs> SHIPS = new IdentityHashMap<>();
    private static long previousFrame;
    private static double frameSeconds;

    private SableLandingLegRenderer() {}

    static void beginFrame(boolean paused) {
        long now = System.nanoTime();
        frameSeconds = paused || previousFrame == 0 ? 0 : (now - previousFrame) * 1.0e-9;
        previousFrame = now;
    }

    static void remove(AssembledShipEntity ship) {
        SHIPS.remove(ship);
    }

    static void clear() {
        SHIPS.clear();
    }

    static @Nullable LandingLegStatus status(AssembledShipEntity ship, @Nullable ShipDesign design) {
        var legs = SHIPS.get(ship);
        var retracted = ship.retractedLandingLegs();
        var damage = ship.damagedParts();
        boolean deployed = false;
        if (legs != null && legs.design == design) {
            if (legs.mounts.isEmpty()) {
                return null;
            }
            for (var leg : legs.mounts) {
                int node = leg.mount.node();
                if (!damage.get(node)) {
                    boolean target = !retracted.get(node);
                    if (leg.progress != (target ? 1 : 0)) {
                        return LandingLegStatus.MOVING;
                    }
                    deployed |= target;
                }
            }
        } else {
            boolean hasLegs = false;
            if (design != null) {
                for (int node = 0; node < design.nodes().size(); node++) {
                    if (!design.nodes().get(node).landingLegs().isEmpty()) {
                        hasLegs = true;
                        deployed |= !damage.get(node) && !retracted.get(node);
                    }
                }
            }
            if (!hasLegs) {
                return null;
            }
        }
        return deployed ? LandingLegStatus.DEPLOYED : LandingLegStatus.RETRACTED;
    }

    static boolean isPlotBlock(BlockPos position) {
        var level = Minecraft.getInstance().level;
        return level != null && Sable.HELPER.getContaining(level, position) instanceof ClientSubLevel;
    }

    static void render(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        var level = game.level;
        var container = level == null ? null : SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        double seconds = frameSeconds;
        frameSeconds = 0;
        var buffers = game.renderBuffers().bufferSource();
        var matrices = event.getPoseStack().last();
        var camera = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var entity : level.entitiesForRendering()) {
            if (!(entity instanceof AssembledShipEntity ship)) {
                continue;
            }
            var design = ship.design();
            if (!ship.isFlyingShip() || design == null) {
                remove(ship);
                continue;
            }
            var retracted = ship.retractedLandingLegs();
            var legs = SHIPS.get(ship);
            if (legs == null || legs.design != design) {
                legs = new Legs(design, ShipLandingLeg.mounts(design).stream()
                        .map(mount -> new Leg(mount, retracted.get(mount.node()))).toList());
                SHIPS.put(ship, legs);
            }
            if (legs.mounts.isEmpty()) {
                continue;
            }
            var plot = container.getPlot(ship.chunkPosition());
            if (plot == null || !(plot.getSubLevel() instanceof ClientSubLevel subLevel) || !subLevel.isFinalized()) {
                continue;
            }
            var pose = subLevel.renderPose(partialTick);
            var origin = Vec3.atLowerCornerOf(ship.blockPosition());
            var damage = ship.damagedParts();
            for (Leg leg : legs.mounts) {
                var mount = leg.mount;
                if (damage.get(mount.node())) {
                    continue;
                }
                leg.progress = LandingLegDeployment.advance(leg.progress, !retracted.get(mount.node()), seconds, mount.deployTime());
                var deployment = mount.deployment(leg.progress);
                var anchor = pose.transformPosition(origin.add(mount.anchor()));
                var direction = JOMLConversion.toMojang(pose.orientation().transform(deployment.direction(), new Vector3d()));
                var end = anchor.add(direction.scale(deployment.length()));
                if (!event.getFrustum().isVisible(new AABB(anchor, end).inflate(0.6 * mount.scale()))) {
                    continue;
                }
                var down = JOMLConversion.toMojang(pose.orientation().transform(mount.down(), new Vector3d()));
                var outward = JOMLConversion.toMojang(pose.orientation().transform(mount.outward(), new Vector3d()));
                leg.render(level, buffers.getBuffer(METAL), matrices, camera, anchor, direction, down, outward, end, deployment);
            }
        }
        buffers.endBatch(METAL);
    }

    private record Legs(ShipDesign design, List<Leg> mounts) {}

    private static final class Leg {
        private final ShipLandingLeg mount;
        private final double foldedLength;
        private final double extension;
        private double progress;

        Leg(ShipLandingLeg mount, boolean retracted) {
            this.mount = mount;
            foldedLength = mount.deployment(0).length();
            extension = mount.deployment(1).length() - foldedLength;
            progress = retracted ? 0 : 1;
        }

        void render(ClientLevel level, VertexConsumer vertices, PoseStack.Pose matrices, Vec3 camera,
                Vec3 anchor, Vec3 direction, Vec3 down, Vec3 outward, Vec3 end, LandingLegDeployment.Pose deployment) {
            if (deployment.length() == 0) {
                return;
            }

            Vec3 up = down.scale(-1);
            Vec3 pad = end;
            Vec3 padNormal = mount.sideMounted() ? outward.scale(-1).lerp(up, deployment.swing()).normalize() : up;
            double length = deployment.length();
            if (deployment.stroke() > 0) {
                var ray = new ClipContext(mount.rayStart(anchor, direction), end, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, CollisionContext.empty());
                var hit = SableExhaustRaycast.clip(level, ray);
                Vec3 surface = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
                if (hit.getType() == HitResult.Type.BLOCK && !hit.isInside() && surface.dot(direction) < -0.05) {
                    pad = hit.getLocation();
                    padNormal = padUp(up, surface);
                    length = Math.clamp(pad.subtract(anchor).dot(direction), 0, length);
                }
            }
            double scale = mount.scale();
            double thickness = Math.min(0.1 * scale, length);
            double rodLength = Math.max(0, length - thickness * 0.65 * deployment.swing());
            double extended = Math.max(0, deployment.length() - foldedLength);
            double outer = Math.min(rodLength, 0.58 * foldedLength + Math.min(extended, 0.24 * extension));
            double middle = Math.min(rodLength - outer, 0.25 * foldedLength
                    + Math.clamp(extended - 0.24 * extension, 0, 0.16 * extension));
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(anchor));
            var start = anchor.subtract(camera).subtract(outward.scale(0.125 * scale * (1 - deployment.swing())));
            var joint = start.add(direction.scale(outer));
            var tip = joint.add(direction.scale(middle));
            tube(vertices, matrices, start, direction, outer, 0.125 * scale, 0, light);
            tube(vertices, matrices, joint, direction, middle, 0.1 * scale, 1, light);
            tube(vertices, matrices, tip, direction, rodLength - outer - middle, 0.08 * scale, 2, light);
            tube(vertices, matrices, pad.subtract(camera), padNormal, thickness, 0.3 * scale, 3, light);
            if (mount.sideMounted()) {
                var braceBase = anchor.subtract(camera).add(down.scale(0.7 * scale)).subtract(outward.scale(0.51 * scale));
                var brace = start.add(direction.scale(0.4 * outer)).subtract(braceBase);
                tube(vertices, matrices, braceBase, brace.normalize(), brace.length(), 0.036 * scale, 4, light);
            }
        }
    }

    private static Vec3 padUp(Vec3 up, Vec3 surface) {
        double dot = Math.clamp(up.dot(surface), -1, 1);
        if (dot >= Math.cos(MAX_PAD_ANGLE)) {
            return surface;
        }
        Vec3 tangent = surface.subtract(up.scale(dot)).normalize();
        return up.scale(Math.cos(MAX_PAD_ANGLE)).add(tangent.scale(Math.sin(MAX_PAD_ANGLE)));
    }

    private static void tube(VertexConsumer vertices, PoseStack.Pose pose, Vec3 base, Vec3 axis,
            double length, double radius, int material, int light) {
        if (length <= 1.0e-6) {
            return;
        }
        Vec3 across = axis.cross(Math.abs(axis.y) < 0.9 ? UP : EAST).normalize();
        Vec3 around = axis.cross(across);
        Vec3 top = base.add(axis.scale(length));
        float v0 = (material * 8 + 0.5F) / 48;
        float v1 = (material * 8 + 7.5F) / 48;
        float centerV = (v0 + v1) * 0.5F;
        Vec3 underside = axis.scale(-1);
        for (int side = 0; side < SIDES; side++) {
            double angle = side * (2 * Math.PI / SIDES);
            double next = (side + 1) * (2 * Math.PI / SIDES);
            Vec3 normal = across.scale(Math.cos(angle)).add(around.scale(Math.sin(angle)));
            Vec3 nextNormal = across.scale(Math.cos(next)).add(around.scale(Math.sin(next)));
            Vec3 a = normal.scale(radius);
            Vec3 b = nextNormal.scale(radius);
            float u0 = (float) side / SIDES;
            float u1 = (float) (side + 1) / SIDES;
            vertex(vertices, pose, base.add(a), normal, u0, v0, light);
            vertex(vertices, pose, base.add(b), nextNormal, u1, v0, light);
            vertex(vertices, pose, top.add(b), nextNormal, u1, v1, light);
            vertex(vertices, pose, top.add(a), normal, u0, v1, light);
            vertex(vertices, pose, base, underside, 0.5F, centerV, light);
            vertex(vertices, pose, base.add(b), underside, capU(next), capV(centerV, next), light);
            vertex(vertices, pose, base.add(a), underside, capU(angle), capV(centerV, angle), light);
            vertex(vertices, pose, base, underside, 0.5F, centerV, light);
            vertex(vertices, pose, top, axis, 0.5F, centerV, light);
            vertex(vertices, pose, top.add(a), axis, capU(angle), capV(centerV, angle), light);
            vertex(vertices, pose, top.add(b), axis, capU(next), capV(centerV, next), light);
            vertex(vertices, pose, top, axis, 0.5F, centerV, light);
        }
    }

    private static float capU(double angle) {
        return (float) (0.5 + 0.45 * Math.cos(angle));
    }

    private static float capV(float center, double angle) {
        return center + (float) (0.065 * Math.sin(angle));
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Vec3 point, Vec3 normal, float u, float v, int light) {
        consumer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(0xFFFFFFFF)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }
}
