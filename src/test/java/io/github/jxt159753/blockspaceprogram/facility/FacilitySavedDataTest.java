package io.github.jxt159753.blockspaceprogram.facility;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.common.IOUtilities;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FacilitySavedDataTest {
    private static final String NAME = "blockspaceprogram_facilities";
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @After
    public void finishWrites() {
        IOUtilities.waitUntilIOWorkerComplete();
    }

    @Test
    public void invalidOwnerCannotEraseOtherPlayersAfterSavingAndReopening() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var tiers = new CompoundTag();
        tiers.putInt("assembly_table", 5);
        var owners = new CompoundTag();
        owners.put("old_invalid_id", tiers.copy());
        owners.put(owner.toString(), tiers);
        owners.putString(UUID.randomUUID().toString(), "invalid");
        var data = new CompoundTag();
        data.put("owners", owners);
        var root = new CompoundTag();
        root.put("data", data);
        NbtIo.writeCompressed(root, folder.getRoot().toPath().resolve(NAME + ".dat"));

        var storage = open();
        var loaded = storage.computeIfAbsent(FacilitySavedData.FACTORY, NAME);
        assertEquals(5, loaded.tier(owner, Facility.ASSEMBLY_TABLE, 1));
        loaded.setTier(other, Facility.LAUNCH_PAD, 2);
        storage.save();
        finishWrites();
        var reopened = open().computeIfAbsent(FacilitySavedData.FACTORY, NAME);
        assertEquals(5, reopened.tier(owner, Facility.ASSEMBLY_TABLE, 1));
        assertEquals(2, reopened.tier(other, Facility.LAUNCH_PAD, 1));
        assertEquals(2, reopened.save(new CompoundTag(), RegistryAccess.EMPTY).getCompound("owners").size());
    }

    @Test
    public void unreadableFileSurvivesMutationsOfTheFallbackObject() throws Exception {
        var file = folder.getRoot().toPath().resolve(NAME + ".dat");
        byte[] truncated = {0x1f, (byte) 0x8b, 8};
        Files.write(file, truncated);
        var storage = open();
        var fallback = storage.computeIfAbsent(FacilitySavedData.FACTORY, NAME);
        for (int i = 0; i < 2; i++) {
            fallback.setTier(UUID.randomUUID(), Facility.ASSEMBLY_TABLE, 3);
            storage.save();
            finishWrites();
            assertArrayEquals(truncated, Files.readAllBytes(file));
        }
    }

    @Test
    public void newFileCanBeSavedMoreThanOnce() {
        var owner = UUID.randomUUID();
        var storage = open();
        var data = storage.computeIfAbsent(FacilitySavedData.FACTORY, NAME);
        for (int tier : List.of(2, 3)) {
            data.setTier(owner, Facility.LAUNCH_PAD, tier);
            storage.save();
            finishWrites();
            assertEquals(tier, open().computeIfAbsent(FacilitySavedData.FACTORY, NAME).tier(owner, Facility.LAUNCH_PAD, 1));
        }
    }

    private DimensionDataStorage open() {
        return new DimensionDataStorage(folder.getRoot(), DataFixers.getDataFixer(), RegistryAccess.EMPTY);
    }
}
