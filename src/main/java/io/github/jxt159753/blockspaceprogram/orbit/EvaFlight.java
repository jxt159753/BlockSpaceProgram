package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.SeatPower;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class EvaFlight {
    private static final String GRANTED = "BlockSpaceProgramEvaFlight";
    public static final byte OFF = 0, READY = 1, ACTIVE = 2;

    private EvaFlight() {}

    static void register() {
        SeatPower.register(JetpackItem::seatDemand);
        NeoForge.EVENT_BUS.addListener(EvaFlight::tick);
    }

    enum Access { NONE, FREE, POWERED }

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
        if (player.tickCount % 10 == 0) configure(player, OrbitalRegion.inSpace(player));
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
