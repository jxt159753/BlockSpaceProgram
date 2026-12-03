package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.ChamberSquare;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.InterstageShroudBlock;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.NozzleSegmentBlock;
import io.github.jxt159753.blockspaceprogram.part.NozzleSquare;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Layer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
        Function<BlockPos, BlockState> states = cell -> blocks.getOrDefault(origin.offset(cell), Blocks.AIR.defaultBlockState());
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
            if (deck.size() == 1 && separationNormal(states.apply(deck.getFirst())) != null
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
                result.add(new Option(i, cut.block(), cut.lower(), Status.OCCUPIED, null, null));
                continue;
            }
            var deckBounds = Bounds.of(deck);
            var axis = new Vec3(deckBounds.centerX(), bottom, deckBounds.centerZ());
            var top = targetLayer(upper.layers(), outlet, deck.size(), states);
            if (top == null) {
                result.add(new Option(i, cut.block(), cut.lower(), Status.NO_DECK, null, null));
                continue;
            }
            int topY = top.getKey();
            double height = topY - bottom;
            var upperDeck = top.getValue();
            var profile = profile(height, deckBounds.radius(deck, axis), Bounds.of(upperDeck).radius(upperDeck, axis));
            var overflow = firstOverflow(lower, upper, axis, topY, profile, states);
            if (overflow != null) {
                var wide = profile(height, cornerRadius(deck, axis), cornerRadius(upperDeck, axis));
                if (profile.equals(wide) || firstOverflow(lower, upper, axis, topY, wide, states) != null) {
                    result.add(new Option(i, cut.block(), cut.lower(), Status.NO_FIT, null, null));
                    continue;
                }
                profile = wide;
            }
            var shell = Node.shell(RevolvedShell.interstage(profile, material, deckColor(deck, states)), axis);
            result.add(new Option(i, cut.block(), cut.lower(), Status.ON, shell,
                    overflow == null ? null : origin.offset(overflow)));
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
            double outlet, int deckSize, Function<BlockPos, BlockState> states) {
        Map.Entry<Integer, List<BlockPos>> largest = null;
        for (var layer : layers.tailMap((int) Math.floor(outlet), false).entrySet()) {
            // A wide chamber layer still belongs inside the bay, below the upper deck.
            if (layer.getValue().stream().map(states).anyMatch(state ->
                    ModularEngines.isAlignedChamber(state, Direction.DOWN) || isNozzle(state, Direction.DOWN))) {
                continue;
            }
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

    private static RevolvedProfile profile(double height, double base, double top) {
        return new RevolvedProfile(List.of(new Ring(0, base), new Ring(height, top)));
    }

    @Nullable
    private static BlockPos firstOverflow(Sections lower, Sections upper, Vec3 axis, int top,
            RevolvedProfile profile, Function<BlockPos, BlockState> states) {
        var a = lower.firstOverflow(axis, top, profile, states);
        var b = upper.firstOverflow(axis, top, profile, states);
        return a == null || b != null && b.compareTo(a) < 0 ? b : a;
    }

    private static double cornerRadius(List<BlockPos> layer, Vec3 axis) {
        return layer.stream().mapToDouble(pos -> cornerRadius(pos, axis)).max().orElseThrow();
    }

    private static double cornerRadius(BlockPos pos, Vec3 axis) {
        return Math.hypot(
                Math.max(Math.abs(pos.getX() - axis.x), Math.abs(pos.getX() + 1 - axis.x)),
                Math.max(Math.abs(pos.getZ() - axis.z), Math.abs(pos.getZ() + 1 - axis.z)));
    }

    private static boolean isNozzle(BlockState state, Direction facing) {
        return state.getBlock() instanceof NozzleSegmentBlock && state.getValue(BlockStateProperties.FACING) == facing;
    }

    private static double nozzleRadius(BlockPos pos, Vec3 axis, Function<BlockPos, BlockState> states) {
        var nozzle = states.apply(pos);
        if (!(nozzle.getBlock() instanceof NozzleSegmentBlock)) {
            return 0;
        }
        var facing = nozzle.getValue(BlockStateProperties.FACING);
        if (!facing.getAxis().isVertical()) {
            return 0;
        }
        var square = NozzleSquare.find((x, z, side) -> {
            var neighbor = states.apply(pos.offset(x + side.dx, 0, z + side.dz));
            return neighbor.is(nozzle.getBlock()) && neighbor.getValue(BlockStateProperties.FACING) == facing;
        });
        if (square == null) {
            return 0;
        }
        int side = square.size();
        var corner = pos.offset(-square.column(), 0, -square.row());
        var back = corner.relative(facing.getOpposite());
        int chambers = ChamberSquare.sideLength(side, index -> {
            var state = states.apply(back.offset(index % side, 0, index / side));
            return ModularEngines.isAlignedChamber(state, facing) ? state.getBlock() : null;
        });
        return chambers > 0 ? circleRadius(corner.getX(), corner.getZ(), side, axis) : 0;
    }

    private static double circleRadius(int minX, int minZ, int side, Vec3 axis) {
        double radius = side / 2.0;
        return radius + Math.hypot(minX + radius - axis.x, minZ + radius - axis.z);
    }

    private static DyeColor deckColor(List<BlockPos> deck, Function<BlockPos, BlockState> states) {
        var colors = DyeColor.values();
        var counts = new int[colors.length];
        for (var pos : deck) {
            var state = states.apply(pos);
            if (state.hasProperty(ConnectedHullBlock.COLOR)) {
                counts[state.getValue(ConnectedHullBlock.COLOR).getId()]++;
            }
        }
        var chosen = DyeColor.WHITE;
        for (var color : colors) {
            int count = counts[color.getId()];
            int best = counts[chosen.getId()];
            if (count > best || count == best && color.getId() < chosen.getId()) {
                chosen = color;
            }
        }
        return chosen;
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

    record Option(int link, BlockPos id, int support, Status status, @Nullable Node shell,
                  @Nullable BlockPos fallbackBlock) {}

    record Preview(ShipDesign design, Map<Integer, Status> statuses) {}

    private record Cut(BlockPos block, int lower, int upper) {}

    private record Bounds(int minX, int maxX, int minZ, int maxZ) {
        static Bounds of(List<BlockPos> cells) {
            var first = cells.getFirst();
            int minX = first.getX(), maxX = minX, minZ = first.getZ(), maxZ = minZ;
            for (var cell : cells) {
                minX = Math.min(minX, cell.getX());
                maxX = Math.max(maxX, cell.getX());
                minZ = Math.min(minZ, cell.getZ());
                maxZ = Math.max(maxZ, cell.getZ());
            }
            return new Bounds(minX, maxX, minZ, maxZ);
        }

        double centerX() {
            return (minX + (double) maxX + 1) / 2;
        }

        double centerZ() {
            return (minZ + (double) maxZ + 1) / 2;
        }

        double radius(List<BlockPos> cells, Vec3 axis) {
            double radius = RevolvedProfile.centeredSquareRadius(minX, maxX, minZ, maxZ, cells.size(), axis.x, axis.z);
            return radius > 0 ? radius : cornerRadius(cells, axis);
        }
    }

    private record Sections(TreeMap<Integer, List<BlockPos>> layers, Set<Integer> covers,
                            Map<BlockPos, Layer> smoothTanks) {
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
            layers.values().forEach(layer -> layer.sort(Comparator.naturalOrder()));
            var smoothTanks = new HashMap<BlockPos, Layer>();
            for (var shell : SmoothTankHulls.nodeShells(node)) {
                SmoothTankHulls.forEachCovered(shell, pos -> smoothTanks.put(pos, shell.layers().get(pos.getY() - shell.baseY())));
            }
            return new Sections(layers, covers, smoothTanks);
        }

        boolean coverAt(int plane) {
            return covers.contains(plane) || covers.contains(plane - 1);
        }

        @Nullable
        BlockPos firstOverflow(Vec3 axis, int top, RevolvedProfile profile, Function<BlockPos, BlockState> states) {
            for (var layer : layers.subMap((int) axis.y, true, top, false).entrySet()) {
                double low = layer.getKey() - axis.y;
                double clearance = Math.min(profile.radiusAt(low), profile.radiusAt(low + 1));
                for (var pos : layer.getValue()) {
                    var tank = smoothTanks.get(pos);
                    double round = tank == null ? nozzleRadius(pos, axis, states)
                            : circleRadius(tank.minX(), tank.minZ(), tank.size(), axis);
                    if ((round > 0 ? round : cornerRadius(pos, axis)) > clearance + 1e-9) {
                        return pos;
                    }
                }
            }
            return null;
        }
    }
}
