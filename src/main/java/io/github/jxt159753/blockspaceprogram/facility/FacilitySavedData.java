package io.github.jxt159753.blockspaceprogram.facility;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram.GuardedSavedData;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

final class FacilitySavedData extends GuardedSavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final Factory<FacilitySavedData> FACTORY = new Factory<>(FacilitySavedData::new, FacilitySavedData::load);
    private final Map<UUID, EnumMap<Facility, Integer>> byOwner = new HashMap<>();

    static FacilitySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "blockspaceprogram_facilities");
    }

    private static FacilitySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new FacilitySavedData();
        if (!tag.contains("owners", Tag.TAG_COMPOUND)) {
            LOGGER.warn("Invalid facility owner table");
            return data;
        }
        var owners = tag.getCompound("owners");
        for (String key : owners.getAllKeys()) {
            UUID owner;
            try {
                owner = UUID.fromString(key);
            } catch (IllegalArgumentException invalid) {
                LOGGER.warn("Ignoring invalid facility owner {}", key);
                continue;
            }
            if (!owner.toString().equalsIgnoreCase(key) || !owners.contains(key, Tag.TAG_COMPOUND)) {
                LOGGER.warn("Ignoring invalid facility entry for {}", key);
                continue;
            }
            var entry = owners.getCompound(key);
            if (entry.contains("baking_table")) {
                LOGGER.warn("Discarding legacy baking_table facility tier for {}", key);
                data.setDirty();
            }
            var tiers = new EnumMap<Facility, Integer>(Facility.class);
            for (Facility facility : Facility.values()) {
                int tier = entry.getInt(facility.id());
                if (tier >= 1) {
                    tiers.put(facility, tier);
                }
            }
            data.byOwner.put(owner, tiers);
        }
        if (owners.isEmpty() || !data.byOwner.isEmpty()) data.loaded();
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var owners = new CompoundTag();
        byOwner.forEach((id, tiers) -> {
            var entry = new CompoundTag();
            tiers.forEach((facility, tier) -> entry.putInt(facility.id(), tier));
            owners.put(id.toString(), entry);
        });
        tag.put("owners", owners);
        return tag;
    }

    int tier(UUID owner, Facility facility, int defaultTier) {
        var tiers = byOwner.get(owner);
        return tiers == null ? defaultTier : tiers.getOrDefault(facility, defaultTier);
    }

    void setTier(UUID owner, Facility facility, int tier) {
        var tiers = byOwner.computeIfAbsent(owner, id -> new EnumMap<>(Facility.class));
        if (!Objects.equals(tiers.put(facility, tier), tier)) {
            setDirty();
        }
    }
}
