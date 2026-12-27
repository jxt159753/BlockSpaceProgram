package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Problem;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Tank;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Adapts hull block states to the shared smooth tank geometry. */
public final class SmoothTankHulls {
    private SmoothTankHulls() {}

    public static Layout layout(ShipDesign design) {
        var shells = new ArrayList<HullShell>();
        var covered = new HashSet<BlockPos>();
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (node.hull() == null) {
                continue;
            }
            for (var shell : nodeShells(node)) {
                shells.add(new HullShell(index, shell));
                forEachCovered(shell, covered::add);
            }
        }
        return new Layout(List.copyOf(shells), Set.copyOf(covered));
    }

    static List<Shell> nodeShells(ShipDesign.Node node) {
        var origin = node.hullOrigin();
        return find(visitor -> node.hull().forEachBlock((pos, state) -> visitor.accept(origin.offset(pos), state))).shells();
    }

    static Map<BlockPos, SolidBlock> plotBlocks(ShipDesign design, Map<BlockPos, SolidBlock> hull) {
        var covered = layout(design).covered();
        if (covered.isEmpty() && hull.values().stream().noneMatch(block -> ShellMarkerBlock.isMarker(block.state()))) {
            return hull;
        }
        var blocks = new LinkedHashMap<>(hull);
        covered.forEach(pos -> blocks.computeIfPresent(pos,
                (cell, block) -> new SolidBlock(block.state().setValue(ConnectedHullBlock.SMOOTH_SHAPE, Shape.HIDDEN), block.mass())));
        blocks.replaceAll((pos, block) -> ShellMarkerBlock.isVisible(block.state())
                ? new SolidBlock(block.state().setValue(ShellMarkerBlock.HIDDEN, true), block.mass()) : block);
        return blocks;
    }

    public static Inspection inspect(Level level, BlockPos start) {
        var wrapping = WorldWrapping.in(level);
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var error = HullAssembly.collect(level, start, structure, wrapping);
        var cells = new HashSet<BlockPos>();
        structure.keySet().forEach(pos -> cells.add(wrapping.fold(pos)));
        var problems = new HashMap<BlockPos, Problem>();
        if (error == null) {
            for (var region : HullAssembly.split(structure).regions()) {
                find(region::forEach).problems().forEach((cell, problem) ->
                        problems.put(wrapping.fold(new BlockPos(cell.x(), cell.y(), cell.z())), problem));
            }
        }
        return new Inspection(Set.copyOf(cells), Map.copyOf(problems), error);
    }

    public static boolean isHullBlock(Level level, BlockPos pos, BlockState state) {
        return !HullAssembly.isBoundary(state) && HullBlock.canCapture(level, pos, state);
    }

    public static List<Shell> worldShells(Map<BlockPos, BlockState> structure) {
        // Include both sides of each marked face. The partition expands the cut across the rest of the hull.
        var shells = new ArrayList<Shell>();
        for (var region : HullAssembly.smoothTankRegions(structure)) {
            shells.addAll(find(region::forEach).shells());
        }
        return shells;
    }

    public static void forEachCovered(Shell shell, Consumer<BlockPos> consumer) {
        for (var layer : shell.layers()) {
            for (int z = layer.minZ(); z < layer.minZ() + layer.size(); z++) {
                for (int x = layer.minX(); x < layer.minX() + layer.size(); x++) {
                    consumer.accept(new BlockPos(x, layer.y(), z));
                }
            }
        }
    }

    private static SmoothTankLayout.Result find(Consumer<BiConsumer<BlockPos, BlockState>> blocks) {
        var tanks = new HashMap<Cell, Tank>();
        blocks.accept((pos, state) -> {
            if (FuelTankBlock.isSmooth(FuelTankBlock.visibleState(state))) {
                var cell = new Cell(pos.getX(), pos.getY(), pos.getZ());
                var cut = PartConnectorBlock.separationNormal(state);
                tanks.put(cell, new Tank(state.getValue(FuelTankBlock.COLOR).getTextureDiffuseColor(),
                        FuelTankBlock.isVertical(state), cut == Direction.DOWN, cut == Direction.UP));
            }
        });
        return SmoothTankLayout.find(tanks);
    }

    public record HullShell(int node, Shell shell) {}

    public record Layout(List<HullShell> shells, Set<BlockPos> covered) {}

    public record Inspection(Set<BlockPos> cells, Map<BlockPos, Problem> problems, @Nullable Component error) {}
}
