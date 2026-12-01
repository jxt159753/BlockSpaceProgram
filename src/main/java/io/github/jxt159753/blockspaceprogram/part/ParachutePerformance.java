package io.github.jxt159753.blockspaceprogram.part;

/** Drag areas in square meters, deployment speed in meters per second, height in meters, and time in seconds. */
public record ParachutePerformance(double semiDragArea, double dragArea, double minRelativeDensity,
        double maxDeploySpeed, double fullDeployHeight, double openingTime) {
    public static double terminalSpeed(double mass, double gravity, double density, double dragArea) {
        return Math.sqrt(2 * mass * gravity / (density * dragArea));
    }
}
