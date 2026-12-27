package io.github.jxt159753.blockspaceprogram.orbit;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.MOON;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.MOTHER_PLANET;
import static org.junit.Assert.*;

/** Replays both #455 candidates through the same system and forecast used by the game. */
public class StarScaleTest {
    public static final ResourceLocation STAR = ResourceLocation.parse("bsp_scale:star");
    private static final double PARKING_RADIUS = 70_000;
    private static final double DAY = 1_200;
    private static final double TAU = Math.PI * 2;

    private static CelestialBodyDefinition read(String scale, ResourceLocation id) throws IOException {
        Path file = Path.of(System.getProperty("blockspaceprogram.projectDirectory"), "experiments/star-system/scales",
                scale, "data", id.getNamespace(), "celestial_body", id.getPath() + ".json");
        return CelestialBodyDefinition.parse(id, JsonParser.parseString(Files.readString(file)));
    }

    private static List<CelestialBodyDefinition> definitions(String scale) throws IOException {
        return List.of(read(scale, STAR), read(scale, MOTHER_PLANET), CelestialBodyDefinition.builtIn().getLast());
    }

    /** Zero longitude points toward the star a quarter of a solar day after the initial epoch. */
    public static OrbitalSystem system(String scale, double eccentricity, double inclination) throws IOException {
        var bodies = definitions(scale);
        double a = bodies.get(1).ranges().far().max();
        var mother = OrbitElements.fromSemiMajorAxis(a, eccentricity, inclination, 0, -Math.PI / 2, 0, 0);
        var moon = OrbitElements.fromSemiMajorAxis(600_000, 0.05, Math.toRadians(5), 0, 0, 0, 0);
        return new OrbitalSystem(bodies.getFirst().body(null), bodies.get(1).body(mother), bodies.getLast().body(moon));
    }

    public static OrbitalSystem seeded(String scale, long seed) throws IOException {
        return new StarSystem(StarSystem.Spacing.FAR, StarSystem.Shape.NATURAL, seed, Map.of())
                .createSystem(definitions(scale));
    }

    @Test
    public void farNaturalGenerationFitsEvenAtItsUpperBounds() throws IOException {
        for (String scale : List.of("A", "B")) {
            var bodies = definitions(scale);
            for (int seed = 0; seed < 1000; seed++) {
                var generated = new StarSystem(StarSystem.Spacing.FAR, StarSystem.Shape.NATURAL, seed, Map.of())
                        .createSystem(bodies);
                assertTrue(generated.body(MOON).orbit().elements().apoapsis() + generated.sphereOfInfluence(MOON)
                        < generated.sphereOfInfluence(MOTHER_PLANET));
            }
            var system = system(scale, 0.05, Math.toRadians(5));
            double moonEdge = system.body(MOON).orbit().elements().apoapsis() + system.sphereOfInfluence(MOON);
            double sphere = system.sphereOfInfluence(MOTHER_PLANET);
            assertTrue(moonEdge < sphere);
            assertTrue(sphere >= 1_500_000);
            System.out.printf(Locale.ROOT, "%s: SOI %.3f m; moon edge %.3f m; margin %.3f m%n",
                    scale, sphere, moonEdge, sphere - moonEdge);
        }
    }

    /** Rotate the periapsis of a tangential escape burn until the heliocentric period equals a year. */
    private static Orbit departure(OrbitalSystem system, double angle) {
        double mu = system.body(MOTHER_PLANET).gravitationalParameter();
        double e = 1 + PARKING_RADIUS * 300 * 300 / mu;
        return new Orbit(MOTHER_PLANET, new OrbitElements(PARKING_RADIUS * (1 + e), e, 0, 0, angle, 0, 0));
    }

    private static double periodError(OrbitalSystem system, double angle) {
        var next = system.nextPatch(departure(system, angle), 0, 14_400);
        if (next == null || !next.center().equals(STAR)) return Double.NaN;
        return next.elements().semiMajorAxis() - system.body(MOTHER_PLANET).orbit().elements().semiMajorAxis();
    }

    private static Orbit resonantDeparture(OrbitalSystem system) {
        double lo = 0;
        double left = periodError(system, 0);
        for (int i = 1; i <= 128; i++) {
            double hi = TAU * i / 128;
            double right = periodError(system, hi);
            if (left * right <= 0) {
                for (int j = 0; j < 48; j++) {
                    double mid = (lo + hi) * 0.5;
                    if (periodError(system, mid) * left > 0) lo = mid;
                    else hi = mid;
                }
                return departure(system, lo);
            }
            lo = hi;
            left = right;
        }
        throw new AssertionError("No one-year solution");
    }

    @Test
    public void compareMapMarkersToIncrementalServerPropagation() throws IOException {
        for (String scale : List.of("A", "B")) {
            var system = system(scale, 0, 0);
            var flight = resonantDeparture(system);
            var map = OrbitalMapForecast.calculate(new OrbitalMapOrbits(system, flight), false, null, null, 0).coast();
            var crossings = map.markers().stream().filter(marker -> marker.kind() == OrbitalMapForecast.Kind.ENTRY
                    || marker.kind() == OrbitalMapForecast.Kind.EXIT).limit(2).toList();
            assertEquals(2, crossings.size());
            assertEquals(OrbitalMapForecast.Kind.EXIT, crossings.getFirst().kind());
            assertEquals(OrbitalMapForecast.Kind.ENTRY, crossings.getLast().kind());
            double now = 0;
            for (var marker : crossings) {
                assertEquals(MOTHER_PLANET, marker.body());
                double stop = marker.seconds() - 2;
                // Coast in 1,000x steps, then take ordinary 1x ticks across each boundary.
                while (now + 50 < stop) {
                    flight = system.advance(flight, now, now + 50);
                    now += 50;
                }
                flight = system.advance(flight, now, stop);
                now = stop;
                var center = flight.center();
                while (center.equals(flight.center()) && now < marker.seconds() + 2) {
                    flight = system.advance(flight, now, now + 0.05);
                    now += 0.05;
                }
                assertEquals(center.equals(STAR) ? MOTHER_PLANET : STAR, flight.center());
                double epoch = flight.elements().epochSeconds();
                var predicted = OrbitalMapOrbits.minecraftVector(marker.position());
                var observed = system.absoluteState(flight, epoch).position();
                double sameEpoch = system.absoluteState(flight, marker.seconds()).position().distanceTo(predicted);
                System.out.printf(Locale.ROOT,
                        "%s: %s at %.6f s; dt %+.6f ms; event separation %.6f m; same-time error %.9f m%n",
                        scale, marker.kind(), marker.seconds(), (epoch - marker.seconds()) * 1000,
                        observed.distanceTo(predicted), sameEpoch);
                assertEquals(marker.seconds(), epoch, 0.005);
                assertTrue(sameEpoch < 0.1);
            }
        }
    }

    @Test
    public void frameRoundTripPreservesNearbyObjects() throws IOException {
        var local = new OrbitalState(OrbitalRegion.ORIGIN.add(0.311, -0.659, 1.703), new Vec3(0.19, 3.57, -0.01));
        for (String scale : List.of("A", "B")) {
            var system = system(scale, 0, 0);
            Orbit flight = system.body(MOTHER_PLANET).orbit();
            double year = flight.elements().period(system.root().gravitationalParameter());
            double peak = 0;
            for (int i = 0; i <= 4096; i++) {
                var frame = new OrbitalRegion.Frame(system, flight, OrbitalRegion.ORIGIN, year * i / 4096);
                peak = Math.max(peak, frame.local(frame.absolute(local)).position().distanceTo(local.position()));
            }
            assertTrue(peak < 0.000001);
            System.out.printf(Locale.ROOT, "%s: frame max %.3f nm%n", scale, peak * 1e9);
        }
    }

    public static double injection(OrbitalSystem system, double ratio) {
        var mother = system.body(MOTHER_PLANET);
        double v = Math.sqrt(system.root().gravitationalParameter() / mother.orbit().elements().semiMajorAxis());
        double excess = v * (Math.sqrt(2 * ratio / (1 + ratio)) - 1);
        double circular = Math.sqrt(mother.gravitationalParameter() / PARKING_RADIUS);
        return Math.sqrt(2 * circular * circular + excess * excess) - circular;
    }

    @Test
    public void compareHohmannWarpAndBoundaryStop() throws IOException {
        int rate = OrbitalTimeWarp.multiplier(10);
        assertEquals(100_000, rate);
        for (String scale : List.of("A", "B")) {
            var base = system(scale, 0, 0);
            double year = base.body(MOTHER_PLANET).orbit().elements().period(base.root().gravitationalParameter());
            var leg = ScaleTransfer.leg(base);
            double duration = leg.duration();
            var destination = ScaleTransfer.DESTINATION;
            var system = leg.system();
            var transfer = leg.transfer();
            long tick = 0;
            int frames = 0;
            double entry = Double.NaN;
            var clock = new ScaleTransfer.GuardedClock();
            while (tick / 20.0 < duration) {
                frames++;
                var next = system.nextPatch(transfer, tick / 20.0, (tick + rate) / 20.0);
                assertEquals(next != null, clock.step(leg, tick + rate));
                if (next != null) {
                    assertEquals(destination, next.center());
                    entry = next.elements().epochSeconds();
                    assertEquals(4, clock.rate);
                    assertEquals(entry, clock.entry, 0);
                    var legs = List.of(transfer, next);
                    // Existing logic only checks a descent shell or a close encounter with another ship.
                    double descent = OrbitalTimeWarp.firstDescent(system, legs, Map.of(destination, 35_000.0),
                            Vec3.ZERO, tick / 20.0, entry + 0.05);
                    assertTrue(descent > entry);
                    break;
                }
                tick += rate;
            }
            double lead = entry - clock.tick / 20.0;
            var close = new ScaleTransfer.GuardedClock();
            close.tick = clock.tick;
            assertTrue(close.step(leg, tick + rate));
            assertEquals(clock.tick, close.tick);
            assertEquals(4, close.rate);
            assertTrue(lead > 0 && lead <= 0.050001);
            assertEquals(STAR, system.advance(transfer, tick / 20.0, clock.tick / 20.0).center());
            var patches = system.conics(transfer, tick / 20.0, (tick + rate) / 20.0);
            assertEquals(destination, patches.get(1).center());
            System.out.printf(Locale.ROOT, "%s: unguarded centers %s%n",
                    scale, patches.stream().map(Orbit::center).toList());
            System.out.printf(Locale.ROOT, "%s: year %.3f s; rotation %.6f s; transfer %.3f s; "
                    + "injection %.3f m/s; at 20 TPS %.2f s; entry %.6f s in frame %d; guard lead %.6f s%n",
                    scale, year, DAY * year / (year + DAY), duration, injection(base, 1.5),
                    Math.ceil(duration * 20 / rate) / 20, entry, frames, lead);
        }
    }
}
