package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipJoints;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.client.ReentryFlameMesh.Ribbon;
import io.github.jxt159753.blockspaceprogram.client.ReentryFlameMesh.ShockVertex;
import io.github.jxt159753.blockspaceprogram.client.ReentryProjection.Box;
import io.github.jxt159753.blockspaceprogram.client.ReentryProjection.DirectionBin;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;

final class ReentryFlameRenderer {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID,
            "textures/effect/reentry_flame.png");
    private static final RenderType ADDITIVE = RenderType.create("bsp_reentry_flame", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TEXTURE, true, false))
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource AFTER_SKY = MultiBufferSource.immediate(new ByteBufferBuilder(1536));
    private static final Map<AssembledShipEntity, SegmentShapes> SHAPES = new WeakHashMap<>();

    private static final float TICKS_PER_SECOND = 20;
    private static final double WIND_BLEND_TICKS = 0.25 * TICKS_PER_SECOND;
    private static final double SHAPE_BLEND_TICKS = 1.5;
    private static final int CACHED_DIRECTIONS = 4;
    private static final float WAKE_THRESHOLD = 0.30F;
    private static final float MIN_WAKE_LENGTH = 1.5F;
    private static final float MAX_WAKE_LENGTH = 4;
    private static final float WAKE_MARGIN = 1.0F;
    private static final float FLOW_LENGTHS_PER_SECOND = 2.3F;
    private static final float FLOW_REPEATS = 2.5F;
    private static final int WHITE_HOT = 0xFFF2C0;
    private static final int ORANGE = 0xFF8A2A;
    private static final Section[] WAKE = {
            new Section(0,    0.23F, ORANGE),
            new Section(.10F, 0.76F, 0xFF9B42),
            new Section(.36F, 0.54F, ORANGE),
            new Section(.70F, 0.20F, 0xC54335),
            new Section(1,    0,     0xB03070)
    };

    private ReentryFlameRenderer() {}

    static boolean active(AssembledShipEntity ship) {
        return ship.reentryHeatRatio() > 0 && ship.reentryWindward().lengthSquared() > 0;
    }

    static AABB cullingBounds(AssembledShipEntity ship, AABB bounds) {
        if (!active(ship)) {
            return bounds;
        }
        float heat = heat(ship);
        if (heat <= WAKE_THRESHOLD) {
            return bounds.inflate(ReentryFlameMesh.SHOCK_CORE);
        }
        // A projection fits inside the hull diagonal, including while its direction is changing.
        double diagonal = Mth.length(bounds.getXsize(), bounds.getYsize(), bounds.getZsize());
        return bounds.inflate(diagonal * wakeLengthFactor(heat) + WAKE_MARGIN);
    }

    static void render(AssembledShipEntity ship, ShipDesign design, float partialTick, PoseStack poses,
            MultiBufferSource buffers) {
        if (BlockSpaceProgram.isIrisShadowPass()) {
            return;
        }
        var wind = new Vector3d(ship.reentryWindward());
        float heat = heat(ship);
        if (wind.lengthSquared() == 0 || heat <= 0) {
            return;
        }
        double tick = ship.tickCount + (double) partialTick;
        var shapes = SHAPES.get(ship);
        if (shapes == null || shapes.design() != design) {
            shapes = new SegmentShapes(design, ShipJoints.segments(design).stream()
                    .map(members -> new Shape(members, new FlameState())).toList());
            SHAPES.put(ship, shapes);
        }
        var damage = ship.damagedParts();
        for (var shape : shapes.shapes()) {
            var local = new Vector3d(wind).normalize();
            var masked = damage;
            boolean articulated = shapes.shapes().size() > 1 && net.neoforged.fml.ModList.get().isLoaded("sable");
            if (articulated) {
                int node = shape.members().getFirst();
                masked = new BitSet();
                masked.set(0, design.nodes().size());
                shape.members().forEach(masked::clear);
                masked.or(damage);
                SableShipRendering.rotation(ship, node, partialTick).transformInverse(local);
                poses.pushPose();
                SableShipRendering.transform(ship, node, partialTick, poses);
            }
            shape.state().update(design, masked, local, tick);
            drawShape(ship, poses, buffers, tick, heat, shape.state());
            if (articulated) poses.popPose();
        }
    }

    private record Shape(List<Integer> members, FlameState state) {}
    private record SegmentShapes(ShipDesign design, List<Shape> shapes) {}

    private static void drawShape(AssembledShipEntity ship, PoseStack poses, MultiBufferSource buffers,
            double tick, float heat, FlameState state) {
        double seconds = tick / TICKS_PER_SECOND;
        int seed = EnginePlumeRenderer.animationSeed(ship.getUUID());
        float jitter = EnginePlumeRenderer.jitter(seconds, seed);
        float phase = (float) Mth.frac(seed * 0x1.0p-24 - seconds * FLOW_LENGTHS_PER_SECOND * FLOW_REPEATS);
        var target = BlockSpaceProgram.isIrisShaderPackInUse() ? AFTER_SKY : buffers;
        var blend = state.previous == null ? 1 : smooth((tick - state.shapeSince) / SHAPE_BLEND_TICKS);
        var buffer = target.getBuffer(ADDITIVE);
        draw(buffer, poses.last(), state.current, state.windCurrent, heat, phase, jitter * blend);
        if (state.previous != null) {
            draw(buffer, poses.last(), state.previous, state.windCurrent, heat, phase, jitter * (1 - blend));
        }
    }

    static void drawAfterSky() {
        AFTER_SKY.endBatch();
    }

    private static float heat(AssembledShipEntity ship) {
        return Mth.clamp(ship.reentryHeatRatio(), 0, 1);
    }

    private static float wakeLengthFactor(float heat) {
        return Mth.lerp((heat - WAKE_THRESHOLD) / (1 - WAKE_THRESHOLD), MIN_WAKE_LENGTH, MAX_WAKE_LENGTH);
    }

    private static float smooth(double fraction) {
        return (float) Mth.smoothstep(Math.clamp(fraction, 0, 1));
    }

    private static void draw(VertexConsumer buffer, PoseStack.Pose pose, ReentryFlameMesh mesh,
            Vector3dc flow, float heat, float phase, float brightness) {
        if (brightness <= 0) {
            return;
        }
        var wind = mesh.wind();
        float shock = brightness * Mth.lerp(heat * heat, 0.11F, 0.87F);
        for (var quad : mesh.shock()) {
            shockVertex(buffer, pose, wind, quad.a(), phase, shock);
            shockVertex(buffer, pose, wind, quad.b(), phase, shock);
            shockVertex(buffer, pose, wind, quad.c(), phase, shock);
            shockVertex(buffer, pose, wind, quad.d(), phase, shock);
        }
        if (heat <= WAKE_THRESHOLD) {
            return;
        }
        double length = mesh.size() * wakeLengthFactor(heat);
        float strength = 0.72F * brightness * heat * smooth((heat - WAKE_THRESHOLD) / 0.16F);
        for (var ribbon : mesh.wake()) {
            drawWake(buffer, pose, flow, ribbon, length, phase, strength);
        }
    }

    private static void shockVertex(VertexConsumer buffer, PoseStack.Pose pose, Vector3dc wind,
            ShockVertex vertex, float phase, float brightness) {
        int color = lerpColor(vertex.peak(), ORANGE, WHITE_HOT);
        float alpha = vertex.opacity() * brightness * Mth.lerp(vertex.peak(), 0.58F, 1);
        vertex(buffer, pose, wind, vertex.point(), vertex.u() * 0.65F, vertex.v() * 0.35F + phase, color, alpha);
    }

    private static void drawWake(VertexConsumer buffer, PoseStack.Pose pose, Vector3dc flow, Ribbon ribbon,
            double length, float phase, float brightness) {
        float u = ribbon.u() * 0.55F;
        float endU = u + (float) Math.sqrt(ribbon.lengthSquared()) * 0.55F;
        float middleU = (u + endU) * 0.5F;
        var middle = ribbon.a().lerp(ribbon.b(), 0.5, new Vector3d());
        // Fade edge-on ribbons so their visible width does not collapse into a bright line.
        var eye = pose.pose().transformPosition(new Vector3f((float) middle.x, (float) middle.y, (float) middle.z));
        var plane = ribbon.b().sub(ribbon.a(), new Vector3d()).cross(flow);
        var normal = pose.pose().transformDirection(new Vector3f((float) plane.x, (float) plane.y, (float) plane.z));
        float magnitude = eye.length() * normal.length();
        if (magnitude > 0) {
            brightness *= smooth(Math.abs(normal.dot(eye) / magnitude) / 0.40F);
        }
        var outward = new Vector3d(ribbon.outward()).fma(-ribbon.outward().dot(flow), flow);
        var farOffset = wakeOffset(flow, outward, length, WAKE[0]);
        var point = new Vector3d();
        for (int i = 0; i < ReentryFlameMesh.WAKE_SECTIONS; i++) {
            Section near = WAKE[i];
            Section far = WAKE[i + 1];
            var nearOffset = farOffset;
            farOffset = wakeOffset(flow, outward, length, far);
            float nearV = phase + near.distance * FLOW_REPEATS;
            float farV = phase + far.distance * FLOW_REPEATS;
            vertex(buffer, pose, flow, ribbon.a().add(nearOffset, point), u, nearV, near.color, 0);
            vertex(buffer, pose, flow, middle.add(nearOffset, point), middleU, nearV, near.color, near.brightness * brightness);
            vertex(buffer, pose, flow, middle.add(farOffset, point), middleU, farV, far.color, far.brightness * brightness);
            vertex(buffer, pose, flow, ribbon.a().add(farOffset, point), u, farV, far.color, 0);
            vertex(buffer, pose, flow, middle.add(nearOffset, point), middleU, nearV, near.color, near.brightness * brightness);
            vertex(buffer, pose, flow, ribbon.b().add(nearOffset, point), endU, nearV, near.color, 0);
            vertex(buffer, pose, flow, ribbon.b().add(farOffset, point), endU, farV, far.color, 0);
            vertex(buffer, pose, flow, middle.add(farOffset, point), middleU, farV, far.color, far.brightness * brightness);
        }
    }

    private static Vector3d wakeOffset(Vector3dc flow, Vector3dc outward, double length, Section section) {
        return new Vector3d(flow).mul(ReentryFlameMesh.SHOCK_RIM - section.distance * length)
                .fma(0.02 + 0.56 * Math.sqrt(section.distance), outward);
    }

    private static int lerpColor(float fraction, int from, int to) {
        return Mth.lerpInt(fraction, from >> 16, to >> 16) << 16
                | Mth.lerpInt(fraction, from >> 8 & 255, to >> 8 & 255) << 8
                | Mth.lerpInt(fraction, from & 255, to & 255);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vector3dc wind, Vector3dc point,
            float u, float v, int rgb, float alpha) {
        buffer.addVertex(pose, (float) point.x(), (float) point.y(), (float) point.z())
                .setColor(rgb | Mth.clamp(Math.round(alpha * 255), 0, 255) << 24)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, (float) wind.x(), (float) wind.y(), (float) wind.z());
    }

    private static List<Box> boxes(ShipDesign design, BitSet damaged) {
        var result = new ArrayList<Box>();
        var cells = new LinkedHashMap<BlockPos, ShipCollisionLayout.Cell>();
        for (int i = 0; i < design.nodes().size(); i++) {
            if (damaged.get(i)) {
                continue;
            }
            var node = design.nodes().get(i);
            if (node.hull() != null) {
                Vec3 origin = node.pose().position();
                node.hull().forEachBlock((pos, state) -> {
                    double x = origin.x + pos.getX();
                    double y = origin.y + pos.getY();
                    double z = origin.z + pos.getZ();
                    result.add(new Box(x, y, z, x + 1, y + 1, z + 1));
                });
            } else if (node.part() != null) {
                var part = ShipCollisionLayout.rasterize(node.part(), node.pose().origin(), node.pose().rotation());
                ShipCollisionLayout.addPart(cells, part, 0);
            }
        }
        cells.forEach((pos, cell) -> {
            var min = PartPose.fromQuarters(cell.min());
            var max = PartPose.fromQuarters(cell.max());
            result.add(new Box(pos.getX() + min.x, pos.getY() + min.y, pos.getZ() + min.z,
                    pos.getX() + max.x, pos.getY() + max.y, pos.getZ() + max.z));
        });
        return result;
    }

    private record Section(float distance, float brightness, int color) {}

    private static final class FlameState {
        private final Map<DirectionBin, ReentryFlameMesh> meshes = new LinkedHashMap<>(CACHED_DIRECTIONS, 0.75F, true);
        private final Vector3d windFrom = new Vector3d();
        private final Vector3d windTarget = new Vector3d();
        private final Vector3d windCurrent = new Vector3d();
        private final Quaterniond turn = new Quaterniond();
        private ShipDesign design;
        private BitSet damage;
        private List<Box> boxes;
        private DirectionBin direction;
        private ReentryFlameMesh current;
        private ReentryFlameMesh previous;
        private double windSince;
        private double shapeSince;

        void update(ShipDesign design, BitSet damage, Vector3dc wind, double tick) {
            if (this.design != design || !damage.equals(this.damage)) {
                this.design = design;
                this.damage = damage;
                boxes = boxes(design, damage);
                meshes.clear();
                current = null;
                previous = null;
            }

            if (windTarget.lengthSquared() == 0) {
                windFrom.set(wind);
                windTarget.set(wind);
                windSince = tick;
            } else if (!windTarget.equals(wind)) {
                smoothedWind(tick, windFrom);
                windTarget.set(wind);
                turn.rotationTo(windFrom, windTarget);
                windSince = tick;
            }
            // The trail turns continuously while the sampled attachment points crossfade.
            smoothedWind(tick, windCurrent);
            if (previous != null && tick - shapeSince < SHAPE_BLEND_TICKS) {
                return;
            }
            previous = null;
            var next = DirectionBin.of(windCurrent);
            if (current == null || !next.equals(direction)) {
                direction = next;
                previous = current;
                current = meshes.computeIfAbsent(next, key -> ReentryFlameMesh.build(ReentryProjection.project(boxes, key)));
                if (meshes.size() > CACHED_DIRECTIONS) {
                    meshes.remove(meshes.keySet().iterator().next());
                }
                shapeSince = tick;
            }
        }

        private Vector3d smoothedWind(double tick, Vector3d out) {
            float progress = smooth((tick - windSince) / WIND_BLEND_TICKS);
            return progress >= 1 ? out.set(windTarget) : new Quaterniond().slerp(turn, progress).transform(windFrom, out);
        }
    }
}
