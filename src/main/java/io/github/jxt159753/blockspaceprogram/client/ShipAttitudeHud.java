package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FlightAttitudeDirections;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControls;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.io.IOException;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
final class ShipAttitudeHud {
    static final int RADIUS = 40;
    private static final Vec3 SURFACE_UP = new Vec3(0, 1, 0);
    private static final Vec3 SURFACE_NORTH = new Vec3(0, 0, -1);
    private static final String[] CARDINALS = {"north", "east", "south", "west"};
    private static final float LABEL_SCALE = 0.6F;
    private static ShaderInstance dialShader;
    private static final RenderType DIAL = RenderType.create("bsp_attitude_dial", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 256, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(() -> dialShader))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));

    private ShipAttitudeHud() {}

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "attitude_dial"),
                DefaultVertexFormat.POSITION_TEX), shader -> dialShader = shader);
    }

    static @Nullable AttitudeSphereFrame.Angles render(GuiGraphics graphics, Font font, int x, int y,
            TrackingFrame tracking, FlightInstrumentSnapshot.Pilot pilot, @Nullable ClientRendezvous.Reading target) {
        var orientation = pilot.orientation();
        var frame = orientation == null ? null
                : AttitudeSphereFrame.from(vector(tracking.position()), vector(tracking.northPole()), orientation);
        var matrix = graphics.pose().last().pose();
        var dial = graphics.bufferSource().getBuffer(DIAL);
        setAxis("PilotUp", frame == null ? null : frame.up());
        setAxis("PilotNorth", frame == null ? null : frame.north());
        setAxis("PilotEast", frame == null ? null : frame.east());
        // The shader receives local GUI pixels, including the bezel outside the projected sphere.
        int inset = RADIUS + 8;
        dial.addVertex(matrix, x - inset, y - inset, 0).setUv(-inset, -inset);
        dial.addVertex(matrix, x - inset, y + inset, 0).setUv(-inset, inset);
        dial.addVertex(matrix, x + inset, y + inset, 0).setUv(inset, inset);
        dial.addVertex(matrix, x + inset, y - inset, 0).setUv(inset, -inset);
        graphics.flush();

        var angles = frame == null ? null : frame.angles();
        if (frame != null) {
            drawLabels(graphics, font, x, y, frame, angles.heading());
            graphics.flush();
        }
        var icons = graphics.bufferSource().getBuffer(RenderType.gui());
        if (frame != null) {
            drawPole(icons, matrix, x, y, frame.up(), true);
            drawPole(icons, matrix, x, y, frame.up().negate(new Vector3d()), false);
        }
        if (orientation != null) {
            drawMarkers(icons, matrix, x, y, tracking, orientation, pilot, target);
        }
        if (frame != null && Math.abs(frame.up().y()) < AttitudeSphereFrame.VERTICAL_PITCH) {
            var stack = graphics.pose();
            stack.pushPose();
            stack.translate(x, y, 0);
            stack.mulPose(Axis.ZP.rotationDegrees((float) -angles.roll()));
            FlightAttitudeMarkers.rollIndex(icons, stack.last().pose(), RADIUS);
            stack.popPose();
        }
        FlightAttitudeMarkers.boresight(icons, matrix, x, y);
        graphics.flush();
        return angles;
    }

    private static void setAxis(String name, @Nullable Vector3dc axis) {
        var uniform = dialShader.safeGetUniform(name);
        if (axis == null) {
            uniform.set(0F, 0F, 0F);
        } else {
            uniform.set((float) axis.x(), (float) axis.y(), (float) axis.z());
        }
    }

    private static void drawLabels(GuiGraphics graphics, Font font, int x, int y, AttitudeSphereFrame frame, double heading) {
        for (int bearing = 0; bearing < 360; bearing += 30) {
            var label = bearing % 90 == 0
                    ? Component.translatable("flight.blockspaceprogram.instruments.compass." + CARDINALS[bearing / 90])
                    : Component.literal(Integer.toString(bearing));
            var direction = frame.direction(Math.toRadians(bearing), Math.toRadians(-9));
            drawLabel(graphics, font, x, y, direction, label, 0);
        }
        for (int pitch = -60; pitch <= 60; pitch += 30) {
            if (pitch == 0) {
                continue;
            }
            var label = Component.literal(pitch < 0 ? "−" + -pitch : Integer.toString(pitch));
            var direction = frame.direction(Math.toRadians(heading), Math.toRadians(pitch));
            drawLabel(graphics, font, x, y, direction, label, 3 + font.width(label) * LABEL_SCALE / 2);
        }
    }

    private static void drawLabel(GuiGraphics graphics, Font font, int x, int y, Vector3dc direction, Component label,
            float offsetX) {
        var point = AttitudeProjection.project(direction, RADIUS);
        int alpha = (int) Math.round(point.depth() * 255);
        float halfWidth = font.width(label) * LABEL_SCALE / 2;
        float halfHeight = font.lineHeight * LABEL_SCALE / 2;
        double labelX = point.x() + offsetX;
        // Keep the glyphs inside the circle. Very small alphas are interpreted as opaque by Font.
        if (alpha < 4 || Math.hypot(Math.abs(labelX) + halfWidth, Math.abs(point.y()) + halfHeight) > RADIUS) {
            return;
        }
        var stack = graphics.pose();
        stack.pushPose();
        stack.translate(x + labelX - halfWidth, y + point.y() - halfHeight, 0);
        stack.scale(LABEL_SCALE, LABEL_SCALE, 1);
        graphics.drawString(font, label, 0, 0, alpha << 24 | (FlightInstrumentReadouts.MAIN & 0xFFFFFF), false);
        stack.popPose();
    }

    private static void drawPole(VertexConsumer icons, Matrix4f matrix, int x, int y, Vector3dc direction, boolean zenith) {
        var point = AttitudeProjection.project(direction, RADIUS);
        if (!point.visible()) {
            return;
        }
        double px = x + point.x();
        double py = y + point.y();
        int color = withOpacity(FlightInstrumentReadouts.MAIN, 0.85 * Math.max(0, point.depth()));
        if (zenith) {
            FlightAttitudeMarkers.ring(icons, matrix, px, py, 2.5, color);
        } else {
            FlightAttitudeMarkers.line(icons, matrix, px - 2, py - 2, px + 2, py + 2, color);
            FlightAttitudeMarkers.line(icons, matrix, px + 2, py - 2, px - 2, py + 2, color);
        }
    }

    private static void drawMarkers(VertexConsumer icons, Matrix4f matrix, int x, int y, TrackingFrame frame,
            Quaterniondc orientation, FlightInstrumentSnapshot.Pilot pilot, @Nullable ClientRendezvous.Reading target) {
        var mode = pilot.mode();
        var velocity = frame.velocity();
        if (velocity.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
            var local = localDirection(orientation, velocity);
            marker(icons, matrix, x, y, local, AttitudeMode.PROGRADE, mode);
            marker(icons, matrix, x, y, local.negate(), AttitudeMode.RETROGRADE, mode);
        }
        var directions = FlightAttitudeDirections.from(vector(frame.position()), vector(velocity));
        if (directions != null) {
            marker(icons, matrix, x, y, orientation.transformInverse(directions.normal(), new Vector3d()), AttitudeMode.NORMAL, mode);
            marker(icons, matrix, x, y, orientation.transformInverse(directions.antiNormal(), new Vector3d()), AttitudeMode.ANTI_NORMAL, mode);
            marker(icons, matrix, x, y, orientation.transformInverse(directions.radialOut(), new Vector3d()), AttitudeMode.RADIAL_OUT, mode);
            marker(icons, matrix, x, y, orientation.transformInverse(directions.radialIn(), new Vector3d()), AttitudeMode.RADIAL_IN, mode);
        }
        if (target != null) {
            var relative = target.velocity();
            if (relative.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
                var local = localDirection(orientation, relative);
                marker(icons, matrix, x, y, AttitudeProjection.project(local, RADIUS),
                        AttitudeMode.PROGRADE, FlightAttitudeMarkers.RELATIVE, false);
                marker(icons, matrix, x, y, local.negate(), AttitudeMode.TARGET_RETROGRADE, mode);
            }
            if (target.separation().lengthSqr() > 1e-12) {
                marker(icons, matrix, x, y, localDirection(orientation, target.separation()), AttitudeMode.POINT_AT_TARGET, mode);
            }
        }
        if (pilot.dockingDirection() != null) {
            marker(icons, matrix, x, y, localDirection(orientation, pilot.dockingDirection()), AttitudeMode.ALIGN_DOCKING_PORT, mode);
        }
        var guidance = pilot.maneuver() == null ? null : pilot.maneuver().guidance();
        if (guidance != null && guidance.direction().lengthSqr() > 1e-12) {
            var point = AttitudeProjection.project(localDirection(orientation, guidance.direction()), RADIUS);
            int color = point.depth() > Math.cos(Math.toRadians(5)) ? FlightAttitudeMarkers.ALIGNED : FlightAttitudeMarkers.MANEUVER;
            marker(icons, matrix, x, y, point, AttitudeMode.MANEUVER, color, true);
        }
    }

    private static void marker(VertexConsumer icons, Matrix4f matrix, int x, int y, Vector3dc direction,
            AttitudeMode symbol, AttitudeMode active) {
        marker(icons, matrix, x, y, AttitudeProjection.project(direction, RADIUS), symbol,
                FlightAttitudeMarkers.color(symbol), symbol == active);
    }

    private static void marker(VertexConsumer icons, Matrix4f matrix, int x, int y, AttitudeProjection point,
            AttitudeMode symbol, int color, boolean arrowBehind) {
        double px = x + point.x();
        double py = y + point.y();
        if (point.visible()) {
            FlightAttitudeMarkers.draw(icons, matrix, symbol, px, py, color);
        } else if (arrowBehind) {
            double dx = point.x() / RADIUS;
            double dy = point.y() / RADIUS;
            int arrow = withOpacity(color, 0.6);
            FlightAttitudeMarkers.line(icons, matrix, px - 5 * dx - 3 * dy, py - 5 * dy + 3 * dx, px, py, arrow);
            FlightAttitudeMarkers.line(icons, matrix, px - 5 * dx + 3 * dy, py - 5 * dy - 3 * dx, px, py, arrow);
        }
    }

    private static int withOpacity(int color, double opacity) {
        return (int) Math.round(255 * opacity) << 24 | (color & 0xFFFFFF);
    }

    private static Vector3d localDirection(Quaterniondc pilot, Vec3 direction) {
        return pilot.transformInverse(vector(direction));
    }

    private static Vector3d vector(Vec3 direction) {
        return new Vector3d(direction.x, direction.y, direction.z);
    }

    record TrackingFrame(Vec3 position, Vec3 velocity, Vec3 northPole) {
        static TrackingFrame onSurface(Vec3 velocity) {
            return new TrackingFrame(SURFACE_UP, velocity, SURFACE_NORTH);
        }

        static TrackingFrame inOrbit(OrbitalState reference, @Nullable Vec3 offset, Vec3 velocity) {
            var position = offset == null ? Vec3.ZERO : OrbitalRegion.toLocal(reference.position()).add(offset);
            return inOrbit(position, velocity.add(OrbitalRegion.toLocal(reference.velocity())));
        }

        static TrackingFrame inOrbit(Vec3 position, Vec3 velocity) {
            return new TrackingFrame(position, velocity, SURFACE_UP);
        }

        double horizontalSpeed() {
            return velocity.subtract(position.normalize().scale(verticalSpeed())).length();
        }

        double verticalSpeed() {
            return position.lengthSqr() == 0 ? Double.NaN : velocity.dot(position.normalize());
        }
    }

    static TrackingFrame trackingFrame(ClientLevel level, AssembledShipEntity ship, float partialTick) {
        var system = ClientOrbitalState.system();
        var live = FlightInstrumentSnapshot.liveShip(ship);
        var sample = live == null ? null : live.sample();
        if (level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            var view = PlanetSkyClient.orbitalViewIn(level);
            var reference = view == null ? null : view.reference().orElse(null);
            if (sample != null) {
                // The trajectory sample is inertial. Flight control uses the region's central body as its origin.
                var center = reference == null ? sample.center() : reference.center();
                var relative = sample.state().subtract(system.bodyState(center, sample.seconds()));
                return TrackingFrame.inOrbit(OrbitalRegion.toLocal(relative.position()), OrbitalRegion.toLocal(relative.velocity()));
            }
            var velocity = SableShipCamera.linearVelocity(ship);
            if (reference == null) {
                return TrackingFrame.inOrbit(Vec3.ZERO, velocity);
            }
            var origin = system.relativeState(reference, ClientOrbitalState.orbitSeconds(partialTick));
            var center = SableShipCamera.shipCenter(ship, partialTick);
            return TrackingFrame.inOrbit(origin, center == null ? null : center.subtract(view.regionOrigin()), velocity);
        }
        if (sample != null && sample.center().equals(level.dimension().location())) {
            var body = system.body(sample.center());
            double seconds = sample.seconds();
            var relative = sample.state().subtract(system.bodyState(body.id(), seconds));
            // Undo the same rotating-surface transform used to send the trajectory.
            var frame = PlanetFrame.atOrbit(system, body, 0, relative.position(), seconds);
            return TrackingFrame.onSurface(frame.toDimensionVelocity(relative.velocity()));
        }
        // Sable can also fly in dimensions outside the orbital system.
        return TrackingFrame.onSurface(SableShipCamera.linearVelocity(ship));
    }
}
