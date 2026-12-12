package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditProbe.LOG;
import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditProbe.apply;
import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditProbe.require;

import com.mojang.math.OctahedralGroup;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.orbit.EditHandoff;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Isolated fixture. Never pointed at a player's ship. */
final class EditPhysics {
    private static final UUID OWNER = UUID.fromString("5000d8c4-ceb5-4b20-9158-a1a1e8453585");
    private static final BlockPos MARKER = new BlockPos(0, 1, 0);
    private static final BlockPos EXTRA_TANK = new BlockPos(1, 0, 0);
    private static final BlockState TANK = BlockSpaceProgram.FUEL_TANK.get().defaultBlockState();
    private static final BlockState GOLD = Blocks.GOLD_BLOCK.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE_BRICKS.defaultBlockState();
    private static EditContactTrial contact;
    private static AssembledShipEntity landed;
    private static boolean forced;
    private static int age;

    private EditPhysics() {}

    static void run(ServerLevel level, String task) {
        require(contact == null && landed == null, "Trial still running");
        if (task.equals("moon")) {
            var returned = EditHandoff.toMoon(level, OWNER);
            try {
                checkOrbitalEdit(returned);
                edit(returned, MARKER.east(), Blocks.AIR.defaultBlockState());
                verify(returned);
                LOG.info("Edit probe moon complete");
            } finally {
                if (!returned.isRemoved()) returned.activeFlight().removeForOrbit();
            }
            return;
        }
        if (task.equals("restore")) {
            checkRestore(level);
            return;
        }
        try {
            forced = !level.getForcedChunks().contains(ChunkPos.asLong(0, 0));
            if (forced) level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 8, 8);
            for (var pos : BlockPos.betweenClosed(6, 0, 6, 10, 0, 10)) {
                require(level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) == ground,
                        "Requires a new flat overworld");
            }
            age = 0;
            if (task.equals("physics")) {
                contact = new EditContactTrial(level, ground);
                return;
            }
            require(OrbitalSavedData.get(level.getServer()).ships().stream().noneMatch(ship -> OWNER.equals(ship.ownerId())),
                    "Use restore before starting another test");
            var stack = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
            stack.set(BlockSpaceProgram.FLIGHT_LAYOUT, fixture());
            landed = AssembledShipEntity.spawn(level, stack, new Vec3(8, ground + 0.01, 8), OctahedralGroup.IDENTITY, OWNER);
            require(landed != null && landed.activeFlight() != null, "Unable to launch test ship");
            LOG.info("Edit probe launched uuid={} ground={} fuel={}", landed.getUUID(), ground, landed.propellant().fuel());
        } catch (RuntimeException exception) {
            cleanup(level);
            throw exception;
        }
    }

    static void tick(ServerLevel level) {
        if (contact == null && landed == null) return;
        age++;
        try {
            if (contact != null) {
                if (contact.step(age)) cleanup(level);
            } else if (age >= 20 && landed.activeFlight().isLandedAndStationary()) {
                store(level);
                cleanup(level);
            } else if (age >= 200) {
                throw new IllegalStateException("Landing timeout: " + landed.activeFlight().motion());
            }
        } catch (RuntimeException exception) {
            LOG.error("Edit probe tick failed", exception);
            cleanup(level);
        }
    }

    private static void cleanup(ServerLevel level) {
        if (contact != null) contact.close();
        if (landed != null && !landed.isRemoved()) landed.activeFlight().removeForOrbit();
        if (forced) level.setChunkForced(0, 0, false);
        reset();
    }

    static void reset() {
        contact = null;
        landed = null;
        forced = false;
    }

    private static ShipDesign fixture() {
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.betweenClosed(-1, 0, -1, 1, 0, 1)) cells.put(pos.immutable(), STONE);
        cells.put(BlockPos.ZERO, BlockSpaceProgram.PROBE_CORE.get().defaultBlockState());
        cells.put(EXTRA_TANK, TANK);
        cells.put(EXTRA_TANK.multiply(-1), TANK);
        return OrbitalEditProbe.design(cells);
    }

    private static void store(ServerLevel level) {
        double full = landed.propellant().fuel();
        require(full > 0, "No initial fuel");
        LOG.info("Edit probe stationary after {} ticks, angular speed={}", age,
                landed.activeFlight().motion().angularVelocity().length());
        edit(landed, EXTRA_TANK, STONE);
        require(landed.propellant().fuel() == full / 2, "Fuel not clamped");
        edit(landed, EXTRA_TANK, TANK);
        require(landed.propellant().fuel() == full / 2, "New tank duplicated fuel");
        edit(landed, MARKER, GOLD);
        verify(landed);
        var id = landed.getUUID();
        EditHandoff.store(level, landed);
        LOG.info("Edit probe stored uuid={} ready for server restart", id);
    }

    private static void edit(AssembledShipEntity ship, BlockPos local, BlockState state) {
        var level = (ServerLevel) ship.level();
        var old = ship.activeFlight();
        var design = apply(ship.design(), Map.of(local, state));
        require(design.isValidLayout(), "Invalid flight layout");
        var before = project(ship, Vec3.ZERO);
        var saved = old.savePropellant();
        var restored = SableShipFlight.restore(ship, level, design, old.bodyId(), saved, ship.activeStage());
        old.detach();
        ship.useFlightFragment(design, restored);
        restored.attach();
        var absolute = ship.blockPosition().offset(local);
        var actual = level.getBlockState(absolute);
        require(actual.getBlock() == state.getBlock(), "Plot mismatch: " + actual);
        LOG.info("Edit probe changed {} to {} fuel={} mass={} originShift={} m", local, actual, ship.propellant().fuel(),
                sub(ship).getMassTracker().getMass(), project(ship, Vec3.ZERO).distanceTo(before));
    }

    private static void verify(AssembledShipEntity ship) {
        var layout = ship.design();
        require(layout.hullBlockCount() == 10 && layout.nodes().size() == 1, "Layout mismatch");
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        var node = layout.nodes().getFirst();
        node.hull().forEachBlock((pos, state) -> cells.put(node.hullOrigin().offset(pos), state));
        require(GOLD.equals(cells.get(MARKER)) && ship.level().getBlockState(ship.blockPosition().offset(MARKER)).is(Blocks.GOLD_BLOCK),
                "Marker lost");
        require(ship.propellant().fuel() == StagePerformance.fuelCapacity(node) / 2, "Lost fuel");
        LOG.info("Edit probe verified uuid={} dimension={} marker={} fuel={} blocks={}", ship.getUUID(),
                ship.level().dimension().location(), cells.get(MARKER), ship.propellant().fuel(), layout.hullBlockCount());
    }

    private static ServerSubLevel sub(AssembledShipEntity ship) {
        return (ServerSubLevel) Sable.HELPER.getContaining(ship.level(), ship.blockPosition());
    }

    private static Vec3 project(AssembledShipEntity ship, Vec3 local) {
        var origin = ship.activeFlight().plotPosition().add(local);
        var world = sub(ship).logicalPose().transformPosition(new Vector3d(origin.x, origin.y, origin.z));
        return new Vec3(world.x(), world.y(), world.z());
    }

    private static void checkOrbitalEdit(AssembledShipEntity ship) {
        require(ship.design().hullBlockCount() == 11 && ship.design().nodes().size() == 1, "Lost orbital edit");
        var node = ship.design().nodes().getFirst();
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        node.hull().forEachBlock((pos, state) -> cells.put(node.hullOrigin().offset(pos), state));
        require(cells.get(MARKER.east()) == Blocks.COPPER_BLOCK.defaultBlockState()
                && ship.level().getBlockState(ship.blockPosition().offset(MARKER.east())).is(Blocks.COPPER_BLOCK),
                "Copper marker lost");
        require(ship.propellant().fuel() == StagePerformance.fuelCapacity(node) / 2, "Lost fuel in orbit");
        LOG.info("Edit probe orbital edit uuid={} dimension={} copper={} fuel={} blocks={}", ship.getUUID(),
                ship.level().dimension().location(), MARKER.east(), ship.propellant().fuel(), ship.design().hullBlockCount());
    }

    private static void checkRestore(ServerLevel level) {
        var ship = EditHandoff.restore(level, OWNER);
        try {
            verify(ship);
            var space = (ServerLevel) ship.level();
            var flight = ship.activeFlight();
            var motion = flight.motion();
            int hits = 0;
            int correctFace = 0;
            BlockPos lastTarget = null;
            for (int i = 0; i < 32; i++) {
                double seconds = i * 0.05;
                flight.setMotion(new Motion(motion.center().add(motion.velocity().scale(seconds)), motion.velocity(),
                        new Quaterniond(motion.orientation()).rotateY(seconds * 0.04), motion.angularVelocity()));
                SableShipFlight.shiftOrbitalFrame(space, List.of(ship), null, new Vec3(i >= 16 ? 12 : 0, 0, 0), Vec3.ZERO);
                // Alternate an upward face and a lateral face whose normal is rotated more than 60 degrees.
                boolean top = i % 2 == 0;
                var from = project(ship, top ? new Vec3(0.5, 4.5, 0.5) : new Vec3(4.5, 1.65, 0.6));
                var to = project(ship, Vec3.atCenterOf(MARKER));
                var ray = space.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, CollisionContext.empty()));
                if (ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(ship.blockPosition().offset(MARKER))) {
                    hits++;
                    var face = top ? Direction.UP : Direction.EAST;
                    lastTarget = ray.getBlockPos().relative(ray.getDirection()).subtract(ship.blockPosition());
                    if (ray.getDirection() == face && lastTarget.equals(MARKER.relative(face))) correctFace++;
                }
                if (i < 2 || i >= 16) LOG.info("Edit probe ray i={} target={} hit={} face={} status={} norm2={}",
                        i, ship.blockPosition().offset(MARKER), ray.getBlockPos(), ray.getDirection(), ray.getType(),
                        flight.motion().orientation().lengthSquared());
            }
            LOG.info("Edit probe moving rays hits={}/32 correct faces={}/32", hits, correctFace);
            require(correctFace == 32 && MARKER.east().equals(lastTarget), "Projected placement mismatch");
            edit(ship, MARKER.above(), Blocks.COPPER_BLOCK.defaultBlockState());
            edit(ship, MARKER.above(), Blocks.AIR.defaultBlockState());
            verify(ship);
            edit(ship, lastTarget, Blocks.COPPER_BLOCK.defaultBlockState());
            checkOrbitalEdit(ship);
            EditHandoff.store(level, ship);
        } finally {
            if (!ship.isRemoved()) ship.activeFlight().removeForOrbit();
        }
        LOG.info("Edit probe restore complete; restart before moon");
    }
}
