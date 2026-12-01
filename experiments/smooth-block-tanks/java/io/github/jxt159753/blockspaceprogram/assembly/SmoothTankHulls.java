package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankTrial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

public final class SmoothTankHulls {
    private SmoothTankHulls() {}

    public record HullShell(int node, Shell shell) {}

    public static List<HullShell> shells(ShipDesign design) {
        var shells = new ArrayList<HullShell>();
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            if (node.hull() == null) {
                continue;
            }
            var marked = new HashMap<Cell, Integer>();
            var origin = BlockPos.containing(node.pose().position());
            node.hull().forEachBlock((pos, state) -> {
                if (SmoothTankTrial.marked(state)) {
                    marked.put(SmoothTankTrial.cell(origin.offset(pos)), SmoothTankTrial.paint(state));
                }
            });
            for (var shell : SmoothTankLayout.find(marked)) {
                shells.add(new HullShell(i, shell));
            }
        }
        return List.copyOf(shells);
    }

    static Map<BlockPos, SolidBlock> plotBlocks(ShipDesign design, Map<BlockPos, SolidBlock> hull) {
        var covered = SmoothTankTrial.covered(shells(design).stream().map(HullShell::shell).toList());
        var blocks = new HashMap<>(hull);
        hull.forEach((pos, block) -> {
            if (SmoothTankTrial.marked(block.state())) {
                Shape shape = !covered.contains(pos) ? Shape.ROUNDED
                        : SmoothTankTrial.STATE_HIDING ? Shape.HIDDEN : Shape.SMOOTH;
                blocks.put(pos, new SolidBlock(block.state().setValue(FuelTankBlock.SMOOTH_SHAPE, shape), block.mass()));
            }
        });
        return blocks;
    }
}
