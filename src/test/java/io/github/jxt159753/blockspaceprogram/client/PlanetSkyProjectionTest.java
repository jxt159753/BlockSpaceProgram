package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSunlight;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemTest;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

public class PlanetSkyProjectionTest {
    private static final PlanetFlightProperties OVERWORLD = new PlanetFlightProperties(63, 60_000, 9.8, 1.225, 4_000, 1_200);
    private static final ResourceLocation EARTH = OrbitalSystem.MOTHER_PLANET;
    private static final OrbitalSystem M3 = OrbitalSystem.legacy();
    private static final Vec3 EQUATOR = new Vec3(0, 63, 0);

    @Test
    public void surfaceSeedIsRepeatableForEachBody() {
        String moon = "blockspaceprogram:moon";
        assertEquals(PlanetSkyProjection.surfaceSeed(moon), PlanetSkyProjection.surfaceSeed(moon));
        assertNotEquals(PlanetSkyProjection.surfaceSeed("minecraft:overworld"), PlanetSkyProjection.surfaceSeed(moon));
    }

    @Test
    public void solarElevationUsesOrbitalTimeAndLongitude() {
        assertVector(new Vec3(1, 0, 0), localSun(EQUATOR, 0));
        assertVector(new Vec3(0, 1, 0), localSun(EQUATOR, 300));
        assertVector(new Vec3(-1, 0, 0), localSun(EQUATOR, 600));
        assertVector(new Vec3(0, -1, 0), localSun(EQUATOR, 900));
        assertVector(localSun(EQUATOR, 300), localSun(EQUATOR.add(377_088, 0, 0), 300));
        assertVector(localSun(EQUATOR, 300), localSun(EQUATOR.add(94_272, 0, 0), 0));
    }

    @Test
    public void shaderWorldTimeUsesSolarAngleAndKeepsTheVanillaDay() {
        long sameDay = 42_000;
        assertEquals(47_215, PlanetSkyProjection.vanillaDayTime(sameDay, localSun(EQUATOR, 0)));
        assertEquals(30_000, PlanetSkyProjection.vanillaDayTime(sameDay, localSun(EQUATOR, 300)));
        assertEquals(36_785, PlanetSkyProjection.vanillaDayTime(sameDay, localSun(EQUATOR, 600)));
        assertEquals(42_000, PlanetSkyProjection.vanillaDayTime(sameDay, localSun(EQUATOR, 900)));
    }

    @Test
    public void realDirectionsAndVanillaSkyAngleStayAlignedOverAYear() {
        for (boolean natural : new boolean[]{false, true}) {
            var system = StarSystemTest.farOrbit(natural, 456);
            var home = system.body(EARTH);
            double year = home.orbit().elements().period(system.root().gravitationalParameter());
            assertEquals(164_628.543, year, 0.001);
            double speed = PlanetFrame.surfaceVelocity(system, home, new Vec3(home.radius(), 0, 0), 0).length();
            assertEquals(1_191.316332, 2 * Math.PI * home.radius() / speed, 1e-6);
            double maxError = 0, maxPhase = 0, previousEast = 0;
            int noons = 0;
            for (int second = 0; second <= Math.ceil(year); second++) {
                double t = Math.min(second, year);
                var view = PlanetSkyProjection.onSurface(system, home, OVERWORLD, EQUATOR, t);
                var light = OrbitalSunlight.at(system, view.position(), t);
                var sun = view.toLocal(light.direction());
                var actual = view.toLocal(system.bodyState(OrbitalSystem.STAR, t).position().subtract(view.position())).normalize();
                assertVector(actual, sun);
                double day = PlanetSkyProjection.vanillaDayTime(20L * second, sun) / 24_000.0 - 0.25;
                double phase = day - Math.floor(day);
                double vanilla = (2 * phase + (1 - Math.cos(Math.PI * phase)) / 2) / 3;
                maxError = Math.max(maxError, 360 * Math.abs(Math.IEEEremainder(
                        vanilla - PlanetSkyProjection.solarAngle(actual), 1)));
                // The hour angle crosses zero at local noon, even with a nonzero solar declination.
                if (previousEast > 0 && sun.x <= 0) {
                    double noon = t - 1 + previousEast / (previousEast - sun.x);
                    maxPhase = Math.max(maxPhase, Math.abs(noon - (1_200 * noons + 300)));
                    noons++;
                }
                previousEast = sun.x;
            }
            System.out.printf("Natural %s, %d noons, max sky error %.9f deg, max noon offset %.6f s%n",
                    natural, noons, maxError, maxPhase);
            assertEquals(137, noons);
            assertTrue(maxError < 0.01);
            assertTrue(maxPhase < (natural ? 30 : 1));
        }
    }

    @Test
    public void surfaceViewAccountsForParallaxAndAngularSize() {
        Vec3 moon = M3.bodyState(OrbitalSystem.MOON, 0).position();
        var observer = surface(EQUATOR, 0);
        assertVector(new Vec3(0, 300_000, 0), observer.toLocal(moon.subtract(observer.position())));
        assertEquals(0.04, 12_000 / moon.distanceTo(observer.position()), 1e-10);

        var high = surface(EQUATOR.add(0, 10_000, 0), 0);
        assertVector(new Vec3(0, -70_000, 0), high.toLocal(high.position().scale(-1)));
        assertEquals(0.8571428571428571, 60_000 / high.position().length(), 1e-10);
    }

    @Test
    public void lunarObserverUsesTheCurrentSystemPositionAndPhase() {
        var system = OrbitalSystem.withMoonOrbit(OrbitElements.fromSemiMajorAxis(240_000, 0, 0, 0, 0, Math.PI / 2, 0));
        var moon = system.body(OrbitalSystem.MOON);
        var properties = new PlanetFlightProperties(63, 12_000, 1.6, 0, 0, 1_200);
        var observer = PlanetSkyProjection.onSurface(system, moon, properties, EQUATOR, 0);
        assertVector(new Vec3(0, 228_000, 0), observer.position());
        assertVector(new Vec3(0, 228_000, 0), observer.toLocal(observer.position().scale(-1)));
    }

    @Test
    public void orbitalCameraFollowsReferenceAndIncludesLocalOffset() {
        var reference = new Orbit(EARTH, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        var origin = new Vec3(1_000, 500, -2_000);
        var region = new OrbitalView(ResourceLocation.withDefaultNamespace("the_end"), origin, Optional.of(reference));
        Vec3 camera = origin.add(10, 20, 30);
        double quarterPeriod = Math.PI / 2 * Math.sqrt(Math.pow(70_000, 3) / 3.528e10);
        assertVector(new Vec3(70_010, -30, 20), PlanetSkyProjection.inOrbit(M3, region, camera, 0).position());
        assertVector(new Vec3(10, 69_970, 20), PlanetSkyProjection.inOrbit(M3, region, camera, quarterPeriod).position());
    }

    @Test
    public void daylightAndFaceLightingSurviveAChangeOfWorldAxes() {
        var origin = new Vec3(16_384, 4096, 0);
        var offset = new Vec3(38, 17, -49);
        var surfacePosition = new Vec3(15_000, 6063, -7_000);
        for (var id : new ResourceLocation[] {EARTH, OrbitalSystem.MOON}) {
            var body = M3.body(id);
            for (double seconds : new double[] {0, 300, 600, 900}) {
                var frame = PlanetFrame.atDimension(M3, body, 63, surfacePosition, seconds);
                var referencePosition = frame.relativePosition().subtract(OrbitalRegion.toInertial(offset));
                var tangent = frame.east().scale(Math.sqrt(body.gravitationalParameter() / referencePosition.length()));
                var reference = new Orbit(id, OrbitElements.fromState(body.gravitationalParameter(),
                        new OrbitalState(referencePosition, tangent), seconds));
                var view = new OrbitalView(ResourceLocation.parse("blockspaceprogram:orbital_space"),
                        origin, Optional.of(reference));
                var lighting = PlanetSkyProjection.orbitalLighting(M3, view, origin.add(offset), seconds);
                var expectedSun = frame.toDimensionDirection(new Vec3(0, 1, 0));
                assertVector(expectedSun, lighting.localSun());
                assertEquals(PlanetSkyProjection.vanillaDayTime(42_000, expectedSun),
                        PlanetSkyProjection.vanillaDayTime(42_000, lighting.localSun()));
                for (Vec3 direction : new Vec3[] {new Vec3(0.2, 1, -0.7), new Vec3(-0.2, 1, 0.7), expectedSun}) {
                    var actual = lighting.surfaceToOrbit().transform(direction.toVector3f());
                    var expected = OrbitalRegion.toLocal(frame.toInertialDirection(direction));
                    assertEquals(0, expected.distanceTo(new Vec3(actual)), 3e-7);
                }
            }
        }
    }

    @Test
    public void firstHandoffSkyUsesTheSourceObserverInTheNewCameraAxes() {
        double seconds = 300;
        var source = surface(new Vec3(1_000, 5_063, -275), seconds);
        var target = surface(new Vec3(2_000, 4_900, -285), seconds);
        var frame = new Quaterniond().rotationAxis(.8, 0, 1, 0);
        var correction = PlanetSkyProjection.HandoffCorrection.between(source, target, frame);
        var first = correction.apply(target, 1);
        assertVector(source.position(), first.position());
        for (var body : M3.bodies()) {
            Vec3 center = M3.bodyState(body.id(), seconds).position();
            Vec3 direction = source.toLocal(center.subtract(source.position())).normalize();
            var rotated = frame.transform(new Vector3d(direction.x, direction.y, direction.z));
            assertVector(new Vec3(rotated.x, rotated.y, rotated.z),
                    first.toLocal(center.subtract(first.position())).normalize());
        }
        assertVector(target.position(), correction.apply(target, 0).position());
    }

    private static PlanetSkyProjection.Observer surface(Vec3 camera, double seconds) {
        return PlanetSkyProjection.onSurface(M3, M3.body(EARTH), OVERWORLD, camera, seconds);
    }

    private static Vec3 localSun(Vec3 camera, double seconds) {
        var observer = surface(camera, seconds);
        return observer.toLocal(OrbitalSunlight.at(M3, observer.position(), seconds).direction());
    }

    private static void assertVector(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x, actual.x, 1e-7);
        assertEquals(expected.y, actual.y, 1e-7);
        assertEquals(expected.z, actual.z, 1e-7);
    }
}
