package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.InterstageShroudBlock;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Fits one open shell over the engine bay of a vertical stack connection. */
public final class Interstage {
    private Interstage() {}

    static List<Option> find(ShipDesign design, Map<BlockPos, BlockState> blocks, BlockPos origin) {
        var result = new ArrayList<Option>();
        var sections = new HashMap<Integer, Sections>();
        var fairings = HullFairings.groups(design);
        var material = ShellMaterial.get(Kind.INTERSTAGE);
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            if (!link.separable() || link.cutFaces().isEmpty()) {
                continue;
            }
            var cut = verticalCut(design, link, blocks, origin);
            if (cut == null) {
                continue;
            }
            var lower = sections.computeIfAbsent(cut.lower(), node -> Sections.of(design.nodes().get(node)));
            var upper = sections.computeIfAbsent(cut.upper(), node -> Sections.of(design.nodes().get(node)));
            int plane = cut.block().getY() + 1;
            int bottom = plane;
            var deck = lower.layers().get(plane - 1);
            if (deck.size() == 1 && separationNormal(blocks.get(origin.offset(deck.getFirst()))) != null
                    && lower.layers().containsKey(plane - 2)) {
                deck = lower.layers().get(plane - 2);
                bottom--;
            }
            var node = design.nodes().get(cut.upper());
            int base = bottom;
            double outlet = node.engines().stream().filter(engine -> node.thrustDirection(engine).y == 1)
                    .mapToDouble(engine -> node.point(engine.outlet().point()).y)
                    .filter(y -> y >= plane && y > base).min().orElse(Double.POSITIVE_INFINITY);
            if (!Double.isFinite(outlet)) {
                continue;
            }
            if (lower.coverAt(plane) || upper.coverAt(plane) || fairings.stream().anyMatch(fairing ->
                    fairing.valid() && (fairing.support() == cut.lower() || fairing.support() == cut.upper())
                            && fairing.axis().getAxis() == Direction.Axis.Y
                            && fairing.base().y >= base && fairing.base().y <= plane)) {
                result.add(new Option(i, cut.block(), cut.lower(), Status.OCCUPIED, null));
                continue;
            }
            var axis = center(deck, bottom);
            var top = targetLayer(upper.layers(), outlet, deck.size());
            if (top == null) {
                result.add(new Option(i, cut.block(), cut.lower(), Status.NO_DECK, null));
                continue;
            }
            var profile = new RevolvedProfile(List.of(new Ring(0, radius(deck, axis)),
                    new Ring(top.getKey() - bottom, radius(top.getValue(), axis))));
            if (!fits(lower, axis, top.getKey(), profile) || !fits(upper, axis, top.getKey(), profile)) {
                result.add(new Option(i, cut.block(), cut.lower(), Status.NO_FIT, null));
                continue;
            }
            var shell = Node.shell(RevolvedShell.create(Kind.INTERSTAGE, profile, material), axis);
            result.add(new Option(i, cut.block(), cut.lower(), Status.ON, shell));
        }
        return List.copyOf(result);
    }

    @Nullable
    private static Cut verticalCut(ShipDesign design, Link link, Map<BlockPos, BlockState> blocks, BlockPos origin) {
        var first = design.nodes().get(link.first().node());
        for (var face : link.cutFaces()) {
            if (face.normal().getAxis() != Direction.Axis.Y) {
                continue;
            }
            var a = first.hullOrigin().offset(face.block());
            var b = a.relative(face.normal());
            if (!isCover(blocks.get(origin.offset(a))) && !isCover(blocks.get(origin.offset(b)))) {
                return face.normal() == Direction.UP ? new Cut(a, link.first().node(), link.second().node())
                        : new Cut(b, link.second().node(), link.first().node());
            }
        }
        return null;
    }

    @Nullable
    private static Map.Entry<Integer, List<BlockPos>> targetLayer(TreeMap<Integer, List<BlockPos>> layers,
            double outlet, int deckSize) {
        Map.Entry<Integer, List<BlockPos>> largest = null;
        for (var layer : layers.tailMap((int) Math.floor(outlet), false).entrySet()) {
            int size = layer.getValue().size();
            if (size * 2 >= deckSize) {
                return layer;
            }
            if (largest == null || size > largest.getValue().size()) {
                largest = layer;
            }
        }
        return largest;
    }

    private static boolean fits(Sections sections, Vec3 axis, int top, RevolvedProfile profile) {
        for (var layer : sections.layers().subMap((int) axis.y, true, top, false).entrySet()) {
            double low = layer.getKey() - axis.y;
            double clearance = Math.min(profile.radiusAt(low), profile.radiusAt(low + 1));
            if (radius(layer.getValue(), axis) > clearance + 1e-9) {
                return false;
            }
        }
        return true;
    }

    private static Vec3 center(List<BlockPos> deck, int y) {
        int minX = deck.stream().mapToInt(BlockPos::getX).min().orElseThrow();
        int maxX = deck.stream().mapToInt(BlockPos::getX).max().orElseThrow();
        int minZ = deck.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
        int maxZ = deck.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        return new Vec3((minX + maxX + 1) * 0.5, y, (minZ + maxZ + 1) * 0.5);
    }

    private static double radius(List<BlockPos> layer, Vec3 axis) {
        return layer.stream().mapToDouble(pos -> Math.hypot(
                Math.max(Math.abs(pos.getX() - axis.x), Math.abs(pos.getX() + 1 - axis.x)),
                Math.max(Math.abs(pos.getZ() - axis.z), Math.abs(pos.getZ() + 1 - axis.z)))).max().orElseThrow();
    }

    private static boolean isCover(@Nullable BlockState state) {
        return state != null && (HullFairings.isPanel(state) || InterstageShroudBlock.supportFace(state) != null);
    }

    static Preview preview(ShipDesign design, List<Option> options, Set<BlockPos> disabled) {
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var statuses = new HashMap<Integer, Status>();
        for (var option : options) {
            var status = option.status();
            var shell = option.shell();
            if (shell != null) {
                if (disabled.contains(option.id())) {
                    status = Status.OFF;
                } else if (nodes.size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
                    status = Status.NODE_LIMIT;
                } else {
                    var axis = shell.pose().position();
                    var support = nodes.get(option.support());
                    links.add(new Link(new Endpoint(option.support(), -1, Direction.UP, support.pose().localPoint(axis)),
                            new Endpoint(nodes.size(), -1, Direction.DOWN, Vec3.ZERO), true, false, -1));
                    nodes.add(shell);
                }
            }
            statuses.put(option.link(), status);
        }
        return new Preview(new ShipDesign(nodes, links, design.stageCount()), Map.copyOf(statuses));
    }

    public enum Status {
        ON, OFF, OCCUPIED, NO_DECK, NO_FIT, NODE_LIMIT, LAYOUT_LIMIT;

        public boolean canToggle() {
            return this == ON || this == OFF;
        }
    }

    record Option(int link, BlockPos id, int support, Status status, @Nullable Node shell) {}

    record Preview(ShipDesign design, Map<Integer, Status> statuses) {}

    private record Cut(BlockPos block, int lower, int upper) {}

    private record Sections(TreeMap<Integer, List<BlockPos>> layers, Set<Integer> covers) {
        static Sections of(Node node) {
            var layers = new TreeMap<Integer, List<BlockPos>>();
            var covers = new HashSet<Integer>();
            var origin = node.hullOrigin();
            node.hull().forEachBlock((pos, state) -> {
                var cell = origin.offset(pos);
                if (isCover(state)) {
                    covers.add(cell.getY());
                } else {
                    layers.computeIfAbsent(cell.getY(), y -> new ArrayList<>()).add(cell);
                }
            });
            return new Sections(layers, covers);
        }

        boolean coverAt(int plane) {
            return covers.contains(plane) || covers.contains(plane - 1);
        }
    }
}
