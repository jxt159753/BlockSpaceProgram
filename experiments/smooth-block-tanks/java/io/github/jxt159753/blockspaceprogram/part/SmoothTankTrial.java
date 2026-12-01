package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Transition;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public final class SmoothTankTrial {
    public static final boolean STATE_HIDING = System.getProperty("bsp.smoothTanks.visibility", "context").equals("state");
    public static final Transition TRANSITION = Transition.valueOf(
            System.getProperty("bsp.smoothTanks.transition", "taper").toUpperCase(Locale.ROOT));

    private SmoothTankTrial() {}

    public static boolean marked(BlockState state) {
        return state.hasProperty(FuelTankBlock.SMOOTH_SHAPE) && state.getValue(FuelTankBlock.SMOOTH_SHAPE) == Shape.SMOOTH;
    }

    public static Cell cell(BlockPos pos) {
        return new Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    public static int paint(BlockState state) {
        return state.getValue(FuelTankBlock.COLOR).getTextureDiffuseColor();
    }

    public static Set<BlockPos> covered(List<Shell> shells) {
        var covered = new HashSet<BlockPos>();
        for (var shell : shells) {
            for (var layer : shell.layers()) {
                for (int x = layer.minX(); x < layer.minX() + layer.size(); x++) {
                    for (int z = layer.minZ(); z < layer.minZ() + layer.size(); z++) {
                        covered.add(new BlockPos(x, layer.y(), z));
                    }
                }
            }
        }
        return Set.copyOf(covered);
    }
}
