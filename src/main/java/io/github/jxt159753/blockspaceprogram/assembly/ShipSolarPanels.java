package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.SolarPanelDeployment.Status;
import java.util.BitSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;

/** Persistent targets and breakage with one transient deployment timeline per wing. */
final class ShipSolarPanels {
    private static final int REFRESH_TICKS = 20;
    private final List<ShipSolarPanel> mounts;
    private final int[] offsets;
    private final double[] progress;
    private final BitSet deployed = new BitSet();
    private final BitSet broken = new BitSet();
    private final SolarPanelPower rated = new SolarPanelPower();
    private boolean powerChanged = true;
    private long refreshAt = Long.MIN_VALUE;
    private double generation;

    ShipSolarPanels(ShipDesign design) {
        mounts = ShipSolarPanel.mounts(design);
        offsets = new int[design.nodes().size() + 1];
        for (int node = 0; node < design.nodes().size(); node++) {
            offsets[node + 1] = offsets[node] + design.nodes().get(node).solarPanels().size();
        }
        progress = new double[mounts.size()];
    }

    void restore(BitSet savedDeployed, BitSet savedBroken) {
        invalidatePower();
        broken.or(savedBroken.get(0, mounts.size()));
        for (var panel : mounts) {
            if (!broken.get(panel.index()) && savedDeployed.get(panel.node())) {
                deployed.set(panel.node());
                progress[panel.index()] = 1;
            }
        }
    }

    void editNode(ShipSolarPanels source, int node, int[] previous) {
        for (int i = 0; i < previous.length; i++) {
            if (previous[i] < 0) continue;
            int from = source.offsets[node] + previous[i];
            int to = offsets[node] + i;
            deployed.set(node, source.deployed.get(node));
            progress[to] = source.progress[from];
            broken.set(to, source.broken.get(from));
        }
    }

    void copyNode(ShipSolarPanels source, int from, int to) {
        invalidatePower();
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
                    if (progress[panel.index()] == 1) {
                        invalidatePower();
                    }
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
                invalidatePower();
                onBreak.accept(panel);
                changed = true;
                if (broken.nextClearBit(offsets[panel.node()]) >= offsets[panel.node() + 1]) {
                    deployed.clear(panel.node());
                }
            } else {
                double before = progress[index];
                progress[index] = SolarPanelDeployment.progress(before, target, seconds, panel.performance().deployTime());
                if (before < 1 && progress[index] == 1) {
                    invalidatePower();
                }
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

    void invalidatePower() {
        powerChanged = true;
    }

    boolean refreshDue(long tick) {
        return !mounts.isEmpty() && (powerChanged || tick >= refreshAt);
    }

    void refresh(long tick, Quaterniondc orientation, BitSet damage, Supplier<Vec3> sunlight) {
        if (powerChanged) {
            rated.clear();
            for (var panel : mounts) {
                if (producing(panel, damage)) {
                    rated.add(panel.normal().getAxis().ordinal(), panel.performance().power());
                }
            }
            powerChanged = false;
        }
        Vec3 sun = rated.total() > 0 ? sunlight.get() : null;
        generation = sun == null ? 0 : rated.fromSun(sun.x, sun.y, sun.z, orientation);
        refreshAt = tick + REFRESH_TICKS;
    }

    void refreshSegments(long tick, IntFunction<Quaterniondc> orientations, BitSet damage, Supplier<Vec3> sunlight) {
        Vec3 sun = sunlight.get();
        generation = 0;
        if (sun != null) {
            for (var panel : mounts) {
                if (!producing(panel, damage)) continue;
                var local = orientations.apply(panel.node()).transformInverse(new org.joml.Vector3d(sun.x, sun.y, sun.z));
                generation += panel.performance().power() * Math.abs(local.get(panel.normal().getAxis().ordinal()));
            }
        }
        powerChanged = false;
        refreshAt = tick + REFRESH_TICKS;
    }

    double generation() {
        return generation;
    }

    private boolean working(ShipSolarPanel panel, BitSet damage) {
        return !damage.get(panel.node()) && !broken.get(panel.index());
    }

    private boolean producing(ShipSolarPanel panel, BitSet damage) {
        return deployed.get(panel.node()) && progress[panel.index()] == 1 && working(panel, damage);
    }

}
