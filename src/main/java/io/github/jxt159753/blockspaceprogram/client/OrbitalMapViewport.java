package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Camera and projected geometry shared by the depth pass and the mouse hit test. */
record OrbitalMapViewport(int width, int height, OrbitVector center, OrbitVector eye, OrbitVector right, OrbitVector up,
                          OrbitVector forward, double near, double far, List<Sphere> spheres) {
    static final double TAN_HALF_FOV = Math.tan(Math.toRadians(43) / 2);
    static final double PICK_RADIUS = 6;
    static final double VIEW_SMOOTHING = 0.24;

    static OrbitalMapViewport lookingAt(int width, int height, OrbitVector focus, double distance, double yaw, double pitch,
                                        List<Sphere> spheres) {
        return lookingAt(width, height, focus, distance, yaw, pitch, spheres, null, 0);
    }

    static OrbitalMapViewport lookingAt(int width, int height, OrbitVector center, double distance, double yaw, double pitch,
                                        List<Sphere> spheres, @Nullable Pan pan, double maxOffset) {
        double horizontal = Math.cos(pitch);
        OrbitVector forward = new OrbitVector(-horizontal * Math.cos(yaw), -horizontal * Math.sin(yaw), -Math.sin(pitch));
        OrbitVector right = forward.cross(OrbitVector.NORTH).normalize();
        OrbitVector up = right.cross(forward);
        if (pan != null) {
            var screen = screenOffset(width, height, right, up, pan.x(), pan.y());
            // Back away along the cursor ray when the eye would enter a body.
            double dragDepth = outsideBodies(center.add(pan.anchor()), forward.add(screen), distance, spheres);
            var offset = pan.anchor().subtract(screen.scale(dragDepth));
            var bounded = limitOffset(offset, maxOffset);
            center = center.add(bounded);
            if (bounded == offset) {
                distance = dragDepth;
            }
        }
        distance = outsideBodies(center, forward, distance, spheres);
        OrbitVector eye = center.subtract(forward.scale(distance));
        double clearance = distance;
        double far = distance + 1;
        var displayed = new ArrayList<Sphere>(spheres.size());
        for (var sphere : spheres) {
            double pixels = sphere.minPixelRadius();
            double minimumAngle = pixels / Math.hypot(height * 0.5 / TAN_HALF_FOV, pixels);
            double fromBody = eye.subtract(sphere.center()).length();
            double depth = sphere.center().subtract(eye).dot(forward);
            double radius = Math.max(sphere.radius(), depth * minimumAngle);
            displayed.add(new Sphere(sphere.center(), radius));
            clearance = Math.min(clearance, fromBody - radius);
            far = Math.max(far, fromBody + radius);
        }
        double near = Math.max(1, Math.min(clearance * 0.8, distance * 0.04));
        return new OrbitalMapViewport(width, height, center, eye, right, up, forward, near, far * 4, displayed);
    }

    private static double outsideBodies(OrbitVector point, OrbitVector ray, double depth, List<Sphere> spheres) {
        double rayLengthSquared = ray.lengthSquared();
        for (var sphere : spheres) {
            var offset = point.subtract(sphere.center());
            double radius = sphere.radius() + 4;
            if (offset.subtract(ray.scale(depth)).lengthSquared() < radius * radius) {
                double discriminant = radius * radius * rayLengthSquared - offset.cross(ray).lengthSquared();
                depth = (offset.dot(ray) + Math.sqrt(Math.max(0, discriminant))) / rayLengthSquared;
            }
        }
        return depth;
    }

    private static OrbitVector screenOffset(int width, int height, OrbitVector right, OrbitVector up, double x, double y) {
        double scale = TAN_HALF_FOV / (height * 0.5);
        return right.scale((x - width * 0.5) * scale).add(up.scale((height * 0.5 - y) * scale));
    }

    OrbitVector offsetOnCenterPlane(double x, double y) {
        return screenOffset(width, height, right, up, x, y).scale(toCamera(center).z());
    }

    static OrbitVector moveOffset(OrbitVector offset, @Nullable OrbitVector target, double maxOffset) {
        offset = limitOffset(offset, maxOffset);
        return target == null ? offset : offset.lerp(limitOffset(target, maxOffset), VIEW_SMOOTHING);
    }

    private static OrbitVector limitOffset(OrbitVector offset, double maxOffset) {
        double length = offset.length();
        return length > maxOffset ? offset.scale(maxOffset / length) : offset;
    }

    double focal() {
        return height * 0.5 / TAN_HALF_FOV;
    }

    /** A 1/2/5 scale measured on the same plane as panning, after camera clearance corrections. */
    Scale scaleBar(int maxWidth, double pixelsPerGuiUnit) {
        double metersPerUnit = toCamera(center).z() * pixelsPerGuiUnit / focal();
        double limit = metersPerUnit * maxWidth;
        double decade = Math.pow(10, Math.floor(Math.log10(limit)));
        double meters = decade * (limit >= 5 * decade ? 5 : limit >= 2 * decade ? 2 : 1);
        return new Scale(meters, (int) Math.round(meters / metersPerUnit));
    }

    double halfWidth() {
        return TAN_HALF_FOV * width / height;
    }

    // The star catalogue is at infinity. Only the camera's orientation enters its view matrix.
    Matrix4f starView() {
        return new Matrix4f().lookAlong((float) forward.x(), (float) forward.y(), (float) forward.z(),
                (float) up.x(), (float) up.y(), (float) up.z());
    }

    Matrix4f starProjection() {
        return new Matrix4f().setPerspective((float) (2 * Math.atan(TAN_HALF_FOV)), (float) width / height, 0.1f, 200);
    }

    Matrix4f clipToWorld() {
        OrbitVector x = right.scale(halfWidth());
        OrbitVector y = up.scale(TAN_HALF_FOV);
        // The sky shader expects inertial axes so its body-fixed cross products retain their handedness.
        return new Matrix4f((float) x.x(), (float) x.y(), (float) x.z(), 0,
                (float) y.x(), (float) y.y(), (float) y.z(), 0,
                (float) forward.x(), (float) forward.y(), (float) forward.z(), 0,
                0, 0, 0, 1);
    }

    @Nullable
    ClipBounds sphereBounds(Sphere sphere) {
        OrbitVector center = toCamera(sphere.center());
        double radius = sphere.radius();
        if (center.z() + radius < near) {
            return null;
        }
        var x = AxisBounds.project(center.x(), center.z(), radius, halfWidth());
        var y = AxisBounds.project(center.y(), center.z(), radius, TAN_HALF_FOV);
        return x.min >= x.max || y.min >= y.max ? null : new ClipBounds(x.min, y.min, x.max, y.max);
    }

    double depthOffset() {
        return far / (far - near);
    }

    double depthScale() {
        return far * near / (far - near);
    }

    OrbitVector direction(OrbitVector world) {
        return new OrbitVector(world.dot(right), world.dot(up), world.dot(forward));
    }

    OrbitVector toCamera(OrbitVector world) {
        return direction(world.subtract(eye));
    }

    @Nullable
    Point project(OrbitVector world) {
        OrbitVector camera = toCamera(world);
        return camera.z() < near ? null : projectCamera(camera);
    }

    @Nullable
    Segment project(OrbitVector first, OrbitVector last) {
        OrbitVector a = toCamera(first);
        OrbitVector b = toCamera(last);
        if (a.z() < near && b.z() < near) {
            return null;
        }
        double from = a.z() < near ? (near - a.z()) / (b.z() - a.z()) : 0;
        double to = b.z() < near ? (near - a.z()) / (b.z() - a.z()) : 1;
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

    private Point projectCamera(OrbitVector point) {
        double factor = focal() / point.z();
        return new Point(width * 0.5 + factor * point.x(), height * 0.5 - factor * point.y(), point.z());
    }

    boolean contains(Point point) {
        return point.x() >= 0 && point.x() < width && point.y() >= 0 && point.y() < height && point.z() < far;
    }

    boolean hidden(Point point) {
        OrbitVector ray = ray(point.x(), point.y());
        for (var sphere : spheres) {
            if (sphereDepth(ray, sphere) + 0.01 < point.z()) {
                return true;
            }
        }
        return false;
    }

    int pickSphere(double x, double y) {
        OrbitVector ray = ray(x, y);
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

    private OrbitVector ray(double x, double y) {
        return new OrbitVector((x - width * 0.5) / focal(), (height * 0.5 - y) / focal(), 1).normalize();
    }

    private double sphereDepth(OrbitVector ray, Sphere sphere) {
        OrbitVector center = toCamera(sphere.center);
        double along = ray.dot(center);
        double discriminant = sphere.radius * sphere.radius - ray.cross(center).lengthSquared();
        if (along <= 0 || discriminant < 0) {
            return Double.POSITIVE_INFINITY;
        }
        double depth = (along - Math.sqrt(discriminant)) * ray.z();
        return depth < near ? Double.POSITIVE_INFINITY : depth;
    }

    record Point(double x, double y, double z) {
        double distanceSquared(double mouseX, double mouseY) {
            return Math.pow(x - mouseX, 2) + Math.pow(y - mouseY, 2);
        }
    }

    record Segment(Point a, Point b, double from, double to) {
        double fraction(double x, double y) {
            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double lengthSquared = dx * dx + dy * dy;
            return lengthSquared == 0 ? 0 : Math.clamp(((x - a.x()) * dx + (y - a.y()) * dy) / lengthSquared, 0, 1);
        }

        Point at(double fraction) {
            return new Point(a.x() + (b.x() - a.x()) * fraction, a.y() + (b.y() - a.y()) * fraction,
                    1 / ((1 - fraction) / a.z() + fraction / b.z()));
        }

        double worldFraction(double fraction) {
            return from + (to - from) * (fraction * a.z()) / (b.z() * (1 - fraction) + a.z() * fraction);
        }
    }

    record Sphere(OrbitVector center, double radius, double minPixelRadius) {
        Sphere(OrbitVector center, double radius) {
            this(center, radius, 0);
        }
    }

    record Scale(double meters, int width) {}

    record Pan(OrbitVector anchor, double x, double y) {}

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
