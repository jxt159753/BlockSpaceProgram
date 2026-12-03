package io.github.jxt159753.blockspaceprogram.facility;

import io.github.jxt159753.blockspaceprogram.facility.FacilityOwnerResolver.Owner;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

public final class FacilityLevels {
    private final FacilityConfig config;
    private final FacilityOwnerResolver resolver;

    public FacilityLevels(FacilityConfig config, FacilityOwnerResolver resolver) {
        this.config = config;
        this.resolver = resolver;
    }

    public FacilityLimit limit(ServerPlayer player, Facility facility) {
        return limit(player, owner(player), facility);
    }

    public FacilityLimit assemblyTableHullBlockLimit(ServerPlayer player) {
        return resolveLimit(player, owner(player), Facility.ASSEMBLY_TABLE, config.assemblyTableMaxHullBlocks());
    }

    @Nullable
    Owner owner(ServerPlayer player) {
        return player instanceof FakePlayer ? null : resolver.resolve(player);
    }

    public boolean sharesOwner(ServerPlayer player, UUID owner) {
        return !(player instanceof FakePlayer) && resolver.sharesOwner(player, owner);
    }

    FacilityLimit limit(ServerPlayer player, @Nullable Owner owner, Facility facility) {
        return resolveLimit(player, owner, facility, config.limits(facility));
    }

    private FacilityLimit resolveLimit(ServerPlayer player, @Nullable Owner owner, Facility facility,
            List<? extends Number> limits) {
        int tier = config.defaultTier();
        if (owner != null) {
            tier = FacilitySavedData.get(player.serverLevel().getServer()).tier(owner.id(), facility, tier);
        }
        return FacilityLimit.resolve(limits, tier, tierCount(facility));
    }

    Component ownerName(@Nullable Owner owner) {
        return owner == null ? Component.translatable("facility.blockspaceprogram.owner_default") : owner.name();
    }

    int tierCount(Facility facility) {
        int tiers = config.limits(facility).size();
        return facility == Facility.ASSEMBLY_TABLE ? Math.max(tiers, config.assemblyTableMaxHullBlocks().size()) : tiers;
    }

    void setTier(ServerPlayer player, Owner owner, Facility facility, int tier) {
        FacilitySavedData.get(player.serverLevel().getServer()).setTier(owner.id(), facility, tier);
    }
}
