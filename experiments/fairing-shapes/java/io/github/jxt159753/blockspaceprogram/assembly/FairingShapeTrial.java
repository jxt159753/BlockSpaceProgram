package io.github.jxt159753.blockspaceprogram.assembly;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.FairingPanelBlock;
import io.github.jxt159753.blockspaceprogram.part.FairingShapeProfile;
import io.github.jxt159753.blockspaceprogram.part.FairingShapeProfile.Envelope;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** World-independent fixtures use the game's hull partition, envelope fitting and projection code. */
public final class FairingShapeTrial {
    public static final Vec3 AXIS = new Vec3(0.5, 0, 0.5);
    private static final BlockPos BASE = new BlockPos(0, -1, 0);
    private static final double EPSILON = 1e-8;
    private static final Gson GSON = new Gson();

    private FairingShapeTrial() {}

    public static List<Scenario> scenarios() throws IOException {
        registerFixtureBlocks();
        var styles = new EnumMap<NoseConeProfile, StyleValues>(NoseConeProfile.class);
        for (var style : NoseConeProfile.values()) {
            styles.put(style, styleValues(style));
        }
        var cases = new ArrayList<Scenario>();
        for (int width : new int[]{1, 2, 3}) {
            var cargo = cargo(width);
            String label = width + " x " + width + " payload";
            cases.add(new Scenario("base-before-" + width, "Baseline / " + label, () -> envelope(cargo, null, false)));
            cases.add(new Scenario("base-fit-" + width, "Flush base and flare / " + label,
                    () -> envelope(cargo, styles.get(NoseConeProfile.OGIVE), true)));
            if (width == 3) {
                styles.forEach((style, values) -> cases.add(new Scenario("nose-" + style.name().toLowerCase(Locale.ROOT),
                        "Nose style / " + style.name(), () -> envelope(cargo, values, false))));
            }
        }
        for (int width : new int[]{3, 5}) {
            var oldPanels = panelBlocks(width, true);
            var smoothPanels = panelBlocks(width, false);
            var ogive = styles.get(NoseConeProfile.OGIVE);
            cases.add(new Scenario("panel-before-" + width, "Baseline panels / " + width + " m",
                    () -> panel(oldPanels, width, null, Axis.X)));
            cases.add(new Scenario("panel-smooth-" + width, "Smooth panels / " + width + " m",
                    () -> panel(smoothPanels, width, ogive, Axis.X)));
            // Check the alternate cut through the same outline before measuring the pictured default.
            var alternate = panel(smoothPanels, width, ogive, Axis.Z);
            var direction = alternate.panel().ejections().getLast().direction();
            check(direction.x > Math.abs(direction.z), "Alternate seam should eject along X");
        }
        return List.copyOf(cases);
    }

    private static void registerFixtureBlocks() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            Registry.register(registry, BlockSpaceProgram.FUEL_TANK.getId(), new FuelTankBlock(BlockBehaviour.Properties.of()));
            Registry.register(registry, BlockSpaceProgram.FAIRING_BASE.getId(),
                    new FairingBaseBlock(BlockBehaviour.Properties.of()));
            Registry.register(registry, BlockSpaceProgram.FAIRING_PANEL.getId(), new FairingPanelBlock(BlockBehaviour.Properties.of()));
        } finally {
            registry.freeze();
        }
        var tags = new HashMap<TagKey<Block>, List<Holder<Block>>>();
        registry.getTagNames().forEach(tag -> tags.put(tag, registry.getTag(tag).orElseThrow().stream().toList()));
        tags.put(HullFairings.PANELS, List.of(BlockSpaceProgram.FAIRING_PANEL.get().builtInRegistryHolder()));
        registry.bindTags(tags);
    }

    private static Map<BlockPos, BlockState> tanks(int width, int top) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var tank = BlockSpaceProgram.FUEL_TANK.get().defaultBlockState()
                .setValue(FuelTankBlock.TANK_SHAPE, Shape.SMOOTH)
                .setValue(FuelTankBlock.COLOR, DyeColor.WHITE);
        for (int y = top - 4; y < top; y++) {
            layer(blocks, width, y, false, tank);
        }
        return blocks;
    }

    private static void layer(Map<BlockPos, BlockState> blocks, int width, int y, boolean hollow, BlockState state) {
        int half = width / 2;
        for (int x = -half; x < width - half; x++) {
            for (int z = -half; z < width - half; z++) {
                if (!hollow || Math.abs(x) == half || Math.abs(z) == half) {
                    blocks.put(new BlockPos(x, y, z), state);
                }
            }
        }
    }

    private static Payload cargo(int width) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < 3; y++) {
            layer(blocks, width, y, false, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        var size = new BlockPos(width, 3, width);
        var summary = HullRegion.capture(blocks, BlockPos.ZERO).summary();
        var part = new Part(size, summary.properties(), Vec3.atLowerCornerOf(size).scale(0.5), summary.inertia(),
                summary.types(), List.of(), List.of(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        var tank = tanks(3, BASE.getY());
        tank.put(BASE, BlockSpaceProgram.FAIRING_BASE.get().defaultBlockState());
        return new Payload(width, part, tank);
    }

    private static Trial envelope(Payload cargo, @Nullable StyleValues style, boolean originalNose) {
        var support = Node.hull(HullRegion.capture(cargo.structure(), BlockPos.ZERO), BlockPos.ZERO);
        var relativeBounds = new AABB(-cargo.width() / 2.0, 0, -cargo.width() / 2.0,
                cargo.width() / 2.0, 3, cargo.width() / 2.0);
        var tank = SmoothTankHulls.layout(new ShipDesign(List.of(support), List.of(), 1)).shells().getFirst().shell();
        var material = ShellMaterial.get(Kind.FAIRING);
        AABB bounds;
        RevolvedProfile profile;
        double baseRadius, rise, drag;
        Envelope controls = null;
        if (style == null) {
            // Keep the pre-#415 baseline independent of the production envelope fitter.
            baseRadius = Math.hypot(1.5, 1.5);
            double radius = Math.max(baseRadius, Math.hypot(relativeBounds.maxX, relativeBounds.maxZ) + 0.25);
            var body = new ArrayList<RevolvedProfile.Ring>();
            body.add(new RevolvedProfile.Ring(0, baseRadius));
            if (radius > baseRadius) {
                body.add(new RevolvedProfile.Ring(0, radius));
            }
            body.add(new RevolvedProfile.Ring(3, radius));
            profile = FairingShapeProfile.withOriginalNose(new RevolvedProfile(body));
            bounds = relativeBounds;
            rise = 0;
            drag = material.dragCoefficient();
        } else {
            baseRadius = deckRadius(cargo.structure());
            double required = FairingShapeProfile.payloadRadius((x, z) ->
                    Math.max(x * relativeBounds.minX, x * relativeBounds.maxX)
                            + Math.max(z * relativeBounds.minZ, z * relativeBounds.maxZ));
            var fit = FairingShapeProfile.fit(BASE.getY(), baseRadius, required, 3, style.style(), style.ratio(), style.drag());
            bounds = relativeBounds.move(0, fit.floor(), 0);
            profile = originalNose ? fit.originalNose() : fit.profile();
            rise = fit.rise();
            drag = originalNose ? material.dragCoefficient() : fit.drag();
            controls = originalNose ? null : fit;
        }
        var payload = payloadDesign(support, cargo.part(), bounds);
        var shell = RevolvedShell.create(Kind.FAIRING, profile, new ShellMaterial(material.surfaceDensity(),
                material.volumeDensity(), material.heatResistance(), drag, material.fuelDensity()));
        var nodes = new ArrayList<>(payload.nodes());
        var links = new ArrayList<>(payload.links());
        for (var side : List.of(Direction.SOUTH, Direction.NORTH)) {
            var pose = new PartPose(PartPose.snap(AXIS), PartPose.align(Direction.UP, Direction.SOUTH, Direction.UP, side));
            links.add(new Link(new Endpoint(0, -1, Direction.UP, AXIS),
                    new Endpoint(nodes.size(), -1, Direction.DOWN, Vec3.ZERO), true, true, 0));
            nodes.add(new Node(null, pose, -1, -1, null, shell));
        }
        return new Trial(tank.profile(), tank.baseY(), bounds, new ShipDesign(nodes, links, 1), baseRadius, profile.radius(),
                rise, null, controls, drag);
    }

    private static double deckRadius(Map<BlockPos, BlockState> structure) {
        var layer = structure.keySet().stream().filter(pos -> pos.getY() == BASE.getY()).toList();
        if (layer.size() == 1) {
            var below = structure.keySet().stream().filter(pos -> pos.getY() == BASE.getY() - 1).toList();
            if (!below.isEmpty()) {
                layer = below;
            }
        }
        return FairingShapeProfile.deckRadius(layer.stream()
                .map(pos -> new Cell(pos.getX(), pos.getY(), pos.getZ())).toList(), AXIS.x, AXIS.z);
    }

    private static ShipDesign payloadDesign(Node support, Part part, AABB bounds) {
        var lower = new Vec3(bounds.minX + AXIS.x, bounds.minY, bounds.minZ + AXIS.z);
        var pose = new PartPose(PartPose.snap(lower), PartPose.ROOT.rotation());
        var payload = Node.placed(part, pose);
        var attachment = AXIS.add(0, bounds.minY, 0);
        var link = new Link(new Endpoint(0, -1, Direction.UP, AXIS),
                new Endpoint(1, -1, Direction.DOWN, pose.localPoint(attachment)), true, true, 0);
        return new ShipDesign(List.of(support, payload), List.of(link), 1);
    }

    private static Map<BlockPos, BlockState> panelBlocks(int width, boolean pointed) {
        var structure = tanks(width, 0);
        var panel = BlockSpaceProgram.FAIRING_PANEL.get().defaultBlockState()
                .setValue(FairingPanelBlock.SHAPE, Shape.ROUNDED)
                .setValue(FairingPanelBlock.COLOR, DyeColor.WHITE);
        for (int y = 0; y < 4; y++) {
            layer(structure, width, y, true, panel);
        }
        layer(structure, width, 4, false, panel);
        if (width == 5) {
            layer(structure, 3, 5, false, panel);
        }
        if (pointed) {
            layer(structure, 1, width == 5 ? 6 : 5, false, panel);
        }
        return structure;
    }

    private static Trial panel(Map<BlockPos, BlockState> structure, int width, @Nullable StyleValues nose, Axis seam) {
        var partition = HullAssembly.split(structure, BlockPos.ZERO, Map.of(new BlockPos(-width / 2, 0, -width / 2), seam));
        var nodes = partition.regions().stream().map(region -> Node.hull(HullRegion.capture(region, BlockPos.ZERO),
                BlockPos.ZERO)).toList();
        var links = new ArrayList<Link>();
        partition.cuts().forEach((pair, cut) -> {
            CutFace face = cut.iterator().next();
            links.add(new Link(new Endpoint(pair.first(), -1, face.normal(), face.center()),
                    new Endpoint(pair.second(), -1, face.normal().getOpposite(), face.center()),
                    true, true, 0, List.copyOf(cut)));
        });
        var design = new ShipDesign(nodes, links, 1);
        var group = HullFairings.groups(design).getFirst();
        check(group.valid() && group.axis() == Direction.UP && group.nodes().size() == 2,
                "The stock panel partition must produce two supported lobes");
        var side = HullFairings.ejectionAxis(group.axis(), seam);
        var ejections = group.ejections(design).stream()
                .sorted(Comparator.comparingDouble(ejection -> side.choose(
                        ejection.direction().x, ejection.direction().y, ejection.direction().z))).toList();
        check(ejections.getFirst().direction().dot(ejections.getLast().direction()) < -0.99,
                "The two lobes should move away from one another");
        var owners = new HashMap<BlockPos, Integer>();
        for (int i = 0; i < ejections.size(); i++) {
            int half = i;
            int node = ejections.get(i).node();
            partition.regions().get(node).keySet().forEach(pos -> owners.put(pos, half));
        }
        RevolvedProfile wall = null;
        if (nose != null) {
            var outline = owners.keySet().stream().map(pos -> new Cell(pos.getX(), pos.getY(), pos.getZ()))
                    .collect(Collectors.toSet());
            var column = FairingShapeProfile.panelColumns(outline).getFirst();
            check(column.axis().x() == AXIS.x && column.axis().z() == AXIS.z && column.baseY() == 0,
                    "Smooth panels must share the tank's axis");
            wall = FairingShapeProfile.withNose(column.profile(), nose.style(), nose.ratio());
        }
        double halfWidth = width == 3 ? 0.25 : 1;
        var bounds = new AABB(-halfWidth, 0, -halfWidth, halfWidth, 3, halfWidth);
        var tank = SmoothTankHulls.layout(design).shells().getFirst().shell();
        var panels = new Panel(structure, Map.copyOf(owners), ejections, wall);
        return new Trial(tank.profile(), tank.baseY(), bounds, design, width / 2.0, width / 2.0, 0, panels, null, 0.30);
    }

    public static List<Quad> envelopeMesh(Node node) {
        Vec3 position = node.point(Vec3.ZERO);
        return node.shell().mesh().stream().map(quad -> new Quad(vertex(node, position, quad.a()),
                vertex(node, position, quad.b()), vertex(node, position, quad.c()), vertex(node, position, quad.d()))).toList();
    }

    private static Vertex vertex(Node node, Vec3 origin, Vertex vertex) {
        var coord = vertex.position();
        var normal = vertex.normal();
        return new Vertex(point(node.point(new Vec3(coord.x(), coord.y(), coord.z())).subtract(AXIS)),
                point(node.point(new Vec3(normal.x(), normal.y(), normal.z())).subtract(origin)));
    }

    public static List<Projected> project(Trial trial) {
        var projection = ShipAerodynamics.project(trial.design(), ignored -> false);
        var result = new ArrayList<Projected>();
        int size = trial.design().nodes().size();
        for (var side : AeroProjection.Side.values()) {
            var direction = new Vector3d().setComponent(side.axis, side.sign);
            double area = projection.area(side);
            double fairingArea = projection.exposedArea(side, size - 2) + projection.exposedArea(side, size - 1);
            result.add(new Projected(side.name(), area, fairingArea, projection.dragArea(direction) / area));
        }
        return List.copyOf(result);
    }

    public static void verifyControls(Trial trial) {
        if (trial.controls() != null) {
            var decoded = GSON.fromJson(GSON.toJson(trial.controls()), Envelope.class);
            check(decoded.equals(trial.controls()) && decoded.profile().equals(trial.controls().profile()),
                    "The prototype controls must preserve the selected style, drag and shape");
        }
    }

    public static Point point(Vec3 pos) {
        return new Point(pos.x, pos.y, pos.z);
    }

    public static void check(boolean valid, String message) {
        if (!valid) {
            throw new IllegalStateException(message);
        }
    }

    private static StyleValues styleValues(NoseConeProfile style) throws IOException {
        String path = "/data/blockspaceprogram/nose_cone_style/" + style.name().toLowerCase(Locale.ROOT) + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                FairingShapeTrial.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
            var values = JsonParser.parseReader(reader).getAsJsonObject();
            return new StyleValues(style, values.get("length_ratio").getAsDouble(), values.get("drag_coefficient").getAsDouble());
        }
    }

    public record Scenario(String id, String title, Supplier<Trial> assemble) {}

    public record Trial(RevolvedProfile tank, int tankBase, AABB cargo, ShipDesign design,
                        double base, double radius, double rise, @Nullable Panel panel,
                        @Nullable Envelope controls, double drag) {}

    public record Panel(Map<BlockPos, BlockState> structure, Map<BlockPos, Integer> halves,
                        List<HullFairings.Ejection> ejections, @Nullable RevolvedProfile profile) {}

    public record Projected(String direction, double area, double fairingArea, double effectiveDrag) {}

    private record Payload(int width, Part part, Map<BlockPos, BlockState> structure) {}

    private record StyleValues(NoseConeProfile style, double ratio, double drag) {}
}
