package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayList;
import java.util.List;

/** A piecewise linear profile revolved about the Y axis. Coordinates are in metres. */
public record RevolvedProfile(List<Ring> rings) {
    public static final int SECTORS = 48;
    // Stored control rings stay within this limit. A fairing's nose is tessellated after loading.
    static final int MAX_RINGS = 16;
    private static final int NOSE_SEGMENTS = 16;

    public RevolvedProfile {
        rings = List.copyOf(rings);
        if (rings.size() < 2 || rings.getFirst().y() >= rings.getLast().y()) {
            throw new IllegalArgumentException("A profile needs at least two rings and positive height");
        }
        if (rings.stream().noneMatch(ring -> ring.radius() > 0)) {
            throw new IllegalArgumentException("A profile needs a positive radius");
        }
        for (int i = 1; i < rings.size(); i++) {
            var a = rings.get(i - 1);
            var b = rings.get(i);
            if (b.y() < a.y() || a.equals(b)) {
                throw new IllegalArgumentException("Profile rings must advance along the axis");
            }
        }
    }

    /** Returns the inscribed radius of a filled, coaxial square of cells, or zero for other sections. */
    public static double centeredSquareRadius(int minX, int maxX, int minZ, int maxZ, int cells,
            double axisX, double axisZ) {
        long side = (long) maxX - minX + 1;
        double radius = side / 2.0;
        return side > 0 && side <= cells && side == (long) maxZ - minZ + 1 && side * side == cells
                && minX + radius == axisX && minZ + radius == axisZ ? radius : 0;
    }

    /** Control rings for a fairing grown around the radial extent of each piece of payload. */
    public static RevolvedProfile fairing(double baseRadius, List<PayloadExtent> payload) {
        double radius = baseRadius;
        double top = 0;
        for (var extent : payload) {
            radius = Math.max(radius, extent.radius() + 0.25);
            top = Math.max(top, extent.top());
        }
        var rings = new ArrayList<Ring>();
        rings.add(new Ring(0, baseRadius));
        if (radius > baseRadius) {
            double rise = Math.min(radius - baseRadius, top);
            for (var extent : payload) {
                double expansion = extent.radius() + 0.25 - baseRadius;
                if (expansion > 0) {
                    // The flare must already clear this extent where the payload starts.
                    rise = Math.min(rise, extent.bottom() * (radius - baseRadius) / expansion);
                }
            }
            rings.add(new Ring(rise, radius));
        }
        if (top > rings.getLast().y()) {
            rings.add(new Ring(top, radius));
        }
        rings.add(new Ring(top + 1.5 * radius, 0));
        return new RevolvedProfile(rings);
    }

    RevolvedProfile tessellateFairingNose() {
        var shoulder = rings.get(rings.size() - 2);
        var tip = rings.getLast();
        double radius = shoulder.radius();
        double length = tip.y() - shoulder.y();
        if (tip.radius() != 0 || radius == 0 || Math.abs(length - 1.5 * radius) > 1.0e-8) {
            return this;
        }
        var points = new ArrayList<>(rings.subList(0, rings.size() - 1));
        for (int i = 1; i < NOSE_SEGMENTS; i++) {
            double angle = i * (Math.PI / 2) / NOSE_SEGMENTS;
            points.add(new Ring(shoulder.y() + length * Math.sin(angle), radius * Math.cos(angle)));
        }
        points.add(tip);
        return new RevolvedProfile(points);
    }

    public double height() {
        return rings.getLast().y() - rings.getFirst().y();
    }

    public double radius() {
        return rings.stream().mapToDouble(Ring::radius).max().orElseThrow();
    }

    public double radiusAt(double y) {
        double radius = 0;
        for (int i = 1; i < rings.size(); i++) {
            var a = rings.get(i - 1);
            var b = rings.get(i);
            if (y == a.y()) {
                radius = Math.max(radius, a.radius());
            }
            if (y == b.y()) {
                radius = Math.max(radius, b.radius());
            }
            if (y > a.y() && y < b.y()) {
                return a.interpolate(b, (y - a.y()) / (b.y() - a.y())).radius();
            }
        }
        return radius;
    }

    public double area(boolean capped) {
        double total = 0;
        for (int i = 1; i < rings.size(); i++) {
            total += area(rings.get(i - 1), rings.get(i));
        }
        if (capped) {
            total += Math.PI * (square(rings.getFirst().radius()) + square(rings.getLast().radius()));
        }
        return total;
    }

    public double volume() {
        double total = 0;
        for (int i = 1; i < rings.size(); i++) {
            var a = rings.get(i - 1);
            var b = rings.get(i);
            total += Math.PI / 3 * (b.y() - a.y())
                    * (square(a.radius()) + a.radius() * b.radius() + square(b.radius()));
        }
        return total;
    }

    /** Equal angular spans, with the exact area of each tapered strip as its sample weight. */
    public List<Sample> samples(double start, double span, boolean filled) {
        var samples = new ArrayList<Sample>();
        int sectors = (int) Math.round(SECTORS * span / (2 * Math.PI));
        for (int i = 1; i < rings.size(); i++) {
            var a = rings.get(i - 1);
            var b = rings.get(i);
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(b.y() - a.y(), b.radius() - a.radius()) * 4));
            for (int step = 0; step < steps; step++) {
                var low = a.interpolate(b, (double) step / steps);
                var high = a.interpolate(b, (double) (step + 1) / steps);
                var middle = low.interpolate(high, 0.5);
                if (filled) {
                    int bands = Math.max(1, (int) Math.ceil(middle.radius() * 4));
                    double sliceVolume = Math.PI / 3 * (high.y() - low.y())
                            * (square(low.radius()) + low.radius() * high.radius() + square(high.radius()));
                    for (int band = 0; band < bands; band++) {
                        double radius = middle.radius() * Math.sqrt((band + 0.5) / bands);
                        sampleRing(samples, middle.y(), radius, start, span, sectors, sliceVolume / bands);
                    }
                } else {
                    sampleRing(samples, middle.y(), middle.radius(), start, span, sectors, area(low, high));
                }
            }
        }
        return List.copyOf(samples);
    }

    private static void sampleRing(List<Sample> samples, double y, double radius, double start, double span,
            int sectors, double measure) {
        double weight = measure * span / (2 * Math.PI * sectors);
        for (int i = 0; i < sectors; i++) {
            double angle = start + span * (i + 0.5) / sectors;
            samples.add(new Sample(new Point(radius * Math.cos(angle), y, radius * Math.sin(angle)), weight));
        }
    }

    public List<Quad> mesh(double start, double span, boolean capped) {
        var faces = new ArrayList<Quad>();
        int sectors = (int) Math.round(SECTORS * span / (2 * Math.PI));
        for (int i = 1; i < rings.size(); i++) {
            for (int sector = 0; sector < sectors; sector++) {
                double a = start + span * sector / sectors;
                double b = start + span * (sector + 1) / sectors;
                faces.add(new Quad(vertex(i - 1, a), vertex(i, a), vertex(i, b), vertex(i - 1, b)));
            }
        }
        if (capped) {
            for (int sector = 0; sector < sectors; sector++) {
                double a = start + span * sector / sectors;
                double b = start + span * (sector + 1) / sectors;
                faces.add(cap(rings.getFirst(), a, b, -1));
                faces.add(cap(rings.getLast(), b, a, 1));
            }
        }
        return List.copyOf(faces);
    }

    private Vertex vertex(int index, double angle) {
        var ring = rings.get(index);
        var a = rings.get(Math.max(0, index - 1));
        var b = rings.get(Math.min(rings.size() - 1, index + 1));
        double radial = b.y() - a.y();
        double vertical = a.radius() - b.radius();
        double length = Math.hypot(radial, vertical);
        if (ring.radius() == 0) {
            radial = 0;
            vertical = index == 0 ? -1 : 1;
            length = 1;
        }
        return new Vertex(point(ring, angle),
                new Point(radial / length * Math.cos(angle), vertical / length, radial / length * Math.sin(angle)));
    }

    private static Quad cap(Ring ring, double first, double second, int sign) {
        var normal = new Point(0, sign, 0);
        var axis = new Vertex(new Point(0, ring.y(), 0), normal);
        var a = new Vertex(point(ring, first), normal);
        var b = new Vertex(point(ring, second), normal);
        return new Quad(axis, a, b, axis);
    }

    private static Point point(Ring ring, double angle) {
        return new Point(ring.radius() * Math.cos(angle), ring.y(), ring.radius() * Math.sin(angle));
    }

    private static double area(Ring a, Ring b) {
        return Math.PI * (a.radius() + b.radius()) * Math.hypot(b.radius() - a.radius(), b.y() - a.y());
    }

    private static double square(double value) {
        return value * value;
    }

    public record Ring(double y, double radius) {
        public Ring {
            if (!Double.isFinite(y) || !Double.isFinite(radius) || radius < 0) {
                throw new IllegalArgumentException("Invalid profile ring");
            }
        }

        private Ring interpolate(Ring other, double t) {
            return new Ring(y + (other.y - y) * t, radius + (other.radius - radius) * t);
        }
    }

    public record Point(double x, double y, double z) {}
    public record Vertex(Point position, Point normal) {}
    public record Quad(Vertex a, Vertex b, Vertex c, Vertex d) {}
    public record Sample(Point position, double weight) {}
    public record PayloadExtent(double bottom, double top, double radius) {}

    public enum Axis {
        X, Y, Z;

        double coordinate(Point point) {
            return switch (this) {
                case X -> point.x();
                case Y -> point.y();
                case Z -> point.z();
            };
        }
    }

    /** A cut through an existing surface. It adds no face on the separation plane. */
    public record Cut(Axis axis, double coordinate, boolean positive) {
        private static final double EPSILON = 1.0e-9;

        public List<Vertex> clip(Quad quad) {
            var face = List.of(quad.a(), quad.b(), quad.c(), quad.d());
            var polygon = new ArrayList<Vertex>(5);
            var previous = face.getLast();
            double before = distance(previous);
            for (var current : face) {
                double after = distance(current);
                if (before < 0 && after > 0 || before > 0 && after < 0) {
                    double t = before / (before - after);
                    addVertex(polygon, new Vertex(lerp(previous.position(), current.position(), t),
                            lerp(previous.normal(), current.normal(), t)));
                }
                if (after >= 0) {
                    addVertex(polygon, current);
                }
                previous = current;
                before = after;
            }
            if (polygon.size() > 1 && samePoint(polygon.getFirst(), polygon.getLast())) {
                polygon.removeLast();
            }
            return polygon;
        }

        private static void addVertex(List<Vertex> polygon, Vertex vertex) {
            if (polygon.isEmpty() || !samePoint(polygon.getLast(), vertex)) {
                polygon.add(vertex);
            }
        }

        private static boolean samePoint(Vertex a, Vertex b) {
            return Math.abs(a.position().x() - b.position().x()) < EPSILON
                    && Math.abs(a.position().y() - b.position().y()) < EPSILON
                    && Math.abs(a.position().z() - b.position().z()) < EPSILON;
        }

        private double distance(Vertex vertex) {
            double distance = axis.coordinate(vertex.position()) - coordinate;
            return Math.abs(distance) < EPSILON ? 0 : positive ? distance : -distance;
        }

        private static Point lerp(Point a, Point b, double t) {
            return new Point(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t);
        }
    }
}
