package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Side;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.PartSolarPanel;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A mount in ship coordinates. Its index is stable within one layout. */
public record ShipSolarPanel(int node, int index, Vec3 root, Direction facing, Direction normal, double scale,
                             PartSolarPanel.Performance performance) {
    private static final int SWEEP_STEPS = 24;

    public static List<ShipSolarPanel> mounts(ShipDesign design) {
        var mounts = new ArrayList<ShipSolarPanel>();
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            var rotation = node.pose().rotation();
            double scale = node.part() == null ? 1 : node.part().scale();
            for (var panel : node.solarPanels()) {
                mounts.add(new ShipSolarPanel(i, mounts.size(), node.point(panel.root()), rotation.rotate(panel.facing()),
                        rotation.rotate(PartSolarPanel.positive(panel.axis())), scale, panel.performance()));
            }
        }
        return List.copyOf(mounts);
    }

    public double length() {
        return scale * performance.length();
    }

    public Vec3 extension() {
        return Vec3.atLowerCornerOf(facing.getNormal());
    }

    public Vec3 normalVector() {
        return Vec3.atLowerCornerOf(normal.getNormal());
    }

    public AABB extendedBounds() {
        Vec3 across = extension().cross(normalVector()).scale(scale / 2);
        Vec3 tip = root.relative(facing, length());
        return new AABB(root, tip).inflate(Math.abs(across.x), Math.abs(across.y), Math.abs(across.z));
    }

    Exposure exposure(Grid depth) {
        var positive = Side.of(normal.getAxis().ordinal(), normal.getAxisDirection().getStep());
        var bounds = extendedBounds();
        double plane = component(root, positive.axis);
        double u0 = minimum(bounds, positive.uAxis);
        double v0 = minimum(bounds, positive.vAxis);
        double u1 = maximum(bounds, positive.uAxis);
        double v1 = maximum(bounds, positive.vAxis);
        var negative = Side.of(positive.axis, -positive.sign);
        return new Exposure(depth.visibleFraction(positive, plane, u0, v0, u1, v1),
                depth.visibleFraction(negative, plane, u0, v0, u1, v1));
    }

    static Grid depth(ShipDesign design, Map<BlockPos, Cell> collisionCells) {
        var grid = new Grid();
        for (var node : design.nodes()) {
            if (node.hull() != null) {
                var origin = node.hullOrigin();
                node.hull().forEach((pos, material) -> {
                    var cell = origin.offset(pos).multiply(4);
                    grid.addBlock(cell.getX(), cell.getY(), cell.getZ(), 4, 0, 0);
                });
            }
        }
        collisionCells.forEach((pos, cell) -> {
            var min = pos.multiply(4).offset(cell.min());
            var span = cell.max().subtract(cell.min());
            grid.addBox(min.getX(), min.getY(), min.getZ(), span.getX(), span.getY(), span.getZ(), 0, 0);
        });
        return grid;
    }

    static Map<BlockPos, Cell> collisionCells(ShipDesign design) {
        var cells = new LinkedHashMap<BlockPos, Cell>();
        for (var node : design.nodes()) {
            if (node.part() != null) {
                var part = ShipCollisionLayout.rasterize(node.part(), node.pose().origin(), node.pose().rotation());
                ShipCollisionLayout.addPart(cells, part, 0);
            } else if (NoseConeAssembly.isNose(node)) {
                var cell = new Cell(BlockPos.ZERO, new BlockPos(4, 4, 4), 0);
                NoseConeAssembly.cells(node).forEach(pos -> cells.put(pos, cell));
            }
        }
        return cells;
    }

    public static Preview preview(ShipDesign design) {
        var mounts = mounts(design);
        var conflicts = new BitSet();
        if (mounts.isEmpty()) {
            return new Preview(mounts, conflicts, 0, 0);
        }
        var cells = collisionCells(design);
        var grid = depth(design, cells);
        var solids = new ArrayList<AABB>();
        for (var node : design.nodes()) {
            if (node.hull() != null) {
                node.hull().forEach((pos, material) -> solids.add(new AABB(node.hullOrigin().offset(pos))));
            }
        }
        cells.forEach((pos, cell) -> solids.add(new AABB(
                Vec3.atLowerCornerOf(pos).add(Vec3.atLowerCornerOf(cell.min()).scale(0.25)),
                Vec3.atLowerCornerOf(pos).add(Vec3.atLowerCornerOf(cell.max()).scale(0.25)))));
        var sweeps = mounts.stream().map(ShipSolarPanel::sweep).toList();
        double rated = 0;
        var faces = new double[6];
        for (var panel : mounts) {
            int index = panel.index();
            var sweep = sweeps.get(index);
            var mountCenter = panel.root().relative(panel.facing().getOpposite(), panel.scale() / 2);
            for (var solid : solids) {
                if (sweep.bounds().intersects(solid) && !solid.contains(mountCenter)
                        && sweep.sections().stream().anyMatch(section -> section.intersects(solid))) {
                    conflicts.set(index);
                    break;
                }
            }
            for (int other = 0; other < index; other++) {
                var neighbor = sweeps.get(other);
                if (sweep.bounds().intersects(neighbor.bounds()) && overlap(sweep.sections(), neighbor.sections())) {
                    conflicts.set(index);
                    conflicts.set(other);
                }
            }
            rated += panel.performance().power();
            panel.exposure(grid).addPower(panel, faces);
        }
        double best = 0;
        for (double power : faces) {
            best = Math.max(best, power);
        }
        return new Preview(mounts, conflicts, rated, best);
    }

    private static boolean overlap(List<AABB> first, List<AABB> second) {
        for (var section : first) {
            for (var other : second) {
                if (section.intersects(other)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Sweep sweep() {
        var sections = new ArrayList<AABB>();
        var bounds = new AABB(root, root);
        Vec3 forward = extension();
        Vec3 up = normalVector();
        Vec3 across = forward.cross(up).scale(scale / 2 - 1e-7);
        for (int sample = 0; sample <= SWEEP_STEPS; sample++) {
            for (var section : SolarPanelDeployment.sections(sample / (double) SWEEP_STEPS, scale, length())) {
                Vec3 center = root.add(forward.scale(section.along())).add(up.scale(section.normal()));
                Vec3 axis = forward.scale(Math.cos(section.angle())).add(up.scale(Math.sin(section.angle())));
                Vec3 longEdge = axis.scale(section.length() / 2);
                Vec3 thick = axis.cross(across.normalize()).scale(SolarPanelDeployment.THICKNESS * scale / 2);
                var box = new AABB(center.subtract(longEdge), center.add(longEdge)).inflate(
                        Math.abs(thick.x) + Math.abs(across.x), Math.abs(thick.y) + Math.abs(across.y),
                        Math.abs(thick.z) + Math.abs(across.z));
                sections.add(box);
                bounds = bounds.minmax(box);
            }
        }
        return new Sweep(bounds, sections);
    }

    private static double minimum(AABB box, int axis) {
        return switch (axis) {
            case 0 -> box.minX;
            case 1 -> box.minY;
            default -> box.minZ;
        };
    }

    private static double maximum(AABB box, int axis) {
        return switch (axis) {
            case 0 -> box.maxX;
            case 1 -> box.maxY;
            default -> box.maxZ;
        };
    }

    private static double component(Vec3 v, int axis) {
        return switch (axis) {
            case 0 -> v.x;
            case 1 -> v.y;
            default -> v.z;
        };
    }

    record Exposure(double positive, double negative) {
        void addPower(ShipSolarPanel panel, double[] faces) {
            var side = Side.of(panel.normal().getAxis().ordinal(), panel.normal().getAxisDirection().getStep());
            faces[side.ordinal()] += panel.performance().power() * positive;
            faces[Side.of(side.axis, -side.sign).ordinal()] += panel.performance().power() * negative;
        }
    }

    private record Sweep(AABB bounds, List<AABB> sections) {}

    public record Preview(List<ShipSolarPanel> mounts, BitSet conflicts, double ratedPower, double bestPower) {}
}
