package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.*;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

public class JointMotionTest {
    @Test
    public void repeatedFrameTransfersPreserveUnitPoseAndRelativeOrientation() {
        var root = new Quaterniond(0, 0, 0, 0.999999999999);
        var child = new Quaterniond(root).rotateX(0.75);
        for (int i = 0; i < 128; i++) {
            var target = new Quaterniond().rotateXYZ(i * 0.11, i * -0.17, 0.23);
            var delta = target.mul(root.conjugate(new Quaterniond()), new Quaterniond());
            child = JointFrames.transferredOrientation(delta, child);
            root = JointFrames.transferredOrientation(delta, root);
            assertEquals(1, root.lengthSquared(), 1e-14);
            assertEquals(1, child.lengthSquared(), 1e-14);
            assertEquals(1, Math.abs(target.dot(root)), 1e-14);
            assertEquals(1, Math.abs(target.rotateX(0.75).dot(child)), 1e-14);
        }
    }

    private static ShipJoint joint(Direction direction, JointPerformance spec) {
        return new ShipJoint(true, direction, new Vec3(1.5, 2, 0.5), List.of(BlockPos.ZERO),
                spec, spec.defaultTarget(), spec.maxSpeed(), 0);
    }

    @Test
    public void poseMeasurementUsesRelativeTwistAboutEverySignedAxis() {
        var base = new Quaterniond().rotateXYZ(0.21, 1.6, -2.4);
        for (var direction : Direction.values()) {
            var axis = JointFrames.axis(joint(direction, JointPerformance.HINGE));
            for (int angle : new int[]{-90, -7, 0, 31, 45, 90}) {
                var child = new Quaterniond(base).rotateAxis(Math.toRadians(angle), axis);
                assertEquals(angle, JointMotion.twist(base, child, axis), 1e-8);
            }
        }
    }

    @Test
    public void hingeRequiresActualArrivalAndRefusesInvalidOrDamagedCommands() {
        var motor = new JointMotion(joint(Direction.EAST, JointPerformance.HINGE));
        assertFalse(motor.spin(1));
        assertFalse(motor.moveTo(91, 10));
        assertFalse(motor.moveTo(15, Double.NaN));
        assertTrue(motor.moveTo(90, 30));
        for (int i = 0; i < 300; i++) motor.advance(.01);
        assertEquals(0, motor.position(), 0);
        assertEquals(Math.PI / 2, motor.advance(.01), 1e-10);
        assertTrue(motor.moving());
        motor.measure(60, true);
        assertFalse(motor.moveTo(0, 30));
        assertFalse(motor.atZero());
        assertEquals(Math.toRadians(60), motor.advance(1), 1e-10);
    }

    @Test
    public void bearingTracksUnboundedSpinThroughSaveAndReversal() {
        var spec = joint(Direction.NORTH, JointPerformance.BEARING);
        var motor = new JointMotion(spec);
        assertFalse(motor.spin(6));
        assertTrue(motor.spin(2));
        for (int i = 1; i <= 12000; i++) {
            double radians = motor.advance(0.05);
            assertTrue(Math.abs(radians) <= Math.PI);
            motor.measure(Math.toDegrees(radians), false);
            if (i == 100) {
                assertEquals(1, motor.rpm(), 1e-9);
                var saved = motor.save();
                motor = new JointMotion(spec);
                motor.restore(saved);
            }
        }
        assertEquals(7140, motor.position(), 1e-6);
        assertEquals(2, motor.rpm(), 1e-10);
        assertTrue(motor.spin(-2));
        motor.advance(5);
        assertEquals(0, motor.rpm(), 1e-9);
        motor.advance(5);
        assertEquals(-2, motor.rpm(), 1e-9);
        assertTrue(motor.stop());
        motor.measure(-0.5, false);
        assertTrue(motor.atZero());
    }

    @Test
    public void linearMotionUsesPivotTravelAndMetres() {
        var profile = new JointPerformance(JointPerformance.Kind.LINEAR, 8000, 0.5,
                Optional.of(0.0), Optional.of(3.0), 1.5, 1);
        var spec = joint(Direction.DOWN, profile);
        var motor = new JointMotion(spec);
        assertFalse(motor.spin(1));
        assertTrue(motor.moveTo(3, 0.5));
        assertEquals(0.5, motor.advance(1), 1e-9);
        var base = new JointFrames.Frame(new Vector3d(8, 2, -1), new Quaterniond().rotateXYZ(.8, .1, .3));
        var active = base.child(spec, 2.5);
        var pivot = JointFrames.pivot(spec);
        double distance = JointMotion.travel(base.rotation(), base.point(pivot), active.point(pivot), JointFrames.axis(spec));
        assertEquals(2.5, distance, 1e-9);
        motor.measure(0.02, false);
        assertTrue(motor.atZero());
        motor.measure(0.021, false);
        assertFalse(motor.atZero());
    }

    @Test
    public void chainedPosesCanStartAtTheActiveSideOfAJoint() {
        var hinge = joint(Direction.EAST, JointPerformance.HINGE);
        var bearing = joint(Direction.UP, JointPerformance.BEARING);
        var links = List.of(new ShipJoints.Connection(1, 0, 1, 2, bearing),
                new ShipJoints.Connection(2, 1, 1, 0, hinge));
        var root = new JointFrames.Frame(new Vector3d(1, 2, 3), new Quaterniond().rotateY(0.1));
        var frames = JointFrames.resolve(root, links, new int[]{0, 1, 2}, i -> i == 0 ? -80 : 60);
        var pivot = JointFrames.pivot(hinge);
        assertEquals(0, root.point(pivot).distance(frames[2].point(pivot)), 1e-8);
        assertEquals(60, JointMotion.twist(frames[1].rotation(), root.rotation(), JointFrames.axis(hinge)), 1e-8);
        assertEquals(-80, JointMotion.twist(frames[1].rotation(), frames[2].rotation(), JointFrames.axis(bearing)), 1e-8);
    }

    @Test
    public void jointInertiaIncludesRotationAndSeparationOfBothCenters() {
        var root = new JointFrames.Frame(new Vector3d(), new Quaterniond());
        var child = new JointFrames.Frame(new Vector3d(4, 0, 0), new Quaterniond().rotateZ(Math.PI / 2));
        var bodies = List.of(new JointDynamics.Body(root, 2, new Vector3d(), new Matrix3d().scaling(1, 2, 3)),
                new JointDynamics.Body(child, 2, new Vector3d(), new Matrix3d().scaling(4, 5, 6)));
        var dynamics = new JointDynamics(bodies, new int[]{0, 1});
        assertEquals(4, dynamics.mass(), 0);
        assertEquals(2, dynamics.center().x(), 1e-10);
        assertEquals(6, dynamics.inertia().m00(), 1e-10);
        assertEquals(22, dynamics.inertia().m11(), 1e-10);
        assertEquals(25, dynamics.inertia().m22(), 1e-10);
        assertEquals(0.04, dynamics.inverse().m22(), 1e-10);
    }

    @Test
    public void pointImpulseActsOnlyOnTheOwningBodyAboutItsOwnCenter() {
        var root = new JointFrames.Frame(new Vector3d(), new Quaterniond());
        var child = new JointFrames.Frame(new Vector3d(2, 0, 0), new Quaterniond().rotateZ(Math.PI / 2));
        var bodies = List.of(new JointDynamics.Body(root, 2, new Vector3d(), new Matrix3d()),
                new JointDynamics.Body(child, 1, new Vector3d(0, 1, 0), new Matrix3d()));
        var dynamics = new JointDynamics(bodies, new int[]{0, 1, 1});
        var force = new Vector3d(0, 10, 0);
        dynamics.load(2).add(force, new Vector3d(3, 0, 0).cross(force), 0.2);
        assertEquals(0, dynamics.load(0).linear(dynamics.body(0)).length(), 0);
        var load = dynamics.load(1);
        assertEquals(2, load.linear(dynamics.body(2)).x, 1e-10);
        assertEquals(4, load.angular(dynamics.body(1)).z, 1e-10);
        dynamics.clear();
        assertEquals(0, load.linear(dynamics.body(2)).length(), 0);
    }

    @Test
    public void aBrownoutStopsAndRestartsFromMeasuredTravel() {
        var motor = new JointMotion(joint(Direction.UP, JointPerformance.HINGE));
        assertTrue(motor.moveTo(90, 20));
        motor.advance(1);
        motor.measure(18, false);
        assertEquals(18, Math.toDegrees(motor.advance(0)), 1e-10);
        assertTrue(motor.moving());
        assertFalse(motor.reading(1).moving());
        assertEquals(28, Math.toDegrees(motor.advance(0.5)), 1e-10);
        assertTrue(motor.reading(1).moving());
        assertEquals(90, motor.target(), 0);
    }

    @Test
    public void anUnpoweredBearingReportsStoppedUntilPowerReturns() {
        var motor = new JointMotion(joint(Direction.NORTH, JointPerformance.BEARING));
        assertTrue(motor.spin(3));
        motor.advance(1);
        motor.measure(0.9, false);
        assertTrue(motor.reading(1).moving());
        assertEquals(0.9, Math.toDegrees(motor.advance(0)), 1e-10);
        assertFalse(motor.reading(1).moving());
        assertEquals(3, motor.reading(1).rpm(), 0);
        assertTrue(motor.moving());
        assertTrue(Math.toDegrees(motor.advance(0.05)) > 0.9);
        assertTrue(motor.reading(1).moving());
    }
}
