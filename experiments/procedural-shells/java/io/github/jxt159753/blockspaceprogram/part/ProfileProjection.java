package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import java.util.List;
import java.util.function.UnaryOperator;

/** Samples the six orthographic views at quarter-metre cell centres. */
public final class ProfileProjection {
    private static final int CELLS_PER_METRE = 4;
    private static final double EPSILON = 1e-9;

    private ProfileProjection() {}

    public static void rasterize(List<Quad> mesh, UnaryOperator<Point> transform, FaceConsumer consumer) {
        for (var quad : mesh) {
            var a = transform.apply(quad.a().position());
            var b = transform.apply(quad.b().position());
            var c = transform.apply(quad.c().position());
            var d = transform.apply(quad.d().position());
            for (int axis = 0; axis < 3; axis++) {
                triangle(axis, a, b, c, consumer);
                triangle(axis, c, d, a, consumer);
            }
        }
    }

    private static void triangle(int axis, Point a, Point b, Point c, FaceConsumer consumer) {
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        double au = coordinate(a, u), av = coordinate(a, v);
        double bu = coordinate(b, u), bv = coordinate(b, v);
        double cu = coordinate(c, u), cv = coordinate(c, v);
        double det = (bu - au) * (cv - av) - (cu - au) * (bv - av);
        if (Math.abs(det) < EPSILON) {
            return;
        }
        int minU = firstCell(Math.min(au, Math.min(bu, cu)));
        int maxU = lastCell(Math.max(au, Math.max(bu, cu)));
        int minV = firstCell(Math.min(av, Math.min(bv, cv)));
        int maxV = lastCell(Math.max(av, Math.max(bv, cv)));
        double az = coordinate(a, axis), bz = coordinate(b, axis), cz = coordinate(c, axis);
        for (int i = minU; i <= maxU; i++) {
            double du = i + 0.5 - au;
            for (int j = minV; j <= maxV; j++) {
                double dv = j + 0.5 - av;
                double p = (du * (cv - av) - dv * (cu - au)) / det;
                double q = ((bu - au) * dv - (bv - av) * du) / det;
                if (p >= -EPSILON && q >= -EPSILON && p + q <= 1 + EPSILON) {
                    double depth = az + p * (bz - az) + q * (cz - az);
                    consumer.face(axis, true, (int) Math.ceil(depth - EPSILON), i, j);
                    consumer.face(axis, false, (int) Math.floor(depth + EPSILON), i, j);
                }
            }
        }
    }

    private static int firstCell(double low) {
        return (int) Math.ceil(low - 0.5 - EPSILON);
    }

    private static int lastCell(double high) {
        return (int) Math.floor(high - 0.5 + EPSILON);
    }

    private static double coordinate(Point point, int axis) {
        return CELLS_PER_METRE * switch (axis) {
            case 0 -> point.x();
            case 1 -> point.y();
            default -> point.z();
        };
    }

    @FunctionalInterface
    public interface FaceConsumer {
        void face(int axis, boolean positive, int depth, int u, int v);
    }
}