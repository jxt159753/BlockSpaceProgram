package io.github.jxt159753.blockspaceprogram.assembly;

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
public record ShipSolarPanel(int node, int index, Vec3 root, Direction facing, Direction normal,
                             PartSolarPanel.Performance performance) {
    public static List<ShipSolarPanel> mounts(ShipDesign design) {
        var mounts = new ArrayList<ShipSolarPanel>();
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            var rotation = node.pose().rotation();
            for (var panel : node.solarPanels()) {
                mounts.add(new ShipSolarPanel(i, mounts.size(), node.point(panel.root()), rotation.rotate(panel.facing()),
                        rotation.rotate(PartSolarPanel.positive(panel.axis())), panel.performance()));
            }
        }
        return List.copyOf(mounts);
    }

    public double length() {
        return performance.length();
    }

    public Vec3 extension() {
        return Vec3.atLowerCornerOf(facing.getNormal());
    }

    public Vec3 normalVector() {
        return Vec3.atLowerCornerOf(normal.getNormal());
    }

    public AABB extendedBounds() {
        Vec3 across = extension().cross(normalVector()).scale(0.5);
        Vec3 tip = root.relative(facing, length());
        return new AABB(root, tip).inflate(Math.abs(across.x), Math.abs(across.y), Math.abs(across.z));
    }

    private AABB deployedCollisionBounds() {
        Vec3 thickness = normalVector().scale(SolarPanelDeployment.THICKNESS / 2);
        return extendedBounds().inflate(Math.abs(thickness.x), Math.abs(thickness.y), Math.abs(thickness.z));
    }

    private static Map<BlockPos, Cell> collisionCells(ShipDesign design) {
        var cells = new LinkedHashMap<BlockPos, Cell>();
        for (var node : design.nodes()) {
            if (node.part() != null) {
                var part = ShipCollisionLayout.rasterize(node.part(), node.pose().origin(), node.pose().rotation());
                ShipCollisionLayout.addPart(cells, part, 0);
            } else if (MarkerShellAssembly.hasCells(node)) {
                var cell = new Cell(BlockPos.ZERO, new BlockPos(4, 4, 4), 0);
                MarkerShellAssembly.cells(node).forEach(pos -> cells.put(pos, cell));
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
        var solids = new ArrayList<AABB>();
        for (var node : design.nodes()) {
            if (node.hull() != null) {
                node.hull().forEach((pos, material) -> solids.add(new AABB(node.hullOrigin().offset(pos))));
            }
        }
        collisionCells(design).forEach((pos, cell) -> solids.add(new AABB(
                Vec3.atLowerCornerOf(pos).add(Vec3.atLowerCornerOf(cell.min()).scale(0.25)),
                Vec3.atLowerCornerOf(pos).add(Vec3.atLowerCornerOf(cell.max()).scale(0.25)))));
        var wings = mounts.stream().map(ShipSolarPanel::deployedCollisionBounds).toList();
        var rated = new SolarPanelPower();
        for (var panel : mounts) {
            int index = panel.index();
            var wing = wings.get(index);
            if (solids.stream().anyMatch(wing::intersects)) {
                conflicts.set(index);
            }
            for (int other = 0; other < index; other++) {
                if (wing.intersects(wings.get(other))) {
                    conflicts.set(index);
                    conflicts.set(other);
                }
            }
            rated.add(panel.normal().getAxis().ordinal(), panel.performance().power());
        }
        return new Preview(mounts, conflicts, rated.total(), rated.best());
    }

    public record Preview(List<ShipSolarPanel> mounts, BitSet conflicts, double ratedPower, double bestPower) {}
}
