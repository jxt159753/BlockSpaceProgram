package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.BitSet;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

final class ShipControlReference {
    static final int PILOT_SEAT = -1;

    private ShipControlReference() {}

    static boolean isCandidate(@Nullable ShipDesign design, BitSet damage, int node) {
        return design != null && node >= 0 && node < design.nodes().size()
                && !damage.get(node) && design.nodes().get(node).isCommandNode();
    }

    static Quaterniond rotation(ShipDesign design, int reference, @Nullable ShipSeat pilotSeat) {
        if (reference == PILOT_SEAT || pilotSeat != null && pilotSeat.node() == reference) {
            return pilotSeat == null ? new Quaterniond() : pilotSeat.rotationInShip(design);
        }
        var node = design.nodes().get(reference);
        return ShipSeat.count(node) == 0 ? ShipSeat.rotationInShip(node.pose().rotation(), null)
                : new ShipSeat(reference, 0).rotationInShip(design);
    }

    static int remap(int reference, int[] indices) {
        return reference == PILOT_SEAT ? PILOT_SEAT : indices[reference];
    }

    static int merge(int primary, int incoming, int offset) {
        if (primary != PILOT_SEAT || incoming == PILOT_SEAT) {
            return primary;
        }
        return incoming + offset;
    }
}
