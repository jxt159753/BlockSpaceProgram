package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture.*;
import static org.junit.Assert.*;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.BeforeClass;
import org.junit.Test;

public class JointSnapshotTest {
    @BeforeClass
    public static void initialize() {
        bootstrap();
    }

    private static ShipDesign.Link hinge(int from, int to) {
        return link(from, to, -1).withJoint(new ShipJoint(true, Direction.SOUTH, Vec3.ZERO, List.of(BlockPos.ZERO),
                JointPerformance.HINGE, 90, 30, 0));
    }

    @Test
    public void separationAndRedockingPreserveRuntimeInLinkOrderWithNewRoot() {
        var design = new ShipDesign(rocket().nodes(), List.of(hinge(0, 1), link(1, 2, 0), hinge(2, 3)), 1);
        var links = ShipJoints.connections(design);
        var motors = JointSnapshot.read(links, new CompoundTag());
        motors[0].measure(30, false);
        assertTrue(motors[0].moveTo(45, 10));
        motors[1].measure(-60, true);

        var own = List.of(0, 1);
        var peer = List.of(3, 2);
        var fragment = design.subset(peer, Set.of(1), BlockPos.ZERO);
        var first = JointSnapshot.fragment(links, motors, ShipDesign.indices(4, own));
        var second = JointSnapshot.fragment(links, motors, ShipDesign.indices(4, peer));
        var retained = JointSnapshot.read(ShipJoints.connections(fragment), second);
        assertEquals(-60, retained[0].position(), 0);
        assertTrue(retained[0].reading(1).locked());
        assertFalse(retained[0].moveTo(0, 30));
        var upper = JointSnapshot.read(ShipJoints.connections(design.subset(own, Set.of(1), BlockPos.ZERO)), first);
        var reunited = JointSnapshot.read(links, JointSnapshot.docked(upper, retained));
        assertEquals(30, reunited[0].position(), 0);
        assertEquals(45, reunited[0].target(), 0);
        assertEquals(10, reunited[0].speed(), 0);
        assertEquals(-60, reunited[1].position(), 0);
        assertFalse(second.contains("Bodies"));
    }

    @Test
    public void orbitalBurnUsesMeasuredHingeAngleAndDoesNotAdvanceTheMotor() {
        var design = new ShipDesign(rocket().nodes().subList(0, 2), List.of(hinge(0, 1)), 1);
        var links = ShipJoints.connections(design);
        var motors = JointSnapshot.read(links, new CompoundTag());
        motors[0].measure(10, false);
        motors[0].moveTo(60, 30);
        var shipData = new CompoundTag();
        shipData.put("FlightJoints", JointSnapshot.write(motors));
        var before = shipData.copy();
        var builder = new VacuumPropulsion.Builder(2);
        var frames = JointSnapshot.frames(design, shipData);
        StagePerformance.addControlledVacuumEngines(builder, 0, design.nodes().get(1), 1, true, false, settings(),
                frames.at(1).rotation());
        var thrust = builder.build(620, new double[]{420, 0}, 0).thrustVector();
        assertEquals(8_000, thrust.length(), 1e-6);
        assertEquals(10, Math.toDegrees(Math.atan2(-thrust.x, thrust.y)), 1e-9);
        assertEquals(before, shipData);
        var proxy = JointFrames.inShip(design, List.of(10.0));
        assertEquals(frames.at(1).point(new Vector3d(1, 0, 0)), proxy.at(1).point(new Vector3d(1, 0, 0)));
    }

    @Test
    public void dockingReadingsAndPilotHeadingFollowThePortArm() {
        var arm = new Quaterniond().rotateZ(Math.PI / 4);
        var point = new Vec3(Math.sqrt(2), Math.sqrt(2), 0);
        var motion = new Vec3(-1, 1, 0);
        var moving = new ShipDocking.Port(new ShipDesign.Endpoint(1, 0, Direction.EAST, Vec3.ZERO),
                new Vec3(2, 0, 0), Direction.EAST, Direction.UP, 4);
        var port = ShipDocking.mounted(moving, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
                new Quaterniond(), point, motion, arm);
        var fixed = new ShipDocking.Port(new ShipDesign.Endpoint(0, 0, Direction.WEST, Vec3.ZERO),
                Vec3.ZERO, Direction.WEST, Direction.UP, 4);
        var own = new ShipDocking.Craft(UUID.randomUUID(), true, 100, true, Vec3.ZERO, Vec3.ZERO,
                Vec3.ZERO, Vec3.ZERO, new Quaterniond(), List.of(port));
        var peer = new ShipDocking.Craft(UUID.randomUUID(), false, 200, true, point, point, motion,
                Vec3.ZERO, arm, List.of(fixed));
        var sample = own.place(port);
        assertEquals(point, sample.position());
        assertEquals(motion, sample.velocity());
        var relative = peer.place(fixed).relativeTo(sample);
        assertNotNull(ShipDocking.capture(moving, fixed, relative, Vec3.ZERO, Vec3.ZERO,
                new ShipDocking.CaptureLimits(0.25, 0.5, 8), true));
        var approach = ShipDocking.approach(own, peer, WorldWrapping.XAxis.NONE, null);
        assertNotNull(approach);
        assertEquals(0, approach.reading().angleDegrees(), 1e-5);
        assertEquals(1, Math.abs(approach.ownHeading().w()), 1e-8);
    }
}
