package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public final class HullFairings {
    private HullFairings() {}

    /** A world marker retains the inputs of its last profile, independently of the rest of the hull. */
    public static final class WorldFit {
        final @Nullable EnvelopeFairings.Input input;
        final @Nullable AssemblyDiagnostic diagnostic;
        private final @Nullable RevolvedShell shell;

        WorldFit(@Nullable EnvelopeFairings.Input input, @Nullable RevolvedShell shell, @Nullable AssemblyDiagnostic diagnostic) {
            this.input = input;
            this.shell = shell;
            this.diagnostic = diagnostic;
        }

        public @Nullable RevolvedShell shell() {
            return shell;
        }

        public @Nullable Component error() {
            return diagnostic == null ? null : diagnostic.message();
        }
    }

    static Axis seam(Direction axis, @Nullable Axis requested) {
        if (requested != null && requested != axis.getAxis()) {
            return requested;
        }
        return axis.getAxis() == Axis.X ? Axis.Y : Axis.X;
    }

    public static Axis ejectionAxis(Direction axis, @Nullable Axis seam) {
        var selected = seam(axis, seam);
        return switch (axis.getAxis()) {
            case X -> selected == Axis.Y ? Axis.Z : Axis.Y;
            case Y -> selected == Axis.X ? Axis.Z : Axis.X;
            case Z -> selected == Axis.X ? Axis.Y : Axis.X;
        };
    }

    public static Component ejectionMessage(Axis direction) {
        return Component.translatable(switch (direction) {
            case X -> "assembly.blockspaceprogram.fairing_east_west";
            case Y -> "assembly.blockspaceprogram.fairing_up_down";
            case Z -> "assembly.blockspaceprogram.fairing_north_south";
        });
    }

    public static List<Group> groups(ShipDesign design) {
        return EnvelopeFairings.groups(design);
    }

    static ShipDesign retainStages(ShipDesign staged, ShipDesign rebuilt, Group previous, Group next) {
        var oldIndices = new HashMap<Node, Integer>();
        for (int i = 0; i < staged.nodes().size(); i++) {
            var node = staged.nodes().get(i);
            oldIndices.put(node.reframe(node.pose(), stage -> 0).withRecovery(RecoveryPlan.NONE), i);
        }
        int[] newIndices = new int[staged.nodes().size()];
        Arrays.fill(newIndices, -1);
        var nodes = new ArrayList<Node>(rebuilt.nodes().size());
        int stageCount = staged.stageCount();
        for (int i = 0; i < rebuilt.nodes().size(); i++) {
            var node = rebuilt.nodes().get(i);
            var oldIndex = oldIndices.get(node.reframe(node.pose(), stage -> 0).withRecovery(RecoveryPlan.NONE));
            if (oldIndex != null) {
                newIndices[oldIndex] = i;
                node = staged.nodes().get(oldIndex);
            }
            nodes.add(node);
            stageCount = Math.max(stageCount, 1 + Math.max(node.engineStage(), node.parachuteStage()));
        }

        var oldStages = new HashMap<Link, Integer>();
        for (var link : staged.links()) {
            int first = newIndices[link.first().node()];
            int second = newIndices[link.second().node()];
            if (first >= 0 && second >= 0) {
                oldStages.put(link.withNodes(first, second).withStage(0), link.separationStage());
            }
        }
        var fairingLinks = Set.copyOf(next.links());
        int fairingStage = staged.links().get(previous.links().getFirst()).separationStage();
        var links = new ArrayList<Link>(rebuilt.links().size());
        for (int i = 0; i < rebuilt.links().size(); i++) {
            var link = rebuilt.links().get(i);
            int stage = fairingLinks.contains(i) ? fairingStage
                    : oldStages.getOrDefault(link.withStage(0), link.separationStage());
            links.add(link.withStage(stage));
            stageCount = Math.max(stageCount, stage + 1);
        }
        return new ShipDesign(nodes, links, stageCount);
    }

    public record Group(List<Integer> nodes, List<Integer> links, int support, Direction axis, Vec3 base) {
        public BlockPos id() {
            return BlockPos.containing(base.relative(axis, -0.5));
        }

        public void assignLobes(int[] lobes) {
            lobes[nodes.getFirst()] = 0;
            lobes[nodes.getLast()] = 1;
        }

        public List<Ejection> ejections(ShipDesign design) {
            var bodies = nodes.stream().map(index -> previewBody(design.nodes().get(index))).toList();
            var radials = FairingSeparation.radials(new Vector3d(axis.getStepX(), axis.getStepY(), axis.getStepZ()), bodies);
            var result = new ArrayList<Ejection>(nodes.size());
            for (int i = 0; i < nodes.size(); i++) {
                var center = bodies.get(i).offset();
                var radial = radials.get(i);
                int node = nodes.get(i);
                Vec3 direction = radial.lengthSquared() > 0
                        ? new Vec3(radial.x(), radial.y(), radial.z()) : fallbackDirection(design, node, links.get(i));
                result.add(new Ejection(node, new Vec3(center.x(), center.y(), center.z()), direction));
            }
            return result;
        }

        private Vec3 fallbackDirection(ShipDesign design, int node, int index) {
            var link = design.links().get(index);
            var first = design.nodes().get(link.first().node());
            var normal = first.pose().rotation().rotate(link.first().normal());
            return Vec3.atLowerCornerOf((link.first().node() == node ? normal.getOpposite() : normal).getNormal());
        }
    }

    private static FairingSeparation.Body previewBody(Node node) {
        var sample = node.shell().sampleCenter();
        var center = node.point(new Vec3(sample.x(), sample.y(), sample.z()));
        return new FairingSeparation.Body(new Vector3d(center.x, center.y, center.z),
                ShipFlightState.flightDryMass(node.dryMass()));
    }

    public record Ejection(int node, Vec3 center, Vec3 direction) {}
}
