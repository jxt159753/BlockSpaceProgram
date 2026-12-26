package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalFlightControl.WarpResult;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleFunction;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

/** Session-only warp rate for the private integrated server. */
public final class OrbitalTimeWarp {
    private static final int[] RATES = { 1, 2, 3, 4, 5, 10, 50, 100, 1_000, 10_000, 100_000 };
    private static final int MAX_PHYSICAL_GEAR = 3;
    private static final double HANDOFF_LEAD_SECONDS = 2;
    private static final long SAMPLE_NANOS = 1_000_000_000L;
    private static final String MESSAGE = "orbit.blockspaceprogram.warp.";
    // An integrated server is recreated after Save and Quit. Keep the released vanilla rate for the next visit.
    private static final Map<Path, Float> REOPEN_TICK_RATES = new ConcurrentHashMap<>();
    private int gear;
    private int handoffAttemptTick = Integer.MIN_VALUE;
    @Nullable private Target target;
    @Nullable private WarpLocation warpLocation;
    @Nullable private TickRateOverride tickRateOverride;
    @Nullable private HandoffPause handoffPause;
    @Nullable private ClockSample sample;

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bsp_warp")
                .requires(source -> source.getEntity() instanceof ServerPlayer player && canUse(player))
                .executes(context -> changeRate(context.getSource().getPlayerOrException(), 0))
                .then(Commands.literal("faster")
                        .executes(context -> changeRate(context.getSource().getPlayerOrException(), 1)))
                .then(Commands.literal("slower")
                        .executes(context -> changeRate(context.getSource().getPlayerOrException(), -1)))
                .then(Commands.literal("stop")
                        .executes(context -> changeRate(context.getSource().getPlayerOrException(), -RATES.length)))
                .then(Commands.literal("to")
                        .then(Commands.argument("orbital_seconds", DoubleArgumentType.doubleArg(0))
                                .executes(context -> jump(context.getSource().getPlayerOrException(),
                                        DoubleArgumentType.getDouble(context, "orbital_seconds"))))));
    }

    static boolean canUse(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return isPrivateWorld(server) && server.isSingleplayerOwner(player.getGameProfile());
    }

    static boolean isPrivateWorld(MinecraftServer server) {
        return server.isSingleplayer() && !server.isPublished();
    }

    /** Read on the integrated server thread so the map uses the same conditions as the commands. */
    public static Controls controls(MinecraftServer server, UUID playerId) {
        if (!isPrivateWorld(server)) {
            return Controls.blocked(WarpResult.MULTIPLAYER, message("multiplayer"));
        }
        var player = server.getPlayerList().getPlayer(playerId);
        if (player == null || !canUse(player)) {
            return Controls.blocked(WarpResult.FORBIDDEN, message("owner"));
        }
        if (OrbitalRegion.get(server).benchmarking()) {
            return Controls.blocked(WarpResult.BUSY, BenchmarkReport.text("orbital_busy"));
        }
        var warp = OrbitalSavedData.get(server).timeWarp();
        var jump = warpAvailability(location(player));
        int gear = warp.gear;
        int faster = shiftedGear(gear, 1);
        var slowerBlocked = gear == 0 ? message("minimum") : rateBlock(server, gear - 1, -1, jump);
        var fasterBlocked = gear == faster ? message("maximum") : rateBlock(server, faster, 1, jump);
        var stopBlocked = gear == 0 && warp.handoffPause == null ? message("minimum") : null;
        return new Controls(jump, slowerBlocked, fasterBlocked, stopBlocked);
    }

    @Nullable
    private static WarpLocation location(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            return null;
        }
        var ship = ModList.get().isLoaded("sable") ? SableShipFlight.carriedShip(player) : null;
        boolean inSpace = OrbitalRegion.inSpace(player);
        boolean seated = player.isPassenger();
        var flight = !inSpace && seated && ship != null ? ship.activeFlight() : null;
        var position = eligiblePosition(inSpace, inSpace && OrbitalRegion.referenceFor(player) != null,
                ship != null || player.getRootVehicle() instanceof AssembledShipEntity, seated,
                player.onGround() && !player.getAbilities().flying, flight != null && flight.isLandedAndStationary());
        return position == null ? null : new WarpLocation(player.serverLevel(), position,
                ship == null ? null : ship.getUUID());
    }

    @Nullable
    static Position eligiblePosition(boolean inSpace, boolean hasReference, boolean aboard, boolean seated,
            boolean onGround, boolean landedAndStationary) {
        if (inSpace) {
            return hasReference && aboard ? Position.ORBIT : null;
        }
        if (aboard) {
            return seated && landedAndStationary ? Position.LANDED : null;
        }
        return onGround && !seated ? Position.GROUND : null;
    }

    private static int jump(ServerPlayer player, double seconds) {
        var server = player.serverLevel().getServer();
        var data = OrbitalSavedData.get(server);
        var result = data.timeWarp().warpTo(data, player, seconds);
        switch (result) {
            case STARTED -> { return 1; }
            case BUSY -> player.sendSystemMessage(BenchmarkReport.text("orbital_busy"));
            case UNSAFE_POSITION -> player.displayClientMessage(message("position"), true);
            case NOT_COASTING -> player.displayClientMessage(message("coast"), true);
            case RECOVERY -> player.displayClientMessage(message("recovery"), true);
            case INVALID_TIME -> player.displayClientMessage(message("invalid_time"), true);
            default -> throw new IllegalStateException("Unexpected warp result " + result);
        }
        return 0;
    }

    static int changeRate(ServerPlayer player, int change) {
        if (!canUse(player)) {
            return 0;
        }
        var server = player.serverLevel().getServer();
        if (OrbitalRegion.get(server).benchmarking()) {
            player.sendSystemMessage(BenchmarkReport.text("orbital_busy"));
            return 0;
        }
        var warp = OrbitalSavedData.get(server).timeWarp();
        warp.checkSession(server);
        int next = shiftedGear(warp.gear, change);
        if (change != 0) {
            boolean raiseOrbital = change > 0 && isOrbitalGear(next);
            var where = raiseOrbital ? location(player) : null;
            var availability = raiseOrbital ? warpAvailability(where) : WarpResult.STARTED;
            var blocked = rateBlock(server, next, change, availability);
            if (blocked != null) {
                if (availability == WarpResult.RECOVERY) warp.limitForRecovery(server);
                player.displayClientMessage(blocked, true);
                return 0;
            }
            warp.target = null;
            warp.handoffPause = null;
            if (where != null) {
                warp.freezePhysics(where);
            }
            warp.setGear(server, next);
        }
        int rate = multiplier(warp.gear);
        player.displayClientMessage(Component.translatable(MESSAGE + "rate", rate), true);
        return rate;
    }

    @Nullable
    private static Component rateBlock(MinecraftServer server, int next, int change, WarpResult orbital) {
        if (isPhysicalGear(next) && !canSetTickRate(server)) {
            return message("tick_busy");
        }
        if (change > 0 && isOrbitalGear(next)) {
            return switch (orbital) {
                case UNSAFE_POSITION -> message("position");
                case NOT_COASTING -> message("coast");
                case RECOVERY -> message("recovery");
                default -> null;
            };
        }
        return null;
    }

    WarpResult warpTo(OrbitalSavedData data, ServerPlayer owner, double seconds) {
        var level = owner.serverLevel();
        var server = level.getServer();
        checkSession(server);
        double tick = Math.ceil(seconds * OrbitalSavedData.TICKS_PER_SECOND);
        if (!(seconds > data.orbitSeconds() && tick > data.orbitTicks() && tick < Long.MAX_VALUE)) {
            return WarpResult.INVALID_TIME;
        }
        var region = OrbitalRegion.get(server);
        if (region.benchmarking()) {
            return WarpResult.BUSY;
        }
        var where = location(owner);
        var availability = warpAvailability(where);
        if (availability != WarpResult.STARTED) {
            if (availability == WarpResult.RECOVERY) limitForRecovery(server);
            return availability;
        }
        if (where.position() == Position.ORBIT) {
            // The ship's predicted events can differ from the region's reference within the normal rebase threshold.
            region.rebaseForWarp(level, data, owner);
        }
        target = new Target(owner.getUUID(), (long) tick);
        handoffPause = null;
        freezePhysics(where);
        setGear(server, RATES.length - 1);
        return WarpResult.STARTED;
    }

    private static WarpResult warpAvailability(@Nullable WarpLocation where) {
        if (where == null) {
            return WarpResult.UNSAFE_POSITION;
        }
        if (recovering(where.level().getServer())) return WarpResult.RECOVERY;
        return isCoasting(where.level()) ? WarpResult.STARTED : WarpResult.NOT_COASTING;
    }

    private void limitForRecovery(MinecraftServer server) {
        target = null;
        handoffPause = null;
        setGear(server, fallbackGear(canSetTickRate(server)));
    }

    private static boolean recovering(MinecraftServer server) {
        return ModList.get().isLoaded("sable") && SableShipFlight.recovering(server);
    }

    private static boolean isCoasting(ServerLevel level) {
        return !ModList.get().isLoaded("sable") || SableShipFlight.isCoasting(level);
    }

    int nextStep(MinecraftServer server, OrbitalSavedData data, Map<ResourceLocation, Double> descentRadii) {
        if (!isOrbitalGear(gear)) {
            return 1;
        }
        var owner = target == null ? server.getPlayerList().getPlayers().stream()
                .filter(OrbitalTimeWarp::canUse).findFirst().orElse(null) : server.getPlayerList().getPlayer(target.owner());
        if (owner == null || !owner.isAlive() || !canUse(owner)) {
            reset(server);
            return 1;
        }
        var where = location(owner);
        if (where == null || !where.equals(warpLocation)) {
            stopOrbitalWarp(server, owner, "left_position");
            return 1;
        }
        if (recovering(server)) {
            stopOrbitalWarp(server, owner, "recovery");
            return 1;
        }
        if (!isCoasting(where.level())) {
            stopOrbitalWarp(server, owner, "burn");
            return 1;
        }

        long remaining = target == null ? Long.MAX_VALUE : target.tick() - data.orbitTicks();
        int requested = (int) Math.min(multiplier(gear), remaining);
        long toTick = data.orbitTicks() + requested;
        double to = toTick / (double) OrbitalSavedData.TICKS_PER_SECOND;
        var space = where.position() == Position.ORBIT ? where.level() : null;
        var limit = firstLimit(server, space, data, descentRadii, toTick, to);
        if (limit.seconds() <= to) {
            stopOrbitalWarp(server, owner, limit.reason());
            return limit.step(data.orbitTicks(), requested);
        }
        if (requested == remaining) {
            reset(server);
        }
        return requested;
    }

    void reset(MinecraftServer server) {
        target = null;
        handoffPause = null;
        setGear(server, 0);
    }

    void closeSession(MinecraftServer server) {
        if (isPrivateWorld(server) && watchingHandoff()) {
            float current = server.tickRateManager().tickrate();
            if (tickRateOverride != null && tickRateOverride.owns(current)) {
                rememberTickRate(server, tickRateOverride.restore(current));
            } else if (handoffPause != null && current == handoffPause.normalTickRate()) {
                rememberTickRate(server, current);
            }
        }
        reset(server);
    }

    static void restoreOnReopen(MinecraftServer server) {
        if (isPrivateWorld(server)) {
            var rate = REOPEN_TICK_RATES.remove(server.getWorldPath(LevelResource.ROOT).normalize());
            if (rate != null && server.tickRateManager().tickrate() == OrbitalSavedData.TICKS_PER_SECOND) {
                server.tickRateManager().setTickRate(rate);
            }
        }
    }

    private static void rememberTickRate(MinecraftServer server, float rate) {
        if (rate != OrbitalSavedData.TICKS_PER_SECOND) {
            REOPEN_TICK_RATES.put(server.getWorldPath(LevelResource.ROOT).normalize(), rate);
        }
    }

    void checkSession(MinecraftServer server) {
        if (gear == 0 && handoffPause == null) {
            return;
        }
        if (!isPrivateWorld(server) || server.getPlayerList().getPlayers().stream()
                .noneMatch(player -> player.isAlive() && canUse(player))) {
            reset(server);
            return;
        }
        float current = server.tickRateManager().tickrate();
        if (tickRateOverride != null && (!tickRateOverride.owns(current) || !canSetTickRate(server))) {
            reset(server);
        }
        if (handoffPause != null && (current != handoffPause.normalTickRate() || !canSetTickRate(server))) {
            handoffPause = null;
        }
    }

    boolean watchingHandoff() {
        return isPhysicalGear(gear) || handoffPause != null;
    }

    void updateHandoff(MinecraftServer server, boolean approaching) {
        if (approaching) {
            pauseForHandoff(server);
        } else if (handoffPause != null && handoffAttemptTick != server.getTickCount()) {
            int resume = handoffPause.gear();
            handoffPause = null;
            setGear(server, resume);
        }
    }

    void pauseForTransfer(MinecraftServer server) {
        pauseForHandoff(server);
        // Let the destination receive a normal-rate tick before resuming.
        handoffAttemptTick = server.getTickCount();
    }

    private void pauseForHandoff(MinecraftServer server) {
        if (isPhysicalGear(gear)) {
            int resume = gear;
            setGear(server, 0);
            handoffPause = new HandoffPause(resume, server.tickRateManager().tickrate());
        }
    }

    private void setGear(MinecraftServer server, int next) {
        if (gear == next) {
            return;
        }
        var ticks = server.tickRateManager();
        if (isPhysicalGear(next)) {
            tickRateOverride = TickRateOverride.apply(tickRateOverride, ticks.tickrate(), multiplier(next));
            ticks.setTickRate(tickRateOverride.applied());
        } else if (tickRateOverride != null) {
            float current = ticks.tickrate();
            float restored = tickRateOverride.restore(current);
            if (restored != current) {
                ticks.setTickRate(restored);
            }
            tickRateOverride = null;
        }
        if (!isOrbitalGear(next)) {
            releasePhysics();
        }
        gear = next;
        sample = null;
        OrbitalNetworking.sendWarpStatus(server, multiplier(gear), Double.NaN);
    }

    private void freezePhysics(WarpLocation where) {
        if (!where.equals(warpLocation)) {
            releasePhysics();
            warpLocation = where;
            if (ModList.get().isLoaded("sable")) {
                SableShipFlight.freezeOrbitalPhysics(where.level(), true);
            }
        }
    }

    private void releasePhysics() {
        if (warpLocation != null) {
            if (ModList.get().isLoaded("sable")) {
                SableShipFlight.freezeOrbitalPhysics(warpLocation.level(), false);
            }
            warpLocation = null;
        }
    }

    @Nullable
    ServerLevel frozenLevel() {
        return warpLocation == null ? null : warpLocation.level();
    }

    private void stopOrbitalWarp(MinecraftServer server, ServerPlayer player, String reason) {
        target = null;
        setGear(server, fallbackGear(canSetTickRate(server)));
        player.displayClientMessage(Component.translatable(MESSAGE + "stopped",
                multiplier(gear), Component.translatable(MESSAGE + reason)), true);
    }

    void sampleClock(MinecraftServer server, long orbitTicks) {
        if (server.getPlayerList().getPlayerCount() == 0) {
            sample = null;
            return;
        }
        long now = System.nanoTime();
        if (sample == null) {
            sample = new ClockSample(orbitTicks, now);
        } else if (now - sample.nanos() >= SAMPLE_NANOS) {
            double elapsed = (now - sample.nanos()) / (double) SAMPLE_NANOS;
            double actual = (orbitTicks - sample.orbitTicks()) / (elapsed * OrbitalSavedData.TICKS_PER_SECOND);
            sample = new ClockSample(orbitTicks, now);
            OrbitalNetworking.sendWarpStatus(server, multiplier(gear), actual);
        }
    }

    private static Component message(String key) {
        return Component.translatable(MESSAGE + key);
    }

    private static boolean canSetTickRate(MinecraftServer server) {
        var ticks = server.tickRateManager();
        return !ticks.isFrozen() && !ticks.isSprinting();
    }

    static int shiftedGear(int gear, int change) {
        return Math.clamp(gear + change, 0, RATES.length - 1);
    }

    static int multiplier(int gear) {
        return RATES[gear];
    }

    static int fallbackGear(boolean physicalAvailable) {
        return physicalAvailable ? MAX_PHYSICAL_GEAR : 0;
    }

    static boolean isPhysicalGear(int gear) {
        return gear > 0 && gear <= MAX_PHYSICAL_GEAR;
    }

    private static boolean isOrbitalGear(int gear) {
        return gear > MAX_PHYSICAL_GEAR;
    }

    static boolean approachingHandoff(double distance, double closingSpeed) {
        return closingSpeed > 0 && distance <= closingSpeed * HANDOFF_LEAD_SECONDS;
    }

    static int stepBefore(long now, int requested, double eventSeconds) {
        int ticksPerSecond = OrbitalSavedData.TICKS_PER_SECOND;
        long lastSafeTick = (long) (eventSeconds * ticksPerSecond);
        if (lastSafeTick / (double) ticksPerSecond >= eventSeconds) {
            lastSafeTick--;
        }
        return (int) Math.clamp(lastSafeTick - now, 1, requested);
    }

    private static Limit firstLimit(MinecraftServer server, @Nullable ServerLevel space, OrbitalSavedData data,
            Map<ResourceLocation, Double> descentRadii, long toTick, double to) {
        double from = data.orbitSeconds();
        var limit = new Limit(Double.POSITIVE_INFINITY, "");
        var system = data.system();
        var radii = new HashMap<>(descentRadii);
        if (ModList.get().isLoaded("sable")) {
            for (var body : system.bodies()) {
                radii.computeIfAbsent(body.id(), id -> ShipOrbitHandoff.atmosphereRadius(body));
            }
        }
        var region = space == null ? null : OrbitalRegion.get(server);
        var reference = region == null ? null : region.reference();
        var members = reference == null ? List.<OrbitalState>of() : region.warpMembers(space);
        var referenceLegs = reference == null ? List.<Orbit>of() : system.conics(reference, from, to);
        limit = limit.beforeEntry(system, referenceLegs);
        for (var member : members) {
            double time = firstDescent(system, referenceLegs, radii, member.position(), from, Math.min(to, limit.seconds()));
            limit = limit.earlier(time, "descent");
        }

        var forecast = new ShipForecast(system, radii, members, referenceLegs, limit);
        for (var ship : data.ships()) {
            if (data.pendingDescent(ship.id()) != null) {
                continue;
            }
            double until = Math.min(to, forecast.limit.seconds());
            if (until <= from) {
                break;
            }
            var node = ship.maneuver().orElse(null);
            if (node != null && node.seconds() < until) {
                // The thrust path can bring the ship into the descent shell or the local physics region.
                var propulsion = OrbitalShipPropulsion.read(server.registryAccess(), ship.shipData());
                double solar = propulsion == null ? 0 : OrbitalSunlight.maneuverPower(system, ship, propulsion, from, until);
                var burn = propulsion == null ? null : propulsion.startBurn(solar);
                long lastTick = Math.min(toTick, (long) Math.ceil(until * OrbitalSavedData.TICKS_PER_SECOND));
                ManeuverBurn.advance(system, ship, node, burn, data.orbitTicks(), lastTick, forecast::advance);
            } else {
                forecast.advance(ship.orbit(), from, until);
            }
        }
        return forecast.limit;
    }

    public record Controls(WarpResult jump, @Nullable Component slowerBlocked, @Nullable Component fasterBlocked,
                           @Nullable Component stopBlocked) {
        private static Controls blocked(WarpResult jump, Component reason) {
            return new Controls(jump, reason, reason, reason);
        }
    }

    enum Position { ORBIT, GROUND, LANDED }

    private record WarpLocation(ServerLevel level, Position position, @Nullable UUID ship) {}

    private record Target(UUID owner, long tick) {}

    private record HandoffPause(int gear, float normalTickRate) {}

    private record ClockSample(long orbitTicks, long nanos) {}

    record TickRateOverride(float previous, float applied) {
        static TickRateOverride apply(@Nullable TickRateOverride current, float tickRate, int multiplier) {
            float previous = current != null && current.owns(tickRate) ? current.previous() : tickRate;
            return new TickRateOverride(previous, OrbitalSavedData.TICKS_PER_SECOND * multiplier);
        }

        boolean owns(float tickRate) {
            return tickRate == applied;
        }

        float restore(float tickRate) {
            return owns(tickRate) ? previous : tickRate;
        }
    }

    static double firstDescent(OrbitalSystem system, List<Orbit> legs, Map<ResourceLocation, Double> radii, Vec3 offset,
                               double from, double to) {
        for (int i = 0; i < legs.size(); i++) {
            var leg = legs.get(i);
            double start = i == 0 ? from : leg.elements().epochSeconds();
            if (start > to) {
                break;
            }
            double end = i + 1 == legs.size() ? to : Math.min(to, legs.get(i + 1).elements().epochSeconds());
            double radius = radii.getOrDefault(leg.center(), 0.0);
            var elements = leg.elements();
            if (radius == 0 || elements.periapsis() - offset.length() >= radius) {
                continue;
            }
            double mu = system.body(leg.center()).gravitationalParameter();
            double time;
            if (offset.equals(Vec3.ZERO)) {
                time = elements.stateAt(mu, start).position().lengthSqr() < radius * radius
                        ? start : OrbitalDescent.firstTime(system, leg, radius, start);
            } else {
                double periapsis = elements.periapsis();
                time = new Proximity(t -> {
                    var state = elements.stateAt(mu, t);
                    return new OrbitalState(state.position().add(offset), state.velocity());
                }, radius, Double.POSITIVE_INFINITY, mu / (periapsis * periapsis)).firstInside(start, end);
            }
            if (OrbitalDescent.reached(time, end)) {
                return Math.min(time, end);
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    record Limit(double seconds, String reason) {
        Limit earlier(double candidate, String why) {
            return candidate < seconds ? new Limit(candidate, why) : this;
        }

        Limit beforeEntry(OrbitalSystem system, List<Orbit> legs) {
            for (int i = 1; i < legs.size(); i++) {
                var entered = system.body(legs.get(i).center()).orbit();
                if (entered != null && entered.center().equals(legs.get(i - 1).center())) {
                    return earlier(legs.get(i).elements().epochSeconds(), "soi_entry");
                }
            }
            return this;
        }

        int step(long now, int requested) {
            if ("soi_entry".equals(reason) && seconds <= (now + 1) / (double) OrbitalSavedData.TICKS_PER_SECOND) {
                return 0;
            }
            return stepBefore(now, requested, seconds);
        }
    }

    private static final class ShipForecast {
        private final OrbitalSystem system;
        private final Map<ResourceLocation, Double> radii;
        private final List<OrbitalState> members;
        @Nullable private final DoubleFunction<OrbitalState> origin;
        private final double originAcceleration;
        private final double entry = ShipServerConfig.orbitEntryDistance();
        private final double speed = ShipServerConfig.orbitEntrySpeed();
        private Limit limit;

        private ShipForecast(OrbitalSystem system, Map<ResourceLocation, Double> radii, List<OrbitalState> members,
                List<Orbit> referenceLegs, Limit limit) {
            this.system = system;
            this.radii = radii;
            this.members = members;
            this.origin = referenceLegs.isEmpty() ? null : system.forecast(referenceLegs);
            this.originAcceleration = system.maxAcceleration(referenceLegs);
            this.limit = limit;
        }

        @Nullable
        OrbitalDescent.Propagation advance(Orbit orbit, double from, double to) {
            if (limit.seconds() <= from) {
                return null;
            }
            to = Math.min(to, limit.seconds());
            var legs = system.conics(orbit, from, to);
            limit = limit.beforeEntry(system, legs);
            limit = limit.earlier(firstDescent(system, legs, radii, Vec3.ZERO, from, to), "descent");
            if (origin != null && limit.seconds() > from) {
                var target = system.forecast(legs);
                double acceleration = originAcceleration + system.maxAcceleration(legs);
                for (var member : members) {
                    // The region's local positions are fixed during warp. Retain the member's own velocity for entry.
                    var contact = new Proximity(t -> target.apply(t).subtract(origin.apply(t)).subtract(member),
                            entry, speed, acceleration);
                    limit = limit.earlier(contact.firstInside(from, Math.min(to, limit.seconds())), "encounter");
                }
            }
            return limit.seconds() <= to ? null : new OrbitalDescent.Propagation(legs.getLast(), null);
        }
    }

    record Proximity(DoubleFunction<OrbitalState> difference, double radius, double maxSpeed, double acceleration) {
        double firstInside(double from, double to) {
            return firstInside(from, difference.apply(from), to, difference.apply(to));
        }

        private double firstInside(double from, OrbitalState start, double to, OrbitalState end) {
            double startSpeed = start.velocity().length();
            if (start.position().lengthSqr() < radius * radius && startSpeed <= maxSpeed) {
                return from;
            }
            double elapsed = to - from;
            // Acceleration bounds the velocity change from the nearer endpoint and the deviation from the chord.
            double reach = radius + acceleration * elapsed * elapsed / 8;
            if (Math.min(startSpeed, end.velocity().length()) > maxSpeed + acceleration * elapsed / 2
                    || distanceToChordSquared(start.position(), end.position()) >= reach * reach) {
                return Double.POSITIVE_INFINITY;
            }
            double mid = from + elapsed / 2;
            if (elapsed <= 1e-3 || mid == from || mid == to) {
                return from;
            }
            var sample = difference.apply(mid);
            double first = firstInside(from, start, mid, sample);
            return Double.isFinite(first) ? first : firstInside(mid, sample, to, end);
        }

        private static double distanceToChordSquared(Vec3 from, Vec3 to) {
            var chord = to.subtract(from);
            double lengthSquared = chord.lengthSqr();
            return lengthSquared == 0 ? from.lengthSqr()
                    : from.add(chord.scale(Math.clamp(-from.dot(chord) / lengthSquared, 0, 1))).lengthSqr();
        }
    }
}
