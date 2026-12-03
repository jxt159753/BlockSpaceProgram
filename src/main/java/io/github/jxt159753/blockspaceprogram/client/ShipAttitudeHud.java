package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FlightAttitudeDirections;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControls;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

final class ShipAttitudeHud {
    private static final int RADIUS = 40;
    private static final int MARGIN = 8;
    private static final int BAR_HEIGHT = 4;
    private static final int VELOCITY_COLOR = 0xFFC8F040;
    private static final int NORMAL_COLOR = OrbitalMapScene.axisColor(1);
    private static final int RADIAL_COLOR = OrbitalMapScene.axisColor(2);
    private static final int MANEUVER_COLOR = 0xFF4FA8FF;
    private static final int RELATIVE_VELOCITY_COLOR = 0xFFFFAF59;
    private static final int TARGET_COLOR = 0xFFF48FE2;
    private static final int ALIGNED_COLOR = 0xFF5BE38A;
    private static final Vec3 SURFACE_UP = new Vec3(0, 1, 0);

    private ShipAttitudeHud() {}

    static void render(GuiGraphics graphics, float partialTick) {
        var game = Minecraft.getInstance();
        if (game.options.hideGui || !ShipClientConfig.ATTITUDE_INDICATOR.getAsBoolean()
                || game.level == null || game.player == null
                || !(game.player.getVehicle() instanceof AssembledShipEntity ship)
                || !ship.isFlyingShip() || !ship.isPilot(game.player) || !ModList.get().isLoaded("sable")) {
            return;
        }
        var pilotOrientation = SableShipCamera.pilotOrientation(ship, partialTick);
        if (pilotOrientation == null) {
            return;
        }
        var guidance = ClientManeuver.guidance(ship, partialTick);
        int right = graphics.guiWidth() - MARGIN;
        int bottom = graphics.guiHeight() - MARGIN;
        if (game.options.showSubtitles().get()) {
            int rows = Math.max(1, game.gui.subtitleOverlay.audibleSubtitles.size());
            // Vanilla puts the first subtitle's top at height - 40, with 10 px between rows.
            bottom -= 40 + 10 * (rows - 1);
        }
        int labelY = bottom - BAR_HEIGHT - game.font.lineHeight - 2;
        int centerX = right - RADIUS;
        // A marker on the rim can extend 7.5 px past the disk.
        int centerY = (guidance == null ? bottom : labelY - MARGIN) - RADIUS;

        var vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        var matrix = graphics.pose().last().pose();
        ring(vertices, matrix, centerX, centerY, 0, RADIUS, 64, 0x73000000);
        ring(vertices, matrix, centerX, centerY, 19.5, 20.5, 48, 0xFF808080);
        rect(vertices, matrix, centerX - 4.5, centerY - 0.5, centerX + 4.5, centerY + 0.5, 0xFFFFFFFF);
        rect(vertices, matrix, centerX - 0.5, centerY - 4.5, centerX + 0.5, centerY + 4.5, 0xFFFFFFFF);

        var frame = trackingFrame(game.level, ship, partialTick);
        var velocity = frame.velocity();
        if (velocity.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
            var local = pilotOrientation.transformInverse(new Vector3d(velocity.x, velocity.y, velocity.z));
            var prograde = AttitudeProjection.project(local, RADIUS);
            var retrograde = AttitudeProjection.project(local.negate(), RADIUS);
            drawPrograde(vertices, matrix, centerX + prograde.x(), centerY + prograde.y(), VELOCITY_COLOR);
            drawRetrograde(vertices, matrix, centerX + retrograde.x(), centerY + retrograde.y(), VELOCITY_COLOR);
        }
        var position = frame.position();
        var directions = FlightAttitudeDirections.from(new Vector3d(position.x, position.y, position.z),
                new Vector3d(velocity.x, velocity.y, velocity.z));
        if (directions != null) {
            drawOrbitalMarkers(vertices, matrix, centerX, centerY, pilotOrientation, directions);
        }
        var rendezvous = ClientRendezvous.reading(ship, partialTick, false);
        if (rendezvous != null) {
            var relative = rendezvous.velocity();
            if (relative.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
                var local = pilotOrientation.transformInverse(new Vector3d(relative.x, relative.y, relative.z));
                var prograde = AttitudeProjection.project(local, RADIUS);
                var retrograde = AttitudeProjection.project(local.negate(), RADIUS);
                drawPrograde(vertices, matrix, centerX + prograde.x(), centerY + prograde.y(), RELATIVE_VELOCITY_COLOR);
                drawRetrograde(vertices, matrix, centerX + retrograde.x(), centerY + retrograde.y(), RELATIVE_VELOCITY_COLOR);
            }
            var offset = rendezvous.separation();
            if (offset.lengthSqr() > 1e-12) {
                var direction = pilotOrientation.transformInverse(new Vector3d(offset.x, offset.y, offset.z));
                var marker = AttitudeProjection.project(direction, RADIUS);
                double x = centerX + marker.x();
                double y = centerY + marker.y();
                quad(vertices, matrix, x, y - 4, x - 4, y, x, y + 4, x + 4, y, TARGET_COLOR);
            }
        }
        if (guidance != null) {
            var direction = guidance.direction();
            var local = pilotOrientation.transformInverse(new Vector3d(direction.x, direction.y, direction.z));
            var target = AttitudeProjection.project(local, RADIUS);
            int markerColor = target.angle() < Math.toRadians(5) ? ALIGNED_COLOR : MANEUVER_COLOR;
            drawManeuver(vertices, matrix, centerX + target.x(), centerY + target.y(), markerColor);

            int left = right - 2 * RADIUS;
            int top = bottom - BAR_HEIGHT;
            rect(vertices, matrix, left, top, right, bottom, 0xFF303030);
            double fraction = guidance.complete() ? 1 : guidance.fraction();
            rect(vertices, matrix, left, top, left + 2 * RADIUS * fraction, bottom,
                    guidance.complete() ? ALIGNED_COLOR : MANEUVER_COLOR);
        }
        graphics.flush();
        if (guidance != null) {
            var label = guidance.complete() ? Component.translatable("flight.blockspaceprogram.maneuver.complete")
                    : Component.translatable("flight.blockspaceprogram.maneuver.bar",
                            String.format(Locale.ROOT, "%.1f", guidance.remaining()), guidance.countdown());
            graphics.drawString(game.font, label, right - game.font.width(label), labelY, 0xFFFFFF);
        }
    }

    private record TrackingFrame(Vec3 position, Vec3 velocity) {}

    private static TrackingFrame trackingFrame(ClientLevel level, AssembledShipEntity ship, float partialTick) {
        var system = ClientOrbitalState.system();
        var live = ClientOrbitalState.liveShip();
        var sample = live == null ? null : live.sample();
        if (sample != null && !sample.ship().equals(ship.getUUID())) {
            sample = null;
        }
        if (level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            var view = PlanetSkyClient.orbitalViewIn(level);
            var reference = view == null ? null : view.reference().orElse(null);
            if (sample != null) {
                // The trajectory sample is inertial. Flight control uses the region's central body as its origin.
                var center = reference == null ? sample.center() : reference.center();
                var relative = sample.state().subtract(system.bodyState(center, sample.seconds()));
                return new TrackingFrame(OrbitalRegion.toLocal(relative.position()), OrbitalRegion.toLocal(relative.velocity()));
            }
            var velocity = SableShipCamera.linearVelocity(ship);
            if (reference == null) {
                return new TrackingFrame(Vec3.ZERO, velocity);
            }
            var origin = system.relativeState(reference, ClientOrbitalState.orbitSeconds(partialTick));
            var center = SableShipCamera.shipCenter(ship, partialTick);
            var position = center == null ? Vec3.ZERO
                    : OrbitalRegion.toLocal(origin.position()).add(center.subtract(view.regionOrigin()));
            return new TrackingFrame(position, velocity.add(OrbitalRegion.toLocal(origin.velocity())));
        }
        if (sample != null && sample.center().equals(level.dimension().location())) {
            var body = system.body(sample.center());
            double seconds = sample.seconds();
            var relative = sample.state().subtract(system.bodyState(body.id(), seconds));
            // Undo the same rotating-surface transform used to send the trajectory.
            var frame = PlanetFrame.atOrbit(system, body, 0, relative.position(), seconds);
            return new TrackingFrame(SURFACE_UP, frame.toDimensionVelocity(relative.velocity()));
        }
        // Sable can also fly in dimensions outside the orbital system.
        return new TrackingFrame(SURFACE_UP, SableShipCamera.linearVelocity(ship));
    }

    private static void drawOrbitalMarkers(VertexConsumer vertices, Matrix4f matrix, double x, double y,
            Quaterniondc pilot, FlightAttitudeDirections directions) {
        var normal = AttitudeProjection.project(pilot.transformInverse(directions.normal(), new Vector3d()), RADIUS);
        var antiNormal = AttitudeProjection.project(pilot.transformInverse(directions.antiNormal()), RADIUS);
        var radialOut = AttitudeProjection.project(pilot.transformInverse(directions.radialOut(), new Vector3d()), RADIUS);
        var radialIn = AttitudeProjection.project(pilot.transformInverse(directions.radialIn()), RADIUS);
        drawNormal(vertices, matrix, x + normal.x(), y + normal.y(), false);
        drawNormal(vertices, matrix, x + antiNormal.x(), y + antiNormal.y(), true);
        drawRadial(vertices, matrix, x + radialOut.x(), y + radialOut.y(), false);
        drawRadial(vertices, matrix, x + radialIn.x(), y + radialIn.y(), true);
    }

    private static void drawNormal(VertexConsumer vertices, Matrix4f matrix, double x, double y, boolean opposite) {
        double radius = 9 / Math.sqrt(3);
        double top = -Math.PI / 2;
        ring(vertices, matrix, x, y, radius - 1, radius + 1, 3, top, NORMAL_COLOR);
        if (!opposite) {
            rect(vertices, matrix, x - 1, y - 1, x + 1, y + 1, NORMAL_COLOR);
            return;
        }
        for (int i = 0; i < 3; i++) {
            double angle = top + i * Math.TAU / 3;
            // Angle the 3 px strokes outward to keep their tips within 7.5 px of the center.
            stroke(vertices, matrix, x + radius * Math.cos(angle), y + radius * Math.sin(angle),
                    angle + Math.toRadians(65), 3, NORMAL_COLOR);
        }
    }

    private static void drawRadial(VertexConsumer vertices, Matrix4f matrix, double x, double y, boolean inward) {
        ring(vertices, matrix, x, y, 3.5, 4.5, 24, RADIAL_COLOR);
        double start = inward ? 1 : 4;
        for (int i = 0; i < 4; i++) {
            double angle = Math.PI / 4 + i * Math.PI / 2;
            stroke(vertices, matrix, x + start * Math.cos(angle), y + start * Math.sin(angle), angle, 3, RADIAL_COLOR);
        }
    }

    private static void stroke(VertexConsumer vertices, Matrix4f matrix, double x, double y, double angle,
            double length, int color) {
        double dx = Math.cos(angle);
        double dy = Math.sin(angle);
        double endX = x + length * dx;
        double endY = y + length * dy;
        double halfX = dy / 2;
        double halfY = dx / 2;
        quad(vertices, matrix, x + halfX, y - halfY, x - halfX, y + halfY,
                endX - halfX, endY + halfY, endX + halfX, endY - halfY, color);
    }

    private static void drawPrograde(VertexConsumer vertices, Matrix4f matrix, double x, double y, int color) {
        ring(vertices, matrix, x, y, 3.5, 4.5, 24, color);
        rect(vertices, matrix, x - 0.5, y - 7.5, x + 0.5, y - 4.4, color);
        rect(vertices, matrix, x - 7.5, y - 0.5, x - 4.4, y + 0.5, color);
        rect(vertices, matrix, x + 4.4, y - 0.5, x + 7.5, y + 0.5, color);
    }

    private static void drawRetrograde(VertexConsumer vertices, Matrix4f matrix, double x, double y, int color) {
        ring(vertices, matrix, x, y, 3.5, 4.5, 24, color);
        // Two 1 px diagonals inside the ring.
        quad(vertices, matrix, x - 2.4, y - 1.7, x + 1.7, y + 2.4, x + 2.4, y + 1.7, x - 1.7, y - 2.4, color);
        quad(vertices, matrix, x - 2.4, y + 1.7, x - 1.7, y + 2.4, x + 2.4, y - 1.7, x + 1.7, y - 2.4, color);
    }

    private static void drawManeuver(VertexConsumer vertices, Matrix4f matrix, double x, double y, int color) {
        ring(vertices, matrix, x, y, 4.5, 5.5, 24, color);
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.TAU / 3 - Math.PI / 2;
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            double tipX = x + dx;
            double tipY = y + dy;
            quad(vertices, matrix, tipX, tipY, x + 3.8 * dx - 1.1 * dy, y + 3.8 * dy + 1.1 * dx,
                    x + 3.8 * dx + 1.1 * dy, y + 3.8 * dy - 1.1 * dx, tipX, tipY, color);
        }
    }

    private static void ring(VertexConsumer vertices, Matrix4f matrix, double x, double y, double inner, double outer,
            int sides, int color) {
        ring(vertices, matrix, x, y, inner, outer, sides, 0, color);
    }

    private static void ring(VertexConsumer vertices, Matrix4f matrix, double x, double y, double inner, double outer,
            int sides, double start, int color) {
        double cos = Math.cos(start);
        double sin = Math.sin(start);
        for (int i = 1; i <= sides; i++) {
            double angle = start + i * Math.TAU / sides;
            double nextCos = Math.cos(angle);
            double nextSin = Math.sin(angle);
            quad(vertices, matrix, x + inner * cos, y + inner * sin, x + inner * nextCos, y + inner * nextSin,
                    x + outer * nextCos, y + outer * nextSin, x + outer * cos, y + outer * sin, color);
            cos = nextCos;
            sin = nextSin;
        }
    }

    private static void rect(VertexConsumer vertices, Matrix4f matrix, double left, double top, double right,
            double bottom, int color) {
        quad(vertices, matrix, left, top, left, bottom, right, bottom, right, top, color);
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix, double ax, double ay, double bx, double by,
            double cx, double cy, double dx, double dy, int color) {
        vertices.addVertex(matrix, (float) ax, (float) ay, 0).setColor(color);
        vertices.addVertex(matrix, (float) bx, (float) by, 0).setColor(color);
        vertices.addVertex(matrix, (float) cx, (float) cy, 0).setColor(color);
        vertices.addVertex(matrix, (float) dx, (float) dy, 0).setColor(color);
    }
}
