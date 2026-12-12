package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditProbe.LOG;
import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditProbe.require;

import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** The added foot is the only possible contact until removed. Compare settled heights, not just block states. */
final class EditContactTrial {
    private static final BlockPos FOOT = new BlockPos(0, -1, 0);
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final ShipCollisionBody body;
    private final Map<BlockPos, SolidBlock> hull = new LinkedHashMap<>();
    private final double ground;
    private double supported;

    EditContactTrial(ServerLevel level, double ground) {
        this.ground = ground;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                hull.put(new BlockPos(x, 0, z), new SolidBlock(Blocks.STONE.defaultBlockState(), 4));
            }
        }
        body = ShipCollisionBody.spawn(level, "EditFoot", Map.of(), hull, List.of(),
                new Vector3d(8, ground + 1.02, 8), new Quaterniond());
        body.container().addForceLoadTicket(body.subLevel(), SubLevelLoadingTicketType.COMMAND_FORCED, Unit.INSTANCE);
    }

    boolean step(int age) {
        if (age == 1) {
            report("original");
            write(true);
            report("added");
        } else if (age == 3) {
            report("added+2");
        } else if (age == 60) {
            supported = report("supported");
            write(false);
            report("removed");
        } else if (age == 62) {
            report("removed+2");
        } else if (age == 120) {
            double bare = report("settled");
            hull.put(FOOT, new SolidBlock(Blocks.STONE.defaultBlockState(), 4));
            body.restoreBlocks(Map.of(), hull, List.of());
            report("corrected");
            require(Math.abs(body.subLevel().getMassTracker().getMass() - 40) < 1e-5, "Assigned mass not restored");
            LOG.info("Edit probe physics: settled height difference={} m", supported - bare);
            return true;
        }
        return false;
    }

    private void write(boolean add) {
        var level = body.subLevel().getLevel();
        var pos = body.plotOrigin().offset(FOOT);
        var stone = Blocks.STONE.defaultBlockState();
        LOG.info("Edit probe default stone mass={}", PhysicsBlockPropertyHelper.getMass(level, pos, stone));
        require(level.setBlock(pos, add ? stone : Blocks.AIR.defaultBlockState(), FLAGS), "Direct plot write failed");
    }

    private double report(String phase) {
        var sub = body.subLevel();
        var mass = sub.getMassTracker();
        var tensor = mass.getInertiaTensor();
        var origin = body.plotOrigin();
        var position = sub.logicalPose().transformPosition(new Vector3d(origin.getX() + 0.5,
                origin.getY(), origin.getZ() + 0.5));
        double height = position.y - ground;
        var center = mass.getCenterOfMass();
        LOG.info("Edit probe contact {} self={} merged={} cy={} inertia=({},{},{}) height={}", phase,
                sub.getSelfMassTracker().getMass(), mass.getMass(), center.y() - origin.getY(),
                tensor.m00(), tensor.m11(), tensor.m22(), height);
        return height;
    }

    void close() {
        body.container().removeForceLoadTicket(body.subLevel(), SubLevelLoadingTicketType.COMMAND_FORCED, Unit.INSTANCE);
        body.remove();
    }
}
