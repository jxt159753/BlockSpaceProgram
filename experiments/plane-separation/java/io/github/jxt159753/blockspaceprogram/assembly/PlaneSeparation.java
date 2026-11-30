package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.Partition;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.RegionPair;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PlaneSeparationBlocks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class PlaneSeparation {
    private static final Direction[] SIDES = Direction.values();

    private PlaneSeparation() {}

    @Nullable
    public static Direction separatorNormal(BlockState state) {
        var normal = PlaneSeparationBlocks.separatorNormal(state);
        return normal != null ? normal : PartConnectorBlock.separationNormal(state);
    }

    static Partition split(Map<BlockPos, BlockState> structure) {
        var shrouds = new ArrayList<BlockPos>();
        var faces = new LinkedHashSet<CutFace>();
        structure.forEach((pos, state) -> {
            if (PlaneSeparationBlocks.isShroud(state)) {
                shrouds.add(pos);
            } else {
                var normal = separatorNormal(state);
                if (normal != null && structural(structure.get(pos.relative(normal)))) {
                    faces.add(canonicalFace(pos, normal));
                }
            }
        });
        expandPlanes(structure, faces);

        var cutSides = new HashMap<BlockPos, Integer>();
        for (var face : faces) {
            cutSides.merge(face.block(), 1 << face.normal().ordinal(), (a, b) -> a | b);
            cutSides.merge(face.block().relative(face.normal()), 1 << face.normal().getOpposite().ordinal(), (a, b) -> a | b);
        }
        var owners = new HashMap<BlockPos, Integer>();
        var regions = floodRegions(structure, cutSides, owners);

        var cuts = new LinkedHashMap<RegionPair, Set<CutFace>>();
        BlockPos bypass = null;
        for (var face : faces) {
            var pair = pair(owners, face);
            if (pair.first() != pair.second()) {
                cuts.computeIfAbsent(pair, ignored -> new LinkedHashSet<>()).add(orientedFace(owners, pair, face));
            } else if (bypass == null) {
                bypass = face.block();
            }
        }
        // Shroud contacts may enlarge an existing cut between the same two regions.
        for (var pos : shrouds) {
            var state = structure.get(pos);
            for (var direction : SIDES) {
                if (!looseShroudContact(structure, pos, state, direction)) {
                    continue;
                }
                var face = new CutFace(pos, direction);
                var pair = pair(owners, face);
                var cut = cuts.get(pair);
                if (cut != null) {
                    cut.add(orientedFace(owners, pair, face));
                }
            }
        }
        if (bypass == null && !shrouds.isEmpty()) {
            var warnings = shroudBypasses(structure, shrouds, face -> cuts.containsKey(pair(owners, face)));
            if (!warnings.isEmpty()) {
                bypass = warnings.getFirst().block();
            }
        }
        return new Partition(regions, owners, cuts, bypass);
    }

    private static void expandPlanes(Map<BlockPos, BlockState> structure, Set<CutFace> faces) {
        var pending = new ArrayDeque<>(faces);
        while (!pending.isEmpty()) {
            var face = pending.remove();
            var normal = face.normal();
            for (var side : SIDES) {
                if (side.getAxis() == normal.getAxis()) {
                    continue;
                }
                var next = face.block().relative(side);
                if (structural(structure.get(next)) && structural(structure.get(next.relative(normal)))) {
                    var neighbor = new CutFace(next, normal);
                    if (faces.add(neighbor)) {
                        pending.add(neighbor);
                    }
                }
            }
        }
    }

    private static List<Map<BlockPos, BlockState>> floodRegions(Map<BlockPos, BlockState> structure,
            Map<BlockPos, Integer> cutSides, Map<BlockPos, Integer> owners) {
        var regions = new ArrayList<Map<BlockPos, BlockState>>();
        var pending = new ArrayDeque<BlockPos>();
        for (var start : structure.keySet()) {
            int index = regions.size();
            if (owners.putIfAbsent(start, index) != null) {
                continue;
            }
            var region = new HashMap<BlockPos, BlockState>();
            pending.add(start);
            while (!pending.isEmpty()) {
                var pos = pending.remove();
                var state = structure.get(pos);
                region.put(pos, state);
                int mask = cutSides.getOrDefault(pos, 0);
                for (var direction : SIDES) {
                    var adjacent = pos.relative(direction);
                    var next = structure.get(adjacent);
                    if (next != null && (mask & (1 << direction.ordinal())) == 0 && rigid(state, next, direction)
                            && owners.putIfAbsent(adjacent, index) == null) {
                        pending.add(adjacent);
                    }
                }
            }
            regions.add(region);
        }
        return regions;
    }

    private static boolean rigid(BlockState first, BlockState second, Direction direction) {
        var firstSupport = PlaneSeparationBlocks.shroudSupport(first);
        var secondSupport = PlaneSeparationBlocks.shroudSupport(second);
        if (firstSupport == null) {
            return secondSupport == null || secondSupport == direction.getOpposite();
        }
        return secondSupport != null || firstSupport == direction;
    }

    private static boolean structural(@Nullable BlockState state) {
        return state != null && !PlaneSeparationBlocks.isShroud(state);
    }

    private static boolean looseShroudContact(Map<BlockPos, BlockState> structure, BlockPos pos, BlockState state,
            Direction direction) {
        return direction != PlaneSeparationBlocks.shroudSupport(state) && structural(structure.get(pos.relative(direction)));
    }

    /** Inspect shroud warnings against the actual staged faces, including when previewing a saved layout. */
    public static List<CutFace> shroudBypasses(Map<BlockPos, BlockState> structure, Set<CutFace> savedCuts) {
        var shrouds = structure.entrySet().stream().filter(entry -> PlaneSeparationBlocks.isShroud(entry.getValue()))
                .map(Map.Entry::getKey).toList();
        return shroudBypasses(structure, shrouds, face -> savedCuts.contains(canonicalFace(face.block(), face.normal())));
    }

    private static List<CutFace> shroudBypasses(Map<BlockPos, BlockState> structure, List<BlockPos> shrouds,
            Predicate<CutFace> isStaged) {
        var warnings = new ArrayList<CutFace>();
        var seen = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        for (var start : shrouds) {
            if (!seen.add(start)) {
                continue;
            }
            boolean staged = false;
            CutFace contact = null;
            pending.add(start);
            while (!pending.isEmpty()) {
                var pos = pending.remove();
                var state = structure.get(pos);
                for (var side : SIDES) {
                    var adjacent = pos.relative(side);
                    var neighbor = structure.get(adjacent);
                    if (neighbor != null && PlaneSeparationBlocks.isShroud(neighbor) && seen.add(adjacent)) {
                        pending.add(adjacent);
                    } else if (looseShroudContact(structure, pos, state, side)) {
                        var face = new CutFace(pos, side);
                        staged |= isStaged.test(face);
                        if (contact == null) {
                            contact = face;
                        }
                    }
                }
            }
            if (!staged && contact != null) {
                warnings.add(contact);
            }
        }
        return warnings;
    }

    public static CutFace canonicalFace(BlockPos pos, Direction direction) {
        return direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? new CutFace(pos, direction)
                : new CutFace(pos.relative(direction), direction.getOpposite());
    }

    private static RegionPair pair(Map<BlockPos, Integer> owners, CutFace face) {
        int first = owners.get(face.block());
        int second = owners.get(face.block().relative(face.normal()));
        return new RegionPair(Math.min(first, second), Math.max(first, second));
    }

    private static CutFace orientedFace(Map<BlockPos, Integer> owners, RegionPair pair, CutFace face) {
        return owners.get(face.block()) == pair.first() ? face
                : new CutFace(face.block().relative(face.normal()), face.normal().getOpposite());
    }
}
