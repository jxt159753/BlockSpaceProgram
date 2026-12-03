package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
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
import org.joml.Vector3d;

final class ShipAttitudeHud {
    private static final int RADIUS = 40;
    private static final int MARGIN = 8;
    private static final int BAR_HEIGHT = 4;
    private static final int VELOCITY_COLOR = 0xFFC8F040;
    private static final int MANEUVER_COLOR = 0xFF4FA8FF;
    private static final int RELATIVE_VELOCITY_COLOR = 0xFFFFAF59;
    private static final int TARGET_COLOR = 0xFFF48FE2;
    private static final int ALIGNED_COLOR = 0xFF5BE38A;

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

        var velocity = trackingVelocity(game.level, ship, partialTick);
        if (velocity.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
            var local = pilotOrientation.transformInverse(new Vector3d(velocity.x, velocity.y, velocity.z));
            var prograde = AttitudeProjection.project(local, RADIUS);
            var retrograde = AttitudeProjection.project(local.negate(), RADIUS);
            drawPrograde(vertices, matrix, centerX + prograde.x(), centerY + prograde.y(), VELOCITY_COLOR);
            drawRetrograde(vertices, matrix, centerX + retrograde.x(), centerY + retrograde.y(), VELOCITY_COLOR);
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

    private static Vec3 trackingVelocity(ClientLevel level, AssembledShipEntity ship, float partialTick) {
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
                // The sampled velocity includes the region's central body's motion. The controller does not.
                var center = reference == null ? sample.center() : reference.center();
                var body = system.bodyState(center, sample.seconds());
                return OrbitalRegion.toLocal(sample.state().velocity().subtract(body.velocity()));
            }
            var local = SableShipCamera.linearVelocity(ship);
            return reference == null ? local : local.add(OrbitalRegion.toLocal(
                    system.relativeState(reference, ClientOrbitalState.orbitSeconds(partialTick)).velocity()));
        }
        if (sample != null && sample.center().equals(level.dimension().location())) {
            var body = system.body(sample.center());
            double seconds = sample.seconds();
            var relative = sample.state().subtract(system.bodyState(body.id(), seconds));
            // Undo the same rotating-surface transform used to send the trajectory.
            var frame = PlanetFrame.atOrbit(system, body, 0, relative.position(), seconds);
            return frame.toDimensionVelocity(relative.velocity());
        }
        // Sable can also fly in dimensions outside the orbital system.
        return SableShipCamera.linearVelocity(ship);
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
        double cos = 1;
        double sin = 0;
        for (int i = 1; i <= sides; i++) {
            double angle = i * Math.TAU / sides;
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
