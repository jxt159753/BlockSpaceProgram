package io.github.jxt159753.bspascenthitches;

import static com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg;
import static com.mojang.brigadier.arguments.DoubleArgumentType.getDouble;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

@Mod(value = AscentHitches.ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = AscentHitches.ID, value = Dist.CLIENT)
public final class AscentHitches {
    public static final String ID = "bsp_ascent_hitches";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile AscentTrace active;

    public static AscentTrace active() {
        return active;
    }

    public static boolean start(String name, ServerPlayer player) {
        if (!canStart(name, player)) {
            return false;
        }
        active = new AscentTrace(name, player.getUUID(), null);
        return true;
    }

    private static boolean canStart(String name, ServerPlayer player) {
        return active == null && !player.getServer().isDedicatedServer() && name.matches("[a-zA-Z0-9_-]{1,64}");
    }

    public static boolean stop() {
        var trace = active;
        if (trace == null) {
            return false;
        }
        active = null;
        Thread.ofPlatform().name("Ascent trace writer").start(() -> {
            try {
                LOGGER.info("Ascent trace saved to {}", trace.write());
            } catch (Exception error) {
                LOGGER.error("Could not write the ascent trace", error);
            }
        });
        return true;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(literal("bsp_ascent_capture").requires(source -> source.hasPermission(2))
                .then(literal("start").then(argument("label", word()).executes(context -> {
                    var source = context.getSource();
                    var label = getString(context, "label");
                    if (!start(label, source.getPlayerOrException())) {
                        source.sendFailure(Component.translatable("ascent.bsp_ascent_hitches.start_failed"));
                        return 0;
                    }
                    source.sendSuccess(() -> Component.translatable("ascent.bsp_ascent_hitches.started", label), false);
                    return 1;
                })))
                .then(literal("stop").executes(context -> {
                    var source = context.getSource();
                    if (!stop()) {
                        source.sendFailure(Component.translatable("ascent.bsp_ascent_hitches.no_capture"));
                        return 0;
                    }
                    source.sendSuccess(() -> Component.translatable("ascent.bsp_ascent_hitches.stopped"), false);
                    return 1;
                })));
        event.getDispatcher().register(literal("bsp_ascent_spin").requires(source -> source.hasPermission(2))
                .then(spinAxis("roll")).then(spinAxis("tumble")));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> spinAxis(String axis) {
        var duration = argument("seconds", integer(1, 300)).executes(context ->
                spin(context.getSource(), axis, getDouble(context, "rad_s"), getString(context, "label"),
                        getInteger(context, "seconds")));
        return literal(axis).then(argument("rad_s", doubleArg(0))
                .executes(context -> spin(context.getSource(), axis, getDouble(context, "rad_s"), null, 0))
                .then(argument("label", word()).then(duration)));
    }

    private static int spin(CommandSourceStack source, String axis, double rate, @Nullable String label, int seconds)
            throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        if (label != null && !canStart(label, player)) {
            source.sendFailure(Component.translatable("ascent.bsp_ascent_hitches.start_failed"));
            return 0;
        }
        var ship = ModList.get().isLoaded("sable") ? SableShipFlight.carriedShip(player) : null;
        var plot = ship == null ? null : ShipSpin.body(ship);
        if (plot == null) {
            source.sendFailure(Component.translatable("ascent.bsp_ascent_hitches.no_ship"));
            return 0;
        }
        ShipSpin.set(player, plot, axis, rate);
        if (label != null) {
            active = new AscentTrace(label, player.getUUID(), new AscentTrace.Rotation(axis, rate, seconds));
        }
        source.sendSuccess(() -> Component.translatable("ascent.bsp_ascent_hitches.spin_set", rate), false);
        return 1;
    }

    @SubscribeEvent
    public static void renderPose(ViewportEvent.ComputeCameraAngles event) {
        var trace = active;
        if (trace != null && event.getCamera().getEntity() instanceof LocalPlayer player && ModList.get().isLoaded("sable")) {
            ShipSpin.sampleRenderPose(trace, player);
        }
    }

    @SubscribeEvent
    public static void serverStopping(ServerStoppingEvent event) {
        stop();
    }

    @SubscribeEvent
    public static void chunkLoaded(ChunkEvent.Load event) {
        var trace = active;
        if (trace != null && event.getChunk() instanceof LevelChunk) {
            AtomicInteger chunks = event.getLevel().isClientSide() ? trace.clientChunks : trace.serverChunks;
            chunks.incrementAndGet();
        }
    }
}
