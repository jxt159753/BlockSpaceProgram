package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FlightAttitudeDirections;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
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

import static io.github.jxt159753.blockspaceprogram.client.FlightAttitudeMarkers.*;

final class ShipAttitudeHud {
    private static final int RADIUS = 40;
    private static final int MARGIN = 8;
    private static final int BAR_HEIGHT = 4;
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
            draw(vertices, matrix, AttitudeMode.PROGRADE, centerX + prograde.x(), centerY + prograde.y(), true, false);
            draw(vertices, matrix, AttitudeMode.RETROGRADE, centerX + retrograde.x(), centerY + retrograde.y(), true, false);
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
                draw(vertices, matrix, AttitudeMode.TARGET_RETROGRADE, centerX + retrograde.x(), centerY + retrograde.y(), true, false);
            }
            var offset = rendezvous.separation();
            if (offset.lengthSqr() > 1e-12) {
                var direction = pilotOrientation.transformInverse(new Vector3d(offset.x, offset.y, offset.z));
                var marker = AttitudeProjection.project(direction, RADIUS);
                double x = centerX + marker.x();
                double y = centerY + marker.y();
                draw(vertices, matrix, AttitudeMode.POINT_AT_TARGET, x, y, true, false);
            }
        }
        if (guidance != null) {
            var direction = guidance.direction();
            var local = pilotOrientation.transformInverse(new Vector3d(direction.x, direction.y, direction.z));
            var target = AttitudeProjection.project(local, RADIUS);
            draw(vertices, matrix, AttitudeMode.MANEUVER, centerX + target.x(), centerY + target.y(), true,
                    target.angle() < Math.toRadians(5));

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
        draw(vertices, matrix, AttitudeMode.NORMAL, x + normal.x(), y + normal.y(), true, false);
        draw(vertices, matrix, AttitudeMode.ANTI_NORMAL, x + antiNormal.x(), y + antiNormal.y(), true, false);
        draw(vertices, matrix, AttitudeMode.RADIAL_OUT, x + radialOut.x(), y + radialOut.y(), true, false);
        draw(vertices, matrix, AttitudeMode.RADIAL_IN, x + radialIn.x(), y + radialIn.y(), true, false);
    }
}
