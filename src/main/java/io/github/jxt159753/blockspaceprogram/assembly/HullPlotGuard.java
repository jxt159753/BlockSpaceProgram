package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Registered only by the optional physics backend. Plot writes by ShipCollisionBody go directly to the chunk. */
public final class HullPlotGuard {
    private static BiPredicate<ServerLevel, BlockPos> contains;

    private HullPlotGuard() {}

    static void watch(BiPredicate<ServerLevel, BlockPos> lookup) {
        contains = lookup;
    }

    public static boolean locked(Level level, BlockPos pos) {
        return contains != null && level instanceof ServerLevel server && contains.test(server, pos);
    }

    public static boolean blocks(Level level, BlockPos pos, BlockState next) {
        if (!locked(level, pos)) return false;
        var old = level.getBlockState(pos);
        if (old == next) return false;
        if (!HullAssembly.isInteractive(old) || !next.is(old.getBlock()) || !next.getFluidState().isEmpty()) return true;
        // A hatch may open or close, but cannot be repurposed or reoriented during flight.
        return DockingInterfaceBlock.isHatch(old) && (!DockingInterfaceBlock.isHatch(next)
                || old.setValue(DockingInterfaceBlock.MODE, next.getValue(DockingInterfaceBlock.MODE)) != next);
    }
}
