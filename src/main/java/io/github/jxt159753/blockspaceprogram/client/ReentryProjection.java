package io.github.jxt159753.blockspaceprogram.client;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Orthographic, quarter-block samples of the first surface reached by the oncoming flow. */
final class ReentryProjection {
    static final double CELL_SIZE = 0.25;
    private static final int DIRECTION_STEP = 5;
    private static final int POLE = 90 / DIRECTION_STEP;
    private static final double EPSILON = 1e-8;

    private ReentryProjection() {}

    record Box(Vector3dc min, Vector3dc max) {
        Box(double x, double y, double z, double maxX, double maxY, double maxZ) {
            this(new Vector3d(x, y, z), new Vector3d(maxX, maxY, maxZ));
        }

        double support(Vector3dc axis) {
            return axis.x() * (axis.x() < 0 ? min.x() : max.x())
                    + axis.y() * (axis.y() < 0 ? min.y() : max.y())
                    + axis.z() * (axis.z() < 0 ? min.z() : max.z());
        }

        Vector3d nearestSupport(Vector3dc wind, Vector3d point) {
            for (int axis = 0; axis < 3; axis++) {
                double component = wind.get(axis);
                double coordinate = Math.abs(component) < EPSILON ? Math.clamp(point.get(axis), min.get(axis), max.get(axis))
                        : component > 0 ? max.get(axis) : min.get(axis);
                point.setComponent(axis, coordinate);
            }
            return point;
        }
    }

    record DirectionBin(int azimuth, int elevation) {
        static DirectionBin of(Vector3dc wind) {
            int elevation = bin(Math.atan2(wind.y(), Math.hypot(wind.x(), wind.z())));
            int azimuth = Math.abs(elevation) == POLE ? 0 : Math.floorMod(bin(Math.atan2(wind.z(), wind.x())), 360 / DIRECTION_STEP);
            return new DirectionBin(azimuth, elevation);
        }

        private static int bin(double radians) {
            return (int) Math.round(Math.toDegrees(radians) / DIRECTION_STEP);
        }

        Frame frame() {
            double yaw = Math.toRadians(azimuth * DIRECTION_STEP);
            double pitch = Math.toRadians(elevation * DIRECTION_STEP);
            var wind = new Vector3d(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
            var reference = Math.abs(wind.y) > 0.95 ? new Vector3d(0, 0, 1) : new Vector3d(0, 1, 0);
            var span = wind.cross(reference, new Vector3d()).normalize();
            return new Frame(wind, span, wind.cross(span, new Vector3d()));
        }
    }

    record Frame(Vector3dc wind, Vector3dc span, Vector3dc rise) {
        Vector3d point(double u, double v, double depth) {
            return new Vector3d(span).mul(u).fma(v, rise).fma(depth, wind);
        }
    }

    record Hit(Box box, int axis, double face, double depth) {
        boolean coplanar(Hit other) {
            return other != null && axis == other.axis && face == other.face;
        }

        Vector3d point(Frame frame, double u, double v) {
            var point = frame.point(u, v, 0);
            point.fma((face - point.get(axis)) / frame.wind.get(axis), frame.wind);
            // A texel can straddle the edge of a face. Keep its corner on the box,
            // especially when an almost edge-on face would extrapolate far ahead.
            return point.max(box.min).min(box.max);
        }
    }

    record Surface(Frame frame, Long2ObjectOpenHashMap<Hit> cells, Vector3dc stagnation, double size) {
        Hit hit(int x, int y) {
            return cells.get(key(x, y));
        }
    }

    static Surface project(List<Box> boxes, DirectionBin direction) {
        Frame frame = direction.frame();
        var cells = new Long2ObjectOpenHashMap<Hit>();
        if (boxes.isEmpty()) {
            return new Surface(frame, cells, new Vector3d(), 0);
        }

        var negativeSpan = frame.span.negate(new Vector3d());
        var negativeRise = frame.rise.negate(new Vector3d());
        double minU = Double.POSITIVE_INFINITY;
        double minV = Double.POSITIVE_INFINITY;
        double maxU = Double.NEGATIVE_INFINITY;
        double maxV = Double.NEGATIVE_INFINITY;
        double front = Double.NEGATIVE_INFINITY;
        var ray = new Vector3d();
        for (Box box : boxes) {
            double left = -box.support(negativeSpan);
            double bottom = -box.support(negativeRise);
            double right = box.support(frame.span);
            double top = box.support(frame.rise);
            minU = Math.min(minU, left);
            minV = Math.min(minV, bottom);
            maxU = Math.max(maxU, right);
            maxV = Math.max(maxV, top);
            front = Math.max(front, box.support(frame.wind));
            for (int y = firstSample(bottom); y < endSample(top); y++) {
                for (int x = firstSample(left); x < endSample(right); x++) {
                    ray.set(frame.span).mul((x + 0.5) * CELL_SIZE).fma((y + 0.5) * CELL_SIZE, frame.rise);
                    long key = key(x, y);
                    Hit previous = cells.get(key);
                    Hit hit = intersect(box, frame.wind, ray, previous == null ? Double.NEGATIVE_INFINITY : previous.depth);
                    if (hit != null) {
                        cells.put(key, hit);
                    }
                }
            }
        }

        var center = frame.point((minU + maxU) * 0.5, (minV + maxV) * 0.5, front);
        var stagnation = new Vector3d();
        double nearest = Double.POSITIVE_INFINITY;
        for (Box box : boxes) {
            if (box.support(frame.wind) >= front - EPSILON) {
                var point = box.nearestSupport(frame.wind, new Vector3d(center));
                double distance = point.distanceSquared(center);
                if (distance < nearest) {
                    stagnation.set(point);
                    nearest = distance;
                }
            }
        }
        return new Surface(frame, cells, stagnation, Math.max(maxU - minU, maxV - minV));
    }

    private static Hit intersect(Box box, Vector3dc wind, Vector3dc ray, double previousDepth) {
        double near = Double.POSITIVE_INFINITY;
        double far = Double.NEGATIVE_INFINITY;
        double face = 0;
        int faceAxis = -1;
        for (int axis = 0; axis < 3; axis++) {
            double direction = wind.get(axis);
            double origin = ray.get(axis);
            double min = box.min.get(axis);
            double max = box.max.get(axis);
            if (Math.abs(direction) < EPSILON) {
                if (origin < min - EPSILON || origin > max + EPSILON) {
                    return null;
                }
                continue;
            }
            double windwardFace = direction > 0 ? max : min;
            double windwardDepth = (windwardFace - origin) / direction;
            if (windwardDepth < near) {
                near = windwardDepth;
                faceAxis = axis;
                face = windwardFace;
            }
            far = Math.max(far, ((direction > 0 ? min : max) - origin) / direction);
        }
        return near > previousDepth + EPSILON && near >= far - EPSILON ? new Hit(box, faceAxis, face, near) : null;
    }

    private static int firstSample(double coordinate) {
        return (int) Math.ceil(coordinate / CELL_SIZE - 0.5 - EPSILON);
    }

    private static int endSample(double coordinate) {
        return (int) Math.floor(coordinate / CELL_SIZE - 0.5 + EPSILON) + 1;
    }

    static long key(int x, int y) {
        return (long) y << 32 | Integer.toUnsignedLong(x ^ Integer.MIN_VALUE);
    }

    static int x(long key) {
        return (int) key ^ Integer.MIN_VALUE;
    }

    static int y(long key) {
        return (int) (key >> 32);
    }
}
