package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipSolarPanel.Exposure;
import io.github.jxt159753.blockspaceprogram.assembly.SolarPanelDeployment.Status;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Persistent targets and breakage with one transient deployment timeline per wing. */
final class ShipSolarPanels {
    private final List<ShipSolarPanel> mounts;
    private final int[] offsets;
    private final Exposure[] exposure;
    private final double[] progress;
    private final BitSet deployed = new BitSet();
    private final BitSet broken = new BitSet();

    ShipSolarPanels(ShipDesign design, Map<BlockPos, Cell> cells) {
        mounts = ShipSolarPanel.mounts(design);
        offsets = new int[design.nodes().size() + 1];
        for (int node = 0; node < design.nodes().size(); node++) {
            offsets[node + 1] = offsets[node] + design.nodes().get(node).solarPanels().size();
        }
        exposure = new Exposure[mounts.size()];
        progress = new double[mounts.size()];
        if (!mounts.isEmpty()) {
            var grid = ShipSolarPanel.depth(design, cells);
            for (var panel : mounts) {
                exposure[panel.index()] = panel.exposure(grid);
            }
        }
    }

    void restore(BitSet savedDeployed, BitSet savedBroken) {
        broken.or(savedBroken.get(0, mounts.size()));
        for (var panel : mounts) {
            if (!broken.get(panel.index()) && savedDeployed.get(panel.node())) {
                deployed.set(panel.node());
                progress[panel.index()] = 1;
            }
        }
    }

    void copyNode(ShipSolarPanels source, int from, int to) {
        int start = offsets[to];
        int count = offsets[to + 1] - start;
        int sourceStart = source.offsets[from];
        deployed.set(to, source.deployed.get(from));
        System.arraycopy(source.progress, sourceStart, progress, start, count);
        for (int i = 0; i < count; i++) {
            broken.set(start + i, source.broken.get(sourceStart + i));
        }
    }

    BitSet deployed() {
        return deployed;
    }

    BitSet broken() {
        return broken;
    }

    boolean deploying(BitSet damage) {
        return mounts.stream().anyMatch(panel -> working(panel, damage) && deployed.get(panel.node()));
    }

    boolean request(boolean deploy, BitSet damage, Consumer<ShipSolarPanel> sound) {
        var targets = new BitSet();
        for (var panel : mounts) {
            if (working(panel, damage)) {
                targets.set(panel.node());
                if (deployed.get(panel.node()) != deploy) {
                    sound.accept(panel);
                }
            }
        }
        if (deploy) {
            deployed.or(targets);
        } else {
            deployed.andNot(targets);
        }
        return !targets.isEmpty();
    }

    boolean step(double seconds, float pressure, BitSet damage, Consumer<ShipSolarPanel> onBreak) {
        boolean changed = false;
        for (var panel : mounts) {
            if (!working(panel, damage)) {
                continue;
            }
            int index = panel.index();
            boolean target = deployed.get(panel.node());
            if ((target || progress[index] > 0) && pressure > panel.performance().maxDynamicPressure()) {
                broken.set(index);
                progress[index] = 0;
                onBreak.accept(panel);
                changed = true;
                if (broken.nextClearBit(offsets[panel.node()]) >= offsets[panel.node() + 1]) {
                    deployed.clear(panel.node());
                }
            } else {
                progress[index] = SolarPanelDeployment.progress(progress[index], target, seconds, panel.performance().deployTime());
            }
        }
        return changed;
    }

    Status status(BitSet damage) {
        boolean extended = false;
        for (var panel : mounts) {
            if (working(panel, damage)) {
                boolean target = deployed.get(panel.node());
                if (progress[panel.index()] != (target ? 1 : 0)) {
                    return Status.MOVING;
                }
                extended |= target;
            }
        }
        return extended ? Status.DEPLOYED : Status.RETRACTED;
    }

    boolean producing(BitSet damage) {
        for (var panel : mounts) {
            if (producing(panel, damage)) {
                return true;
            }
        }
        return false;
    }

    double power(@Nullable Vec3 sun, Quaterniondc orientation, BitSet damage) {
        if (sun == null) {
            return 0;
        }
        var local = orientation.transformInverse(new Vector3d(sun.x, sun.y, sun.z));
        double power = 0;
        for (var panel : mounts) {
            if (producing(panel, damage)) {
                var side = exposure[panel.index()];
                double dot = normalComponent(panel, local);
                power += panel.performance().power() * (dot < 0 ? -dot * side.negative() : dot * side.positive());
            }
        }
        return power;
    }

    double averagePower(double from, double to, DoubleFunction<Vec3> sunlight, Quaterniondc orientation, BitSet damage) {
        if (!producing(damage)) {
            return 0;
        }
        var faces = new double[6];
        for (var panel : mounts) {
            if (producing(panel, damage)) {
                exposure[panel.index()].addPower(panel, faces);
            }
        }
        var local = new Vector3d();
        return SolarPanelDeployment.averagePower(from, to, seconds -> directionalPower(faces, sunlight.apply(seconds), orientation, local));
    }

    private static double directionalPower(double[] faces, @Nullable Vec3 sun, Quaterniondc orientation, Vector3d local) {
        if (sun == null) {
            return 0;
        }
        orientation.transformInverse(local.set(sun.x, sun.y, sun.z));
        return axisPower(faces, 0, local.x) + axisPower(faces, 1, local.y) + axisPower(faces, 2, local.z);
    }

    private static double axisPower(double[] faces, int axis, double component) {
        return Math.abs(component) * faces[AeroProjection.Side.of(axis, component).ordinal()];
    }

    private boolean working(ShipSolarPanel panel, BitSet damage) {
        return !damage.get(panel.node()) && !broken.get(panel.index());
    }

    private boolean producing(ShipSolarPanel panel, BitSet damage) {
        return deployed.get(panel.node()) && progress[panel.index()] == 1 && working(panel, damage);
    }

    private static double normalComponent(ShipSolarPanel panel, Vector3dc sun) {
        var normal = panel.normal();
        return sun.get(normal.getAxis().ordinal()) * normal.getAxisDirection().getStep();
    }
}
