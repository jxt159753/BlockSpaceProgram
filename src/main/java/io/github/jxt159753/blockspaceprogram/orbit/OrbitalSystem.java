package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class OrbitalSystem {
    public static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "star");
    public static final ResourceLocation MOTHER_PLANET = ResourceLocation.withDefaultNamespace("overworld");
    public static final ResourceLocation MOON = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "moon");
    public static final ResourceLocation RIME = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "rime");
    public static final ResourceLocation CINDER = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "cinder");
    static final OrbitElements LEGACY_MOON_ORBIT = OrbitElements.fromSemiMajorAxis(360_000, 0, 0, 0, 0, 0, 0);
    private static final OrbitalState ORIGIN = new OrbitalState(Vec3.ZERO, Vec3.ZERO);
    private static final double CROSSING_TIME_TOLERANCE = 1e-6;
    // Keep rounding at the shared boundary from immediately undoing a patch.
    private static final double SOI_MARGIN = 1e-3;

    private final CelestialBody root;
    @Nullable private CelestialBody sun;
    private final Map<ResourceLocation, CelestialBody> bodies = new LinkedHashMap<>();
    private final Map<ResourceLocation, CelestialBody> dimensions = new LinkedHashMap<>();
    private final Map<ResourceLocation, List<CelestialBody>> children = new LinkedHashMap<>();
    private final Map<ResourceLocation, Double> sphereRadii = new LinkedHashMap<>();

    public static OrbitalSystem legacy() {
        return Legacy.SYSTEM;
    }

    public static OrbitalSystem withMoonOrbit(OrbitElements elements) {
        var bundled = CelestialBodyDefinition.builtIn();
        // A server without the system channel still uses the original planet-centred frame.
        return new OrbitalSystem(bundled.get(1).body(null), bundled.getLast().body(elements));
    }

    private static final class Legacy {
        private static final OrbitalSystem SYSTEM = withMoonOrbit(LEGACY_MOON_ORBIT);
    }

    /** Supply satellites with each parent before its children. */
    public OrbitalSystem(CelestialBody root, CelestialBody... satellites) {
        if (root.orbit() != null) {
            throw new IllegalArgumentException("The root body cannot orbit another body");
        }
        this.root = root;
        addBody(root, Double.POSITIVE_INFINITY);
        for (CelestialBody satellite : satellites) {
            addSatellite(satellite);
        }
    }

    static OrbitalSystem fromBodies(List<CelestialBody> bodies) {
        if (bodies.isEmpty()) {
            throw new IllegalArgumentException("Expected a root celestial body");
        }
        var system = new OrbitalSystem(bodies.getFirst());
        bodies.subList(1, bodies.size()).forEach(system::addSatellite);
        return system;
    }

    void addSatellite(CelestialBody satellite) {
        double radius = checkSatellite(satellite);
        addBody(satellite, radius);
        children.computeIfAbsent(satellite.orbit().center(), id -> new ArrayList<>()).add(satellite);
    }

    double checkSatellite(CelestialBody satellite) {
        Orbit orbit = satellite.orbit();
        if (orbit == null || orbit.elements().eccentricity() >= 1 || bodies.containsKey(satellite.id())) {
            throw new IllegalArgumentException("Expected a unique satellite with a bound orbit: " + satellite.id());
        }
        CelestialBody parent = body(orbit.center());
        double radius = orbit.elements().semiMajorAxis()
                * Math.pow(satellite.gravitationalParameter() / parent.gravitationalParameter(), 0.4);
        if (!Double.isFinite(radius) || radius <= satellite.radius() || orbit.elements().periapsis() - radius <= parent.radius()
                || orbit.elements().apoapsis() + radius >= sphereOfInfluence(parent.id())) {
            throw new IllegalArgumentException("Sphere of influence does not fit around " + satellite.id());
        }
        return radius;
    }

    private void addBody(CelestialBody body, double sphereRadius) {
        if (body.dimension() != null && dimensions.putIfAbsent(body.dimension(), body) != null) {
            throw new IllegalArgumentException("Duplicate celestial body dimension: " + body.dimension());
        }
        bodies.put(body.id(), body);
        if (sun == null && body.star() != null) {
            sun = body;
        }
        sphereRadii.put(body.id(), sphereRadius);
    }

    public CelestialBody root() {
        return root;
    }

    /** The first star in parent-first order. Legacy planet-centred systems have no star. */
    @Nullable
    public CelestialBody sun() {
        return sun;
    }

    public Collection<CelestialBody> bodies() {
        return Collections.unmodifiableCollection(bodies.values());
    }

    public CelestialBody body(ResourceLocation id) {
        CelestialBody body = findBody(id);
        if (body == null) {
            throw new IllegalArgumentException("Unknown celestial body: " + id);
        }
        return body;
    }

    @Nullable
    public CelestialBody findBody(ResourceLocation id) {
        return bodies.get(id);
    }

    @Nullable
    public CelestialBody bodyInDimension(ResourceLocation dimension) {
        return dimensions.get(dimension);
    }

    public double sphereOfInfluence(ResourceLocation id) {
        return sphereRadii.get(body(id).id());
    }

    public OrbitalState relativeState(Orbit orbit, double seconds) {
        return orbit.elements().stateAt(body(orbit.center()).gravitationalParameter(), seconds);
    }

    public OrbitalState bodyState(ResourceLocation id, double seconds) {
        OrbitalState state = ORIGIN;
        Orbit orbit = body(id).orbit();
        while (orbit != null) {
            state = state.add(relativeState(orbit, seconds));
            orbit = body(orbit.center()).orbit();
        }
        return state;
    }

    public OrbitalState absoluteState(Orbit orbit, double seconds) {
        return bodyState(orbit.center(), seconds).add(relativeState(orbit, seconds));
    }

    public CelestialBody centerAt(Vec3 absolutePosition, double seconds) {
        var center = root;
        while (true) {
            var child = children.getOrDefault(center.id(), List.of()).stream().filter(candidate -> {
                double radius = sphereOfInfluence(candidate.id());
                return absolutePosition.distanceToSqr(bodyState(candidate.id(), seconds).position()) < radius * radius;
            }).findFirst().orElse(null);
            if (child == null) {
                return center;
            }
            center = child;
        }
    }

    /** Apply each SOI crossing in order and return the conic valid at the end of the interval. */
    public Orbit advance(Orbit orbit, double fromSeconds, double toSeconds) {
        return advance(orbit, fromSeconds, toSeconds, (before, after) -> {});
    }

    /** Compute SOI patches once and evaluate the resulting inertial path within the supplied interval. */
    public DoubleFunction<OrbitalState> forecast(Orbit orbit, double fromSeconds, double toSeconds) {
        return forecast(conics(orbit, fromSeconds, toSeconds));
    }

    List<Orbit> conics(Orbit orbit, double fromSeconds, double toSeconds) {
        List<Orbit> legs = new ArrayList<>();
        legs.add(orbit);
        advance(orbit, fromSeconds, toSeconds, (before, after) -> legs.add(after));
        return legs;
    }

    DoubleFunction<OrbitalState> forecast(List<Orbit> legs) {
        return seconds -> {
            for (int i = legs.size() - 1; i >= 1; i--) {
                Orbit leg = legs.get(i);
                if (seconds >= leg.elements().epochSeconds()) {
                    return absoluteState(leg, seconds);
                }
            }
            return absoluteState(legs.getFirst(), seconds);
        };
    }

    double maxAcceleration(List<Orbit> legs) {
        double maximum = 0;
        for (Orbit orbit : legs) {
            double acceleration = 0;
            while (orbit != null) {
                var center = body(orbit.center());
                double periapsis = orbit.elements().periapsis();
                acceleration += center.gravitationalParameter() / (periapsis * periapsis);
                orbit = center.orbit();
            }
            maximum = Math.max(maximum, acceleration);
        }
        return maximum;
    }

    Orbit advance(Orbit orbit, double fromSeconds, double toSeconds, BiConsumer<Orbit, Orbit> onCrossing) {
        if (!Double.isFinite(fromSeconds) || !Double.isFinite(toSeconds) || fromSeconds > toSeconds) {
            throw new IllegalArgumentException("Expected an ordered finite propagation interval");
        }
        Orbit next;
        while ((next = nextPatch(orbit, fromSeconds, toSeconds)) != null) {
            onCrossing.accept(orbit, next);
            orbit = next;
            fromSeconds = next.elements().epochSeconds();
        }
        return orbit;
    }

    @Nullable
    Orbit nextPatch(Orbit orbit, double fromSeconds, double toSeconds) {
        var crossing = nextCrossing(orbit, fromSeconds, toSeconds);
        if (crossing == null) {
            return null;
        }
        double epoch = crossing.seconds();
        var center = body(crossing.center());
        var relative = absoluteState(orbit, epoch).subtract(bodyState(center.id(), epoch));
        return new Orbit(center.id(), OrbitElements.fromState(center.gravitationalParameter(), relative, epoch));
    }

    boolean mayCross(Orbit orbit) {
        if (canExit(orbit)) {
            return true;
        }
        for (CelestialBody child : children.getOrDefault(orbit.center(), List.of())) {
            if (canEnter(orbit.elements(), child)) {
                return true;
            }
        }
        return false;
    }

    private boolean canExit(Orbit orbit) {
        return orbit.elements().apoapsis() > sphereOfInfluence(orbit.center()) + SOI_MARGIN;
    }

    private boolean canEnter(OrbitElements elements, CelestialBody child) {
        OrbitElements childElements = child.orbit().elements();
        double radius = sphereOfInfluence(child.id()) - SOI_MARGIN;
        return elements.apoapsis() > childElements.periapsis() - radius
                && elements.periapsis() < childElements.apoapsis() + radius;
    }

    @Nullable
    private Crossing nextCrossing(Orbit orbit, double from, double to) {
        CelestialBody center = body(orbit.center());
        double mu = center.gravitationalParameter();
        double shipSpeed = orbit.elements().maxSpeed(mu);
        Crossing next = null;
        if (canExit(orbit)) {
            double radius = sphereOfInfluence(center.id()) + SOI_MARGIN;
            double time = crossingTime(t -> radius - relativeState(orbit, t).position().length(), shipSpeed, from, to);
            if (Double.isFinite(time)) {
                next = new Crossing(center.orbit().center(), time);
                to = time;
            }
        }
        for (CelestialBody child : children.getOrDefault(center.id(), List.of())) {
            if (canEnter(orbit.elements(), child)) {
                Orbit childOrbit = child.orbit();
                double radius = sphereOfInfluence(child.id()) - SOI_MARGIN;
                double relativeSpeed = shipSpeed + childOrbit.elements().maxSpeed(mu);
                double time = crossingTime(t -> relativeState(orbit, t).position()
                        .distanceTo(relativeState(childOrbit, t).position()) - radius, relativeSpeed, from, to);
                if (Double.isFinite(time) && (next == null || time < next.seconds())) {
                    next = new Crossing(child.id(), time);
                    to = time;
                }
            }
        }
        return next;
    }

    private static double crossingTime(DoubleUnaryOperator clearance, double speed, double from, double to) {
        return crossingTime(clearance, speed, from, clearance.applyAsDouble(from), to, clearance.applyAsDouble(to));
    }

    private static double crossingTime(DoubleUnaryOperator clearance, double speed,
                                       double from, double start, double to, double end) {
        if (start < 0) {
            return from;
        }
        // The sum bounds whether a crossing and return could fit between two same-side samples.
        double elapsed = to - from;
        if (start + end > speed * elapsed) {
            return Double.POSITIVE_INFINITY;
        }
        double middle = from + elapsed / 2;
        if (elapsed <= CROSSING_TIME_TOLERANCE || middle == from || middle == to) {
            return end < 0 ? to : Double.POSITIVE_INFINITY;
        }
        double mid = clearance.applyAsDouble(middle);
        double first = crossingTime(clearance, speed, from, start, middle, mid);
        return Double.isFinite(first) ? first : crossingTime(clearance, speed, middle, mid, to, end);
    }

    private record Crossing(ResourceLocation center, double seconds) {}
}
