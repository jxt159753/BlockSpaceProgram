package io.github.jxt159753.blockspaceprogram.experiment.fueltank;

import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class FuelTankSable {
    private FuelTankSable() {}

    static boolean inSubLevel(ServerLevel level, BlockPos pos) {
        return Sable.HELPER.getContaining(level, pos) != null;
    }
}
