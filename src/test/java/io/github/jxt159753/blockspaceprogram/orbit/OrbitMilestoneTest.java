package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneProgress;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.Test;

import static org.junit.Assert.*;

public class OrbitMilestoneTest {
    @Test
    public void customDimensionSuppliesFlightParametersButProgressBelongsToTheBody() throws Exception {
        var id = ResourceLocation.parse("example:planet");
        var surface = ResourceLocation.parse("example:surface");
        var rotation = new CelestialBody.Rotation(1200);
        var planet = new CelestialBody(id, surface, 60_000, 3.5e10, rotation, 1024, null, null);
        var star = new CelestialBody(OrbitalSystem.STAR, null, 460_000, 6e14, rotation, 1024, null,
                new CelestialBody.Star(new PlanetFlightProperties.Color(1, 1, 1), 1));
        var profile = new PlanetFlightProperties.Profile(new PlanetFlightProperties(64, 60_000, 9.8, 1, 4_000, 500),
                Optional.empty(), PlanetFlightProperties.Appearance.DEFAULT, 1, Optional.empty());
        var profiles = PlanetFlightProperties.class.getDeclaredField("planets");
        profiles.setAccessible(true);
        var previous = profiles.get(null);
        try {
            profiles.set(null, Map.of(surface, profile));
            assertSame(profile, planet.flightProfile());
            assertNull(star.flightProfile());
            var data = new OrbitalSavedData(StarSystem.LEGACY, new OrbitalSystem(planet));
            var shipId = UUID.randomUUID();
            var orbit = new Orbit(id, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
            data.put(new OrbitingShip(shipId, orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag()));
            OrbitalMilestones.onStoredChange(data, Set.of(shipId));
            var marked = data.ship(shipId);
            var progress = ShipMilestoneProgress.read(marked.shipData());
            assertTrue(progress.hasOrbit(id));
            assertFalse(progress.hasOrbit(surface));
            OrbitalMilestones.onStoredChange(data, Set.of(shipId));
            assertSame(marked, data.ship(shipId));
        } finally {
            profiles.set(null, previous);
        }
    }

    @Test
    public void periapsisMustBeAboveTheThresholdInAltitude() {
        assertTrue(OrbitMilestone.detect(60_000, 63_999, 68_000, 4_000).isEmpty());
        assertTrue(OrbitMilestone.detect(60_000, 64_000, 68_000, 4_000).isEmpty());
        var orbit = OrbitMilestone.detect(60_000, 64_001, 68_000, 4_000).orElseThrow();
        assertEquals(4_001, orbit.periapsisAltitude(), 0);
        assertEquals(8_000, orbit.apoapsisAltitude(), 0);
    }

    @Test
    public void vacuumUsesTheDescentHeight() {
        assertTrue(OrbitMilestone.detect(12_000, 12_999, 14_000, 1_000).isEmpty());
        var orbit = OrbitMilestone.detect(12_000, 13_001, 14_000, 1_000).orElseThrow();
        assertEquals(1_001, orbit.periapsisAltitude(), 0);
        assertEquals(2_000, orbit.apoapsisAltitude(), 0);
        assertTrue(OrbitMilestone.detect(12_000, 14_000, 14_000, Double.POSITIVE_INFINITY).isEmpty());
    }

    @Test
    public void escapeWithPeriapsisAboveTheAtmosphereDoesNotQualify() {
        assertTrue(OrbitMilestone.detect(60_000, 65_750, Double.POSITIVE_INFINITY, 4_000).isEmpty());
    }
}
