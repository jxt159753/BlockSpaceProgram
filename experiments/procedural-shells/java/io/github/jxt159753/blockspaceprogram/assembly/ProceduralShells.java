package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart.Kind;
import io.github.jxt159753.blockspaceprogram.part.ProceduralShellMaterials;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Derives the trial covers from the same cut faces used by the hull assembler. */
final class ProceduralShells {
    static Skirts skirts = Skirts.STRICT;
    static int seam;
    static boolean collidingFragments;

    private ProceduralShells() {}

    static ShipDesign add(ShipDesign design, Map<BlockPos, BlockState> blocks, BlockPos origin) {
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        for (int index = 0; index < design.links().size(); index++) {
            var link = design.links().get(index);
            if (!link.separable() || link.cutFaces().isEmpty()) {
                continue;
            }
            var first = design.nodes().get(link.first().node());
                var cut = link.cutFaces().stream().filter(face -> face.normal().getAxis() == Direction.Axis.Y
                    && !isOldCover(blocks.get(origin.offset(first.hullOrigin()).offset(face.block())))
                    && !isOldCover(blocks.get(origin.offset(first.hullOrigin()).offset(face.block().relative(face.normal()))))).findFirst().orElse(null);
            if (cut == null) {
                continue;
            }
            boolean firstBelow = cut.normal() == Direction.UP;
            int lower = firstBelow ? link.first().node() : link.second().node();
            int upper = firstBelow ? link.second().node() : link.first().node();
            int y = first.hullOrigin().getY() + cut.block().getY() + (firstBelow ? 1 : 0);
            var lowNode = nodes.get(lower);
            var lowSlice = slices(lowNode).get(y - 1);
            if (lowSlice == null) {
                continue;
            }
            var base = fairingBase(link.cutFaces(), first, y, blocks, origin);
            if (base != null) {
                var payload = design.components(Set.of(index)).stream().filter(group -> group.contains(upper))
                        .findFirst().orElseThrow();
                if (payload.contains(lower)) {
                    continue;
                }
                var axis = Vec3.atBottomCenterOf(base.above());
                var profile = fairing(design, payload, lowSlice, axis);
                if (profile != null) {
                    attach(nodes, links, lower, axis, new ProceduralPart(Kind.FAIRING, profile, seam, false),
                            BlockSpaceProgram.PROCEDURAL_FAIRING_BASE.get());
                    attach(nodes, links, lower, axis, new ProceduralPart(Kind.FAIRING, profile, seam + 2, false),
                            BlockSpaceProgram.PROCEDURAL_FAIRING_BASE.get());
                }
            } else if (skirts != Skirts.OFF
                    && lowNode.hull().blocksMatch(state -> !state.is(BlockSpaceProgram.INTERSTAGE_SHROUD.get()))) {
                // A single exposed separator may form a stem above the lower deck.
                int bottom = y;
                if (lowSlice.boxes.size() == 1) {
                    var deck = slices(lowNode).lowerEntry(y - 1);
                    if (deck != null && deck.getValue().boxes.size() > 1) {
                        lowSlice = deck.getValue();
                        bottom = deck.getKey() + 1;
                    }
                }
                var axis = lowSlice.center(bottom);
                var profile = interstage(lowSlice, nodes.get(upper), axis, skirts);
                if (profile != null) {
                    attach(nodes, links, lower, axis, new ProceduralPart(Kind.INTERSTAGE, profile, 0, false),
                            BlockSpaceProgram.INTERSTAGE_SHROUD.get());
                }
            }
        }
        return new ShipDesign(nodes, links, design.stageCount());
    }

    private static boolean isOldCover(@Nullable BlockState state) {
        return HullFairings.isPanel(state) || state != null && state.is(BlockSpaceProgram.INTERSTAGE_SHROUD.get());
    }

    @Nullable
    private static BlockPos fairingBase(List<CutFace> cuts, Node first, int y,
            Map<BlockPos, BlockState> blocks, BlockPos origin) {
        for (var cut : cuts) {
            if (cut.normal().getAxis() != Direction.Axis.Y) {
                continue;
            }
            var pos = first.hullOrigin().offset(cut.block());
            if (cut.normal() == Direction.DOWN) {
                pos = pos.below();
            }
            var state = blocks.get(origin.offset(pos));
            if (pos.getY() == y - 1 && state != null && state.is(BlockSpaceProgram.PROCEDURAL_FAIRING_BASE.get())) {
                return pos;
            }
        }
        return null;
    }

    @Nullable
    private static RevolvedProfile interstage(Slice lower, Node upper, Vec3 axis, Skirts mode) {
        int y = (int) axis.y;
        var allLayers = slices(upper);
        var layers = allLayers.tailMap(y + 1);
        var exhausts = upper.engines().stream().filter(engine -> upper.thrustDirection(engine).y > 0)
                .map(engine -> upper.point(engine.outlet().point()).y).filter(height -> height >= y).toList();
        if (exhausts.isEmpty()) {
            return null;
        }
        double exhaust = exhausts.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        var target = layers.entrySet().stream().filter(layer -> layer.getKey() > exhaust)
                .filter(layer -> layer.getValue().boxes.size() * 2 >= lower.boxes.size()).findFirst().orElse(null);
        if (target == null && mode == Skirts.FIT) {
            target = layers.entrySet().stream().filter(layer -> layer.getKey() > exhaust)
                    .max(java.util.Comparator.<Map.Entry<Integer, Slice>>comparingInt(layer -> layer.getValue().boxes.size())
                            .thenComparingInt(layer -> -layer.getKey())).orElse(null);
        }
        if (target == null) {
            return null;
        }
        double height = target.getKey() - axis.y;
        double lowRadius = lower.radius(axis);
        double highRadius = target.getValue().radius(axis);
        var profile = new RevolvedProfile(List.of(new Ring(0, lowRadius), new Ring(height, highRadius)));
        for (var layer : allLayers.subMap(y, true, target.getKey(), false).entrySet()) {
            double bottom = layer.getKey() - axis.y;
            double clearance = Math.min(profile.radiusAt(bottom), profile.radiusAt(bottom + 1));
            if (layer.getValue().radius(axis) > clearance + 1e-9) {
                return null;
            }
        }
        return profile;
    }

    @Nullable
    private static RevolvedProfile fairing(ShipDesign design, List<Integer> payload, Slice support, Vec3 axis) {
        var cargo = new ArrayList<AABB>();
        for (int index : payload) {
            var node = design.nodes().get(index);
            if (node.hull() != null) {
                slices(node).values().forEach(slice -> cargo.addAll(slice.boxes));
            } else if (!isCover(node)) {
                cargo.add(node.bounds());
            }
        }
        if (cargo.isEmpty() || cargo.stream().anyMatch(box -> box.minY < axis.y)) {
            return null;
        }
        double base = support.radius(axis);
        double radius = Math.max(base, cargo.stream().mapToDouble(box -> radius(box, axis) + 0.25).max().orElseThrow());
        double top = cargo.stream().mapToDouble(box -> box.maxY - axis.y).max().orElseThrow();
        var rings = new ArrayList<Ring>();
        rings.add(new Ring(0, base));
        if (radius > base) {
            // Finish widening before the first slice that needs the larger radius.
            double flare = cargo.stream().filter(box -> radius(box, axis) + 0.25 > base)
                    .mapToDouble(box -> (box.minY - axis.y) * (radius - base) / (radius(box, axis) + 0.25 - base))
                    .min().orElseThrow();
            rings.add(new Ring(Math.min(Math.min(flare, radius - base), top), radius));
        }
        if (top > rings.getLast().y()) {
            rings.add(new Ring(top, radius));
        }
        for (int i = 1; i <= 8; i++) {
            double angle = i * Math.PI / 16;
            rings.add(new Ring(top + 1.5 * radius * Math.sin(angle), i == 8 ? 0 : radius * Math.cos(angle)));
        }
        return new RevolvedProfile(rings);
    }

    private static void attach(List<Node> nodes, List<Link> links, int support, Vec3 axis, ProceduralPart shape, Block material) {
        int index = nodes.size();
        double center = shape.center();
        Vec3 corner = axis.subtract(center, 0, center);
        var pose = new PartPose(PartPose.snap(corner), PartPose.ROOT.rotation());
        nodes.add(new Node(shape.bake(ProceduralShellMaterials.get(material)), pose, -1));
        var parent = new Endpoint(support, -1, Direction.UP, nodes.get(support).pose().localPoint(axis));
        var child = new Endpoint(index, -1, Direction.DOWN, new Vec3(center, 0, center));
        boolean fairing = shape.kind() == Kind.FAIRING;
        links.add(new Link(parent, child, true, fairing, fairing ? 0 : -1));
    }

    static boolean isCover(Node node) {
        return node.part() != null && node.part().procedural().filter(ProceduralPart::isCover).isPresent();
    }

    static boolean isFairing(Node node) {
        return isCover(node) && node.part().procedural().orElseThrow().kind() == Kind.FAIRING;
    }

    static boolean validLink(List<Node> nodes, Link link) {
        var first = nodes.get(link.first().node());
        var second = nodes.get(link.second().node());
        boolean coverFirst = isCover(first);
        var cover = coverFirst ? first : second;
        var support = coverFirst ? second : first;
        return support.hull() != null && link.surface() && !link.docking() && link.cutFaces().isEmpty()
                && link.first().marker() == -1 && link.second().marker() == -1
                && link.separable() == isFairing(cover)
                && first.point(link.first().anchor()).distanceToSqr(second.point(link.second().anchor())) < 1e-9;
    }

    static List<HullFairings.Group> fairings(ShipDesign design) {
        var groups = new LinkedHashMap<Endpoint, List<Integer>>();
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            if (isFairing(design.nodes().get(link.second().node())) && design.nodes().get(link.first().node()).hull() != null) {
                groups.computeIfAbsent(link.first(), key -> new ArrayList<>()).add(i);
            }
        }
        var result = new ArrayList<HullFairings.Group>();
        groups.forEach((endpoint, links) -> {
            if (links.size() == 2) {
                var members = links.stream().map(i -> design.links().get(i).second().node()).toList();
                result.add(new HullFairings.Group(members, links, endpoint.node(), endpoint.normal(),
                        design.nodes().get(endpoint.node()).point(endpoint.anchor()), null, List.of()));
            }
        });
        return result;
    }

    private static TreeMap<Integer, Slice> slices(Node node) {
        var layers = new TreeMap<Integer, Slice>();
        node.hull().forEach((pos, block) -> {
            if (!HullFairings.isPanel(block.state()) && !block.state().is(BlockSpaceProgram.INTERSTAGE_SHROUD.get())) {
                var absolute = node.hullOrigin().offset(pos);
                layers.computeIfAbsent(absolute.getY(), key -> new Slice(new ArrayList<>())).boxes.add(new AABB(absolute));
            }
        });
        return layers;
    }

    private static double radius(AABB box, Vec3 axis) {
        return Math.hypot(Math.max(Math.abs(axis.x - box.minX), Math.abs(axis.x - box.maxX)),
                Math.max(Math.abs(axis.z - box.minZ), Math.abs(axis.z - box.maxZ)));
    }

    private record Slice(List<AABB> boxes) {
        Vec3 center(int y) {
            var bounds = boxes.stream().reduce(AABB::minmax).orElseThrow().getCenter();
            return new Vec3(bounds.x, y, bounds.z);
        }

        double radius(Vec3 axis) {
            return boxes.stream().mapToDouble(box -> ProceduralShells.radius(box, axis)).max().orElseThrow();
        }
    }

    enum Skirts { STRICT, FIT, OFF }
}