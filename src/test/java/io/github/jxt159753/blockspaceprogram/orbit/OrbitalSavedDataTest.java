package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.IOUtilities;
import org.joml.Quaterniond;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class OrbitalSavedDataTest {
    private static final HolderLookup.Provider REGISTRIES = HolderLookup.Provider.create(Stream.empty());
    private static final SavedData.Factory<OrbitalSavedData> FACTORY =
            OrbitalSavedData.factory(() -> StarSystem.LEGACY, CelestialBodyDefinition::builtIn);
    @Rule
    public final TemporaryFolder worldData = new TemporaryFolder();

    @BeforeClass
    public static void detectGameVersion() {
        SharedConstants.tryDetectVersion();
    }

    @Test
    public void loadsClockAndFullShipAfterReopeningWorldData() {
        var storage = openStorage();
        var starSystem = new StarSystem(StarSystem.Spacing.NEAR, StarSystem.Shape.NATURAL, Long.MIN_VALUE, Map.of());
        var data = new OrbitalSavedData(starSystem, starSystem.createSystem(CelestialBodyDefinition.builtIn()));
        storage.set(OrbitalSavedData.STORAGE_ID, data);
        UUID id = UUID.randomUUID();
        var orientation = new Quaterniond().rotateXYZ(0.2, -0.7, 0.4);
        var angularVelocity = new Vec3(0.11, -0.04, 0.23);
        var shipData = new CompoundTag();
        shipData.putDouble("remaining_fuel", 14.25);
        var savedShip = new OrbitingShip(id, new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0)), orientation, angularVelocity, shipData);
        data.put(savedShip);
        data.advanceTicks(REGISTRIES, 100_000);
        data.advanceTicks(REGISTRIES, 1);
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();

        var reopened = openStorage();
        OrbitalSavedData loaded = reopened.computeIfAbsent(FACTORY, OrbitalSavedData.STORAGE_ID);
        assertEquals(100_001, loaded.orbitTicks());
        assertEquals(5_000.05, loaded.orbitSeconds(), 0);
        assertFalse(loaded.isDirty());
        assertEquals(data.starSystem(), loaded.starSystem());
        assertEquals(data.system().body(OrbitalSystem.MOON), loaded.system().body(OrbitalSystem.MOON));
        assertEquals(savedShip, loaded.ship(id));
        OrbitingShip handoff = loaded.remove(id);
        assertEquals(orientation, handoff.orientation());
        assertEquals(angularVelocity, handoff.angularVelocity());
        assertEquals(shipData, handoff.shipData());
        reopened.save();
        IOUtilities.waitUntilIOWorkerComplete();
        assertNull(openStorage().computeIfAbsent(FACTORY, OrbitalSavedData.STORAGE_ID).ship(id));
    }

    @Test
    public void missingStarSystemResetsShipsAndClockAndWritesBackM3() {
        var tag = savedOrbitData();
        tag.remove("star_system");
        assertResetToM3(tag);
    }

    @Test
    public void malformedStarSystemResetsShipsAndClockAndWritesBackM3() {
        var tag = savedOrbitData();
        tag.putString("star_system", "invalid");
        assertResetToM3(tag);

        tag = savedOrbitData();
        tag.getCompound("star_system").putString("orbit_shape", "invalid");
        assertResetToM3(tag);
    }

    @Test
    public void oldMoonOrbitIsRegeneratedFromSavedSettingsAndKeepsTheShip() {
        var tag = savedOrbitData();
        var profile = tag.getCompound("star_system");
        profile.remove("orbits");
        profile.putLong("seed", 53);
        profile.putString("orbit_shape", "natural");
        profile.putString("moon_orbit", "Ignored legacy field");
        var before = new OrbitElements(0x1.700473e1b3fdp18, 0x1.1a1003cf31365p-6, 0x1.6b35b888f5dp-5,
                0x1.1bfcc22f38123p2, 0x1.57e1367ebd429p1, 0x1.413aac2c5800bp-6, 0);
        var loaded = FACTORY.deserializer().apply(tag, REGISTRIES);
        assertEquals(2_000, loaded.orbitTicks());
        assertTrue(loaded.isDirty());
        assertEquals(before, loaded.system().body(OrbitalSystem.MOON).orbit().elements());
        var expectedShip = OrbitingShip.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("ships")).getOrThrow().getFirst();
        assertEquals(expectedShip, loaded.ship(expectedShip.id()));
        assertEquals(OrbitalSystem.withMoonOrbit(before).absoluteState(expectedShip.orbit(), loaded.orbitSeconds()),
                loaded.system().absoluteState(expectedShip.orbit(), loaded.orbitSeconds()));
        var saved = loaded.save(new CompoundTag(), REGISTRIES).getCompound("star_system");
        assertFalse(saved.contains("moon_orbit"));
        assertTrue(saved.getCompound("orbits").contains("blockspaceprogram:moon"));
    }

    @Test
    public void addedOrbitIsSavedAndRemovingBodyDropsOnlyItsOrbitAndShips() {
        var customFactory = OrbitalSavedData.factory(() -> StarSystem.LEGACY, CelestialBodyDefinitionTest::withTestMoon);
        var tag = savedOrbitData();
        var loaded = customFactory.deserializer().apply(tag, REGISTRIES);
        var testMoon = CelestialBodyDefinitionTest.TEST_MOON;
        assertTrue(loaded.isDirty());
        assertEquals(OrbitalSystem.LEGACY_MOON_ORBIT, loaded.starSystem().orbits().get(OrbitalSystem.MOON));
        var kept = loaded.ships().iterator().next();
        UUID removed = UUID.randomUUID();
        loaded.put(new OrbitingShip(removed, new Orbit(testMoon,
                OrbitElements.fromSemiMajorAxis(1_500, 0, 0, 0, 0, 0, 0)), new Quaterniond(), Vec3.ZERO, new CompoundTag()));

        var saved = loaded.save(new CompoundTag(), REGISTRIES);
        var reopened = customFactory.deserializer().apply(saved, REGISTRIES);
        assertFalse(reopened.isDirty());
        assertEquals(loaded.starSystem(), reopened.starSystem());
        assertEquals(loaded.ship(removed), reopened.ship(removed));

        var withoutPack = FACTORY.deserializer().apply(saved, REGISTRIES);
        assertTrue(withoutPack.isDirty());
        assertNull(withoutPack.system().findBody(testMoon));
        assertNull(withoutPack.starSystem().orbits().get(testMoon));
        assertNull(withoutPack.ship(removed));
        assertEquals(kept, withoutPack.ship(kept.id()));
        assertEquals(loaded.orbitTicks(), withoutPack.orbitTicks());
    }

    @Test
    public void invalidBodyTableUsesBundledBodiesAndKeepsValidSavedShips() {
        var invalidFactory = OrbitalSavedData.factory(() -> StarSystem.LEGACY,
                () -> CelestialBodyDefinition.parentFirst(Map.of()));
        var loaded = invalidFactory.deserializer().apply(savedOrbitData(), REGISTRIES);
        assertEquals(StarSystem.LEGACY, loaded.starSystem());
        assertEquals(2, loaded.system().bodies().size());
        assertEquals(2_000, loaded.orbitTicks());
        assertEquals(1, loaded.ships().size());
    }

    private static CompoundTag savedOrbitData() {
        var orbit = new Orbit(OrbitalSystem.MOON, OrbitElements.fromSemiMajorAxis(15_000, 0, 0.2, 0.1, 0, 1, 20));
        var ship = new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag());
        var tag = new CompoundTag();
        tag.putLong("orbit_ticks", 2_000);
        tag.put("ships", OrbitingShip.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.of(ship)).getOrThrow());
        tag.put("star_system", StarSystem.CODEC.encodeStart(NbtOps.INSTANCE, StarSystem.LEGACY).getOrThrow());
        return tag;
    }

    private static void assertResetToM3(CompoundTag tag) {
        var reset = FACTORY.deserializer().apply(tag, REGISTRIES);
        assertTrue(reset.isDirty());
        assertEquals(StarSystem.LEGACY, reset.starSystem());
        var moon = reset.system().body(OrbitalSystem.MOON).orbit().elements();
        assertEquals(360_000, moon.semiMajorAxis(), 0);
        assertEquals(0, moon.meanAnomalyAtEpoch(), 0);
        assertEquals(0, reset.orbitTicks());
        assertTrue(reset.ships().isEmpty());
        var saved = reset.save(new CompoundTag(), REGISTRIES);
        assertEquals(StarSystem.LEGACY, StarSystem.CODEC.parse(NbtOps.INSTANCE, saved.get("star_system")).getOrThrow());
    }

    @Test
    public void queuedManeuverSurvivesRestartAndClearsWhenTheShipHasNoPropulsion() {
        var storage = openStorage();
        OrbitalSavedData data = storage.computeIfAbsent(FACTORY, OrbitalSavedData.STORAGE_ID);
        UUID id = UUID.randomUUID();
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        var node = new ManeuverNode(12.075, new Vec3(30, 0, 0));
        var req = Optional.of(node);
        var ship = new OrbitingShip(id, orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag());
        data.put(ship);
        assertEquals(OrbitalSavedData.ManeuverResult.INSUFFICIENT_FUEL, data.commandManeuver(id, req, REGISTRIES));
        data.put(ship.withManeuver(req));
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();

        var loaded = openStorage().computeIfAbsent(FACTORY, OrbitalSavedData.STORAGE_ID);
        assertEquals(req, loaded.ship(id).maneuver());
        loaded.advanceTicks(REGISTRIES, 241);
        assertEquals(12.05, loaded.orbitSeconds(), 0);
        assertEquals(req, loaded.ship(id).maneuver());
        var result = loaded.advanceTicks(REGISTRIES, 1);
        assertTrue(loaded.ship(id).maneuver().isEmpty());
        assertEquals(orbit, loaded.ship(id).orbit());
        assertEquals(List.of(new OrbitalSavedData.ManeuverFailure(id, null,
                OrbitalSavedData.ManeuverResult.INSUFFICIENT_FUEL, 0)), result.failures());
    }

    @Test
    public void reportsBothSoiCrossingsOfAFlybyInOneAdvance() {
        var data = new OrbitalSavedData(StarSystem.LEGACY, OrbitalSystem.legacy());
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        var shipData = new CompoundTag();
        shipData.putUUID("ShipOwner", owner);
        var approach = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(
                345_000, 0, Math.PI, 0, 0, -0.5, 0));
        data.put(new OrbitingShip(id, approach, new Quaterniond(), Vec3.ZERO, shipData));

        var crossings = data.advanceTicks(REGISTRIES, 1_000 * OrbitalSavedData.TICKS_PER_SECOND).crossings();
        assertEquals(2, crossings.size());
        for (var crossing : crossings) {
            assertEquals(ShipOrbitEvent.Kind.SOI_CHANGED, crossing.kind());
            assertEquals(id, crossing.shipId());
            assertEquals(owner, crossing.ownerId());
        }
        var arrival = crossings.getFirst();
        var departure = crossings.getLast();
        assertEquals(OrbitalSystem.MOTHER_PLANET, arrival.previousCenter());
        assertEquals(OrbitalSystem.MOON, arrival.orbit().center());
        assertEquals(OrbitalSystem.MOON, departure.previousCenter());
        assertEquals(OrbitalSystem.MOTHER_PLANET, departure.orbit().center());
        assertTrue(arrival.orbit().elements().epochSeconds() < departure.orbit().elements().epochSeconds());
        assertEquals(departure.orbit(), data.ship(id).orbit());
        assertTrue(data.advanceTicks(REGISTRIES, 1).crossings().isEmpty());
    }

    private DimensionDataStorage openStorage() {
        return new DimensionDataStorage(worldData.getRoot(), DataFixers.getDataFixer(), REGISTRIES);
    }
}
