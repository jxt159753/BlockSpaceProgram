package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.Nullable;

/** Ballistic coast in the dimension frame. The effective drag area is frozen at the sample time. */
final class LandingPrediction {
    private static final double STEP = 0.25;
    private static final double HORIZON = 600;

    private LandingPrediction() {}

    record Impact(double x, double y, double z, double seconds, boolean estimated) {}

    /** Ground height is the first free Y. NaN denotes an unloaded column, never a request to load it. */
    record Environment(double seaLevel, double terrainTop, double handoffY,
                       DoubleUnaryOperator gravity, DoubleUnaryOperator density, DoubleBinaryOperator ground) {}

    static @Nullable Impact predict(Environment environment, double x, double y, double z,
            double vx, double vy, double vz, double areaPerMass) {
        return integrate(environment, x, y, z, vx, vy, vz, areaPerMass, STEP);
    }

    static @Nullable Impact integrate(Environment environment, double x, double y, double z,
            double vx, double vy, double vz, double areaPerMass, double step) {
        if (y > environment.handoffY() || !Double.isFinite(areaPerMass) || areaPerMass < 0 || !(step > 0)) {
            return null;
        }
        double ceiling = Math.max(environment.terrainTop(), environment.seaLevel());
        boolean estimated = false;
        int limit = (int) Math.floor(HORIZON / step);
        for (int i = 0; i < limit; i++) {
            // Split gravity into half kicks. Solve quadratic drag analytically between them,
            // so a light ship cannot reverse direction in one step under strong drag.
            double middleY = y + vy * step * 0.5;
            double kick = environment.gravity().applyAsDouble(middleY) * step * 0.5;
            double halfVy = vy - kick;
            double k = areaPerMass == 0 ? 0 : 0.5 * areaPerMass * environment.density().applyAsDouble(middleY);
            double drag = k == 0 ? 0 : k * Math.sqrt(vx * vx + halfVy * halfVy + vz * vz) * step;
            double travel = drag == 0 ? step : step * Math.log1p(drag) / drag;
            double nextX = x + vx * travel;
            double nextY = y + halfVy * travel;
            double nextZ = z + vz * travel;
            if (nextY > environment.handoffY()) {
                return null;
            }
            if (nextY <= ceiling) {
                double ground = environment.ground().applyAsDouble(nextX, nextZ);
                if (Double.isNaN(ground)) {
                    estimated = true;
                    ground = environment.seaLevel();
                }
                if (nextY <= ground) {
                    // A jump in the heightmap can put the previous point below the new column.
                    // In that case keep the point in the new column instead of extrapolating back.
                    double fraction = y > ground ? (y - ground) / (y - nextY) : 1;
                    return new Impact(x + fraction * (nextX - x), ground, z + fraction * (nextZ - z),
                            (i + fraction) * step, estimated);
                }
            }
            x = nextX;
            y = nextY;
            z = nextZ;
            double velocityScale = 1 / (1 + drag);
            vx *= velocityScale;
            vy = halfVy * velocityScale - kick;
            vz *= velocityScale;
        }
        return null;
    }
}
