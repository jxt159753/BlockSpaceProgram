package io.github.jxt159753.blockspaceprogram.facility;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

@FunctionalInterface
public interface FacilityOwnerResolver {
    Owner resolve(ServerPlayer player);

    default boolean sharesOwner(ServerPlayer player, UUID owner) {
        return player.getUUID().equals(owner);
    }

    static Owner personal(ServerPlayer player) {
        return new Owner(player.getUUID(), Component.translatable("facility.blockspaceprogram.owner_player", player.getName()));
    }

    record Owner(UUID id, Component name) {}
}
