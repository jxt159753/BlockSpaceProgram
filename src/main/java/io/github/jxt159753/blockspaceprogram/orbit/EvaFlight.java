package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SeatPower;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

public final class EvaFlight {
    private static final String GRANTED = "BlockSpaceProgramEvaFlight";
    public static final byte OFF = 0, READY = 1, ACTIVE = 2;

    private EvaFlight() {}

    static void register() {
        SeatPower.register(JetpackItem::seatDemand);
        NeoForge.EVENT_BUS.addListener(EvaFlight::tick);
    }

    enum Access { NONE, FREE, POWERED }
    enum Atmosphere {
        VACUUM, AIR, UNAFFECTED;

        boolean suppliesOxygen(boolean seated, boolean eyesInAir) {
            return this != UNAFFECTED && (seated || this == AIR && eyesInAir);
        }
    }

    static Access access(boolean orbital, boolean requiresPack, boolean inside, double gravity, double maximum) {
        if (orbital && (!requiresPack || inside)) return Access.FREE;
        return orbital || gravity <= maximum ? Access.POWERED : Access.NONE;
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isCreative() || player.isSpectator()) {
            player.getPersistentData().remove(GRANTED);
            status(player, OFF);
            return;
        }
        if (RemoteControlSession.active(player)) {
            setFlight(player, false);
            status(player, OFF);
            return;
        }
        if (!player.isAlive()) return;
        if (player.tickCount % 10 == 0) {
            boolean orbital = OrbitalRegion.inSpace(player);
            if (player.tickCount % 20 == 0) updateLifeSupport(player, orbital);
            if (!player.isAlive()) return;
            configure(player, orbital);
        }
        if (player.getData(BlockSpaceProgram.EVA_STATUS) == OFF) return;
        var pack = player.getItemBySlot(EquipmentSlot.CHEST);
        double charge = JetpackItem.charge(pack);
        var abilities = player.getAbilities();
        boolean flying = abilities.flying && abilities.mayfly && charge > 0;
        if (flying) {
            charge = Math.max(0, charge - ShipServerConfig.JETPACK_FLIGHT_POWER.get() / 20);
            JetpackItem.setCharge(pack, charge);
        }
        if (charge == 0) setFlight(player, false);
        status(player, flying && charge > 0 ? ACTIVE : READY);
    }

    private static void updateLifeSupport(ServerPlayer player, boolean orbital) {
        var profile = PlanetFlightProperties.profile(player.level().dimension().location());
        var atmosphere = atmosphere(player.gameMode.getGameModeForPlayer(), orbital,
                profile == null ? null : profile.flight(), player.getEyeY());
        var jacket = player.getItemBySlot(EquipmentSlot.CHEST);
        boolean supplied = atmosphere.suppliesOxygen(AssembledShipEntity.isInPhysicalSeat(player),
                player.getEyeInFluidType().isAir());
        if (supplied && jacket.is(BlockSpaceProgram.SPACESUIT_CHESTPLATE.get()) && jacket.has(BlockSpaceProgram.SPACESUIT_OXYGEN)) {
            SuitOxygen.read(jacket).refill(ShipServerConfig.OXYGEN_REFILL_PER_SECOND.get()).save(jacket);
        }
        if (atmosphere != Atmosphere.VACUUM) return;

        // Seat oxygen replaces tank consumption, but the crew still needs a sealed suit.
        for (var part : BlockSpaceProgram.SPACESUIT) {
            var item = part.get();
            if (player.getItemBySlot(item.getEquipmentSlot()).is(item)) continue;
            vacuumDamage(player, Component.translatable("eva.blockspaceprogram.missing_suit_piece", item.getDescription()));
            return;
        }

        if (supplied) return;
        var oxygen = SuitOxygen.read(jacket);
        if (oxygen.seconds() == 0) {
            vacuumDamage(player, Component.translatable("eva.blockspaceprogram.oxygen_empty"));
            return;
        }
        // The last second of oxygen protects this interval, even without jetpack power.
        var remaining = oxygen.consumeSecond();
        remaining.save(jacket);
        if (remaining.seconds() == 0) {
            player.displayClientMessage(Component.translatable("eva.blockspaceprogram.oxygen_empty")
                    .withStyle(ChatFormatting.RED), true);
        } else if ((!oxygen.low() && remaining.low()) || remaining.seconds() == 10) {
            player.displayClientMessage(Component.translatable("eva.blockspaceprogram.oxygen_low", remaining.seconds())
                    .withStyle(ChatFormatting.GOLD), true);
        }
    }

    private static void vacuumDamage(ServerPlayer player, MutableComponent warning) {
        float damage = ShipServerConfig.VACUUM_DAMAGE.get().floatValue();
        if (damage <= 0) return;
        player.displayClientMessage(warning.withStyle(ChatFormatting.RED), true);
        player.hurt(player.damageSources().source(BlockSpaceProgram.VACUUM), damage);
    }

    static Atmosphere atmosphere(GameType mode, boolean orbital, @Nullable PlanetFlightProperties planet, double eyeY) {
        if (mode != GameType.SURVIVAL) return Atmosphere.UNAFFECTED;
        if (orbital) return Atmosphere.VACUUM;
        if (planet == null) return Atmosphere.UNAFFECTED;
        return planet.relativeDensityAt(eyeY) == 0 ? Atmosphere.VACUUM : Atmosphere.AIR;
    }

    static void configure(ServerPlayer player, boolean orbital) {
        if (player.isCreative() || player.isSpectator() || RemoteControlSession.active(player)) {
            status(player, OFF);
            return;
        }
        boolean required = ShipServerConfig.REQUIRE_JETPACK.get();
        boolean inside = orbital && required && ModList.get().isLoaded("sable")
                && OrbitalRegion.get(player.serverLevel().getServer()).insideShip(player);
        double gravity = Double.POSITIVE_INFINITY;
        if (!orbital) {
            var body = OrbitalSavedData.get(player.serverLevel().getServer()).system()
                    .bodyInDimension(player.level().dimension().location());
            if (body != null) gravity = body.gravitationalParameter() / (body.radius() * body.radius());
        }
        var access = access(orbital, required, inside, gravity, ShipServerConfig.JETPACK_MAX_GRAVITY.get());
        boolean powered = access == Access.POWERED;
        setFlight(player, access == Access.FREE || powered && JetpackItem.charge(player.getItemBySlot(EquipmentSlot.CHEST)) > 0);
        status(player, powered ? (player.getAbilities().flying ? ACTIVE : READY) : OFF);
    }

    private static void setFlight(ServerPlayer player, boolean allowed) {
        var abilities = player.getAbilities();
        var data = player.getPersistentData();
        if (allowed && !abilities.mayfly) {
            data.putBoolean(GRANTED, true);
            abilities.mayfly = true;
            player.onUpdateAbilities();
        } else if (!allowed && data.getBoolean(GRANTED)) {
            data.remove(GRANTED);
            abilities.mayfly = false;
            abilities.flying = false;
            player.onUpdateAbilities();
        }
    }

    private static void status(ServerPlayer player, byte status) {
        if (player.getData(BlockSpaceProgram.EVA_STATUS) != status) player.setData(BlockSpaceProgram.EVA_STATUS, status);
    }
}
