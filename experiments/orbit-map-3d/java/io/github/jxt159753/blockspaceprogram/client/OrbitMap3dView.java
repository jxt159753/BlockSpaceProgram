package io.github.jxt159753.blockspaceprogram.client;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Camera and projected geometry shared by the depth pass and the mouse hit test. */
record OrbitMap3dView(int width, int height, Vec3 eye, Vec3 right, Vec3 up, Vec3 forward,
                      double near, double far, List<Sphere> spheres) {
    static final Vec3 NORTH = new Vec3(0, 0, 1);
    static final double TAN_HALF_FOV = Math.tan(Math.toRadians(43) / 2);
    static final double PICK_RADIUS = 6;

    static OrbitMap3dView lookingAt(int width, int height, Vec3 focus, double distance, double yaw, double pitch,
                                   List<Sphere> spheres) {
        double horizontal = Math.cos(pitch);
        Vec3 forward = new Vec3(-horizontal * Math.cos(yaw), -horizontal * Math.sin(yaw), -Math.sin(pitch));
        Vec3 right = forward.cross(NORTH).normalize();
        Vec3 eye = focus.subtract(forward.scale(distance));
        double clearance = distance;
        double far = distance + 1;
        for (var sphere : spheres) {
            double fromBody = eye.distanceTo(sphere.center());
            clearance = Math.min(clearance, Math.abs(fromBody - sphere.radius()));
            far = Math.max(far, fromBody + sphere.radius());
        }
        double near = Math.max(1, Math.min(clearance * 0.8, distance * 0.04));
        return new OrbitMap3dView(width, height, eye, right, right.cross(forward), forward, near, far * 4, spheres);
    }

    double focal() {
        return height * 0.5 / TAN_HALF_FOV;
    }

    double halfWidth() {
        return TAN_HALF_FOV * width / height;
    }

    Matrix4f clipToWorld() {
        Vec3 x = right.scale(halfWidth());
        Vec3 y = up.scale(TAN_HALF_FOV);
        // The sky shader expects inertial axes so its body-fixed cross products retain their handedness.
        return new Matrix4f((float) x.x, (float) x.y, (float) x.z, 0,
                (float) y.x, (float) y.y, (float) y.z, 0,
                (float) forward.x, (float) forward.y, (float) forward.z, 0,
                0, 0, 0, 1);
    }

    @Nullable
    ClipBounds sphereBounds(Sphere sphere) {
        Vec3 center = toCamera(sphere.center());
        double radius = sphere.radius();
        if (center.z + radius < near) {
            return null;
        }
        var x = AxisBounds.project(center.x, center.z, radius, halfWidth());
        var y = AxisBounds.project(center.y, center.z, radius, TAN_HALF_FOV);
        return x.min >= x.max || y.min >= y.max ? null : new ClipBounds(x.min, y.min, x.max, y.max);
    }

    double depthOffset() {
        return far / (far - near);
    }

    double depthScale() {
        return far * near / (far - near);
    }

    Vec3 direction(Vec3 world) {
        return new Vec3(world.dot(right), world.dot(up), world.dot(forward));
    }

    Vec3 toCamera(Vec3 world) {
        return direction(world.subtract(eye));
    }

    @Nullable
    Point project(Vec3 world) {
        Vec3 camera = toCamera(world);
        return camera.z < near ? null : projectCamera(camera);
    }

    @Nullable
    Segment project(Vec3 first, Vec3 last) {
        Vec3 a = toCamera(first);
        Vec3 b = toCamera(last);
        if (a.z < near && b.z < near) {
            return null;
        }
        double from = a.z < near ? (near - a.z) / (b.z - a.z) : 0;
        double to = b.z < near ? (near - a.z) / (b.z - a.z) : 1;
        var projectedA = projectCamera(a.lerp(b, from));
        var projectedB = projectCamera(a.lerp(b, to));
        if (!intersectsViewport(projectedA, projectedB)) {
            return null;
        }
        return new Segment(projectedA, projectedB, from, to);
    }

    private boolean intersectsViewport(Point a, Point b) {
        return Math.max(a.x(), b.x()) >= -PICK_RADIUS && Math.min(a.x(), b.x()) <= width + PICK_RADIUS
                && Math.max(a.y(), b.y()) >= -PICK_RADIUS && Math.min(a.y(), b.y()) <= height + PICK_RADIUS;
    }

    private Point projectCamera(Vec3 point) {
        double factor = focal() / point.z;
        return new Point(width * 0.5 + factor * point.x, height * 0.5 - factor * point.y, point.z);
    }

    boolean contains(Point point) {
        return point.x >= 0 && point.x < width && point.y >= 0 && point.y < height && point.z < far;
    }

    boolean hidden(Point point) {
        Vec3 ray = ray(point.x, point.y);
        for (var sphere : spheres) {
            if (sphereDepth(ray, sphere) + 0.01 < point.z) {
                return true;
            }
        }
        return false;
    }

    int pickSphere(double x, double y) {
        Vec3 ray = ray(x, y);
        double closest = Double.POSITIVE_INFINITY;
        int hit = -1;
        for (int index = 0; index < spheres.size(); index++) {
            double depth = sphereDepth(ray, spheres.get(index));
            if (depth < closest) {
                closest = depth;
                hit = index;
            }
        }
        return hit;
    }

    private Vec3 ray(double x, double y) {
        return new Vec3((x - width * 0.5) / focal(), (height * 0.5 - y) / focal(), 1).normalize();
    }

    private double sphereDepth(Vec3 ray, Sphere sphere) {
        Vec3 center = toCamera(sphere.center);
        double along = ray.dot(center);
        double discriminant = sphere.radius * sphere.radius - ray.cross(center).lengthSqr();
        if (along <= 0 || discriminant < 0) {
            return Double.POSITIVE_INFINITY;
        }
        double depth = (along - Math.sqrt(discriminant)) * ray.z;
        return depth < near ? Double.POSITIVE_INFINITY : depth;
    }

    record Point(double x, double y, double z) {
        double distanceSquared(double mouseX, double mouseY) {
            return Math.pow(x - mouseX, 2) + Math.pow(y - mouseY, 2);
        }
    }

    record Segment(Point a, Point b, double from, double to) {
        double fraction(double x, double y) {
            double dx = b.x - a.x;
            double dy = b.y - a.y;
            double lengthSquared = dx * dx + dy * dy;
            return lengthSquared == 0 ? 0 : Math.clamp(((x - a.x) * dx + (y - a.y) * dy) / lengthSquared, 0, 1);
        }

        Point at(double fraction) {
            return new Point(a.x + (b.x - a.x) * fraction, a.y + (b.y - a.y) * fraction,
                    1 / ((1 - fraction) / a.z + fraction / b.z));
        }

        double worldFraction(double fraction) {
            return from + (to - from) * (fraction * a.z) / (b.z * (1 - fraction) + a.z * fraction);
        }
    }

    record Sphere(Vec3 center, double radius) {}

    record ClipBounds(float left, float bottom, float right, float top) {}

    private record AxisBounds(float min, float max) {
        static AxisBounds project(double offset, double depth, double radius, double tangent) {
            if (depth <= radius) {
                return new AxisBounds(-1, 1);
            }
            double edge = radius * Math.sqrt(offset * offset + depth * depth - radius * radius);
            double divisor = (depth * depth - radius * radius) * tangent;
            return new AxisBounds((float) Math.max(-1, (offset * depth - edge) / divisor),
                    (float) Math.min(1, (offset * depth + edge) / divisor));
        }
    }
}
