package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoval;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoveEvent.Source;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

final class ShipOrbitCommands {
    private static final DynamicCommandExceptionType INVALID =
            new DynamicCommandExceptionType(message -> Component.literal("Ship placement failed: " + message));

    private ShipOrbitCommands() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bsp_star_system")
                .requires(source -> source.hasPermission(2) || source.getEntity() instanceof ServerPlayer player
                        && source.getServer().isSingleplayerOwner(player.getGameProfile()))
                .executes(context -> showSystem(context.getSource())));
        var joint = Commands.literal("joint").then(shipArgument(false)
                .then(Commands.argument("number", IntegerArgumentType.integer(1))
                        .then(Commands.literal("spin").then(Commands.argument("rpm", DoubleArgumentType.doubleArg())
                                .executes(context -> joint(context, "spin", number(context, "rpm")))))
                        .then(Commands.literal("stop").executes(context -> joint(context, "stop", 0)))
                        .then(Commands.argument("target", DoubleArgumentType.doubleArg())
                                .executes(context -> joint(context, "target", number(context, "target"))))));
        boolean physics = ModList.get().isLoaded("sable");
        if (!physics) joint.executes(ShipOrbitCommands::missingPhysics);
        var ships = Commands.literal("bsp_ship").requires(source -> source.hasPermission(2))
                .then(joint)
                .then(Commands.literal("remove").then(shipArgument(true).executes(ShipOrbitCommands::remove)));
        if (!physics) {
            event.getDispatcher().register(ships);
            return;
        }
        var position = Commands.argument("position", Vec3Argument.vec3(false))
                .then(Commands.argument("vx", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("vy", DoubleArgumentType.doubleArg())
                                .then(Commands.argument("vz", DoubleArgumentType.doubleArg())
                                        .executes(ShipOrbitCommands::position))));
        var angles = Commands.argument("inclination", DoubleArgumentType.doubleArg(0, 180))
                .then(Commands.argument("ascending_node", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("periapsis", DoubleArgumentType.doubleArg())
                                .then(Commands.argument("mean_anomaly", DoubleArgumentType.doubleArg())
                                        .executes(ShipOrbitCommands::orbit))));
        var body = Commands.argument("body", ResourceLocationArgument.id())
                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                        OrbitalSavedData.get(context.getSource().getServer()).system().bodies().stream()
                                .map(CelestialBody::id), builder))
                .then(Commands.argument("p", DoubleArgumentType.doubleArg(Double.MIN_VALUE))
                        .then(Commands.argument("e", DoubleArgumentType.doubleArg(0)).then(angles)));
        event.getDispatcher().register(ships
                .then(Commands.literal("position").then(shipArgument(false).then(position)))
                .then(Commands.literal("orbit").then(shipArgument(false).then(body))));
    }

    private static int showSystem(CommandSourceStack source) {
        var data = OrbitalSavedData.get(source.getServer());
        var profile = data.starSystem();
        source.sendSuccess(() -> Component.translatable("orbit.blockspaceprogram.star_system.profile",
                profile.spacing().id(), profile.shape().id(), Long.toString(profile.seed())), false);
        var moon = data.system().findBody(OrbitalSystem.MOON);
        if (moon == null || moon.orbit() == null) {
            return 1;
        }
        var orbit = moon.orbit().elements();
        source.sendSuccess(() -> Component.translatable("orbit.blockspaceprogram.star_system.elements",
                orbit.semiMajorAxis(), orbit.semiLatusRectum(), orbit.eccentricity(), orbit.inclination(),
                orbit.longitudeOfAscendingNode(), orbit.argumentOfPeriapsis(), orbit.meanAnomalyAtEpoch(),
                orbit.epochSeconds()), false);
        source.sendSuccess(() -> Component.translatable("orbit.blockspaceprogram.star_system.transfer",
                String.format(Locale.ROOT, "%.2f", StarSystem.hohmannSeconds(data.system(), moon.orbit()) / 60)), false);
        return 1;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, UUID> shipArgument(boolean removing) {
        return Commands.argument("ship", UuidArgument.uuid()).suggests((context, builder) -> {
            var source = context.getSource();
            var physical = source.getLevel().getEntities(BlockSpaceProgram.ASSEMBLED_SHIP.get(),
                    ship -> removing ? !ship.isBenchmark() : ship.activeFlight() != null);
            var orbital = OrbitalSavedData.get(source.getServer()).ships();
            return SharedSuggestionProvider.suggest(Stream.concat(physical.stream().map(Entity::getUUID),
                    orbital.stream().map(OrbitingShip::id)).map(UUID::toString), builder);
        });
    }

    private static int missingPhysics(CommandContext<CommandSourceStack> context) {
        context.getSource().sendFailure(Component.translatable("assembly.blockspaceprogram.joint_needs_sable"));
        return 0;
    }

    private static int joint(CommandContext<CommandSourceStack> context, String mode, double value) {
        if (!ModList.get().isLoaded("sable")) return missingPhysics(context);
        var source = context.getSource();
        var id = UuidArgument.getUuid(context, "ship");
        int number = IntegerArgumentType.getInteger(context, "number");
        for (var level : source.getServer().getAllLevels()) {
            if (level.getEntity(id) instanceof AssembledShipEntity ship && ship.activeFlight() != null
                    && ship.activeFlight().commandJoint(number, mode, value)) {
                source.sendSuccess(() -> Component.translatable("assembly.blockspaceprogram.joint_started", number), true);
                return 1;
            }
        }
        source.sendFailure(Component.translatable("assembly.blockspaceprogram.joint_rejected", number));
        return 0;
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var id = UuidArgument.getUuid(context, "ship");
        var operator = source.getEntity() instanceof ServerPlayer player ? player : null;
        for (var level : source.getServer().getAllLevels()) {
            if (level.getEntity(id) instanceof AssembledShipEntity ship && !ship.isRemoved()) {
                return reportRemoval(source, operator, ShipRemoval.removeEntity(ship, operator, Source.COMMAND));
            }
        }
        var server = source.getServer();
        return reportRemoval(source, operator,
                OrbitalSavedData.get(server).requestRemoval(server.registryAccess(), id, operator, Source.COMMAND, true));
    }

    private static int reportRemoval(CommandSourceStack source, @Nullable ServerPlayer operator, ShipRemoval.Result result) {
        if (result.removed()) {
            source.sendSuccess(result::message, false);
            return 1;
        }
        if (operator != null) {
            operator.displayClientMessage(result.message(), true);
        } else {
            source.sendFailure(result.message());
        }
        return 0;
    }

    private static int orbit(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var ship = UuidArgument.getUuid(context, "ship");
        var body = ResourceLocationArgument.getId(context, "body");
        double epoch = OrbitalSavedData.get(source.getServer()).orbitSeconds();
        try {
            var elements = new OrbitElements(number(context, "p"), number(context, "e"),
                    angle(context, "inclination"), angle(context, "ascending_node"),
                    angle(context, "periapsis"), angle(context, "mean_anomaly"), epoch);
            ShipOrbitHandoff.placeInOrbit(source.getLevel(), ship, new Orbit(body, elements));
        } catch (IllegalArgumentException error) {
            throw INVALID.create(error.getMessage());
        }
        source.sendSuccess(() -> Component.literal("Placed " + ship + " on an orbit around " + body), false);
        return 1;
    }

    private static int position(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var ship = UuidArgument.getUuid(context, "ship");
        var velocity = new Vec3(number(context, "vx"), number(context, "vy"), number(context, "vz"));
        Vec3 position;
        try {
            position = ShipOrbitHandoff.placeInDimension(source.getLevel(), ship,
                    Vec3Argument.getVec3(context, "position"), velocity);
        } catch (IllegalArgumentException error) {
            throw INVALID.create(error.getMessage());
        }
        source.sendSuccess(() -> Component.literal("Placed " + ship + " at " + position + " with velocity " + velocity), false);
        return 1;
    }

    private static double number(CommandContext<CommandSourceStack> context, String name) {
        return DoubleArgumentType.getDouble(context, name);
    }

    private static double angle(CommandContext<CommandSourceStack> context, String name) {
        return Math.toRadians(number(context, name));
    }
}
