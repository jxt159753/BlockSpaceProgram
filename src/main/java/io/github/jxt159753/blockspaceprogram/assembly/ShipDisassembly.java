package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.NozzleSegmentBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

final class ShipDisassembly {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private ShipDisassembly() {}

    @Nullable
    static Component place(ServerPlayer player, ShipDesign design, BitSet damaged, BlockPos origin,
            OctahedralGroup rotation, BooleanSupplier sourceUnchanged, Runnable removeSource) {
        ServerLevel level = player.serverLevel();
        var wrapping = WorldWrapping.in(level);
        var frame = new PartPose(origin.multiply(4), rotation);
        var targets = new LinkedHashMap<BlockPos, BlockState>();
        var palette = new HashMap<BlockState, BlockState>();
        var parts = new ArrayList<PlacedPartEntity>();
        var members = new ArrayList<Integer>();
        for (int i = 0; i < design.nodes().size(); i++) {
            if (damaged.get(i)) {
                continue;
            }
            var node = design.nodes().get(i);
            if (node.hull() != null) {
                node.hull().forEach((pos, material) -> {
                    BlockPos target = wrapping.fold(BlockPos.containing(frame.point(Vec3.atCenterOf(node.hullOrigin().offset(pos)))));
                    targets.put(target, palette.computeIfAbsent(material.state(), state -> rotate(state, rotation)));
                });
            } else if (node.part() != null) {
                var pose = node.pose().in(frame);
                var stack = new ItemStack(BlockSpaceProgram.PART.get());
                stack.set(BlockSpaceProgram.PART_DATA, node.part());
                var part = PlacedPartEntity.create(level, stack, wrapping.fold(pose.position()), pose.rotation());
                for (BlockPos cell : WorldPartPlacement.coveredBlocks(part.getBoundingBox())) {
                    BlockPos target = wrapping.fold(cell.immutable());
                    if (!targets.containsKey(target)) {
                        targets.put(target, Blocks.AIR.defaultBlockState());
                    }
                }
                members.add(i);
                parts.add(part);
            }
        }

        var bounds = PartPose.rotateBounds(rotation, design.bounds()).move(Vec3.atLowerCornerOf(origin));
        var excluded = Set.copyOf(parts);
        var nearestRejection = checkTargets(player, targets, excluded, bounds, wrapping, 0);
        if (nearestRejection != null && !nearestRejection.blockedByBlock()) {
            return nearestRejection.message();
        }
        int lift = firstClearLift(candidate -> candidate == 0 ? nearestRejection == null
                : checkTargets(player, targets, excluded, bounds, wrapping, candidate) == null);
        if (lift < 0) {
            return nearestRejection.message();
        }
        if (lift > 0) {
            parts.forEach(part -> part.setPos(part.position().add(0, lift, 0)));
        }
        var groups = groups(design, members, parts);
        var joints = joints(design, damaged, targets, new PartPose(origin.above(lift).multiply(4), rotation), wrapping, lift);
        if (groups.stream().anyMatch(group -> WorldAssembly.Group.CODEC.encodeStart(NbtOps.INSTANCE, group).error().isPresent())) {
            return message("disassemble_group");
        }

        var replaced = new ArrayList<BlockSnapshot>();
        boolean placed = false;
        try {
            for (var part : parts) {
                if (!level.addFreshEntity(part)) {
                    return message("world_part_spawn");
                }
            }
            // Entity join handlers can cancel a spawn or change the world before we place blocks.
            if (!sourceUnchanged.getAsBoolean() || parts.stream().anyMatch(part -> !part.isPickable())) {
                return message("disassemble_changed");
            }
            if (!parts.isEmpty()) {
                var rejection = checkTargets(player, targets, excluded, bounds, wrapping, lift);
                if (rejection != null) {
                    return rejection.message();
                }
            }
            for (var entry : targets.entrySet()) {
                BlockPos pos = entry.getKey().above(lift);
                BlockState before = level.getBlockState(pos);
                if (before != entry.getValue() && (!before.isAir() || !entry.getValue().isAir())) {
                    if (!before.isAir() && !before.canBeReplaced()) {
                        return message("disassemble_blocked", pos.toShortString());
                    }
                    replaced.add(BlockSnapshot.create(level.dimension(), level, pos, BLOCK_FLAGS));
                    if (!level.setBlock(pos, entry.getValue(), BLOCK_FLAGS)) {
                        return message("disassemble_blocked", pos.toShortString());
                    }
                }
            }
            if (!groups.isEmpty()) {
                WorldAssembly.get(level).restoreGroups(level, groups);
            }
            if (!joints.isEmpty()) {
                WorldAssembly.get(level).restoreJoints(joints);
            }
            placed = true;
        } catch (RuntimeException error) {
            LOGGER.warn("Could not materialize ship layout at {}", origin.above(lift), error);
            return message("disassemble_changed");
        } finally {
            if (!placed) {
                parts.stream().filter(part -> level.getEntity(part.getUUID()) == part).forEach(PlacedPartEntity::discard);
                replaced.reversed().forEach(BlockSnapshot::restore);
            }
        }

        removeSource.run();
        replaced.forEach(snapshot -> level.blockUpdated(snapshot.getPos(), snapshot.getState().getBlock()));
        return null;
    }

    static int firstClearLift(IntPredicate isClear) {
        for (int lift = 0; lift <= 2; lift++) {
            if (isClear.test(lift)) {
                return lift;
            }
        }
        return -1;
    }

    private static List<WorldAssembly.RestoredJoint> joints(ShipDesign design, BitSet damaged, Map<BlockPos, BlockState> targets,
            PartPose frame, WorldWrapping.XAxis wrapping, int lift) {
        var result = new ArrayList<WorldAssembly.RestoredJoint>();
        for (var connection : ShipJoints.connections(design)) {
            if (damaged.get(connection.base()) || damaged.get(connection.active())) {
                continue;
            }
            var placed = connection.joint().in(frame);
            var positions = placed.blocks().stream().map(wrapping::fold).toList();
            var markers = new ArrayList<ShipDesign.CutFace>();
            for (var block : positions) {
                var output = JointBlock.output(targets.getOrDefault(block.below(lift), Blocks.AIR.defaultBlockState()));
                if (output != null) {
                    markers.add(new ShipDesign.CutFace(block, output));
                }
            }
            if (markers.size() == positions.size()) {
                result.add(new WorldAssembly.RestoredJoint(placed.withBlocks(positions), List.copyOf(markers)));
            }
        }
        return result;
    }

    private static List<WorldAssembly.Group> groups(ShipDesign design, List<Integer> members, List<PlacedPartEntity> parts) {
        var links = ShipDesign.remapLinks(design.links(), ShipDesign.indices(design.nodes().size(), members), Set.of());
        var groups = new ArrayList<WorldAssembly.Group>();
        for (var component : ShipDesign.components(members.size(), links, Set.of(), -1)) {
            var entries = component.stream()
                    .map(index -> WorldAssembly.Member.from(parts.get(index), design.nodes().get(members.get(index)))).toList();
            var edges = ShipDesign.remapLinks(links, ShipDesign.indices(members.size(), component), Set.of());
            groups.add(new WorldAssembly.Group(entries, edges, design.stageCount()));
        }
        return groups;
    }

    @Nullable
    private static PlacementRejection checkTargets(ServerPlayer player, Map<BlockPos, BlockState> targets,
            Set<PlacedPartEntity> excluded, AABB bounds, WorldWrapping.XAxis wrapping, int lift) {
        ServerLevel level = player.serverLevel();
        var occupied = new HashSet<BlockPos>();
        for (var part : level.getEntitiesOfClass(PlacedPartEntity.class, bounds.move(0, lift, 0).inflate(Part.MAX_EXTENT),
                part -> part.isPickable() && !excluded.contains(part))) {
            for (BlockPos pos : WorldPartPlacement.coveredBlocks(part.getBoundingBox())) {
                occupied.add(wrapping.fold(pos.immutable()));
            }
        }
        for (var entry : targets.entrySet()) {
            BlockPos pos = entry.getKey().above(lift);
            if (entry.getValue() == null) {
                return new PlacementRejection(message("disassemble_block_rotation", pos.toShortString()), false);
            }
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)
                    || !level.mayInteract(player, pos) || occupied.contains(pos) || SableHullInteractions.inSubLevel(level, pos)) {
                return new PlacementRejection(message("disassemble_blocked", pos.toShortString()), false);
            }
            var state = level.getBlockState(pos);
            if (!state.isAir() && !state.canBeReplaced()) {
                return new PlacementRejection(message("disassemble_blocked", pos.toShortString()), true);
            }
        }
        return null;
    }

    private record PlacementRejection(Component message, boolean blockedByBlock) {}

    @Nullable
    static BlockState rotate(BlockState state, OctahedralGroup axes) {
        if (axes.rotate(Direction.UP) == Direction.UP) {
            return state.rotate(PartPose.yaw(axes));
        }
        // A door can have a symmetric outline in one cell, but its halves must stay vertical.
        if (axes.rotate(Direction.UP).getAxis() != Direction.Axis.Y && HullRegion.doubleHalf(state) != null) {
            return null;
        }
        if (state.getBlock() instanceof NozzleSegmentBlock nozzle) {
            return nozzle.rotate(state, axes);
        }
        var result = state;
        for (var property : state.getProperties()) {
            result = rotateProperty(result, property, axes);
            if (result == null) {
                return null;
            }
        }
        // A horizontal-only state can still have an unrepresentable shape after a pitch or roll.
        var shape = Shapes.empty();
        for (var box : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
            var rotated = PartPose.rotateBounds(axes, box.move(-0.5, -0.5, -0.5)).move(0.5, 0.5, 0.5);
            shape = Shapes.or(shape, Shapes.create(rotated));
        }
        return Shapes.joinIsNotEmpty(shape, result.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), BooleanOp.NOT_SAME)
                ? null : result;
    }

    @Nullable
    private static <T extends Comparable<T>> BlockState rotateProperty(BlockState state, Property<T> property,
            OctahedralGroup axes) {
        boolean inverted = axes.rotate(Direction.UP) == Direction.DOWN;
        String name = switch (state.getValue(property)) {
            case Direction direction -> axes.rotate(direction).getName();
            case Direction.Axis axis -> axes.rotate(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE))
                    .getAxis().getName();
            case Half half when inverted -> (half == Half.TOP ? Half.BOTTOM : Half.TOP).getSerializedName();
            case DoubleBlockHalf half when inverted -> half.getOtherHalf().getSerializedName();
            case DoorHingeSide hinge when inverted -> (hinge == DoorHingeSide.LEFT
                    ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT).getSerializedName();
            case SlabType slab when inverted && slab != SlabType.DOUBLE -> (slab == SlabType.TOP
                    ? SlabType.BOTTOM : SlabType.TOP).getSerializedName();
            case StairsShape shape when inverted -> (switch (shape) {
                case STRAIGHT -> shape;
                case INNER_LEFT -> StairsShape.INNER_RIGHT;
                case INNER_RIGHT -> StairsShape.INNER_LEFT;
                case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
                case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
            }).getSerializedName();
            default -> null;
        };
        return name == null ? state : property.getValue(name).map(value -> state.setValue(property, value)).orElse(null);
    }

    static Component message(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram." + key, args);
    }
}
