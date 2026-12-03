package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FlightAttitudeDirections;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControls;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.io.IOException;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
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

    static void render(GuiGraphics graphics, int x, int y, TrackingFrame frame, @Nullable Quaterniondc pilot,
            @Nullable ClientRendezvous.Reading target, @Nullable Vec3 maneuver) {
        var matrix = graphics.pose().last().pose();
        Vector3d localUp = pilot == null ? new Vector3d(0, 1, 0) : localDirection(pilot, frame.position().normalize());
        var dial = graphics.bufferSource().getBuffer(DIAL);
        dialShader.safeGetUniform("PilotUp").set((float) localUp.x, (float) localUp.y, (float) localUp.z);
        int inset = RADIUS + 1;
        dial.addVertex(matrix, x - inset, y - inset, 0).setUv(0, 0);
        dial.addVertex(matrix, x - inset, y + inset, 0).setUv(0, 1);
        dial.addVertex(matrix, x + inset, y + inset, 0).setUv(1, 1);
        dial.addVertex(matrix, x + inset, y - inset, 0).setUv(1, 0);
        graphics.flush();

        var icons = graphics.bufferSource().getBuffer(RenderType.gui());
        FlightAttitudeMarkers.cross(icons, matrix, x, y, 4, FlightInstrumentReadouts.MAIN);
        if (pilot != null) {
            drawMarkers(icons, matrix, x, y, frame, pilot, target, maneuver);
        }
        graphics.flush();
    }

    private static void drawMarkers(VertexConsumer icons, Matrix4f matrix, int x, int y, TrackingFrame frame,
            Quaterniondc pilot, @Nullable ClientRendezvous.Reading target, @Nullable Vec3 maneuver) {
        var velocity = frame.velocity();
        if (velocity.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
            var local = localDirection(pilot, velocity);
            marker(icons, matrix, x, y, local, AttitudeMode.PROGRADE, FlightAttitudeMarkers.color(AttitudeMode.PROGRADE));
            marker(icons, matrix, x, y, local.negate(), AttitudeMode.RETROGRADE, FlightAttitudeMarkers.color(AttitudeMode.RETROGRADE));
        }
        var position = frame.position();
        var directions = FlightAttitudeDirections.from(new Vector3d(position.x, position.y, position.z),
                new Vector3d(velocity.x, velocity.y, velocity.z));
        if (directions != null) {
            orbitalMarker(icons, matrix, x, y, pilot, directions.normal(), AttitudeMode.NORMAL);
            orbitalMarker(icons, matrix, x, y, pilot, directions.antiNormal(), AttitudeMode.ANTI_NORMAL);
            orbitalMarker(icons, matrix, x, y, pilot, directions.radialOut(), AttitudeMode.RADIAL_OUT);
            orbitalMarker(icons, matrix, x, y, pilot, directions.radialIn(), AttitudeMode.RADIAL_IN);
        }
        if (target != null) {
            var relative = target.velocity();
            if (relative.lengthSqr() >= ShipFlightControls.MIN_TRACKING_SPEED_SQUARED) {
                var local = localDirection(pilot, relative);
                marker(icons, matrix, x, y, local, AttitudeMode.PROGRADE, FlightAttitudeMarkers.RELATIVE);
                marker(icons, matrix, x, y, local.negate(), AttitudeMode.TARGET_RETROGRADE, FlightAttitudeMarkers.RELATIVE);
            }
            var offset = target.separation();
            if (offset.lengthSqr() > 1e-12) {
                var mode = AttitudeMode.POINT_AT_TARGET;
                marker(icons, matrix, x, y, localDirection(pilot, offset), mode, FlightAttitudeMarkers.color(mode));
            }
        }
        if (maneuver != null) {
            var projection = AttitudeProjection.project(localDirection(pilot, maneuver), RADIUS);
            int color = projection.angle() < Math.toRadians(5) ? FlightAttitudeMarkers.ALIGNED : FlightAttitudeMarkers.MANEUVER;
            FlightAttitudeMarkers.draw(icons, matrix, AttitudeMode.MANEUVER, x + projection.x(), y + projection.y(), color);
        }
    }

    private static void orbitalMarker(VertexConsumer icons, Matrix4f matrix, int x, int y, Quaterniondc pilot,
            Vector3dc direction, AttitudeMode mode) {
        marker(icons, matrix, x, y, pilot.transformInverse(direction, new Vector3d()), mode, FlightAttitudeMarkers.color(mode));
    }

    private static void marker(VertexConsumer icons, Matrix4f matrix, int x, int y, Vector3d local,
            AttitudeMode mode, int color) {
        var projection = AttitudeProjection.project(local, RADIUS);
        FlightAttitudeMarkers.draw(icons, matrix, mode, x + projection.x(), y + projection.y(), color);
    }

    private static Vector3d localDirection(Quaterniondc pilot, Vec3 direction) {
        return pilot.transformInverse(new Vector3d(direction.x, direction.y, direction.z));
    }

    record TrackingFrame(Vec3 position, Vec3 velocity) {
        static TrackingFrame onSurface(Vec3 velocity) {
            return new TrackingFrame(SURFACE_UP, velocity);
        }

        static TrackingFrame inOrbit(OrbitalState reference, @Nullable Vec3 offset, Vec3 velocity) {
            var position = offset == null ? Vec3.ZERO : OrbitalRegion.toLocal(reference.position()).add(offset);
            return new TrackingFrame(position, velocity.add(OrbitalRegion.toLocal(reference.velocity())));
        }

        double verticalSpeed() {
            return position.lengthSqr() == 0 ? Double.NaN : velocity.dot(position.normalize());
        }
    }

    static TrackingFrame trackingFrame(ClientLevel level, AssembledShipEntity ship, float partialTick) {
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
