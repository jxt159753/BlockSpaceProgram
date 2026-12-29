package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.HullBlockView;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.HullContact;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Shared by the viewport preview and the authoritative placement handler. */
public final class ShipPlacement {
    private ShipPlacement() {}

    public record Request(int target, int targetMarker, int partMarker, Direction targetNormal, Direction partNormal,
                          Vec3 hit, int turns, int symmetry) {}

    public record Result(ShipDesign design, @Nullable String error, int skippedMirrors, List<Node> candidates,
                         @Nullable AssemblyDiagnostic obstruction) {
        public Result(ShipDesign design, @Nullable String error, int skippedMirrors, List<Node> candidates) {
            this(design, error, skippedMirrors, candidates, null);
        }
    }

    public record Source(int marker, Direction normal) {}

    public static List<Source> sources(Part part, boolean stack) {
        List<Source> sources = new ArrayList<>();
        for (int i = 0; i < part.connectors().size(); i++) {
            var connector = part.connectors().get(i);
            if (stack ? connector.kind().isStack() : surfaceConnector(connector)) {
                sources.add(new Source(i, connector.normal()));
            }
        }
        if (!stack && part.connectors().stream().allMatch(connector -> connector.kind().isStack())) {
            Arrays.stream(Direction.values()).map(normal -> new Source(-1, normal)).forEach(sources::add);
        }
        return sources;
    }

    public static Result place(ShipDesign design, Part part, Request request) {
        if (design.nodes().isEmpty()) {
            Node root = Node.placed(part, PartPose.ROOT);
            return new Result(new ShipDesign(List.of(root), List.of(), design.stageCount()), null, 0, List.of(root));
        }
        int partCount = design.partCount();
        if (partCount >= ShipDesign.MAX_PARTS || design.nodes().size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
            return rejected(design, "part_limit");
        }
        if (request.target() < 0 || request.target() >= design.nodes().size() || request.turns() < 0 || request.turns() > 3
                || request.symmetry() != 1 && request.symmetry() != 2 && request.symmetry() != 4) {
            return rejected(design, "target");
        }

        Node target = design.nodes().get(request.target());
        boolean surface = request.targetMarker() == -1;
        if (target.shell() != null) {
            return rejected(design, "target");
        }
        if (target.hull() != null && !surface) {
            return rejected(design, "hull_no_stack");
        }
        Face source = face(part, request.partMarker(), request.partNormal(), surface);
        if (source == null) {
            return rejected(design, "source");
        }
        if (target.hull() != null) {
            return placeOnHull(design, part, request, target, source, partCount);
        }
        boolean hasHull = design.hasHull();
        Direction localNormal = target.pose().localDirection(request.targetNormal());
        Vec3 meetingPoint;
        if (surface) {
            AABB targetFace = boxFace(target.bounds(), request.targetNormal());
            Vec3 point = request.hit();
            meetingPoint = switch (request.targetNormal().getAxis()) {
                case X -> new Vec3(targetFace.minX, point.y, point.z);
                case Y -> new Vec3(point.x, targetFace.minY, point.z);
                case Z -> new Vec3(point.x, point.y, targetFace.minZ);
            };
            if (!contains(targetFace, new AABB(meetingPoint, meetingPoint))) {
                return rejected(design, "target");
            }
        } else {
            PartConnector connector = marker(target.part(), request.targetMarker());
            if (connector == null || !connector.kind().isStack()) {
                return rejected(design, "target");
            }
            localNormal = connector.normal();
            meetingPoint = target.point(connector.center());
        }
        Direction outward = target.pose().rotation().rotate(localNormal);
        Direction tangent = target.pose().rotation().rotate(PartConnector.tangent(localNormal));
        OctahedralGroup rotation = attachmentRotation(part, source, outward, tangent, request.turns());
        Vec3 origin = meetingPoint.subtract(PartPose.rotate(rotation, source.center()));
        var pose = new PartPose(PartPose.snap(origin), rotation);
        Node first = Node.placed(part, pose);
        if ((!hasHull && !pose.valid()) || (!surface && pose.position().distanceToSqr(origin) != 0)) {
            return rejected(design, "grid", List.of(first));
        }
        if (overlapsHull(design.nodes(), first.bounds())) {
            return rejected(design, "hull_collision", List.of(first));
        }
        if (overlapsParts(design.nodes(), first.bounds())) {
            return rejected(design, "overlap", List.of(first));
        }
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        Link link = match(nodes, links, request.target(), request.targetMarker(), first, request.partMarker(), source);
        if (link == null) {
            return rejected(design, surface ? "surface_fit" : "stack_fit", List.of(first));
        }
        nodes.add(first);
        links.add(link);

        Vec3 axis = design.nodes().getFirst().bounds().getCenter();
        int skipped = 0;
        for (int copy = 1; copy < request.symmetry(); copy++) {
            OctahedralGroup spin = symmetryRotation(copy, request.symmetry());
            Vec3 rotatedOrigin = rotateAround(spin, axis, pose.position());
            PartPose mirrorPose = new PartPose(PartPose.snap(rotatedOrigin), rotatedBy(spin, rotation));
            Node mirror = Node.placed(part, mirrorPose);
            if (partCount + nodes.size() - design.nodes().size() >= ShipDesign.MAX_PARTS
                    || nodes.size() >= ShipDesign.MAX_ASSEMBLY_NODES
                    || (!hasHull && !mirrorPose.valid()) || mirrorPose.position().distanceToSqr(rotatedOrigin) != 0
                    || overlapsParts(nodes, mirror.bounds()) || overlapsHull(nodes, mirror.bounds())) {
                skipped++;
                continue;
            }
            Link mirroredLink = findMirror(design.nodes().size(), nodes, links, mirror, request.partMarker(), source, surface);
            if (mirroredLink == null) {
                skipped++;
                continue;
            }
            nodes.add(mirror);
            links.add(mirroredLink);
        }
        return placed(design, nodes, links, skipped);
    }

    private static Result placeOnHull(ShipDesign design, Part part, Request request, Node target, Face source,
            int partCount) {
        Direction outward = request.targetNormal();
        BlockPos block = BlockPos.containing(request.hit().relative(outward, -0.5));
        if (!containsHullCell(target, block)) {
            return rejected(design, "target");
        }
        Vec3 center = Vec3.atCenterOf(block);
        Vec3 axis = target.bounds().getCenter();
        var rotation = attachmentRotation(part, source, outward, PartConnector.tangent(outward), request.turns());
        Vec3 origin = center.relative(outward, 0.5).subtract(PartPose.rotate(rotation, source.center()));
        Vec3 snappedOrigin = PartPose.fromQuarters(PartPose.snap(origin));
        var candidates = new ArrayList<Node>(request.symmetry());
        var blocks = new ArrayList<BlockPos>(request.symmetry());
        for (int copy = 0; copy < request.symmetry(); copy++) {
            var spin = symmetryRotation(copy, request.symmetry());
            var pose = new PartPose(PartPose.snap(rotateAround(spin, axis, snappedOrigin)), rotatedBy(spin, rotation));
            candidates.add(Node.placed(part, pose));
            blocks.add(BlockPos.containing(rotateAround(spin, axis, center)));
        }
        if (design.nodes().size() + candidates.size() > ShipDesign.MAX_ASSEMBLY_NODES
                || partCount + candidates.size() > ShipDesign.MAX_PARTS) {
            return rejected(design, "part_limit", candidates);
        }

        int separator = surfaceSeparator(marker(part, request.partMarker())) ? request.partMarker() : -1;
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        ToIntFunction<BlockPos> owner = cell -> hullNodeAt(design.nodes(), cell);
        var view = new HullBlockView(cell -> {
            int index = owner.applyAsInt(cell);
            if (index < 0) {
                return null;
            }
            var hull = design.nodes().get(index);
            return hull.hull().at(cell.subtract(hull.hullOrigin())).state();
        });
        for (int copy = 0; copy < candidates.size(); copy++) {
            Node candidate = candidates.get(copy);
            BlockPos cell = blocks.get(copy);
            if (owner.applyAsInt(cell) < 0) {
                return rejected(design, "world_symmetry_fit", candidates);
            }
            Direction normal = candidate.pose().rotation().rotate(source.normal()).getOpposite();
            BlockPos adjacent = cell.relative(normal);
            if (hullNodeAt(design.nodes(), adjacent) >= 0 || overlapsParts(nodes, new AABB(adjacent))) {
                return rejected(design, "hull_face_blocked", candidates);
            }
            AABB bounds = candidate.bounds();
            if (overlapsHull(design.nodes(), bounds)) {
                return rejected(design, "hull_collision", candidates);
            }
            if (overlapsParts(nodes, bounds)) {
                return rejected(design, "overlap", candidates);
            }
            var selected = HullContact.match(candidate, cell, BlockPos.ZERO, normal, separator);
            if (selected == null) {
                return rejected(design, separator >= 0 ? "hull_separator_fit" : "hull_surface_fit", candidates);
            }
            int partIndex = nodes.size();
            var contacts = HullAssembly.hullContacts(candidate, BlockPos.ZERO, List.of(), partIndex);
            contacts.removeIf(face -> !HullAssembly.fullHullFace(view, view.getBlockState(face.block()), face));
            // Preserve the selected face when it ties with an inferred contact.
            contacts.addFirst(selected);
            nodes.add(candidate);
            HullAssembly.linkPart(nodes, links, partIndex, contacts, owner, view::getBlockState);
        }
        return placed(design, nodes, links, 0);
    }

    private static Result placed(ShipDesign before, List<Node> nodes, List<Link> links, int skipped) {
        var candidates = List.copyOf(nodes.subList(before.nodes().size(), nodes.size()));
        var obstruction = MarkerShellAssembly.placementObstruction(before.nodes(), candidates);
        if (obstruction != null) {
            return new Result(before, MarkerShellAssembly.obstructionKey(obstruction), 0, candidates, obstruction);
        }
        var design = new ShipDesign(nodes, links, before.stageCount());
        return new Result(design, null, skipped, candidates);
    }

    private static Result rejected(ShipDesign design, String reason) {
        return rejected(design, reason, List.of());
    }

    private static Result rejected(ShipDesign design, String reason, List<Node> candidates) {
        return new Result(design, reason, 0, candidates);
    }

    private static OctahedralGroup attachmentRotation(Part part, Face source, Direction outward, Direction tangent,
            int turns) {
        var upright = sideEngineRotation(part, outward, turns);
        if (upright != null) {
            return upright;
        }
        return PartPose.align(source.normal(), PartConnector.tangent(source.normal()),
                outward.getOpposite(), turn(tangent, outward, turns));
    }

    // A single side plate fixes the mounting face. Keep the nozzle down even when the
    // target face's usual tangent is horizontal, then apply the player's roll.
    @Nullable
    static OctahedralGroup sideEngineRotation(Part part, Direction outward, int turns) {
        if (!outward.getAxis().isHorizontal() || part.connectors().size() != 1 || part.engines().isEmpty()) {
            return null;
        }
        var mount = part.connectors().getFirst();
        if (mount.kind() != PartConnector.Kind.SURFACE || !mount.normal().getAxis().isHorizontal()
                || part.engines().stream().anyMatch(engine -> engine.outlet().exhaust() != Direction.DOWN)) {
            return null;
        }
        return PartPose.align(mount.normal(), Direction.UP, outward.getOpposite(), turn(Direction.UP, outward, turns));
    }

    private static OctahedralGroup symmetryRotation(int copy, int symmetry) {
        return PartPose.align(Direction.UP, Direction.EAST, Direction.UP,
                turn(Direction.EAST, Direction.UP, copy * 4 / symmetry));
    }

    private static Vec3 rotateAround(OctahedralGroup rotation, Vec3 axis, Vec3 point) {
        return axis.add(PartPose.rotate(rotation, point.subtract(axis)));
    }

    private static OctahedralGroup rotatedBy(OctahedralGroup spin, OctahedralGroup rotation) {
        return PartPose.align(Direction.UP, Direction.EAST,
                spin.rotate(rotation.rotate(Direction.UP)), spin.rotate(rotation.rotate(Direction.EAST)));
    }

    private static boolean overlapsParts(List<Node> nodes, AABB bounds) {
        return nodes.stream().anyMatch(node -> node.part() != null && node.bounds().intersects(bounds));
    }

    private static boolean overlapsHull(List<Node> nodes, AABB bounds) {
        for (Node node : nodes) {
            if (node.hull() != null && node.bounds().intersects(bounds)) {
                for (BlockPos cell : WorldPartPlacement.coveredBlocks(bounds)) {
                    if (containsHullCell(node, cell)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static int hullNodeAt(List<Node> nodes, BlockPos cell) {
        for (int i = 0; i < nodes.size(); i++) {
            if (containsHullCell(nodes.get(i), cell)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean containsHullCell(Node node, BlockPos cell) {
        return node.hull() != null && node.hull().contains(cell.subtract(node.hullOrigin()));
    }

    @Nullable
    private static Link findMirror(int targets, List<Node> nodes, List<Link> links, Node mirror, int partMarker,
            Face source, boolean surface) {
        for (int target = 0; target < targets; target++) {
            Part targetPart = nodes.get(target).part();
            if (targetPart == null) {
                continue;
            }
            if (surface) {
                Link link = match(nodes, links, target, -1, mirror, partMarker, source);
                if (link != null) {
                    return link;
                }
            } else {
                for (int index = 0; index < targetPart.connectors().size(); index++) {
                    Link link = match(nodes, links, target, index, mirror, partMarker, source);
                    if (link != null) {
                        return link;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private static Link match(List<Node> nodes, List<Link> links, int targetIndex, int targetMarker, Node placed,
            int partMarker, Face source) {
        Node target = nodes.get(targetIndex);
        Direction outward = placed.pose().rotation().rotate(source.normal()).getOpposite();
        Direction targetNormal = target.pose().localDirection(outward);
        Vec3 touch = placed.point(source.center());
        Vec3 targetAnchor;
        boolean separable;
        if (targetMarker == -1) {
            if (!contains(boxFace(target.bounds(), outward), placed.transform(source.bounds()))) {
                return null;
            }
            targetAnchor = target.pose().localPoint(touch);
            separable = surfaceSeparator(marker(placed.part(), partMarker));
        } else {
            PartConnector connector = marker(target.part(), targetMarker);
            PartConnector incoming = marker(placed.part(), partMarker);
            if (connector == null || incoming == null || !connector.matchesStackSize(incoming) || connector.normal() != targetNormal
                    || target.point(connector.center()).distanceToSqr(touch) != 0

                    || links.stream().anyMatch(link -> link.uses(targetIndex, targetMarker))) {
                return null;
            }
            targetAnchor = connector.center();
            separable = connector.kind().separable() || incoming.kind().separable();
        }
        return new Link(new Endpoint(targetIndex, targetMarker, targetNormal, targetAnchor),
                new Endpoint(nodes.size(), partMarker, source.normal(), source.center()), targetMarker == -1,
                separable, separable ? 0 : -1);
    }

    static boolean validLink(List<Node> nodes, Link link) {
        Endpoint first = link.first();
        Endpoint second = link.second();
        Node target = nodes.get(first.node());
        Node placed = nodes.get(second.node());
        Face source = face(placed.part(), second.marker(), second.normal(), link.surface());
        Direction outward = target.pose().rotation().rotate(first.normal());
        if (source == null || source.normal() != second.normal()
                || source.center().distanceToSqr(second.anchor()) != 0
                || placed.pose().rotation().rotate(second.normal()) != outward.getOpposite()
                || target.point(first.anchor()).distanceToSqr(placed.point(second.anchor())) != 0) {
            return false;
        }
        if (link.surface()) {
            return first.marker() == -1
                    && link.separable() == surfaceSeparator(marker(placed.part(), second.marker()))
                    && contains(boxFace(target.bounds(), outward), placed.transform(source.bounds()));
        }
        PartConnector targetConnector = marker(target.part(), first.marker());
        PartConnector sourceConnector = marker(placed.part(), second.marker());
        return targetConnector != null && sourceConnector != null && targetConnector.matchesStackSize(sourceConnector)
                && targetConnector.normal() == first.normal() && targetConnector.center().distanceToSqr(first.anchor()) == 0
                && link.separable() == (targetConnector.kind().separable() || sourceConnector.kind().separable());
    }

    @Nullable
    private static PartConnector marker(Part part, int index) {
        return index >= 0 && index < part.connectors().size() ? part.connectors().get(index) : null;
    }

    @Nullable
    private static Face face(Part part, int index, Direction normal, boolean surface) {
        if (surface && index == -1 && part.connectors().stream().noneMatch(connector -> !connector.kind().isStack())) {
            AABB bounds = boxFace(new AABB(Vec3.ZERO, part.modelSize()), normal);
            return new Face(normal, bounds.getCenter(), bounds);
        }
        PartConnector connector = marker(part, index);
        if (connector == null || !(surface ? surfaceConnector(connector) : connector.kind().isStack())) {
            return null;
        }
        return new Face(connector.normal(), connector.center(), connector.modelFace());
    }

    private static boolean surfaceConnector(PartConnector connector) {
        return !connector.kind().isStack() || surfaceSeparator(connector);
    }

    private static boolean surfaceSeparator(@Nullable PartConnector connector) {
        return connector != null && connector.kind() == PartConnector.Kind.SEPARATION;
    }

    static Direction turn(Direction tangent, Direction axis, int turns) {
        for (int i = 0; i < turns; i++) {
            tangent = axis.getAxisDirection() == Direction.AxisDirection.POSITIVE
                    ? tangent.getClockWise(axis.getAxis()) : tangent.getCounterClockWise(axis.getAxis());
        }
        return tangent;
    }

    static boolean markedHullFace(BlockState state, Direction outward) {
        return !(state.getBlock() instanceof FairingBaseBlock) && PartConnectorBlock.separationNormal(state) == outward;
    }

    static boolean fitsHullFace(Node part, BlockPos block, Direction outward) {
        var face = boxFace(new AABB(block), outward);
        if (part.part().proceduralTank().isPresent()
                && part.pose().rotation().rotate(Direction.UP).getAxis() == outward.getAxis()) {
            // A tank cap can mount against the centre of a block face even at sub-block diameters.
            var local = part.pose().localDirection(outward.getOpposite());
            var connector = part.part().connectors().get(local == Direction.DOWN ? 0 : 1);
            var delta = part.point(connector.center()).subtract(face.getCenter());
            double radius = connector.sizeQuarters() / 8.0;
            return delta.dot(Vec3.atLowerCornerOf(outward.getNormal())) == 0 && delta.lengthSqr() <= radius * radius;
        }
        return contains(boxFace(part.bounds(), outward.getOpposite()), face);
    }

    @Nullable
    static Vec3 hullSeparatorContact(Node part, int markerIndex, BlockPos block, Direction outward) {
        var connector = marker(part.part(), markerIndex);
        if (!surfaceSeparator(connector) || part.pose().rotation().rotate(connector.normal()) != outward.getOpposite()) {
            return null;
        }
        var face = boxFace(new AABB(block), outward);
        var marker = part.transform(connector.modelFace());
        var axis = outward.getAxis();
        if (axis.choose(face.minX, face.minY, face.minZ) != axis.choose(marker.minX, marker.minY, marker.minZ)) {
            return null;
        }
        double minX = Math.max(face.minX, marker.minX), maxX = Math.min(face.maxX, marker.maxX);
        double minY = Math.max(face.minY, marker.minY), maxY = Math.min(face.maxY, marker.maxY);
        double minZ = Math.max(face.minZ, marker.minZ), maxZ = Math.min(face.maxZ, marker.maxZ);
        if ((axis != Direction.Axis.X && maxX <= minX) || (axis != Direction.Axis.Y && maxY <= minY)
                || (axis != Direction.Axis.Z && maxZ <= minZ)) {
            return null;
        }
        return new Vec3((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2);
    }

    private static AABB boxFace(AABB box, Direction normal) {
        boolean positive = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        return switch (normal.getAxis()) {
            case X -> new AABB(positive ? box.maxX : box.minX, box.minY, box.minZ,
                    positive ? box.maxX : box.minX, box.maxY, box.maxZ);
            case Y -> new AABB(box.minX, positive ? box.maxY : box.minY, box.minZ,
                    box.maxX, positive ? box.maxY : box.minY, box.maxZ);
            case Z -> new AABB(box.minX, box.minY, positive ? box.maxZ : box.minZ,
                    box.maxX, box.maxY, positive ? box.maxZ : box.minZ);
        };
    }

    private static boolean contains(AABB outer, AABB inner) {
        return outer.minX <= inner.minX && inner.maxX <= outer.maxX && outer.minY <= inner.minY && inner.maxY <= outer.maxY
                && outer.minZ <= inner.minZ && inner.maxZ <= outer.maxZ;
    }

    private record Face(Direction normal, Vec3 center, AABB bounds) {}
}
