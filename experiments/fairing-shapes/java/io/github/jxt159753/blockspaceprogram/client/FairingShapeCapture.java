package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.check;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial;
import io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.Panel;
import io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.Scenario;
import io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.Trial;
import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import io.github.jxt159753.blockspaceprogram.part.FairingShapeProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

public final class FairingShapeCapture {
    private static final double EPSILON = 1e-8;
    private static final int GROUPS = 11;
    private static final int PER_GROUP = 30;

    // Keep timed results observable to the JVM without putting mesh generation in the benchmark.
    private static volatile Trial assembled;

    private FairingShapeCapture() {}

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        Files.createDirectories(output);
        var cases = FairingShapeTrial.scenarios();
        var timing = benchmark(cases);
        var modelId = ResourceLocation.fromNamespaceAndPath("blockspaceprogram", "block/fairing_panel");
        var ctor = FairingPanelModel.class.getDeclaredConstructor(BakedModel.class);
        ctor.setAccessible(true);
        try (var contents = new SpriteContents(modelId, new FrameSize(16, 16), new NativeImage(16, 16, true),
                ResourceMetadata.EMPTY)) {
            var model = ctor.newInstance(new SimpleBakedModel(List.of(), Map.of(), false, false, false,
                    new CaptureSprite(contents), ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY));
            capture(output, cases, timing, model);
        }
    }

    private static double[][] benchmark(List<Scenario> cases) {
        var samples = new double[cases.size()][GROUPS];
        for (int round = -5; round < GROUPS; round++) {
            for (int sequence = 0; sequence < cases.size(); sequence++) {
                int index = (sequence + round + cases.size()) % cases.size();
                var scenario = cases.get(index);
                long start = System.nanoTime();
                for (int attempt = 0; attempt < PER_GROUP; attempt++) {
                    assembled = scenario.assemble().get();
                }
                if (round >= 0) {
                    samples[index][round] = (System.nanoTime() - start) / (PER_GROUP * 1e6);
                }
            }
        }
        for (var sample : samples) {
            Arrays.sort(sample);
        }
        return samples;
    }

    private static void capture(Path output, List<Scenario> cases, double[][] timing, FairingPanelModel model) throws Exception {
        var summary = new StringBuilder("scene,base_radius_m,max_radius_m,flare_height_m,payload_floor_m,"
                + "clearance_lower_bound_m,mesh_vertices,assembly_median_ms,assembly_p90_ms,max_flare_angle_deg\n");
        var aero = new StringBuilder("scene,direction,ship_area_m2,fairing_exposed_area_m2,style_cd,ship_effective_cd\n");
        var separation = new StringBuilder("scene,lobe,vertices,direction_x,direction_z,clearance_after_m,mesh_preserved\n");
        for (int i = 0; i < cases.size(); i++) {
            var scenario = cases.get(i);
            var trial = scenario.assemble().get();
            FairingShapeTrial.verifyControls(trial);
            var halves = mesh(trial, model);
            double clearance = clearanceBound(halves, trial.cargo());
            if (trial.cargo().minY > 0) {
                var stand = new AABB(-0.5, 0, -0.5, 0.5, trial.cargo().minY, 0.5);
                clearance = Math.min(clearance, clearanceBound(halves, stand));
            }
            if (scenario.id().equals("base-before-3")) {
                check(clearance < EPSILON, "Expected a stock zero-rise flare at the 3 m payload's corner");
                check(touchesBottomCorner(halves, trial.cargo()), "Expected the stock mesh to meet the lower payload corner");
            } else {
                check(clearance >= FairingShapeProfile.CLEARANCE - EPSILON, scenario.id() + " has insufficient clearance: " + clearance);
            }
            int vertices = halves.stream().mapToInt(half -> half.size() * 4).sum();
            double base = trial.panel() == null ? trial.base() : maxRadius(halves, true);
            double radius = trial.panel() == null ? trial.radius() : maxRadius(halves, false);
            double angle = trial.panel() == null && trial.radius() > trial.base()
                    ? Math.toDegrees(Math.atan2(1.5 * (trial.radius() - trial.base()), trial.rise())) : 0;
            summary.append(String.format(Locale.ROOT, "%s,%.6f,%.6f,%.6f,%.6f,%.6f,%d,%.6f,%.6f,%.3f%n",
                    scenario.id(), base, radius, trial.rise(), trial.cargo().minY,
                    clearance, vertices, timing[i][GROUPS / 2], timing[i][(int) Math.ceil(0.9 * GROUPS) - 1], angle));
            if (trial.controls() != null || scenario.id().equals("base-before-3")) {
                for (var view : FairingShapeTrial.project(trial)) {
                    aero.append(String.format(Locale.ROOT, "%s,%s,%.4f,%.4f,%.4f,%.6f%n", scenario.id(),
                            view.direction(), view.area(), view.fairingArea(), trial.drag(), view.effectiveDrag()));
                }
            }
            System.out.printf(Locale.ROOT, "%s  %d vertices  clearance >= %.4f m%n", scenario.id(), vertices, clearance);
            var ejected = displaced(trial.panel(), halves, trial.cargo(), scenario.id(), separation);
            FairingShapeView.capture(output, scenario, trial, halves, ejected, base, radius, clearance);
        }
        Files.writeString(output.resolve("measurements.csv"), summary);
        Files.writeString(output.resolve("projections.csv"), aero);
        Files.writeString(output.resolve("separation.csv"), separation);
    }

    private static double maxRadius(List<List<Quad>> halves, boolean atBase) {
        return halves.stream().flatMap(List::stream).flatMap(quad -> vertices(quad).stream()).map(Vertex::position)
                .filter(point -> !atBase || Math.abs(point.y()) < EPSILON)
                .mapToDouble(point -> Math.hypot(point.x(), point.z())).max().orElseThrow();
    }

    private static List<List<Quad>> mesh(Trial trial, FairingPanelModel model) {
        var panel = trial.panel();
        if (panel == null) {
            return trial.design().nodes().reversed().subList(0, 2).stream().map(FairingShapeTrial::envelopeMesh).toList();
        }
        if (panel.profile() != null) {
            return List.of(panel.profile().mesh(Math.PI, Math.PI, false), panel.profile().mesh(0, Math.PI, false));
        }

        var blocks = panel.structure().entrySet().stream()
                .map(entry -> new StructureBlock(entry.getKey(), entry.getValue())).toList();
        var view = new PartBlockView(blocks, -4, 12);
        var halves = List.of(new ArrayList<Quad>(), new ArrayList<Quad>());
        var random = RandomSource.create(395);
        for (var pos : panel.halves().keySet().stream().sorted().toList()) {
            var state = view.getBlockState(pos);
            var data = model.getModelData(view, pos, state, ModelData.EMPTY);
            var offset = Vec3.atLowerCornerOf(pos).subtract(FairingShapeTrial.AXIS);
            var half = halves.get(panel.halves().get(pos));
            for (var side : Direction.values()) {
                for (var baked : model.getQuads(state, side, random, data, null)) {
                    int[] vertices = baked.getVertices();
                    int stride = vertices.length / 4;
                    half.add(new Quad(unpack(vertices, 0, offset), unpack(vertices, stride, offset),
                            unpack(vertices, 2 * stride, offset), unpack(vertices, 3 * stride, offset)));
                }
            }
        }
        return halves.stream().map(List::copyOf).toList();
    }

    private static Vertex unpack(int[] vertices, int i, Vec3 offset) {
        var pos = new Point(Float.intBitsToFloat(vertices[i]) + offset.x,
                Float.intBitsToFloat(vertices[i + 1]) + offset.y, Float.intBitsToFloat(vertices[i + 2]) + offset.z);
        int packed = vertices[i + 7];
        var normal = new Point((byte) packed / 127.0, (byte) (packed >> 8) / 127.0, (byte) (packed >> 16) / 127.0);
        return new Vertex(pos, normal);
    }

    private static List<List<Quad>> displaced(Panel panel, List<List<Quad>> halves, AABB cargo, String scene, StringBuilder csv) {
        if (panel == null || panel.profile() == null) {
            return List.of();
        }
        var result = new ArrayList<List<Quad>>();
        for (int i = 0; i < halves.size(); i++) {
            var direction = panel.ejections().get(i).direction();
            var delta = direction.scale(2);
            var before = halves.get(i);
            var moved = before.stream().map(quad -> translate(quad, delta)).toList();
            for (int q = 0; q < before.size(); q++) {
                var restored = translate(moved.get(q), delta.reverse());
                var original = vertices(before.get(q));
                var restoredVertices = vertices(restored);
                for (int v = 0; v < 4; v++) {
                    var a = restoredVertices.get(v);
                    var b = original.get(v);
                    check(a.normal().equals(b.normal()) && vec(a.position()).distanceTo(vec(b.position())) < EPSILON,
                            scene + " changed shape during separation");
                }
            }
            double clearance = moved.stream().mapToDouble(quad -> clearanceBound(quad, cargo)).min().orElseThrow();
            check(clearance >= FairingShapeProfile.CLEARANCE - EPSILON, scene + " lost clearance after separation");
            csv.append(String.format(Locale.ROOT, "%s,%d,%d,%.6f,%.6f,%.6f,true%n",
                    scene, i, moved.size() * 4, direction.x, direction.z, clearance));
            result.add(moved);
        }
        return List.copyOf(result);
    }

    private static double clearanceBound(List<List<Quad>> halves, AABB box) {
        return halves.stream().flatMap(List::stream).mapToDouble(quad -> clearanceBound(quad, box)).min().orElseThrow();
    }

    private static double clearanceBound(Quad quad, AABB box) {
        var points = vertices(quad).stream().map(Vertex::position).map(FairingShapeCapture::vec).toList();
        var a = points.get(0);
        var b = points.get(1).subtract(a);
        var normal = b.cross(points.get(3).subtract(a)).normalize();
        if (normal.lengthSqr() == 0) {
            normal = b.cross(points.get(2).subtract(a)).normalize();
        }
        // Separation along any unit axis bounds Euclidean separation from below.
        return Math.max(gap(points, box, normal), Math.max(gap(points, box, new Vec3(1, 0, 0)),
                Math.max(gap(points, box, new Vec3(0, 1, 0)), gap(points, box, new Vec3(0, 0, 1)))));
    }

    private static double gap(List<Vec3> points, AABB box, Vec3 n) {
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (var point : points) {
            double d = point.dot(n);
            min = Math.min(d, min);
            max = Math.max(d, max);
        }
        double middle = box.getCenter().dot(n);
        double radius = (Math.abs(n.x) * box.getXsize() + Math.abs(n.y) * box.getYsize() + Math.abs(n.z) * box.getZsize()) / 2;
        return Math.max(0, Math.max(min - middle - radius, middle - radius - max));
    }

    private static boolean touchesBottomCorner(List<List<Quad>> halves, AABB box) {
        var corner = new Vec3(box.maxX, box.minY, box.maxZ);
        return halves.stream().flatMap(List::stream).flatMap(quad -> vertices(quad).stream())
                .anyMatch(vertex -> vec(vertex.position()).distanceTo(corner) < EPSILON);
    }

    static Quad translate(Quad quad, Vec3 delta) {
        return new Quad(translate(quad.a(), delta), translate(quad.b(), delta),
                translate(quad.c(), delta), translate(quad.d(), delta));
    }

    private static Vertex translate(Vertex vertex, Vec3 delta) {
        return new Vertex(FairingShapeTrial.point(vec(vertex.position()).add(delta)), vertex.normal());
    }

    static List<Vertex> vertices(Quad quad) {
        return List.of(quad.a(), quad.b(), quad.c(), quad.d());
    }

    static Vec3 vec(Point point) {
        return new Vec3(point.x(), point.y(), point.z());
    }

    private static final class CaptureSprite extends TextureAtlasSprite {
        CaptureSprite(SpriteContents contents) {
            super(TextureAtlas.LOCATION_BLOCKS, contents, contents.width(), contents.height(), 0, 0);
        }
    }
}
