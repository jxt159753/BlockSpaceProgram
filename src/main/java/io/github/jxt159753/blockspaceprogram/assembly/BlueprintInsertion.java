package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Result;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Settings;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class BlueprintInsertion {
    private static final Direction[] SIDES = Direction.values();

    private BlueprintInsertion() {}

    public record Request(BlockPos target, Direction face, Direction sourceFace, int turns, int symmetry) {}

    public record Preview(List<PartPose> copies, @Nullable Component error) {}

    public static final class Source {
        private final Grid grid;
        private final Map<Direction, BlockPos> alignments = new EnumMap<>(Direction.class);

        public Source(ShipDesign blueprint) {
            grid = new Grid(blueprint);
        }

        public ShipDesign design() {
            return grid.design();
        }

        private BlockPos alignment(Direction face) {
            return alignments.computeIfAbsent(face, direction -> alignmentBlock(grid.blocks(), direction));
        }
    }

    public static Preview preview(Grid current, Source source, Request request, boolean aimedAtHull, int limit,
            RegistryAccess registries) {
        var placement = plan(current, source, request, aimedAtHull, limit);
        Component error = placement.error();
        if (error == null) {
            error = rebuild(current, Settings.fromBlueprint(current), source, placement, limit, registries).error();
        }
        return new Preview(placement.copies(), error);
    }

    static Result insert(Grid current, Settings settings, Source source, Request request, int limit, RegistryAccess registries) {
        var placement = plan(current, source, request, true, limit);
        return placement.error() == null ? rebuild(current, settings, source, placement, limit, registries)
                : Result.rejected(settings, placement.error());
    }

    private static Result rebuild(Grid current, Settings settings, Source source, Placement placement, int limit,
            RegistryAccess registries) {
        var result = AssemblyHullEditor.insert(current, settings, source.grid, placement.copies(), placement.blocks(), limit);
        if (result.error() != null) {
            return Result.rejected(settings, result.diagnostics());
        }
        if (result.design().flightLayoutBytes(registries) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            return Result.rejected(settings, message("hull_layout_limit"));
        }
        return result;
    }

    private record Placement(List<PartPose> copies, Map<BlockPos, BlockState> blocks, @Nullable Component error) {
        static Placement rejected(List<PartPose> copies, Component error) {
            return new Placement(copies, Map.of(), error);
        }
    }

    private static Placement plan(Grid current, Source source, Request request, boolean aimedAtHull, int limit) {
        if (!source.design().hasHull()) {
            return Placement.rejected(List.of(), message("insert_requires_hull"));
        }
        if (source.design().unpairedHalf() != null) {
            return Placement.rejected(List.of(), message("hull_unpaired_half"));
        }
        int symmetry = request.symmetry();
        if (request.turns() < 0 || request.turns() > 3 || symmetry != 1 && symmetry != 2 && symmetry != 4) {
            return Placement.rejected(List.of(), message("hull_edit_symmetry_grid"));
        }
        int owner = current.owner(request.target());
        Vec3 axis = owner < 0 ? current.design().bounds().getCenter() : current.design().nodes().get(owner).bounds().getCenter();
        Vec3 from = Vec3.atCenterOf(source.alignment(request.sourceFace()));
        Vec3 to = Vec3.atCenterOf(request.target().relative(request.face()));
        Component error = !aimedAtHull || owner < 0 ? message("insert_no_contact") : null;
        var facing = PartPose.align(request.sourceFace(), PartConnector.tangent(request.sourceFace()), request.face().getOpposite(),
                ShipPlacement.turn(PartConnector.tangent(request.face()), request.face(), request.turns()));
        var copies = new ArrayList<PartPose>(symmetry);
        for (int i = 0; i < symmetry; i++) {
            var spin = PartPose.align(Direction.UP, Direction.EAST, Direction.UP,
                    ShipPlacement.turn(Direction.EAST, Direction.UP, i * 4 / symmetry));
            var aroundAxis = new PartPose(PartPose.snap(axis.subtract(PartPose.rotate(spin, axis))), spin);
            var pose = new PartPose(PartPose.snap(to.subtract(PartPose.rotate(facing, from))), facing).in(aroundAxis);
            copies.add(pose);
            if (error == null && !pose.point(from).equals(Vec3.atCenterOf(cell(pose, source.alignment(request.sourceFace()))))) {
                error = message("hull_edit_symmetry_grid");
            }
        }
        if (error != null) {
            return Placement.rejected(copies, error);
        }
        if (current.design().hullBlockCount() + (long) source.design().hullBlockCount() * symmetry > limit) {
            return Placement.rejected(copies, message("hull_too_large", limit));
        }
        if (current.design().partCount() + source.design().partCount() * symmetry > ShipDesign.MAX_PARTS) {
            return Placement.rejected(copies, message("part_limit"));
        }

        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var occupied = new HashSet<BlockPos>();
        for (var pose : copies) {
            var states = new HashMap<BlockState, BlockState>();
            boolean touches = false;
            for (var entry : source.grid.blocks().entrySet()) {
                var position = cell(pose, entry.getKey());
                if (!BlockPos.of(position.asLong()).equals(position)) {
                    return Placement.rejected(copies, message("insert_out_of_grid"));
                }
                if (current.insertionOccupied(position) || occupied.contains(position)) {
                    return Placement.rejected(copies, message("insert_overlap"));
                }
                var rotated = states.computeIfAbsent(entry.getValue(), state -> rotate(state, pose.rotation()));
                if (rotated == null) {
                    return Placement.rejected(copies, message("insert_direction", entry.getValue().getBlock().getName()));
                }
                blocks.put(position, rotated);
                if (!touches) {
                    for (var side : SIDES) {
                        touches |= current.contains(position.relative(side));
                    }
                }
            }
            if (!touches) {
                return Placement.rejected(copies, message("insert_no_contact"));
            }
            for (var collision : source.grid.insertionCollisionCells()) {
                var position = cell(pose, collision);
                if (current.insertionOccupied(position) || occupied.contains(position)) {
                    return Placement.rejected(copies, message("insert_overlap"));
                }
            }
            source.grid.blocks().keySet().forEach(position -> occupied.add(cell(pose, position)));
            source.grid.insertionCollisionCells().forEach(position -> occupied.add(cell(pose, position)));
        }
        return new Placement(copies, blocks, null);
    }

    static BlockPos alignmentBlock(Map<BlockPos, BlockState> blocks, Direction face) {
        int outer = blocks.keySet().stream().mapToInt(pos -> face.getAxis().choose(pos.getX(), pos.getY(), pos.getZ())
                * face.getAxisDirection().getStep()).max().orElseThrow();
        var layer = blocks.keySet().stream().filter(pos -> face.getAxis().choose(pos.getX(), pos.getY(), pos.getZ())
                * face.getAxisDirection().getStep() == outer).toList();
        var center = layer.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow().getCenter();
        return layer.stream().min(Comparator.<BlockPos>comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(center))
                .thenComparing(BlockPos::compareTo)).orElseThrow();
    }

    static BlockPos cell(PartPose frame, BlockPos position) {
        return frame.equals(PartPose.ROOT) ? position : BlockPos.containing(frame.point(Vec3.atCenterOf(position)));
    }

    @Nullable
    private static BlockState rotate(BlockState state, OctahedralGroup rotation) {
        if (rotation == OctahedralGroup.IDENTITY) {
            return state;
        }
        if (rotation.rotate(Direction.UP) != Direction.UP) {
            return ShipDisassembly.rotate(state, rotation);
        }
        var result = state.rotate(PartPose.yaw(rotation));
        for (var property : state.getProperties()) {
            var value = state.getValue(property);
            if (value instanceof Direction direction) {
                result = rotatedValue(result, property, rotation.rotate(direction));
            } else if (value instanceof Direction.Axis axis) {
                result = rotatedValue(result, property, rotateAxis(rotation, axis));
            }
            if (result == null) {
                return null;
            }
        }
        return result;
    }

    static Direction.Axis rotateAxis(OctahedralGroup rotation, Direction.Axis axis) {
        return rotation.rotate(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE)).getAxis();
    }

    @Nullable
    private static <T extends Comparable<T>> BlockState rotatedValue(BlockState state, Property<T> property, Object value) {
        return property.getPossibleValues().stream().filter(value::equals).findFirst()
                .map(allowed -> state.setValue(property, allowed)).orElse(null);
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram." + key, args);
    }
}
