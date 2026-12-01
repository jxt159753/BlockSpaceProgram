package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

record ShipSeat(int node, int slot) {
    // The first seat retains its saved node index. Additional seats use the upper bits of the same ID.
    private static final int NODE_BITS = 9; // Fits ShipDesign.MAX_MERGED_NODES.
    private static final int NODE_MASK = (1 << NODE_BITS) - 1;

    static ShipSeat fromId(int id) {
        return new ShipSeat(id & NODE_MASK, id >>> NODE_BITS);
    }

    int id() {
        return slot << NODE_BITS | node;
    }

    ShipSeat atNode(int index) {
        return new ShipSeat(index, slot);
    }

    static int count(ShipDesign.Node node) {
        if (node.hull() != null) {
            return node.hull().commandSeats().size();
        }
        return node.isCommandPod() ? 1 : 0;
    }

    boolean existsIn(ShipDesign design) {
        return node < design.nodes().size() && slot < count(design.nodes().get(node));
    }

    @Nullable BlockPos hullBlock(ShipDesign design) {
        var part = design.nodes().get(node);
        return part.hull() == null ? null : part.hullOrigin().offset(part.hull().commandSeats().get(slot).pos());
    }

    @Nullable Direction forward(ShipDesign design) {
        var part = design.nodes().get(node);
        var seat = part.hull() == null ? bakedSeat(part) : part.hull().commandSeats().get(slot);
        if (seat == null) {
            return null;
        }
        var state = seat.state();
        var facing = state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                .or(() -> state.getOptionalValue(BlockStateProperties.FACING)).orElse(null);
        if (facing == null || !facing.getAxis().isHorizontal()) {
            return null;
        }
        var forward = part.pose().rotation().rotate(facing);
        return forward.getAxis().isHorizontal() ? forward : null;
    }

    @Nullable static StructureBlock bakedSeat(ShipDesign.Node node) {
        return node.part().blocks().stream().filter(block -> block.state().is(PartType.COMMAND_SEATS))
                .findFirst().orElse(null);
    }

    @Nullable static ShipSeat atHullBlock(ShipDesign design, BlockPos block) {
        var nodes = design.nodes();
        for (int index = 0; index < nodes.size(); index++) {
            var node = nodes.get(index);
            if (node.hull() != null) {
                var seats = node.hull().commandSeats();
                var local = block.subtract(node.hullOrigin());
                for (int slot = 0; slot < seats.size(); slot++) {
                    if (seats.get(slot).pos().equals(local)) {
                        return new ShipSeat(index, slot);
                    }
                }
            }
        }
        return null;
    }
}
