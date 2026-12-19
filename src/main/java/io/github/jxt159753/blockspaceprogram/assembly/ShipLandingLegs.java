package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.LandingLegStatus;
import java.util.Arrays;
import java.util.BitSet;

/** Node-indexed deployment targets and the live progress of each leg in that node. */
final class ShipLandingLegs {
    private final BitSet nodes;
    private final BitSet retracted;
    private final double[][] progress;

    ShipLandingLegs(ShipDesign design, BitSet retracted) {
        nodes = nodes(design);
        this.retracted = (BitSet) retracted.clone();
        this.retracted.and(nodes);
        progress = new double[design.nodes().size()][];
        for (int node = nodes.nextSetBit(0); node >= 0; node = nodes.nextSetBit(node + 1)) {
            progress[node] = new double[design.nodes().get(node).landingLegs().size()];
            if (!this.retracted.get(node)) {
                Arrays.fill(progress[node], 1);
            }
        }
    }

    static BitSet nodes(ShipDesign design) {
        var nodes = new BitSet();
        for (int i = 0; i < design.nodes().size(); i++) {
            if (!design.nodes().get(i).landingLegs().isEmpty()) {
                nodes.set(i);
            }
        }
        return nodes;
    }

    boolean hasWorkingLegs(BitSet damaged) {
        return ShipNodeBits.workingCount(nodes, damaged) != 0;
    }

    boolean deploying(BitSet damaged) {
        return anyDeployed(nodes, retracted, damaged);
    }

    void request(boolean deployed, BitSet damaged) {
        for (int node = nodes.nextSetBit(0); node >= 0; node = nodes.nextSetBit(node + 1)) {
            if (!damaged.get(node)) {
                retracted.set(node, !deployed);
            }
        }
    }

    void startDeployed() {
        retracted.clear();
        for (int node = nodes.nextSetBit(0); node >= 0; node = nodes.nextSetBit(node + 1)) {
            Arrays.fill(progress[node], 1);
        }
    }

    /** Callers inspect these target bits or take a snapshot before retaining them. */
    BitSet retracted() {
        return retracted;
    }

    double progress(ShipLandingLeg leg) {
        return progress[leg.node()][leg.index()];
    }

    double advance(ShipLandingLeg leg, double seconds) {
        var node = progress[leg.node()];
        int index = leg.index();
        node[index] = LandingLegDeployment.advance(node[index], !retracted.get(leg.node()), seconds, leg.deployTime());
        return node[index];
    }

    void editNode(ShipLandingLegs source, int node, int[] previous) {
        for (int i = 0; i < previous.length; i++) {
            if (previous[i] >= 0) progress[node][i] = source.progress[node][previous[i]];
        }
    }

    void copyProgress(ShipLandingLegs source, int from, int to) {
        if (progress[to] != null) {
            System.arraycopy(source.progress[from], 0, progress[to], 0, progress[to].length);
        }
    }

    LandingLegStatus status(BitSet damaged) {
        boolean deployed = false;
        for (int node = nodes.nextSetBit(0); node >= 0; node = nodes.nextSetBit(node + 1)) {
            if (!damaged.get(node)) {
                boolean target = !retracted.get(node);
                for (double leg : progress[node]) {
                    if (leg != (target ? 1 : 0)) {
                        return LandingLegStatus.MOVING;
                    }
                }
                deployed |= target;
            }
        }
        return deployed ? LandingLegStatus.DEPLOYED : LandingLegStatus.RETRACTED;
    }

    static LandingLegStatus savedStatus(ShipDesign design, BitSet retracted, BitSet damaged) {
        return anyDeployed(nodes(design), retracted, damaged) ? LandingLegStatus.DEPLOYED : LandingLegStatus.RETRACTED;
    }

    private static boolean anyDeployed(BitSet nodes, BitSet retracted, BitSet damaged) {
        for (int node = nodes.nextSetBit(0); node >= 0; node = nodes.nextSetBit(node + 1)) {
            if (!retracted.get(node) && !damaged.get(node)) {
                return true;
            }
        }
        return false;
    }
}
