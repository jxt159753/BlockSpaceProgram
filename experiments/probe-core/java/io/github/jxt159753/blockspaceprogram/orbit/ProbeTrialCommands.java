package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ProbeTrialShip;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.ProbeCoreBlockRegistration;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class ProbeTrialCommands {
    private ProbeTrialCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!Boolean.getBoolean("bsp.probeCore.fixture")) {
            return;
        }
        var root = Commands.literal("bsp_probe").requires(source -> source.hasPermission(2));
        root.then(Commands.literal("bake").executes(context -> {
            var state = BuiltInRegistries.BLOCK.get(ProbeCoreBlockRegistration.ID).defaultBlockState();
            var part = BakedPart.bake(Map.of(BlockPos.ZERO, state)).orElseThrow();
            return report(context.getSource(), "baked probe wheel=" + part.properties().wheelTorque()
                    + " power=" + part.properties().controlPower() + " data=" + BlockPartProperties.get(state));
        }));
        root.then(Commands.literal("status").then(Commands.argument("player", EntityArgument.player())
                .executes(context -> status(context.getSource(), EntityArgument.getPlayer(context, "player")))));
        root.then(Commands.literal("protection").then(Commands.argument("player", EntityArgument.player())
                .executes(context -> report(context.getSource(), ProbeTrialInteractions.check(
                        EntityArgument.getPlayer(context, "player"))))));
        root.then(Commands.literal("return_home").then(Commands.argument("player", EntityArgument.player())
                .executes(context -> {
                    var player = EntityArgument.getPlayer(context, "player");
                    PlayerReturnHome.handleRequest(player);
                    return status(context.getSource(), player);
                })));
        if (ModList.get().isLoaded("sable")) {
            var spawn = Commands.literal("orbit");
            // Each layout has the same two stages, one RCS block and an 80 km starting orbit.
            var owner = Commands.argument("owner", EntityArgument.player());
            for (String layout : new String[]{"hull", "baked", "seat"}) {
                owner.then(Commands.literal(layout).executes(context ->
                        orbit(context.getSource(), EntityArgument.getPlayer(context, "owner"), layout)));
            }
            root.then(spawn.then(owner));
            root.then(Commands.literal("start").then(Commands.argument("player", EntityArgument.player())
                    .then(Commands.argument("ship", UuidArgument.uuid()).executes(context ->
                            report(context.getSource(), "start=" + RemoteControlSession.start(
                                    EntityArgument.getPlayer(context, "player"), UuidArgument.getUuid(context, "ship")))))));
            root.then(Commands.literal("seat").then(Commands.argument("player", EntityArgument.player())
                    .then(Commands.argument("ship", UuidArgument.uuid()).executes(context -> {
                        var player = EntityArgument.getPlayer(context, "player");
                        var id = UuidArgument.getUuid(context, "ship");
                        for (var level : player.serverLevel().getServer().getAllLevels()) {
                            if (level.getEntity(id) instanceof AssembledShipEntity ship && ship.activeFlight() != null) {
                                return report(context.getSource(), "seat=" + ship.activeFlight().board(player));
                            }
                        }
                        return 0;
                    }))));
            root.then(Commands.literal("end").then(Commands.argument("player", EntityArgument.player()).executes(context ->
                    report(context.getSource(), "end=" + RemoteControlSession.endFromSeat(
                            EntityArgument.getPlayer(context, "player"))))));
            root.then(Commands.literal("power").then(Commands.argument("player", EntityArgument.player()).executes(context -> {
                var pilot = EntityArgument.getPlayer(context, "player");
                if (!(pilot.getVehicle() instanceof AssembledShipEntity ship) || ship.activeFlight() == null
                        || !ship.isRemotePilot(pilot)) {
                    return 0;
                }
                var flight = ship.activeFlight();
                flight.setRcs(true);
                flight.setThrottle(ThrottleMode.DIRECT, 0.6);
                return status(context.getSource(), pilot);
            })));
            root.then(Commands.literal("land").then(Commands.argument("player", EntityArgument.player()).executes(context -> {
                var pilot = EntityArgument.getPlayer(context, "player");
                if (!(pilot.getVehicle() instanceof AssembledShipEntity ship) || ship.activeFlight() == null
                        || OrbitalRegion.inSpace(pilot)) {
                    return 0;
                }
                var level = pilot.serverLevel();
                var ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        level.getSharedSpawnPos());
                var flight = ship.activeFlight();
                flight.clearControlCoreInput();
                flight.setMotion(new Motion(Vec3.atBottomCenterOf(ground).add(0, 4, 0), new Vec3(0, -0.5, 0),
                        new org.joml.Quaterniond(), Vec3.ZERO));
                return report(context.getSource(), "landing at " + ground.toShortString());
            })));
        }
        event.getDispatcher().register(root);
    }

    @SubscribeEvent
    public static void veto(ShipRemoteControlEvent event) {
        if (Boolean.getBoolean("bsp.probeCore.fixture") && event.getPlayer().getTags().contains("probe390_veto")) {
            event.setReason(Component.literal("Probe fixture veto"));
            event.setCanceled(true);
        }
    }

    private static int orbit(CommandSourceStack source, ServerPlayer owner, String layout) {
        var ship = ProbeTrialShip.spawn(owner, layout);
        var data = OrbitalSavedData.get(source.getServer());
        var body = data.system().body(OrbitalSystem.MOTHER_PLANET);
        double radius = body.radius() + 80_000;
        var state = new OrbitalState(new Vec3(radius, 0, 0),
                new Vec3(0, Math.sqrt(body.gravitationalParameter() / radius), 0));
        var orbit = ShipOrbitHandoff.fit(body, state, data.orbitSeconds());
        ShipOrbitHandoff.placeInOrbit(source.getServer().overworld(), ship.getUUID(), orbit);
        return report(source, "orbit " + layout + " ship=" + ship.getUUID() + " altitude_m=80000");
    }

    private static int status(CommandSourceStack source, ServerPlayer player) {
        String summary = String.format(Locale.ROOT, "%s dimension=%s pos=%s yaw=%.2f pitch=%.2f mode=%s"
                        + " active=%s invisible=%s health=%.1f",
                player.getScoreboardName(), player.level().dimension().location(), player.position(), player.getYRot(),
                player.getXRot(), player.gameMode.getGameModeForPlayer(), RemoteControlSession.locked(player),
                player.isInvisible(), player.getHealth());
        if (player.getVehicle() instanceof AssembledShipEntity ship && ship.activeFlight() != null) {
            var flight = ship.activeFlight();
            var telemetry = flight.telemetry();
            summary += String.format(Locale.ROOT, " ship=%s pilot=%s debris=%s throttle=%.3f stage=%d rcs=%s"
                            + " attitude=%s electric_j=%.3f fuel_kg=%.3f landed=%s",
                    ship.getStringUUID(), ship.isPilot(player), ship.isDebris(), telemetry.throttle(), ship.activeStage(),
                    telemetry.rcs(), telemetry.attitudeMode(), ship.electric(), ship.fuel(), telemetry.landed());
        }
        return report(source, summary);
    }

    private static int report(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal("probe390 " + text), false);
        return 1;
    }
}
