package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** A piecewise linear profile revolved about the Y axis. Coordinates are in metres. */
public record RevolvedProfile(List<Ring> rings) {
    public static final int SECTORS = 48;
    // Curved sections are tessellated after loading the control rings.
    static final int MAX_RINGS = 16;
    private static final int FAIRING_CONTROL_RINGS = 5;
    private static final int FLARE_SEGMENTS = 12;
    private static final double FAIRING_CLEARANCE = 0.25;
    private static final double FAIRING_SKIRT_BOTTOM = -1;
    private static final double FAIRING_SLOPE = Math.tan(Math.toRadians(20));
    private static final double FACET_APOTHEM = Math.cos(Math.PI / SECTORS);
    private static final List<Point> FACET_NORMALS = IntStream.range(0, SECTORS).mapToObj(sector -> {
        double angle = (2 * sector + 1) * Math.PI / SECTORS;
        return new Point(Math.cos(angle), 0, Math.sin(angle));
    }).toList();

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

    /** Fits a fairing in coordinates relative to the centre of the base's top face. */
    public static FairingFit fairing(double baseRadius, List<PayloadExtent> payload, double lengthRatio) {
        double radius = baseRadius;
        double top = 0;
        var requiredRadii = new double[payload.size()];
        for (int i = 0; i < payload.size(); i++) {
            var extent = payload.get(i);
            requiredRadii[i] = extent.requiredRadius();
            radius = Math.max(radius, requiredRadii[i]);
            top = Math.max(top, extent.top());
        }
        double rise = 1.5 * (radius - baseRadius) / FAIRING_SLOPE;
        var skirtTop = new Ring(0, baseRadius);
        var controls = new ArrayList<Ring>(FAIRING_CONTROL_RINGS);
        controls.add(new Ring(FAIRING_SKIRT_BOTTOM, baseRadius));
        controls.add(skirtTop);
        double lift = 0;
        if (rise > 0) {
            var flareTop = new Ring(rise, radius);
            controls.add(flareTop);
            var flare = new ArrayList<>(List.of(skirtTop));
            appendFairingFlare(flare, flareTop);
            for (int i = 0; i < payload.size(); i++) {
                lift = Math.max(lift, fairingPayloadFloor(flare, requiredRadii[i]) - payload.get(i).bottom());
            }
        }
        double shoulder = Math.max(top + FAIRING_CLEARANCE, rise);
        if (shoulder > controls.getLast().y()) {
            controls.add(new Ring(shoulder, radius));
        }
        double tip = shoulder + 2 * radius * lengthRatio;
        if (!(tip > shoulder)) {
            throw new IllegalArgumentException("A fairing nose needs positive height");
        }
        controls.add(new Ring(tip, 0));
        return new FairingFit(new RevolvedProfile(controls), (int) Math.ceil(Math.max(0, lift - 1.0e-9)));
    }

    private static void appendFairingFlare(List<Ring> points, Ring end) {
        var start = points.getLast();
        for (int i = 1; i < FLARE_SEGMENTS; i++) {
            double t = (double) i / FLARE_SEGMENTS;
            double smooth = t * t * (3 - 2 * t);
            points.add(new Ring(start.y() + (end.y() - start.y()) * t,
                    start.radius() + (end.radius() - start.radius()) * smooth));
        }
        points.add(end);
    }

    private static double fairingPayloadFloor(List<Ring> flare, double requiredRadius) {
        double floor = 0;
        for (int i = 1; i < flare.size(); i++) {
            var low = flare.get(i - 1);
            if (low.radius() >= requiredRadius) {
                break;
            }
            var high = flare.get(i);
            double height = high.y() - low.y();
            double gap = FAIRING_CLEARANCE + (low.radius() - requiredRadius) * FACET_APOTHEM;
            double slope = (high.radius() - low.radius()) * FACET_APOTHEM / height;
            // In the Y/face-normal plane, the highest point within the clearance distance of
            // this strip lies on the offset line or on one of the offset endpoint circles.
            double tangentGap = FAIRING_CLEARANCE / Math.hypot(1, slope);
            double dy = slope > 0 ? Math.clamp((tangentGap - gap) / slope, 0, height) : height;
            double side = Math.clamp(gap + slope * dy, 0, FAIRING_CLEARANCE);
            floor = Math.max(floor, low.y() + dy + Math.sqrt(square(FAIRING_CLEARANCE) - square(side)));
        }
        return floor;
    }

    RevolvedProfile tessellateFairing(NoseConeProfile style) {
        int shoulderIndex = rings.size() - 2;
        var shoulder = rings.get(shoulderIndex);
        var tip = rings.getLast();
        if (rings.size() > MAX_RINGS || tip.radius() != 0 || shoulder.radius() == 0 || tip.y() <= shoulder.y()) {
            return this;
        }
        var points = new ArrayList<Ring>();
        points.add(rings.getFirst());
        for (int i = 1; i <= shoulderIndex; i++) {
            var ring = rings.get(i);
            // Legacy controls start at y=0 and retain their straight flare.
            if (i == 2 && rings.getFirst().y() == FAIRING_SKIRT_BOTTOM && rings.get(1).y() == 0
                    && ring.radius() > rings.get(1).radius()) {
                appendFairingFlare(points, ring);
            } else {
                points.add(ring);
            }
        }
        style.appendNose(points, tip);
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
    public record FairingFit(RevolvedProfile profile, int lift) {}

    public record PayloadExtent(double bottom, double top, double minX, double minZ, double maxX, double maxZ) {
        double requiredRadius() {
            double support = 0;
            for (var normal : FACET_NORMALS) {
                double x = normal.x() < 0 ? minX : maxX;
                double z = normal.z() < 0 ? minZ : maxZ;
                support = Math.max(support, x * normal.x() + z * normal.z());
            }
            return (support + FAIRING_CLEARANCE) / FACET_APOTHEM;
        }
    }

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
