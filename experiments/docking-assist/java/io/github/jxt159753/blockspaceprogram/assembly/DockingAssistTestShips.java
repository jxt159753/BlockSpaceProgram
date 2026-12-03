package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Port;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;

import static io.github.jxt159753.blockspaceprogram.assembly.DockingAssistPorts.vec;
import static io.github.jxt159753.blockspaceprogram.assembly.DockingAssistPorts.vector;

final class DockingAssistTestShips {
    private DockingAssistTestShips() {}

    static AssembledShipEntity spawn(ServerLevel level, Vec3 origin, int ports, int massMultiplier) {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        var dock = BlockSpaceProgram.DOCKING_INTERFACE.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST);
        for (int z = 0; z < 2 * ports - 1; z++) {
            blocks.put(new BlockPos(0, 0, z), Blocks.IRON_BLOCK.defaultBlockState());
            if (z % 2 == 0) {
                blocks.put(new BlockPos(1, 0, z), dock);
            }
        }
        blocks.put(BlockPos.ZERO, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        var part = BakedPart.bake(blocks).orElseThrow();
        if (massMultiplier != 1) {
            // Keep the collider and center fixed while varying the mass ratio.
            var p = part.properties();
            var ballast = new BlockPartProperties(p.mass() * massMultiplier, p.fuelCapacity(), p.thrust(),
                    p.vacuumSpecificImpulse(), p.seaLevelSpecificImpulse(), p.dragCoefficient(), p.heatResistance(),
                    p.electricCapacity(), p.electricPower(), p.impactResistance(), p.wheelTorque());
            part = new BakedPart(part.geometry(), ballast, part.centerOfMass(), part.inertia(), part.types(), part.scale(),
                    part.connectors(), part.engines(), part.displayModel(), part.name(), part.parachutes(), part.rcs(),
                    part.landingLegs(), part.proceduralTank());
        }
        var layout = new ShipDesign(List.of(new ShipDesign.Node(part, PartPose.ROOT, -1)), List.of(), 1);
        if (!layout.isValid()) {
            throw new IllegalStateException("Invalid docking trial layout");
        }
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.SHIP_DESIGN, layout);
        return Objects.requireNonNull(AssembledShipEntity.spawn(level, blueprint, origin, OctahedralGroup.IDENTITY, null));
    }

    static List<Port> ports(AssembledShipEntity ship) {
        return ShipDocking.openPorts(ship.design(), ship.damagedParts(), ship.dockingState().released());
    }

    static ServerSubLevel subLevel(ServerLevel level, SableShipFlight flight) {
        return (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(flight.bodyId());
    }

    static void positionPort(ServerLevel level, AssembledShipEntity ship, Port port, Vec3 position,
            Quaterniondc orientation, Vec3 velocity, Vec3 spin) {
        var flight = Objects.requireNonNull(ship.activeFlight());
        var center = subLevel(level, flight).getMassTracker().getCenterOfMass();
        var arm = vector(port.center().add(flight.plotPosition())).sub(center);
        var worldCenter = position.subtract(vec(orientation.transform(arm)));
        flight.setMotion(new Motion(worldCenter, velocity, new Quaterniond(orientation), spin));
    }
}
