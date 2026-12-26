package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoveEvent.Source;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

public final class ShipRemoval {
    private static final int CONFIRM_TICKS = 60;
    private static final Map<ServerPlayer, Confirmation> CONFIRMATIONS = new WeakHashMap<>();
    private static final Set<UUID> REMOVING = new HashSet<>();
    private static BiConsumer<MinecraftServer, UUID> clearOrbitalRecord = (server, id) -> {};

    private ShipRemoval() {}

    public static void setOrbitalCleanup(BiConsumer<MinecraftServer, UUID> cleanup) {
        clearOrbitalRecord = cleanup;
    }

    public static boolean canManage(ServerPlayer player, @Nullable UUID owner) {
        return player.isAlive() && !player.isSpectator()
                && (player.hasPermissions(2) || player.getUUID().equals(owner));
    }

    public static Result removeEntity(AssembledShipEntity ship, @Nullable ServerPlayer operator, Source source) {
        if (!(ship.level() instanceof ServerLevel level) || ship.isBenchmark()) {
            return missing();
        }
        var design = ship.design();
        return request(ship.getUUID(), ship.owner(), design == null ? 0 : design.nodes().size(), operator, source, true, () -> {
            if (!ship.isAlive() || ship.design() != design) {
                return message("missing");
            }
            return ship.hasSeatedPlayers() ? message("occupied") : null;
        }, () -> {
            ship.removeFromWrenchOrCommand();
            clearOrbitalRecord.accept(level.getServer(), ship.getUUID());
        });
    }

    public static Result request(UUID id, @Nullable UUID owner, int nodes, @Nullable ServerPlayer operator,
            Source source, boolean confirmPressed, Supplier<@Nullable Component> validate, Runnable remove) {
        boolean requiresConfirmation = switch (source) {
            case WRENCH, MAP -> true;
            case COMMAND, OUT_OF_WORLD, STAR -> false;
        };
        if (requiresConfirmation && (operator == null || !canManage(operator, owner))) {
            return failure("forbidden");
        }
        var rejection = validate.get();
        if (rejection != null) {
            if (operator != null) {
                CONFIRMATIONS.remove(operator);
            }
            return new Result(false, false, rejection);
        }
        if (requiresConfirmation && !confirm(operator, id, nodes, source, confirmPressed)) {
            return new Result(false, true, message("confirm", nodes));
        }
        if (!REMOVING.add(id)) {
            return failure("missing");
        }
        try {
            if (NeoForge.EVENT_BUS.post(new ShipRemoveEvent(id, operator, source)).isCanceled()) {
                return failure("cancelled");
            }
            rejection = validate.get();
            if (rejection != null) {
                return new Result(false, false, rejection);
            }
            remove.run();
            return new Result(true, false, message("done", id.toString()));
        } finally {
            REMOVING.remove(id);
        }
    }

    private static boolean confirm(ServerPlayer operator, UUID id, int nodes, Source source, boolean confirmPressed) {
        long now = operator.serverLevel().getServer().overworld().getGameTime();
        var previous = CONFIRMATIONS.remove(operator);
        if (confirmPressed && previous != null && previous.expiresAt() > now && previous.id().equals(id)
                && previous.source() == source && previous.nodes() == nodes) {
            return true;
        }
        CONFIRMATIONS.put(operator, new Confirmation(id, nodes, source, now + CONFIRM_TICKS));
        return false;
    }

    public static Result missing() {
        return failure("missing");
    }

    private static Result failure(String key) {
        return new Result(false, false, message(key));
    }

    public static Component message(String key, Object... args) {
        return Component.translatable("ship_remove.blockspaceprogram." + key, args);
    }

    public record Result(boolean removed, boolean confirming, Component message) {}

    private record Confirmation(UUID id, int nodes, Source source, long expiresAt) {}
}
