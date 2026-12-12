package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.IOUtilities;
import org.joml.Quaterniond;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class OrbitalSavedDataTest {
    private static final HolderLookup.Provider REGISTRIES = HolderLookup.Provider.create(Stream.empty());
    @Rule
    public final TemporaryFolder worldData = new TemporaryFolder();

    @BeforeClass
    public static void detectGameVersion() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before
    public void createDataDirectory() throws IOException {
        worldData.newFolder("data");
    }

    @Test
    public void loadsClockAndFullShipAfterReopeningWorldData() {
        var storage = openStorage();
        var starSystem = StarSystem.generate(StarSystem.Spacing.NEAR, StarSystem.Shape.NATURAL, Long.MIN_VALUE);
        var data = new OrbitalSavedData(starSystem);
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
        OrbitalSavedData loaded = reopened.computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
        assertEquals(100_001, loaded.orbitTicks());
        assertEquals(5_000.05, loaded.orbitSeconds(), 0);
        assertFalse(loaded.isDirty());
        assertEquals(starSystem, loaded.starSystem());
        assertEquals(starSystem.moonOrbit(), loaded.system().body(OrbitalSystem.MOON).orbit().elements());
        assertEquals(savedShip, loaded.ship(id));
        OrbitingShip handoff = loaded.remove(id);
        assertEquals(orientation, handoff.orientation());
        assertEquals(angularVelocity, handoff.angularVelocity());
        assertEquals(shipData, handoff.shipData());
        reopened.save();
        IOUtilities.waitUntilIOWorkerComplete();
        assertNull(openStorage().computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID).ship(id));
    }

    @Test
    public void expiresStoredDebrisByGameTimeAcrossWarpAndRestart() {
        var storage = openStorage();
        var data = storage.computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        long createdAt = 250;
        long lifetime = 6_000;
        var snapshot = new CompoundTag();
        snapshot.putLong(AssembledShipEntity.SAVED_DEBRIS_SINCE_TAG, createdAt);
        var maneuver = new ManeuverNode(6_000, new Vec3(10, 0, 0));
        var debris = new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond(), Vec3.ZERO, snapshot,
                Optional.of(maneuver));
        var ship = new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag());
        data.put(debris);
        data.put(ship);

        data.advanceTicks(REGISTRIES, 100_000);
        data.removeExpiredDebris(createdAt + lifetime - 1, lifetime);
        assertEquals(debris, data.ship(debris.id()));
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();

        var reopened = openStorage();
        var loaded = reopened.computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
        assertEquals(debris, loaded.ship(debris.id()));
        var tracker = new OrbitalShipTracker();
        var interest = new OrbitalShipTracker.Interest(UUID.randomUUID(), orbit.center(), false);
        var updates = new HashMap<UUID, OrbitingShip>();
        tracker.sync(loaded, interest, Set.of(), updates::put);
        assertTrue(tracker.contains(debris.id()));
        updates.clear();

        loaded.removeExpiredDebris(createdAt + lifetime, 0);
        assertEquals(debris, loaded.ship(debris.id()));
        loaded.removeExpiredDebris(createdAt + lifetime, lifetime);
        assertNull(loaded.ship(debris.id()));
        assertEquals(ship, loaded.ship(ship.id()));
        loaded.advanceTicks(REGISTRIES, OrbitalSavedData.TICKS_PER_SECOND);
        tracker.sync(loaded, interest, loaded.takeChanges(), updates::put);
        assertEquals(Set.of(debris.id()), updates.keySet());
        assertNull(updates.get(debris.id()));
        assertFalse(tracker.contains(debris.id()));

        reopened.save();
        IOUtilities.waitUntilIOWorkerComplete();
        var afterCleanup = openStorage().computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
        assertNull(afterCleanup.ship(debris.id()));
        assertEquals(ship, afterCleanup.ship(ship.id()));
    }

    @Test
    public void renamingPreservesShipDataAndManeuverAndPublishesAChange() {
        var storage = openStorage();
        var data = new OrbitalSavedData(StarSystem.LEGACY);
        storage.set(OrbitalSavedData.STORAGE_ID, data);
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        var ship = savedShip(orbit, 14.25, 83);
        data.put(ship);
        data.takeChanges();

        data.renameShip(ship, "逐月一号 A", REGISTRIES);
        var renamed = data.ship(ship.id());
        assertEquals("逐月一号 A", renamed.customName(REGISTRIES));
        assertEquals(ship.maneuver(), renamed.maneuver());
        assertEquals(Set.of(ship.id()), data.takeChanges());
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();

        var reopened = openStorage();
        var loaded = getOrCreate(reopened);
        assertEquals(renamed, loaded.ship(ship.id()));
        loaded.renameShip(loaded.ship(ship.id()), "", REGISTRIES);
        assertEquals(ship, loaded.ship(ship.id()));
        assertNull(loaded.ship(ship.id()).customNameJson());
        assertEquals(Set.of(ship.id()), loaded.takeChanges());
    }

    @Test
    public void nearRadialShipRestoresItsPositionAfterReopeningWorldData() {
        var storage = openStorage();
        var data = new OrbitalSavedData(StarSystem.LEGACY);
        storage.set(OrbitalSavedData.STORAGE_ID, data);
        data.advanceTicks(REGISTRIES, 840);
        double now = data.orbitSeconds();
        var moon = data.system().body(OrbitalSystem.MOON);
        var direction = new Vec3(1, 2, 3).normalize();
        var tangent = direction.cross(new Vec3(1, 0, 0)).normalize();

        for (double horizontalSpeed : List.of(0.0, 0.001)) {
            var relative = new OrbitalState(direction.scale(13_600), direction.scale(-12).add(tangent.scale(horizontalSpeed)));
            var orbit = ShipOrbitHandoff.fitWithRadialFallback(moon, relative, now);
            var id = UUID.randomUUID();
            data.put(new OrbitingShip(id, orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag()));
            storage.save();
            IOUtilities.waitUntilIOWorkerComplete();

            var loaded = openStorage().computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
            var restored = loaded.remove(id);
            var state = loaded.system().relativeState(restored.orbit(), loaded.orbitSeconds());
            assertEquals(0, state.position().distanceTo(relative.position()), 1);
            assertEquals(0, state.velocity().distanceTo(relative.velocity()), 0.001);
        }
    }

    @Test
    public void recoversOtherShipsWhenIdIsMissing() throws IOException {
        assertShipRecovery(ship -> ship.remove("id"));
    }

    @Test
    public void recoversOtherShipsWhenOrientationIsInvalid() throws IOException {
        assertShipRecovery(ship -> ship.getCompound("orientation").putDouble("x", Double.NaN));
    }

    @Test
    public void recoversOtherShipsWhenCenterIsUnknown() throws IOException {
        assertShipRecovery(ship -> ship.getCompound("orbit").putString("center", "blockspaceprogram:missing_body"));
    }

    @Test
    public void recoversOtherShipsWhenLayoutIsInvalid() throws IOException {
        assertShipRecovery(ship -> ship.getCompound("ship_data").put("Blueprint", new CompoundTag()));
    }

    private void assertShipRecovery(Consumer<CompoundTag> corrupt) throws IOException {
        var starSystem = StarSystem.generate(StarSystem.Spacing.NEAR, StarSystem.Shape.NATURAL, 421);
        var first = savedShip(new Orbit(OrbitalSystem.MOON,
                OrbitElements.fromSemiMajorAxis(15_000, 0.02, 0.2, 0.1, 0, 1, 20)), 14.25, 83);
        var last = savedShip(new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(70_000, 0.04, 0, 0, 0, 0, 0)), 31.75, 127);

        for (int index : List.of(0, 1)) {
            var storage = openStorage();
            var data = new OrbitalSavedData(starSystem);
            storage.set(OrbitalSavedData.STORAGE_ID, data);
            data.advanceTicks(REGISTRIES, 2_000);
            data.put(first);
            data.put(last);
            storage.save();
            IOUtilities.waitUntilIOWorkerComplete();

            var root = NbtIo.readCompressed(orbitFile(), NbtAccounter.unlimitedHeap());
            var entries = root.getCompound("data").getList("ships", Tag.TAG_COMPOUND);
            assertEquals(2, entries.size());
            var damaged = entries.getCompound(index);
            var lostId = damaged.getUUID("id");
            var survivor = first.id().equals(lostId) ? last : first;
            corrupt.accept(damaged);
            NbtIo.writeCompressed(root, orbitFile());

            var reopened = openStorage();
            var loaded = getOrCreate(reopened);
            assertTrue(loaded.isDirty());
            assertSurvivor(loaded, starSystem, survivor);
            reopened.save();
            IOUtilities.waitUntilIOWorkerComplete();

            var restarted = getOrCreate(openStorage());
            assertFalse(restarted.isDirty());
            assertSurvivor(restarted, starSystem, survivor);
            var advanced = restarted.advanceTicks(REGISTRIES, 21);
            assertEquals(2_021, restarted.orbitTicks());
            assertEquals(List.of(new OrbitalSavedData.ManeuverFailure(survivor.id(), null,
                    OrbitalSavedData.ManeuverResult.INSUFFICIENT_FUEL, 0)), advanced.failures());
        }
    }

    private static OrbitingShip savedShip(Orbit orbit, double fuel, double electric) {
        var fuelAmounts = new ListTag();
        fuelAmounts.add(DoubleTag.valueOf(fuel));
        var electricAmounts = new ListTag();
        electricAmounts.add(DoubleTag.valueOf(electric));
        var resources = new CompoundTag();
        resources.put("Fuel", fuelAmounts);
        resources.put("Electric", electricAmounts);
        return new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond().rotateXYZ(0.2, -0.7, 0.4),
                new Vec3(0.11, -0.04, 0.23), resources, Optional.of(new ManeuverNode(101, new Vec3(30, 0, 0))));
    }

    private static void assertSurvivor(OrbitalSavedData data, StarSystem starSystem, OrbitingShip survivor) {
        assertEquals(2_000, data.orbitTicks());
        assertEquals(starSystem, data.starSystem());
        assertEquals(starSystem.moonOrbit(), data.system().body(OrbitalSystem.MOON).orbit().elements());
        assertEquals(List.of(survivor), List.copyOf(data.ships()));
    }

    @Test
    public void unreadableFileIsLeftInPlace() throws IOException {
        Files.write(orbitFile(), new byte[] {0x1f, (byte) 0x8b});
        assertOriginalFileIsPreserved();
    }

    @Test
    public void missingDataPayloadIsLeftInPlace() throws IOException {
        var root = new CompoundTag();
        root.putString("data", "invalid");
        NbtIo.writeCompressed(root, orbitFile());
        assertOriginalFileIsPreserved();
    }

    @Test
    public void malformedShipsListIsLeftInPlace() throws IOException {
        var tag = savedOrbitData();
        tag.putString("ships", "invalid");
        var root = new CompoundTag();
        root.put("data", tag);
        NbtIo.writeCompressed(root, orbitFile());
        assertOriginalFileIsPreserved();
    }

    private void assertOriginalFileIsPreserved() throws IOException {
        byte[] original = Files.readAllBytes(orbitFile());
        var storage = openStorage();
        var failure = assertThrows(IllegalStateException.class, () -> getOrCreate(storage));
        assertTrue(failure.getMessage().contains(orbitFile().toString()));
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        assertArrayEquals(original, Files.readAllBytes(orbitFile()));
    }

    @Test
    public void absentFileInInitializedWorldCreatesM3() {
        var storage = openStorage();
        var created = getOrCreate(storage);
        assertTrue(created.isDirty());
        assertEquals(StarSystem.LEGACY, created.starSystem());
        assertEquals(0, created.orbitTicks());
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        var loaded = getOrCreate(openStorage());
        assertFalse(loaded.isDirty());
        assertEquals(StarSystem.LEGACY, loaded.starSystem());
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

        tag = savedOrbitData();
        tag.getCompound("star_system").getCompound("moon_orbit").putDouble("eccentricity", 1.0);
        assertResetToM3(tag);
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
        var reset = OrbitalSavedData.FACTORY.deserializer().apply(tag, REGISTRIES);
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
        OrbitalSavedData data = storage.computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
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

        var loaded = openStorage().computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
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
    public void coastingDescentRetainsItsFirstCrossingWhileWaitingAndAfterRestart() {
        var storage = openStorage();
        var data = storage.computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
        var mother = data.system().body(OrbitalSystem.MOTHER_PLANET);
        var radii = Map.of(mother.id(), 65_000.0);
        data.advanceTicks(REGISTRIES, 800, radii);
        var state = new OrbitalState(new Vec3(65_004, 0, 0), new Vec3(-100, 710, 0));
        var orbit = new Orbit(mother.id(), OrbitElements.fromState(mother.gravitationalParameter(), state, 40));
        var tag = new CompoundTag();
        tag.putDouble("fuel", 20);
        tag.putDouble("electric", 100);
        var id = UUID.randomUUID();
        var node = new ManeuverNode(42, new Vec3(-0.5, 0, 0));
        data.put(new OrbitingShip(id, orbit, new Quaterniond(), Vec3.ZERO, tag, Optional.of(node)));
        var tracker = new OrbitalShipTracker();
        var interest = new OrbitalShipTracker.Interest(UUID.randomUUID(), mother.id(), false);
        tracker.sync(data, interest, data.takeChanges(), (shipId, ship) -> {});
        assertTrue(tracker.contains(id));
        var nearMiss = new Orbit(mother.id(), OrbitElements.fromSemiMajorAxis(72_224, 0.1, 0, 0, 0, 0, 40));
        var nearMissId = UUID.randomUUID();
        data.put(new OrbitingShip(nearMissId, nearMiss, new Quaterniond(), Vec3.ZERO, new CompoundTag()));

        assertTrue(data.advanceTicks(REGISTRIES, 1, radii).failures().isEmpty());
        var descent = data.pendingDescent(id);
        assertNotNull(descent);
        assertEquals(40.040, descent.seconds(), 0.001);
        assertNull(data.flyingShip(id));
        assertTrue(data.ship(id).maneuver().isEmpty());
        tracker.sync(data, interest, data.takeChanges(), (shipId, ship) -> {
            if (shipId.equals(id)) {
                assertNull(ship);
            }
        });
        assertFalse(tracker.contains(id));
        assertEquals(OrbitalSavedData.ManeuverResult.FORBIDDEN,
                data.commandManeuver(id, Optional.of(node), REGISTRIES));

        var delayed = data.advanceTicks(REGISTRIES, 2_001, radii);
        assertTrue(delayed.crossings().isEmpty());
        assertTrue(delayed.failures().isEmpty());
        assertNull(data.pendingDescent(nearMissId));
        assertEquals(tag, data.ship(id).shipData());
        assertEquals(descent, data.pendingDescent(id));
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();

        var loaded = openStorage().computeIfAbsent(OrbitalSavedData.FACTORY, OrbitalSavedData.STORAGE_ID);
        loaded.advanceTicks(REGISTRIES, 1_003, radii);
        assertEquals(descent, loaded.pendingDescent(id));
        assertEquals(descent.state(data.system()), loaded.pendingDescent(id).state(loaded.system()));
        assertEquals(id, loaded.ship(id).id());
        assertEquals(tag, loaded.ship(id).shipData());
        assertNotNull(loaded.remove(id));
        assertNull(loaded.remove(id));
        assertNull(loaded.pendingDescent(id));
    }

    @Test
    public void reportsBothSoiCrossingsOfAFlybyInOneAdvance() {
        var data = new OrbitalSavedData(StarSystem.LEGACY);
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        var shipData = new CompoundTag();
        shipData.putUUID("ShipOwner", owner);
        var approach = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(
                345_000, 0, Math.PI, 0, 0, -0.5, 0));
        data.put(new OrbitingShip(id, approach, new Quaterniond(), Vec3.ZERO, shipData));

        var radii = Map.of(OrbitalSystem.MOTHER_PLANET, 65_000.0, OrbitalSystem.MOON, 13_000.0);
        var crossings = data.advanceTicks(REGISTRIES, 1_000 * OrbitalSavedData.TICKS_PER_SECOND, radii).crossings();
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
        assertTrue(data.advanceTicks(REGISTRIES, 1, radii).crossings().isEmpty());
    }

    private DimensionDataStorage openStorage() {
        return new DimensionDataStorage(orbitFile().getParent().toFile(), DataFixers.getDataFixer(), REGISTRIES);
    }

    private OrbitalSavedData getOrCreate(DimensionDataStorage storage) {
        return OrbitalSavedData.getOrCreate(storage, worldData.getRoot().toPath(), true, 42);
    }

    private Path orbitFile() {
        return worldData.getRoot().toPath().resolve("data").resolve(OrbitalSavedData.STORAGE_ID + ".dat");
    }
}
