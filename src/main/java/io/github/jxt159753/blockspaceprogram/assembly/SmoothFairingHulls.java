package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.FairingPanelBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Layer;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Tank;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Captures the visual skin of a block fairing in its hull nodes' local coordinates. */
public final class SmoothFairingHulls {
    private SmoothFairingHulls() {}

    static List<Shell> columns(List<BlockPos> panels, Map<BlockPos, BlockState> structure) {
        var cells = new HashMap<Cell, Tank>();
        for (var pos : panels) {
            var state = structure.get(pos);
            if (FairingPanelBlock.isSmooth(state)) {
                cells.put(new Cell(pos.getX(), pos.getY(), pos.getZ()),
                        new Tank(state.getValue(FairingPanelBlock.COLOR).getTextureDiffuseColor(), true));
            }
        }
        return cells.isEmpty() ? List.of() : SmoothTankLayout.findFairing(cells).shells();
    }

    static Map<Shell, BlockPos> noses(List<BlockPos> panels, List<Shell> columns, Map<BlockPos, BlockState> structure) {
        if (columns.isEmpty()) {
            return Map.of();
        }
        int topY = panels.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        var result = new HashMap<Shell, BlockPos>();
        var markers = structure.entrySet().stream().filter(entry -> entry.getKey().getY() == topY + 1
                && NoseConeBlock.isMarker(entry.getValue())).map(Map.Entry::getKey).toList();
        for (var shell : columns) {
            var layer = shell.layers().getLast();
            if (!shell.topEnd() || layer.y() != topY) {
                continue;
            }
            var above = markers.stream().filter(pos -> inLayer(layer, pos.below())).toList();
            if (above.size() != 1) {
                continue;
            }
            var pos = above.getFirst();
            var below = structure.get(pos.below());
            if (NoseConeLayout.centered(pos.getX(), pos.getZ(), shell.axis().x(), shell.axis().z())
                    && (layer.hollow() ? HullAssembly.noseConeSupport(below) : FairingPanelBlock.isSmooth(below))) {
                result.put(shell, pos);
            }
        }
        return result;
    }

    static void addSlices(HullFairings.PanelGroup group, HullFairings.SplitPlane plane, BlockPos origin,
            Map<BlockPos, BlockState> structure, Map<BlockPos, Integer> owners, Map<Integer, List<Slice>> slices,
            Set<BlockPos> absorbed, int maxNoseHeight) {
        if (group.columns().isEmpty()) {
            return;
        }
        var byHeight = new HashMap<Integer, List<BlockPos>>();
        Integer positive = null;
        Integer negative = null;
        for (var pos : group.panels()) {
            byHeight.computeIfAbsent(pos.getY(), y -> new ArrayList<>()).add(pos);
            if (plane.firstLobe(pos)) {
                positive = owners.get(pos);
            } else {
                negative = owners.get(pos);
            }
        }
        if (positive == null || negative == null) {
            return;
        }
        Direction direction = Direction.fromAxisAndDirection(plane.side(), Direction.AxisDirection.POSITIVE);
        var settings = NoseConeStyles.server();
        for (var shell : group.columns()) {
            var marker = group.noses().get(shell);
            var top = shell.layers().getLast();
            Optional<Nose> nose = Optional.empty();
            if (marker != null && group.attachments().containsKey(marker) && !absorbed.contains(marker)) {
                var appearance = NoseConeBlock.appearance(structure.get(marker));
                double height = top.size() * settings.values(appearance.style()).lengthRatio();
                if (height >= Double.MIN_NORMAL && height <= maxNoseHeight) {
                    nose = Optional.of(new Nose(appearance, height));
                    absorbed.add(marker);
                }
            }
            for (var layer : shell.layers()) {
                var center = new Vec3(shell.axis().x(), layer.y(), shell.axis().z());
                var axis = center.subtract(Vec3.atLowerCornerOf(origin));
                var offset = plane.center().subtract(center);
                double split = plane.side().choose(offset.x, offset.y, offset.z);
                double y = layer.y() - shell.baseY();
                boolean bottomCap = shell.bottomEnd() && layer == shell.layers().getFirst() && !layer.hollow();
                boolean topCap = shell.topEnd() && layer == top && !layer.hollow() && nose.isEmpty();
                var cap = layer == top ? nose : Optional.<Nose>empty();
                int[] layerOwners = {negative, positive};
                for (var pos : byHeight.get(layer.y())) {
                    if (FairingPanelBlock.isSmooth(structure.get(pos)) && inLayer(layer, pos)
                            && (!layer.hollow() || isEdge(layer, pos))) {
                        layerOwners[plane.firstLobe(pos) ? 1 : 0] = owners.get(pos);
                    }
                }
                var slice = new Slice(axis, layer.size(), layer.color(), shell.profile().radiusAt(y),
                        shell.profile().radiusAt(y + 1), layer.hollow(), bottomCap, topCap, direction, split, cap);
                slices.computeIfAbsent(layerOwners[0], index -> new ArrayList<>()).add(slice.opposite());
                slices.computeIfAbsent(layerOwners[1], index -> new ArrayList<>()).add(slice);
            }
        }
    }

    private static boolean inLayer(Layer layer, BlockPos pos) {
        return pos.getX() >= layer.minX() && pos.getX() < layer.minX() + layer.size()
                && pos.getZ() >= layer.minZ() && pos.getZ() < layer.minZ() + layer.size();
    }

    private static boolean isEdge(Layer layer, BlockPos pos) {
        int x = pos.getX() - layer.minX();
        int z = pos.getZ() - layer.minZ();
        return x == 0 || z == 0 || x == layer.size() - 1 || z == layer.size() - 1;
    }

    public static void forEachCovered(ShipDesign design, Consumer<BlockPos> consumer) {
        for (var node : design.nodes()) {
            if (node.fairingSlices().isEmpty()) {
                continue;
            }
            var layers = new HashMap<Integer, List<Slice>>();
            node.fairingSlices().forEach(slice ->
                    layers.computeIfAbsent((int) slice.axis().y, y -> new ArrayList<>()).add(slice));
            var origin = node.hullOrigin();
            node.hull().forEachBlock((pos, state) -> {
                var layer = layers.get(pos.getY());
                if (layer != null && FairingPanelBlock.isSmooth(state)
                        && layer.stream().anyMatch(slice -> slice.covers(pos))) {
                    consumer.accept(origin.offset(pos));
                }
            });
        }
    }

    @Nullable
    public static AABB bounds(ShipDesign design) {
        AABB bounds = null;
        for (var node : design.nodes()) {
            for (var slice : node.fairingSlices()) {
                var axis = slice.axis();
                double radius = slice.width() / 2.0;
                double height = 1 + slice.nose().map(Nose::height).orElse(0.0);
                var box = new AABB(axis.x - radius, axis.y, axis.z - radius,
                        axis.x + radius, axis.y + height, axis.z + radius).move(node.pose().position());
                bounds = bounds == null ? box : bounds.minmax(box);
            }
        }
        return bounds;
    }

    public record Slice(Vec3 axis, int width, int color, double lowerRadius, double upperRadius, boolean hollow,
                        boolean bottomCap, boolean topCap, Direction side, double split, Optional<Nose> nose) {
        private static final Codec<Double> RADIUS = Codec.doubleRange(0.5, Double.MAX_VALUE);
        static final Codec<Slice> CODEC = RecordCodecBuilder.<Slice>create(instance -> instance.group(
                Vec3.CODEC.fieldOf("axis").forGetter(Slice::axis),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("width").forGetter(Slice::width),
                Codec.INT.fieldOf("color").forGetter(Slice::color),
                RADIUS.fieldOf("lower_radius").forGetter(Slice::lowerRadius),
                RADIUS.fieldOf("upper_radius").forGetter(Slice::upperRadius),
                Codec.BOOL.optionalFieldOf("hollow", false).forGetter(Slice::hollow),
                Codec.BOOL.optionalFieldOf("bottom_cap", false).forGetter(Slice::bottomCap),
                Codec.BOOL.optionalFieldOf("top_cap", false).forGetter(Slice::topCap),
                Direction.CODEC.fieldOf("side").forGetter(Slice::side),
                Codec.DOUBLE.fieldOf("split").forGetter(Slice::split),
                Nose.CODEC.optionalFieldOf("nose").forGetter(Slice::nose)
        ).apply(instance, Slice::new)).validate(slice -> Double.isFinite(slice.split())
                && Double.isFinite(slice.axis().lengthSqr()) && slice.lowerRadius() <= slice.width() / 2.0
                && slice.upperRadius() <= slice.width() / 2.0
                ? DataResult.success(slice) : DataResult.error(() -> "Invalid smooth fairing geometry"));

        public RevolvedProfile profile() {
            var lower = new Ring(0, lowerRadius);
            var upper = new Ring(1, upperRadius);
            double radius = width / 2.0;
            return new RevolvedProfile(lowerRadius < radius && upperRadius < radius
                    ? List.of(lower, new Ring(0.5, radius), upper) : List.of(lower, upper));
        }

        public RevolvedProfile.Cut cut(double yOffset) {
            var axis = RevolvedProfile.Axis.valueOf(side.getAxis().name());
            return new RevolvedProfile.Cut(axis, split - (axis == RevolvedProfile.Axis.Y ? yOffset : 0),
                    side.getAxisDirection() == Direction.AxisDirection.POSITIVE);
        }

        private boolean covers(BlockPos pos) {
            double edge = (width - 1) / 2.0;
            double dx = Math.abs(pos.getX() + 0.5 - axis.x);
            double dz = Math.abs(pos.getZ() + 0.5 - axis.z);
            return dx <= edge && dz <= edge && (!hollow || dx == edge || dz == edge);
        }

        Slice rotate(OctahedralGroup rotation) {
            var rotated = rotation.rotate(side);
            double coordinate = rotated.getAxisDirection() == side.getAxisDirection() ? split : -split;
            return new Slice(PartPose.rotate(rotation, axis), width, color, lowerRadius, upperRadius, hollow,
                    bottomCap, topCap, rotated, coordinate, nose);
        }

        private Slice opposite() {
            return new Slice(axis, width, color, lowerRadius, upperRadius, hollow, bottomCap, topCap,
                    side.getOpposite(), split, nose);
        }
    }

    public record Nose(NoseConeBlock.Appearance appearance, double height) {
        private static final Codec<Nose> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                NoseConeBlock.Appearance.CODEC.fieldOf("appearance").forGetter(Nose::appearance),
                Codec.doubleRange(Double.MIN_NORMAL, DimensionType.Y_SIZE).fieldOf("height").forGetter(Nose::height)
        ).apply(instance, Nose::new));

        public RevolvedProfile profile(double diameter) {
            return appearance.style().silhouette().tessellate(NoseConeProfile.control(diameter, height / diameter));
        }
    }
}
