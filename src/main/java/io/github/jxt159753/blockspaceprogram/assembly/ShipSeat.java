package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.core.BlockPos;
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
        return part.hull() == null ? null : part.hullOrigin().offset(part.hull().commandSeats().get(slot));
    }

    @Nullable static ShipSeat atHullBlock(ShipDesign design, BlockPos block) {
        var nodes = design.nodes();
        for (int index = 0; index < nodes.size(); index++) {
            var node = nodes.get(index);
            if (node.hull() != null) {
                int slot = node.hull().commandSeats().indexOf(block.subtract(node.hullOrigin()));
                if (slot >= 0) {
                    return new ShipSeat(index, slot);
                }
            }
        }
        return null;
    }
}
