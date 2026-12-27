package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.facility.Facility;
import io.github.jxt159753.blockspaceprogram.facility.FacilityLimit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

final class ShipFacilityLimits {
    private ShipFacilityLimits() {}

    static FacilityLimit parts(ServerPlayer player) {
        return BlockSpaceProgram.facilities().limit(player, Facility.ASSEMBLY_TABLE);
    }

    static FacilityLimit hullBlocks(ServerPlayer player) {
        return BlockSpaceProgram.facilities().assemblyTableHullBlockLimit(player);
    }

    static FacilityLimit mass(ServerPlayer player) {
        return BlockSpaceProgram.facilities().limit(player, Facility.LAUNCH_PAD);
    }

    @Nullable
    static Component checkParts(FacilityLimit limit, ShipDesign design) {
        return Facility.ASSEMBLY_TABLE.rejection(limit, design.partCount());
    }

    @Nullable
    static Component checkHullBlocks(ServerPlayer player, ShipDesign design) {
        return checkHullBlocks(hullBlocks(player), design);
    }

    @Nullable
    static Component checkHullBlocks(FacilityLimit limit, ShipDesign design) {
        int count = design.hullBlockCount();
        return limit.exceededBy(count)
                ? Component.translatable("assembly.blockspaceprogram.hull_blocks_exceeded", count, (int) limit.maximum())
                : null;
    }

    @Nullable
    static Component checkLaunch(ServerPlayer player, ShipDesign design) {
        var rejection = checkParts(parts(player), design);
        if (rejection != null) {
            return rejection;
        }
        rejection = checkHullBlocks(player, design);
        if (rejection != null) {
            return rejection;
        }
        var jointProblem = ShipJoints.check(design, ShipJoints.configuredLimit());
        if (jointProblem != null) {
            return jointProblem.message();
        }
        var limit = mass(player);
        return limit.maximum() == 0 ? null : Facility.LAUNCH_PAD.rejection(limit, design.fullMass());
    }
}
