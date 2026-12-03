package io.github.jxt159753.blockspaceprogram.part;

import java.util.List;

/** The attachment radius of a horizontal layer of distinct hull cells. */
public final class HullLayerRadius {
    private HullLayerRadius() {}

    public static double fit(List<Cell> layer, double axisX, double axisZ, int y, SmoothTankLayout.Result tanks) {
        for (var shell : tanks.shells()) {
            if (shell.axis().x() == axisX && shell.axis().z() == axisZ) {
                for (var tank : shell.layers()) {
                    if (tank.y() == y) {
                        return tank.radius();
                    }
                }
            }
        }
        return fit(layer, axisX, axisZ);
    }

    public static double fit(List<Cell> layer, double axisX, double axisZ) {
        int minX = layer.stream().mapToInt(Cell::x).min().orElseThrow();
        int maxX = layer.stream().mapToInt(Cell::x).max().orElseThrow();
        int minZ = layer.stream().mapToInt(Cell::z).min().orElseThrow();
        int maxZ = layer.stream().mapToInt(Cell::z).max().orElseThrow();
        int width = maxX - minX + 1;
        if (width == maxZ - minZ + 1 && layer.size() == (long) width * width
                && minX + width / 2.0 == axisX && minZ + width / 2.0 == axisZ) {
            return width / 2.0;
        }
        double radius = 0;
        for (var cell : layer) {
            double dx = Math.max(Math.abs(cell.x() - axisX), Math.abs(cell.x() + 1.0 - axisX));
            double dz = Math.max(Math.abs(cell.z() - axisZ), Math.abs(cell.z() + 1.0 - axisZ));
            radius = Math.max(radius, Math.hypot(dx, dz));
        }
        return radius;
    }

    public record Cell(int x, int z) {}
}
