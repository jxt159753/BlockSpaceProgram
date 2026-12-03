package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

record ShipSeat(int node, int slot) {
    // The first seat retains its saved node index. Additional seats use the upper bits of the same ID.
    private static final int NODE_BITS = 9; // Fits ShipDesign.MAX_MERGED_NODES.
    private static final int NODE_MASK = (1 << NODE_BITS) - 1;
    private static final int VIRTUAL_SLOT = 1 << 20; // Outside the range of physical seat indices.

    static ShipSeat probeCore(int node) {
        return new ShipSeat(node, VIRTUAL_SLOT);
    }

    boolean isVirtual() {
        return slot == VIRTUAL_SLOT;
    }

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
        return node.part() != null && (node.hasType(PartType.COMMAND_POD) || bakedSeat(node) != null) ? 1 : 0;
    }

    boolean existsIn(ShipDesign design) {
        if (node >= design.nodes().size()) {
            return false;
        }
        var part = design.nodes().get(node);
        return isVirtual() ? part.probeCore() != null : slot < count(part);
    }

    @Nullable BlockPos hullBlock(ShipDesign design) {
        var part = design.nodes().get(node);
        return isVirtual() || part.hull() == null ? null : part.hullOrigin().offset(part.hull().commandSeats().get(slot).pos());
    }

    @Nullable Direction forward(ShipDesign design) {
        var part = design.nodes().get(node);
        var facing = localFacing(part);
        if (facing == null || !facing.getAxis().isHorizontal()) {
            return null;
        }
        var forward = part.pose().rotation().rotate(facing);
        return forward.getAxis().isHorizontal() ? forward : null;
    }

    Quaterniond rotationInShip(ShipDesign design) {
        var part = design.nodes().get(node);
        return rotationInShip(part.pose().rotation(), localFacing(part));
    }

    static Quaterniond rotationInShip(OctahedralGroup nodeRotation, @Nullable Direction facing) {
        var rotation = new Quaterniond(PartPose.orientation(nodeRotation)).normalize();
        if (facing == null || !facing.getAxis().isHorizontal()) {
            return rotation;
        }
        // Apply the seat's yaw in the node's axes. North (-Z) is the neutral seat facing.
        return rotation.rotateY(Math.toRadians(Direction.NORTH.toYRot() - facing.toYRot()));
    }

    @Nullable private Direction localFacing(ShipDesign.Node part) {
        var seat = isVirtual() ? part.probeCore() : part.hull() == null ? bakedSeat(part) : part.hull().commandSeats().get(slot);
        if (seat == null) {
            return null;
        }
        var state = seat.state();
        return state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                .or(() -> state.getOptionalValue(BlockStateProperties.FACING)).orElse(null);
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
