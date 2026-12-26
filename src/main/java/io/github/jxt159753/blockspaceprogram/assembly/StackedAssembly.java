package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Grid;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Rebuilds a recovered stage and a blueprint in a common, world-aligned frame without touching the world. */
final class StackedAssembly {
    private final Grid lower;
    private final Grid upper;
    private final PartPose lowerFrame;
    private final PartPose upperFrame;
    private final int plane;

    StackedAssembly(ShipDesign recovered, OctahedralGroup rotation, ShipDesign blueprint) {
        lower = new Grid(recovered);
        upper = new Grid(blueprint);
        lowerFrame = new PartPose(BlockPos.ZERO, rotation);
        var top = edge(lower, lowerFrame, true);
        var bottom = edge(upper, PartPose.ROOT, false);
        plane = top.y + 1;
        upperFrame = new PartPose(top.offset(bottom).multiply(4), OctahedralGroup.IDENTITY);
    }

    int plane() {
        return plane;
    }

    BlockPos offset() {
        return BlockPos.containing(upperFrame.position());
    }

    Stream<BlockPos> recoveredCells() {
        return Stream.concat(lower.blocks().keySet().stream(), lower.insertionCollisionCells().stream())
                .map(pos -> BlueprintInsertion.cell(lowerFrame, pos));
    }

    private static Layer edge(Grid grid, PartPose frame, boolean top) {
        var layer = new Layer(top);
        grid.blocks().keySet().forEach(pos -> layer.accept(BlueprintInsertion.cell(frame, pos)));
        grid.insertionCollisionCells().forEach(pos -> layer.accept(BlueprintInsertion.cell(frame, pos)));
        return layer;
    }

    private static final class Layer {
        final boolean top;
        int y;
        int minX, maxX, minZ, maxZ;

        Layer(boolean top) {
            this.top = top;
            y = top ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        }

        void accept(BlockPos cell) {
            if (top ? cell.getY() > y : cell.getY() < y) {
                y = cell.getY();
                minX = maxX = cell.getX();
                minZ = maxZ = cell.getZ();
            } else if (cell.getY() == y) {
                minX = Math.min(minX, cell.getX());
                maxX = Math.max(maxX, cell.getX());
                minZ = Math.min(minZ, cell.getZ());
                maxZ = Math.max(maxZ, cell.getZ());
            }
        }

        BlockPos offset(Layer bottom) {
            return new BlockPos(Math.floorDiv(minX + maxX - bottom.minX - bottom.maxX, 2), y + 1 - bottom.y,
                    Math.floorDiv(minZ + maxZ - bottom.minZ - bottom.maxZ, 2));
        }
    }

    HullAssembly.Inspection inspect(Map<BlockPos, Axis> seams, int limit) {
        if (lower.blocks().size() + upper.blocks().size() > limit) {
            return new HullAssembly.Inspection(null, ShipDisassembly.message("hull_too_large", limit));
        }
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var palette = new HashMap<BlockState, BlockState>();
        lower.blocks().forEach((cell, state) -> blocks.put(BlueprintInsertion.cell(lowerFrame, cell),
                palette.computeIfAbsent(state, material -> ShipDisassembly.rotate(material, lowerFrame.rotation()))));
        upper.blocks().forEach((cell, state) -> blocks.put(cell.offset(offset()), state));
        if (blocks.containsValue(null) || !hasSeparator(blocks)) return missingSeparator();

        var parts = AssemblyHullEditor.stackParts(lower, lowerFrame, upper, upperFrame, blocks);
        if (parts.design().partCount() != lower.design().partCount() + upper.design().partCount()) {
            return new HullAssembly.Inspection(null, ShipDisassembly.message("world_group"));
        }
        // Prefer an upper-stage command node so default staging fires the recovered booster first.
        var selection = upper.design().hasCommandNode() ? command(upper, upperFrame) : command(lower, lowerFrame);
        var layout = AssemblyHullEditor.buildLayout(blocks, selection, parts, seams, true, false);
        if (layout.error() != null) return new HullAssembly.Inspection(null, layout.error());
        var design = restoreRecovery(layout.design());
        boolean joined = false;
        for (var node : design.nodes()) {
            if (node.shell() == null && node.bounds().minY < plane && node.bounds().maxY > plane) {
                return missingSeparator();
            }
        }
        for (var link : design.links()) {
            var a = design.nodes().get(link.first().node());
            var b = design.nodes().get(link.second().node());
            if (a.shell() == null && b.shell() == null && (a.bounds().minY < plane) != (b.bounds().minY < plane)) {
                if (!link.separable()) return missingSeparator();
                joined = true;
            }
        }
        if (!joined) return missingSeparator();
        return new HullAssembly.Inspection(new HullAssembly.Snapshot(design, blocks, Map.of(), List.of(), parts.design().nodes(),
                layout.partition().bypass(), layout.seams(), layout.interstages(), layout.diagnostics()), null);
    }

    private boolean hasSeparator(Map<BlockPos, BlockState> blocks) {
        for (var entry : blocks.entrySet()) {
            var pos = entry.getKey();
            if (pos.getY() == plane - 1 && ShipPlacement.markedHullFace(entry.getValue(), Direction.UP)
                    && upper.occupied(pos.above().subtract(offset()))) return true;
            if (pos.getY() == plane && ShipPlacement.markedHullFace(entry.getValue(), Direction.DOWN)
                    && lower.occupied(BlockPos.containing(lowerFrame.localPoint(Vec3.atCenterOf(pos.below()))))) return true;
        }
        return false;
    }

    private static HullAssembly.Inspection missingSeparator() {
        return new HullAssembly.Inspection(null, Component.translatable("launch.blockspaceprogram.stack_separator"));
    }

    private static Vec3 command(Grid grid, PartPose frame) {
        for (var node : grid.design().nodes()) {
            if (!node.isCommandNode()) continue;
            if (node.hull() == null) return frame.point(node.bounds().getCenter());
            var cell = node.commandCell();
            if (cell != null) return frame.point(Vec3.atCenterOf(cell));
        }
        return frame.position();
    }

    // The hull builder creates fresh nodes. Match the actual control block even
    // when the recovered stage was rotated or the new command node is above it.
    private ShipDesign restoreRecovery(ShipDesign design) {
        var nodes = new ArrayList<>(design.nodes());
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.get(i);
            var cell = node.commandCell();
            if (cell == null) continue;
            boolean above = cell.getY() >= plane;
            var grid = above ? upper : lower;
            var frame = above ? upperFrame : lowerFrame;
            int source = grid.owner(BlockPos.containing(frame.localPoint(Vec3.atCenterOf(cell))));
            if (source >= 0) nodes.set(i, node.withRecovery(grid.design().nodes().get(source).recovery()));
        }
        return RecoveryPlan.fit(new ShipDesign(nodes, design.links(), design.stageCount()));
    }

    /** Map by physical cells and part poses, never by the new node order or a shared pool. */
    ShipPropellantData propellant(ShipDesign result, ShipPropellantData remaining, boolean supplyFuel, boolean supplyPower) {
        int sources = lower.design().nodes().size();
        int targets = result.nodes().size();
        var fuel = new double[targets];
        var electric = new double[targets];
        var fuelWeights = new double[sources][targets];
        var powerWeights = new double[sources][targets];
        for (int index = 0; index < targets; index++) {
            int target = index;
            var node = result.nodes().get(index);
            if (node.bounds().minY >= plane) {
                fuel[index] = supplyFuel ? 0 : StagePerformance.fuelCapacity(node);
                electric[index] = supplyPower ? 0 : StagePerformance.electricCapacity(node);
            } else if (node.hull() != null) {
                node.hull().forEach((pos, material) -> {
                    var center = Vec3.atCenterOf(node.hullOrigin().offset(pos));
                    int source = lower.owner(BlockPos.containing(lowerFrame.localPoint(center)));
                    if (source >= 0) {
                        fuelWeights[source][target] += material.fuelCapacity();
                        powerWeights[source][target] += BlockPartProperties.get(material.state()).electricCapacity();
                    }
                });
            } else if (node.part() != null) {
                for (int source = 0; source < sources; source++) {
                    var old = lower.design().nodes().get(source);
                    if (node.part().equals(old.part()) && node.pose().equals(old.pose().in(lowerFrame))) {
                        fuelWeights[source][target] = powerWeights[source][target] = 1;
                        break;
                    }
                }
            }
        }
        distribute(fuel, remaining.fuel(), fuelWeights);
        distribute(electric, remaining.electric(), powerWeights);
        return new ShipPropellantData(ShipPropellantData.encode(fuel), ShipPropellantData.encode(electric));
    }

    static void distribute(double[] amounts, ListTag saved, double[][] weights) {
        for (int source = 0; source < weights.length; source++) {
            double total = 0;
            for (double weight : weights[source]) total += weight;
            if (total > 0) {
                for (int node = 0; node < amounts.length; node++) {
                    amounts[node] += saved.getDouble(source) * (weights[source][node] / total);
                }
            }
        }
    }
}
