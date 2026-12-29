package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalRestoreFixture;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDockingTest;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class OrbitalRestoreTest {
    private static RegistryAccess registries;

    @BeforeClass
    public static void bootstrap() throws ReflectiveOperationException {
        ShipDockingTest.bootstrap();
        OrbitalRestoreFixture.registerLayout();
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    @AfterClass
    public static void unloadConfig() {
        ShipDockingTest.unloadConfig();
    }

    @Test
    public void chargingPreservesRestoreAndDockingGeometryAtTheBatchThreshold() {
        for (int blocks : List.of(2_999, 3_000)) {
            var design = OrbitalRestoreFixture.poweredHull(blocks);
            assertEquals(blocks == 3_000, ShipServerConfig.incrementalBuild(design));
            var blueprint = new ItemStack(Items.PAPER);
            blueprint.set(BlockSpaceProgram.FLIGHT_LAYOUT.get(), design);
            for (double initial : List.of(0.0, 200.0)) {
                var tag = new CompoundTag();
                tag.put("Blueprint", blueprint.save(registries));
                tag.put("Electric", amount(initial));
                var data = new OrbitalSavedData(StarSystem.LEGACY, OrbitalSystem.legacy());
                var original = ship(tag);
                var id = original.id();
                data.put(original);
                data.takeChanges();
                var source = data.restoreSource(original);
                for (int tick = 1; tick <= 20; tick++) {
                    data.advanceTicks(registries, 1);
                    assertTrue(source.valid());
                    assertTrue(original.samePortGeometry(data.ship(id)));
                    if (tick % 5 == 0) assertSame(source, data.restoreSource(data.ship(id)));
                    assertEquals(tick == 20 && initial == 0, data.takeChanges().contains(id));
                }
                var current = data.ship(id);
                assertEquals(initial, electric(original), 0);
                assertEquals(amount(Math.min(initial + 100, 200)), source.snapshot().get("Electric"));
                var saved = OrbitingShip.CODEC.encodeStart(NbtOps.INSTANCE, current).getOrThrow();
                assertEquals(current, OrbitingShip.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
                // Neither the original input nor a returned tag may mutate the shared payload.
                tag.getCompound("Blueprint").putString("id", "invalid");
                var exported = current.shipData();
                exported.getCompound("Blueprint").remove("id");
                exported.getList("Electric", Tag.TAG_DOUBLE).clear();
                assertEquals("minecraft:paper", current.shipData().getCompound("Blueprint").getString("id"));
                assertEquals(Math.min(initial + 100, 200), electric(current), 0);
                assertEquals(1, data.ships().size());
                assertSame(current, data.remove(id));
                assertNull(data.remove(id));
                assertFalse(source.valid());
                assertThrows(IllegalStateException.class, source::snapshot);
            }
        }
    }

    @Test
    public void fuelChangesInvalidateDockingGeometryWithoutRestartingTheBuild() {
        var data = new OrbitalSavedData(StarSystem.LEGACY, OrbitalSystem.legacy());
        var tag = new CompoundTag();
        tag.put("Fuel", amount(15));
        var original = ship(tag);
        var id = original.id();
        data.put(original);
        var source = data.restoreSource(original);
        data.renameShip(original, "New name", registries);
        var renamed = data.ship(id);
        assertTrue(original.samePortGeometry(renamed));
        var update = renamed.shipData();
        update.put("Fuel", amount(10));
        data.updateShipData(renamed, update);
        var current = data.ship(id);
        assertTrue(source.valid());
        assertFalse(original.samePortGeometry(current));
        assertEquals("New name", current.customName(registries));
        assertEquals(amount(10), source.snapshot().get("Fuel"));
    }

    @Test
    public void structuralChangesReplacementAndRemovalInvalidateEarlierBuilds() {
        var data = new OrbitalSavedData(StarSystem.LEGACY, OrbitalSystem.legacy());
        var ship = ship(new CompoundTag());
        var id = ship.id();
        data.put(ship);
        for (String field : List.of("Blueprint", "DamagedParts", "FlightJoints", "NeoForgeData")) {
            var before = data.ship(id);
            var source = data.restoreSource(before);
            var tag = before.shipData();
            if (field.equals("DamagedParts")) tag.putLongArray(field, new long[]{1});
            else tag.put(field, new CompoundTag());
            data.updateShipData(before, tag);
            assertFalse(source.valid());
            assertNull(data.restoreSource(before));
            assertFalse(before.samePortGeometry(data.ship(id)));
        }
        var source = data.restoreSource(data.ship(id));
        data.put(ship);
        assertFalse(source.valid());
        var replacement = data.restoreSource(ship);
        data.remove(id);
        assertNull(data.restoreSource(ship));
        data.put(ship);
        assertFalse(replacement.valid());
        assertNotSame(replacement, data.restoreSource(ship));
    }

    private static OrbitingShip ship(CompoundTag tag) {
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        return new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond(), Vec3.ZERO, tag);
    }

    private static ListTag amount(double value) {
        var list = new ListTag();
        list.add(DoubleTag.valueOf(value));
        return list;
    }

    private static double electric(OrbitingShip ship) {
        return ship.shipData().getList("Electric", Tag.TAG_DOUBLE).getDouble(0);
    }
}
