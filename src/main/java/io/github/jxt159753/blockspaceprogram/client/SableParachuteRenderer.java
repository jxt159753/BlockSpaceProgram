package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ParachuteDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.ParachuteDeployment.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.client.ParachuteAnimation.Frame;
import io.github.jxt159753.blockspaceprogram.part.ParachutePerformance;
import java.util.ArrayList;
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
import org.joml.Vector3dc;

import static io.github.jxt159753.blockspaceprogram.client.ParachuteShape.BANDS;
import static io.github.jxt159753.blockspaceprogram.client.ParachuteShape.SIDES;

final class SableParachuteRenderer {
    private static final RenderType CANOPY = RenderType.entityCutout(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "textures/entity/parachute_canopy.png"));
    private static final int WHITE = 0xFFFFFFFF;
    private static final int LINING = 0xFFBFBFBF;
    private static final int SHROUDS = 8;
    private static final int PROGRESS_MASK = 63;
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final Vector3dc EAST = new Vector3d(1, 0, 0);
    private static final Map<AssembledShipEntity, ShipCanopies> SHIPS = new IdentityHashMap<>();
    private static final Mesh MESH = new Mesh();
    private static long previousFrame;
    private static double frameSeconds;

    private SableParachuteRenderer() {}

    static void beginFrame(boolean paused) {
        long now = System.nanoTime();
        frameSeconds = paused || previousFrame == 0 ? 0 : (now - previousFrame) * 1e-9;
        previousFrame = now;
    }

    static void remove(AssembledShipEntity ship) {
        SHIPS.remove(ship);
    }

    static void clear() {
        SHIPS.clear();
    }

    static void render(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        var level = game.level;
        if (level == null) {
            return;
        }
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        // A world render can run again in the same client frame, for example with a shader pack.
        double seconds = frameSeconds;
        frameSeconds = 0;
        var buffers = game.renderBuffers().bufferSource();
        var pose = event.getPoseStack().last();
        var camera = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var entity : level.entitiesForRendering()) {
            if (!(entity instanceof AssembledShipEntity ship)) {
                continue;
            }
            if (!ship.isFlyingShip()) {
                remove(ship);
                continue;
            }
            var canopies = SHIPS.get(ship);
            byte[] states = ship.parachuteStates();
            if (canopies == null && !hasOpenCanopy(states)) {
                continue;
            }
            var design = ship.design();
            var plot = container.getPlot(ship.chunkPosition());
            if (design == null || plot == null || !(plot.getSubLevel() instanceof ClientSubLevel subLevel)) {
                continue;
            }
            if (canopies == null || canopies.design != design) {
                canopies = new ShipCanopies(design);
                SHIPS.put(ship, canopies);
            }
            if (states.length != canopies.mounts.size()) {
                // The layout and the state bytes can arrive separately when a ship is split or merged.
                continue;
            }
            if (!canopies.advance(ship, level, subLevel, partialTick, states, seconds)) {
                remove(ship);
                continue;
            }
            for (var canopy : canopies.mounts) {
                var frame = canopy.frame;
                if (frame == null || frame.radius() <= 1e-4) {
                    continue;
                }
                var bounds = new AABB(vec(frame.anchor()), vec(frame.rim()))
                        .inflate(frame.radius() * (1 + ParachuteAnimation.RIM_WAVE) + frame.height());
                if (event.getFrustum().isVisible(bounds)) {
                    int light = LevelRenderer.getLightColor(level, BlockPos.containing(vec(frame.anchor())));
                    MESH.draw(buffers.getBuffer(CANOPY), pose, camera, frame, light);
                }
            }
        }
        buffers.endBatch(CANOPY);
    }

    private static boolean hasOpenCanopy(byte[] states) {
        for (byte state : states) {
            if (isOpen(ParachuteDeployment.phase(state))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOpen(Phase phase) {
        return phase == Phase.SEMI_OPEN || phase == Phase.FULL_OPEN;
    }

    private static double groundHeight(ClientLevel level, Vector3dc point, double radius, double bottomY) {
        Vec3 start = vec(point).add(0, Math.max(2, radius), 0);
        Vec3 end = new Vec3(point.x(), Math.min(point.y(), bottomY - 1), point.z());
        var ray = new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        var hit = SableExhaustRaycast.clip(level, ray);
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().y : Double.NaN;
    }

    private static Vec3 vec(Vector3dc vector) {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }

    private static final class ShipCanopies {
        private final ShipDesign design;
        private final List<Canopy> mounts = new ArrayList<>();
        private final List<Canopy> open = new ArrayList<>();
        private double extension;

        ShipCanopies(ShipDesign design) {
            this.design = design;
            for (int i = 0; i < design.nodes().size(); i++) {
                var node = design.nodes().get(i);
                for (var parachute : node.parachutes()) {
                    mounts.add(new Canopy(i, node.point(parachute.center()), parachute.performance()));
                }
            }
        }

        boolean advance(AssembledShipEntity ship, ClientLevel level, ClientSubLevel subLevel, float partialTick,
                byte[] states, double seconds) {
            // renderPose reuses its result when asked for another partial tick.
            var previous = new Pose3d(subLevel.renderPose(0));
            var current = new Pose3d(subLevel.renderPose(1));
            var interpolated = subLevel.renderPose(partialTick);
            var shipWind = previous.position().sub(current.position(), new Vector3d()).mul(ParachuteAnimation.TICKS_PER_SECOND);
            double shipSpeed = shipWind.length();
            var origin = Vec3.atLowerCornerOf(ship.blockPosition());
            boolean openingGroup = open.isEmpty();
            open.clear();
            boolean visible = false;
            for (int index = 0; index < mounts.size(); index++) {
                var canopy = mounts.get(index);
                boolean deployed = isOpen(ParachuteDeployment.phase(states[index]));
                if (!deployed && canopy.animation == null) {
                    continue;
                }
                Vec3 local = origin.add(canopy.local);
                boolean moving = ship.rigidSegment(canopy.node) != 0;
                Vec3 anchor = moving ? SableShipRendering.world(ship, canopy.node, partialTick, canopy.local)
                        : interpolated.transformPosition(local);
                canopy.anchor = new Vector3d(anchor.x, anchor.y, anchor.z);
                if (deployed) {
                    if (canopy.animation == null) {
                        canopy.animation = new ParachuteAnimation(ship.getUUID(), index, canopy.radius, canopy.openingTime);
                    }
                    Vec3 wind = moving ? SableShipRendering.world(ship, canopy.node, 0, canopy.local)
                            .subtract(SableShipRendering.world(ship, canopy.node, 1, canopy.local))
                            : previous.transformPosition(local).subtract(current.transformPosition(local));
                    canopy.wind.set(wind.x, wind.y, wind.z).mul(ParachuteAnimation.TICKS_PER_SECOND);
                    canopy.state = states[index];
                    canopy.clearance = 1;
                    open.add(canopy);
                    visible = true;
                } else {
                    if (!canopy.animation.isClosing()) {
                        // Identical pose samples can momentarily report zero speed in the air.
                        double ground = Double.NaN;
                        if (shipSpeed < ParachuteAnimation.LOW_SPEED) {
                            double bottomY = subLevel.boundingBox().minY();
                            var destination = canopy.animation.landingPoint(canopy.frame.anchor());
                            ground = groundHeight(level, destination, canopy.radius, bottomY);
                            if (Double.isNaN(ground)) {
                                ground = groundHeight(level, canopy.anchor, canopy.radius, bottomY);
                            }
                        }
                        canopy.animation.startClosing(canopy.frame, shipSpeed, ground);
                    }
                    canopy.frame = canopy.animation.retract(canopy.anchor, seconds);
                    if (canopy.frame == null) {
                        canopy.animation = null;
                    } else {
                        visible = true;
                    }
                }
            }
            deploy(shipSpeed >= ParachuteAnimation.LOW_SPEED ? shipWind.div(shipSpeed) : UP, openingGroup, seconds);
            return visible;
        }

        private void deploy(Vector3dc wind, boolean first, double seconds) {
            if (open.isEmpty()) {
                return;
            }
            var center = new Vector3d();
            double largest = 0;
            for (var canopy : open) {
                center.add(canopy.anchor);
                largest = Math.max(largest, canopy.radius);
            }
            center.div(open.size());
            double extra = open.size() == 1 ? 0 : ParachuteShape.fanExtension(largest, minimumSpacing(wind), open.size());
            extension = first ? extra : ParachuteAnimation.lerp(extension, extra, -Math.expm1(-3 * seconds));
            Vector3d east = ParachuteAnimation.perpendicular(wind, EAST);
            Vector3d north = wind.cross(east, new Vector3d());
            for (int index = 0; index < open.size(); index++) {
                var canopy = open.get(index);
                var outward = canopy.anchor.sub(center, new Vector3d());
                outward.fma(-outward.dot(wind), wind);
                if (open.size() > 1 && outward.lengthSquared() < 0.01) {
                    // A mount at the center or behind another mount still needs its own direction.
                    double angle = 2 * Math.PI * index / open.size();
                    east.mul(Math.cos(angle), outward).fma(Math.sin(angle), north);
                }
                var phase = ParachuteDeployment.phase(canopy.state);
                double progress = (canopy.state & PROGRESS_MASK) / (double) PROGRESS_MASK;
                double tether = canopy.radius * ParachuteShape.TETHER_LENGTH + extension;
                canopy.frame = canopy.animation.deploy(canopy.anchor, canopy.wind, outward, tether,
                        phase == Phase.FULL_OPEN, progress, seconds);
            }
            // Apply the factors after all comparisons have used the original cloth sizes.
            for (int i = 0; i < open.size(); i++) {
                var firstCanopy = open.get(i);
                for (int j = i + 1; j < open.size(); j++) {
                    var secondCanopy = open.get(j);
                    double scale = ParachuteShape.clearanceScale(firstCanopy.frame, secondCanopy.frame);
                    firstCanopy.clearance = Math.min(firstCanopy.clearance, scale);
                    secondCanopy.clearance = Math.min(secondCanopy.clearance, scale);
                }
            }
            for (var canopy : open) {
                if (canopy.clearance < 1) {
                    canopy.frame = canopy.frame.scaledCloth(canopy.clearance);
                }
            }
        }

        private double minimumSpacing(Vector3dc wind) {
            double nearest = Double.POSITIVE_INFINITY;
            var offset = new Vector3d();
            for (int i = 0; i < open.size(); i++) {
                for (int j = i + 1; j < open.size(); j++) {
                    open.get(i).anchor.sub(open.get(j).anchor, offset);
                    offset.fma(-offset.dot(wind), wind);
                    nearest = Math.min(nearest, offset.lengthSquared());
                }
            }
            return Math.sqrt(nearest);
        }
    }

    private static final class Canopy {
        private final int node;
        private final Vec3 local;
        private final double radius;
        private final double openingTime;
        private final Vector3d wind = new Vector3d();
        private Vector3d anchor;
        private ParachuteAnimation animation;
        private Frame frame;
        private byte state;
        private double clearance;

        Canopy(int node, Vec3 local, ParachutePerformance performance) {
            this.node = node;
            this.local = local;
            radius = Math.sqrt(performance.dragArea() / Math.PI);
            openingTime = performance.openingTime();
        }
    }

    private static final class Mesh {
        private final Vertex[][] rings = new Vertex[BANDS + 1][SIDES];
        private final double[] angles = new double[SIDES];
        private final double[] cos = new double[SIDES];
        private final double[] sin = new double[SIDES];
        private final Vector3d tangent = new Vector3d();
        private final Vector3d radial = new Vector3d();

        Mesh() {
            for (int segment = 0; segment < SIDES; segment++) {
                double angle = 2 * Math.PI * segment / SIDES;
                angles[segment] = angle;
                cos[segment] = Math.cos(angle);
                sin[segment] = Math.sin(angle);
                for (int band = 0; band <= BANDS; band++) {
                    double r = ParachuteShape.textureRadius(band);
                    rings[band][segment] = new Vertex((float) (0.5 + r * cos[segment]), (float) (0.5 + r * sin[segment]));
                }
            }
        }

        void draw(VertexConsumer vertices, PoseStack.Pose pose, Vec3 camera, Frame frame, int light) {
            var across = frame.axis().cross(frame.side(), new Vector3d());
            var cameraPosition = new Vector3d(camera.x, camera.y, camera.z);
            for (int segment = 0; segment < SIDES; segment++) {
                frame.side().mul(cos[segment], radial).fma(sin[segment], across);
                double wave = ParachuteShape.rimWave(frame, angles[segment]);
                for (int band = 0; band <= BANDS; band++) {
                    var vertex = rings[band][segment];
                    ParachuteShape.position(frame, radial, wave, band, vertex.point);
                    vertex.point.sub(cameraPosition);
                }
                rings[0][segment].normal.set(frame.axis());
            }
            for (int band = 1; band <= BANDS; band++) {
                for (int segment = 0; segment < SIDES; segment++) {
                    int next = (segment + 1) % SIDES;
                    int previous = (segment + SIDES - 1) % SIDES;
                    var vertex = rings[band][segment];
                    rings[band][next].point.sub(rings[band][previous].point, tangent);
                    rings[Math.min(BANDS, band + 1)][segment].point.sub(rings[band - 1][segment].point, vertex.normal)
                            .cross(tangent).normalize();
                }
            }
            for (int band = 0; band < BANDS; band++) {
                for (int segment = 0; segment < SIDES; segment++) {
                    int next = (segment + 1) % SIDES;
                    var a = rings[band][segment];
                    var b = rings[band + 1][segment];
                    var c = rings[band + 1][next];
                    var d = rings[band][next];
                    a.emit(vertices, pose, WHITE, light);
                    b.emit(vertices, pose, WHITE, light);
                    c.emit(vertices, pose, WHITE, light);
                    d.emit(vertices, pose, WHITE, light);
                    // Use the same light on both pieces of fabric and darken the lining by 25%.
                    d.emit(vertices, pose, LINING, light);
                    c.emit(vertices, pose, LINING, light);
                    b.emit(vertices, pose, LINING, light);
                    a.emit(vertices, pose, LINING, light);
                }
            }

            var anchor = frame.anchor().sub(cameraPosition, new Vector3d());
            var rim = frame.rim().sub(cameraPosition, new Vector3d());
            double length = anchor.distance(rim);
            double edgeRadius = rings[BANDS][0].point.distance(rim);
            double bridleFraction = length > 0 ? Math.min(0.45, 0.225 * Math.hypot(length, edgeRadius) / length) : 0;
            var bridle = anchor.lerp(rim, bridleFraction, new Vector3d());
            double width = Math.min(0.04, frame.radius() * 0.008);
            cord(vertices, pose, anchor, bridle, width * 1.4, frame.slack(), light);
            for (int segment = 0; segment < SIDES; segment += SIDES / SHROUDS) {
                cord(vertices, pose, bridle, rings[BANDS][segment].point, width, frame.slack(), light);
            }
        }
    }

    private static void cord(VertexConsumer vertices, PoseStack.Pose pose, Vector3dc start, Vector3dc end,
            double width, double slack, int light) {
        if (slack > 0) {
            var sag = start.lerp(end, 0.5, new Vector3d()).add(0, -start.distance(end) * 0.15 * slack, 0);
            ribbon(vertices, pose, start, sag, width, light);
            ribbon(vertices, pose, sag, end, width, light);
        } else {
            ribbon(vertices, pose, start, end, width, light);
        }
    }

    private static void ribbon(VertexConsumer vertices, PoseStack.Pose pose, Vector3dc start, Vector3dc end,
            double width, int light) {
        var line = end.sub(start, new Vector3d());
        if (line.lengthSquared() < 1e-8) {
            return;
        }
        var view = start.add(end, new Vector3d()).negate();
        var across = line.cross(view, new Vector3d());
        if (across.lengthSquared() < 1e-8) {
            across = ParachuteAnimation.perpendicular(line.normalize(), EAST);
        }
        across.normalize(width);
        var normal = across.cross(line, new Vector3d()).normalize();
        var point = new Vector3d();
        vertex(vertices, pose, start.sub(across, point), normal, 0.025F, 0.025F, WHITE, light);
        vertex(vertices, pose, start.add(across, point), normal, 0.025F, 0.025F, WHITE, light);
        vertex(vertices, pose, end.add(across, point), normal, 0.025F, 0.025F, WHITE, light);
        vertex(vertices, pose, end.sub(across, point), normal, 0.025F, 0.025F, WHITE, light);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, Vector3dc point, Vector3dc normal,
            float u, float v, int color, int light) {
        vertices.addVertex(pose, (float) point.x(), (float) point.y(), (float) point.z()).setColor(color)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x(), (float) normal.y(), (float) normal.z());
    }

    private static final class Vertex {
        private final Vector3d point = new Vector3d();
        private final Vector3d normal = new Vector3d();
        private final float u;
        private final float v;

        Vertex(float u, float v) {
            this.u = u;
            this.v = v;
        }

        void emit(VertexConsumer vertices, PoseStack.Pose pose, int color, int light) {
            vertex(vertices, pose, point, normal, u, v, color, light);
        }
    }
}
