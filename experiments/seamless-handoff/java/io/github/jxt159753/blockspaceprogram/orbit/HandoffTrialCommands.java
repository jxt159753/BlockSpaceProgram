package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.HandoffTestShip;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.joml.Quaterniond;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class HandoffTrialCommands {
    private static final ResourceLocation MOON = OrbitalSystem.MOON;
    private static final Vec3 ANGULAR = new Vec3(0, 0.12, 0);

    private HandoffTrialCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!Boolean.getBoolean("bsp.handoff.fixture") || !ModList.get().isLoaded("sable")) {
            return;
        }
        var root = Commands.literal("handoff314").requires(source -> source.hasPermission(2));
        for (String action : new String[]{"small", "large", "ascent", "powered", "moon", "earth", "status"}) {
            root.then(action(action));
        }
        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String action) {
        return Commands.literal(action).executes(context -> {
            var source = context.getSource();
            var player = source.getPlayer();
            if (player == null) {
                player = source.getServer().getPlayerList().getPlayers().getFirst();
            }
            AssembledShipEntity ship;
            if (action.equals("small") || action.equals("large")) {
                ship = HandoffTestShip.spawn(player, action.equals("large"));
            } else if (player.getVehicle() instanceof AssembledShipEntity boarded && boarded.activeFlight() != null) {
                ship = boarded;
                switch (action) {
                    case "ascent", "powered" -> ascend(player, ship, action.equals("powered"));
                    case "moon", "earth" -> descend(player, ship, action.equals("moon"));
                    default -> {}
                }
            } else {
                source.sendFailure(Component.literal("Board a handoff test ship first"));
                return 0;
            }
            String summary = action + " ship=" + ship.getUUID() + " dimension=" + ship.level().dimension().location()
                    + " nodes=" + ship.design().nodes().size() + " hull=" + ship.design().hullBlockCount()
                    + " throttle=" + ship.throttle() + " fuel=" + ship.fuel()
                    + " electric=" + ship.electric() + " stage=" + ship.activeStage();
            source.sendSuccess(() -> Component.literal(summary), false);
            return 1;
        });
    }

    private static void ascend(ServerPlayer player, AssembledShipEntity ship, boolean powered) {
        boolean moon = player.level().dimension().location().equals(MOON);
        double height = moon ? 1_500 : 6_000;
        var flight = ship.activeFlight();
        flight.setMotion(new Motion(new Vec3(10, 63 + height - 120, 0), new Vec3(125, 85, 4),
                new Quaterniond(), ANGULAR));
        flight.setThrottle(ThrottleMode.DIRECT, powered ? 0.55 : 0);
        flight.setRcs(powered);
        flight.setTranslation(powered ? 1 : 0, 0, 0);
        if (powered && ship.activeStage() < 0) {
            flight.requestStage();
        }
    }

    private static void descend(ServerPlayer player, AssembledShipEntity ship, boolean moon) {
        var server = player.level().getServer();
        var data = OrbitalSavedData.get(server);
        var body = data.system().body(moon ? MOON : OrbitalSystem.MOTHER_PLANET);
        double radius = body.radius() + (moon ? 1_120 : 5_120);
        var state = new OrbitalState(new Vec3(radius, 0, 0), new Vec3(-55, Math.sqrt(body.gravitationalParameter() / radius), 0));
        var orbit = new Orbit(body.id(), OrbitElements.fromState(body.gravitationalParameter(), state, data.orbitSeconds()));
        // Use the existing descent detector after placing the crewed orbit just outside its shell.
        try {
            var regions = OrbitalRegion.get(server);
            var getter = OrbitalRegion.class.getDeclaredMethod("regionFor", net.minecraft.world.entity.Entity.class);
            getter.setAccessible(true);
            var region = getter.invoke(regions, ship);
            var setter = region.getClass().getDeclaredMethod("setReference", Orbit.class, java.util.UUID.class);
            setter.setAccessible(true);
            setter.invoke(region, orbit, ship.getUUID());
            var origin = OrbitalRegion.viewFor(player).origin();
            var flight = ship.activeFlight();
            flight.setThrottle(ThrottleMode.DIRECT, 0);
            flight.setRcs(false);
            flight.setTranslation(0, 0, 0);
            flight.setMotion(new Motion(origin, Vec3.ZERO, flight.motion().orientation(), ANGULAR));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not position the handoff test orbit", error);
        }
    }
}
