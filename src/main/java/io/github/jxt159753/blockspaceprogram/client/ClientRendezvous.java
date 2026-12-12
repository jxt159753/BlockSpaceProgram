package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.DockingLimits;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.RendezvousInput;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.RendezvousPing;
import io.github.jxt159753.blockspaceprogram.assembly.DockingGeometry;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Contact;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking.RegionContacts;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** Per-vessel map selections and the active flight's interpolated rendezvous readings. */
public final class ClientRendezvous {
    private static final double DOCKING_RANGE_SQUARED = ShipDocking.READING_RANGE * ShipDocking.READING_RANGE;
    private static final int LATENCY_SAMPLES = 5;
    private static final int PING_INTERVAL = 5;
    private static final double HALF_TICK_SECONDS = 0.5 / OrbitalSavedData.TICKS_PER_SECOND;
    private static final double MAX_POSE_LEAD_SECONDS = 0.25;
    // Let the next contact update arrive when a tracked entity leaves local physics.
    private static final int CONTACT_GRACE_TICKS = 6;
    private static final Map<UUID, Contact> TARGETS = new HashMap<>();
    private static ShipNames.Labels shipNames = new ShipNames.Labels(Map.of());
    private static final Map<UUID, AssembledShipEntity> LOCAL_SHIPS = new HashMap<>();
    private static final VelocityFit VELOCITIES = new VelocityFit();
    private static final ArrayDeque<Double> ROUND_TRIPS = new ArrayDeque<>(LATENCY_SAMPLES);
    private static final AtomicReference<Pong> PENDING_PONG = new AtomicReference<>();
    @Nullable private static Pong pong;
    private static volatile long pingNanos;
    private static int pingTicks;
    private static double poseLeadSeconds;
    @Nullable private static AssembledShipEntity activeShip;
    @Nullable private static DockingLimits limits;
    @Nullable private static DockingLimits softCaptureLimits;
    @Nullable private static Source sampleSource;
    private static long lastSample;
    @Nullable private static Vec3 previousLocalSeparation;
    private static double previousLocalTick;
    private static int missingTicks;

    private ClientRendezvous() {}

    public static void receiveLimits(DockingLimits payload) {
        limits = payload;
    }

    public static void receiveSoftCaptureLimits(DockingLimits payload) {
        softCaptureLimits = payload;
    }

    public static void receivePing(RendezvousPing payload) {
        if (payload.sentNanos() == pingNanos) {
            PENDING_PONG.set(new Pong(payload, System.nanoTime()));
        }
    }

    static void disconnect() {
        activeShip = null;
        limits = null;
        softCaptureLimits = null;
        TARGETS.clear();
        LOCAL_SHIPS.clear();
        resetClock();
        resetSamples();
    }

    private static void resetClock() {
        pingNanos = 0;
        ROUND_TRIPS.clear();
        poseLeadSeconds = 0;
        PENDING_PONG.set(null);
        pong = null;
        pingTicks = 0;
    }

    @Nullable
    static Contact target(@Nullable UUID ship) {
        return TARGETS.get(ship);
    }

    static void select(@Nullable UUID ship, @Nullable Contact target) {
        if (ship == null || Objects.equals(TARGETS.get(ship), target)) {
            return;
        }
        if (target == null) {
            TARGETS.remove(ship);
        } else {
            TARGETS.put(ship, target);
        }
        if (activeShip != null && activeShip.getUUID().equals(ship)) {
            resetSamples();
            syncTarget(Minecraft.getInstance(), activeShip, target);
        }
    }

    static void tick(Minecraft game, @Nullable AssembledShipEntity ship, int cycles) {
        if (activeShip != ship) {
            if (activeShip == null || ship == null || activeShip.level() != ship.level()) {
                resetClock();
            }
            if (activeShip != null && (ship == null || !activeShip.getUUID().equals(ship.getUUID()))) {
                TARGETS.remove(activeShip.getUUID());
            }
            activeShip = ship;
            resetSamples();
        }
        LOCAL_SHIPS.clear();
        if (ship == null || game.level == null || !ModList.get().isLoaded("sable")) {
            return;
        }
        var level = game.level;
        var ownCenter = SableShipCamera.shipCenter(ship, 1);
        if (ownCenter == null) {
            return;
        }
        boolean orbital = level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE);
        for (var entity : level.entitiesForRendering()) {
            if (entity != ship && entity instanceof AssembledShipEntity other && other.isFlyingShip() && !other.isRemoved()) {
                var center = SableShipCamera.shipCenter(other, 1);
                if (center != null && (!orbital || OrbitalRegion.samePhysicsSlot(ownCenter, center))) {
                    LOCAL_SHIPS.put(other.getUUID(), other);
                }
            }
        }
        var contacts = OrbitalRegionClient.contacts(level);
        if (cycles > 0 && game.screen == null) {
            cycle(ship, contacts, cycles);
        }
        var target = target(ship.getUUID());
        if (target == null || target.ship() == null) {
            return;
        }
        shipNames = ClientShipNames.visible();
        if (LOCAL_SHIPS.containsKey(target.ship()) && RendezvousPing.available(game.player.connection)) {
            updateLatency();
        }
        var raw = relative(ship, target.ship(), 1, contacts);
        if (raw == null) {
            if (++missingTicks >= CONTACT_GRACE_TICKS && !ClientOrbitalState.ships().containsKey(target.ship())) {
                select(ship.getUUID(), null);
            }
            return;
        }
        missingTicks = 0;
        long stamp = switch (raw.source()) {
            case LOCAL -> level.getGameTime();
            case LOCAL_CONTACT, CONTACT -> contacts.orbitTicks();
            case ORBIT -> level.getGameTime() / 5;
        };
        if (sampleSource != raw.source()) {
            VELOCITIES.clear();
            sampleSource = raw.source();
            lastSample = Long.MIN_VALUE;
            previousLocalSeparation = null;
        }
        if (lastSample != stamp) {
            Vec3 velocity = raw.velocity();
            double sampleTick = stamp;
            if (raw.source() == Source.LOCAL) {
                double tick = SableShipCamera.rendezvousTick(level, 1);
                sampleTick = tick;
                if (previousLocalSeparation != null) {
                    double elapsed = tick - previousLocalTick;
                    if (elapsed >= 0 && elapsed < 0.25) {
                        return;
                    }
                    if (elapsed > 0 && elapsed <= 3) {
                        velocity = WorldWrapping.in(level).delta(raw.separation(), previousLocalSeparation)
                                .scale(OrbitalSavedData.TICKS_PER_SECOND / elapsed);
                        sampleTick -= elapsed * 0.5;
                    } else {
                        VELOCITIES.clear();
                    }
                }
                previousLocalSeparation = raw.separation();
                previousLocalTick = tick;
            }
            VELOCITIES.add(sampleTick, new Vector3d(velocity.x, velocity.y, velocity.z));
            lastSample = stamp;
        }
    }

    private static void updateLatency() {
        var sample = PENDING_PONG.getAndSet(null);
        if (sample != null && sample.payload().sentNanos() == pingNanos) {
            pong = sample;
            pingNanos = 0;
            if (ROUND_TRIPS.size() == LATENCY_SAMPLES) {
                ROUND_TRIPS.removeFirst();
            }
            ROUND_TRIPS.addLast(Math.max(0, sample.receivedNanos() - sample.payload().sentNanos()
                    - sample.payload().serverWorkNanos()) * 0.5e-9);
            // The shortest recent round trip discounts queueing delays when projecting an interpolated pose.
            poseLeadSeconds = ROUND_TRIPS.stream().mapToDouble(Double::doubleValue).min().orElse(0);
        }
        if (++pingTicks >= PING_INTERVAL && (pingNanos == 0 || System.nanoTime() - pingNanos >= 1_000_000_000)) {
            pingTicks = 0;
            pingNanos = System.nanoTime();
            PacketDistributor.sendToServer(new RendezvousPing(pingNanos, 0, 0, 0));
        }
    }

    private static double poseLead(ClientLevel level, float partialTick) {
        double lead = poseLeadSeconds + HALF_TICK_SECONDS;
        if (pong != null) {
            double elapsed = (System.nanoTime() - pong.receivedNanos()) * 1e-9;
            if (elapsed < 1 && pong.payload().tickRate() > 0) {
                double now = pong.payload().serverTick() + (elapsed + poseLeadSeconds) * pong.payload().tickRate();
                lead = (now - SableShipCamera.rendezvousTick(level, partialTick)) / OrbitalSavedData.TICKS_PER_SECOND;
            }
        }
        return Math.clamp(lead, 0, MAX_POSE_LEAD_SECONDS);
    }

    private static void resetSamples() {
        sampleSource = null;
        lastSample = Long.MIN_VALUE;
        previousLocalSeparation = null;
        missingTicks = 0;
        VELOCITIES.clear();
    }

    static Set<UUID> localShips() {
        return LOCAL_SHIPS.keySet();
    }

    static void addLocalNames(Map<UUID, String> names) {
        LOCAL_SHIPS.forEach((id, ship) -> names.put(id, ShipNames.customName(ship.getCustomName())));
    }

    private static void cycle(AssembledShipEntity ship, @Nullable RegionContacts contacts, int cycles) {
        var candidates = new HashSet<>(LOCAL_SHIPS.keySet());
        if (contacts != null) {
            contacts.ships().forEach(contact -> candidates.add(contact.id()));
        }
        candidates.remove(ship.getUUID());
        var ordered = new ArrayList<Candidate>(candidates.size());
        for (UUID id : candidates) {
            var reading = relative(ship, id, 1, contacts);
            if (reading != null) {
                ordered.add(new Candidate(id, reading.separation().lengthSqr()));
            }
        }
        ordered.sort(Comparator.comparingDouble(Candidate::distanceSquared).thenComparing(Candidate::id));
        var current = target(ship.getUUID());
        var ids = ordered.stream().map(Candidate::id).toList();
        int selected = current == null || current.ship() == null ? -1 : ids.indexOf(current.ship());
        int next = (selected + cycles) % (ids.size() + 1);
        select(ship.getUUID(), next == ids.size() ? null : new Contact(null, ids.get(next)));
    }

    private static void syncTarget(Minecraft game, AssembledShipEntity ship, @Nullable Contact target) {
        if (game.player != null && ship.isPilot(game.player) && RendezvousInput.available(game.player.connection)) {
            PacketDistributor.sendToServer(new RendezvousInput(ship.getId(), Optional.ofNullable(target == null ? null : target.ship())));
        }
    }

    @Nullable
    static Reading reading(AssembledShipEntity ship, float partialTick, boolean measurePorts) {
        var contact = target(ship.getUUID());
        if (contact == null || contact.ship() == null || !ModList.get().isLoaded("sable")
                || !(ship.level() instanceof ClientLevel level)) {
            return null;
        }
        var raw = relative(ship, contact.ship(), partialTick, OrbitalRegionClient.contacts(level));
        if (raw == null) {
            return null;
        }
        var fit = sampleSource == raw.source() ? VELOCITIES.velocity() : null;
        var velocity = fit == null ? raw.velocity() : new Vec3(fit.x(), fit.y(), fit.z());
        var separation = raw.separation();
        var own = raw.own();
        var peer = raw.peer();
        var wrapping = WorldWrapping.in(level);
        if ((raw.source() == Source.LOCAL || raw.source() == Source.LOCAL_CONTACT) && peer != null) {
            double lead = poseLead(level, partialTick);
            own = own.extrapolate(lead);
            peer = peer.extrapolate(lead);
            separation = wrapping.delta(own.center(), peer.center());
        }
        ShipDocking.Approach docking = null;
        if (measurePorts && peer != null && separation.lengthSqr() <= DOCKING_RANGE_SQUARED) {
            var ports = ship.softCapturePorts(contact.ship());
            docking = ShipDocking.approach(own, peer, velocity, wrapping, ports == null ? ship.aligningPorts(contact.ship()) : ports);
        }
        return new Reading(contact.label(shipNames), separation, velocity, velocity.length(), docking);
    }

    @Nullable
    private static Relative relative(AssembledShipEntity ship, UUID id, float partialTick, @Nullable RegionContacts contacts) {
        var own = SableShipCamera.dockingCraft(ship, partialTick);
        if (own == null) {
            return null;
        }
        var entity = LOCAL_SHIPS.get(id);
        var peer = entity == null ? null : SableShipCamera.dockingCraft(entity, partialTick);
        if (peer != null) {
            var separation = WorldWrapping.in(ship.level()).delta(own.center(), peer.center());
            if (ship.level().dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
                var velocity = pairedContactVelocity(ship.getUUID(), id, contacts, ClientOrbitalState.orbitSeconds(partialTick));
                if (velocity != null) {
                    return new Relative(separation, velocity, own, peer, Source.LOCAL_CONTACT);
                }
            }
            return new Relative(separation, own.velocity().subtract(peer.velocity()), own, peer, Source.LOCAL);
        }
        var system = ClientOrbitalState.system();
        double now = ClientOrbitalState.orbitSeconds(partialTick);
        OrbitalState target = null;
        Source source = Source.ORBIT;
        double elapsed = 0;
        if (contacts != null) {
            elapsed = Math.clamp(now - contacts.orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND, 0, 0.5);
            for (var sample : contacts.ships()) {
                if (id.equals(sample.id())) {
                    var state = sample.state();
                    target = new OrbitalState(state.position().add(state.velocity().scale(elapsed)), state.velocity());
                    source = Source.CONTACT;
                    break;
                }
            }
        }
        if (target == null) {
            var stored = ClientOrbitalState.ships().get(id);
            if (stored == null) {
                return null;
            }
            target = system.absoluteState(stored.orbit(), now);
        }

        var level = (ClientLevel) ship.level();
        var view = PlanetSkyClient.orbitalViewIn(level);
        if (view != null) {
            var origin = system.absoluteState(view.reference().orElseThrow(), now);
            var separation = OrbitalRegion.toLocal(target.position().subtract(origin.position()))
                    .subtract(own.center().subtract(view.regionOrigin()));
            var velocity = own.velocity().subtract(OrbitalRegion.toLocal(target.velocity().subtract(origin.velocity())));
            return remoteRelative(level, id, own, separation, velocity, source, OrbitalRegion.toInertialRotation().conjugate(), elapsed);
        }
        var live = ClientOrbitalState.liveShip();
        if (live == null || !ship.getUUID().equals(live.sample().ship()) || !level.dimension().location().equals(live.center())) {
            return null;
        }
        var sample = live.sample();
        var body = system.body(live.center());
        var position = live.position(system, now);
        var frame = PlanetFrame.atOrbit(system, body, 0, position.subtract(system.bodyState(body.id(), now).position()), now);
        return remoteRelative(level, id, own, frame.toDimensionDirection(target.position().subtract(position)),
                frame.toDimensionDirection(sample.state().velocity().subtract(target.velocity())), source,
                frame.dimensionToInertialRotation().conjugate(), elapsed);
    }

    @Nullable
    private static Vec3 pairedContactVelocity(UUID own, UUID peer, @Nullable RegionContacts contacts, double seconds) {
        if (contacts == null || seconds - contacts.orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND > 0.5) {
            return null;
        }
        Vec3 ownVelocity = null;
        Vec3 peerVelocity = null;
        for (var contact : contacts.ships()) {
            if (contact.id().equals(own)) {
                ownVelocity = contact.state().velocity();
            } else if (contact.id().equals(peer)) {
                peerVelocity = contact.state().velocity();
            }
            if (ownVelocity != null && peerVelocity != null) {
                // The two inertial velocities share a timestamp and the region's translational velocity cancels.
                return OrbitalRegion.toLocal(ownVelocity.subtract(peerVelocity));
            }
        }
        return null;
    }

    private static Relative remoteRelative(ClientLevel level, UUID id, ShipDocking.Craft own, Vec3 separation, Vec3 velocity,
            Source source, Quaterniondc inertialToFrame, double elapsed) {
        var pose = source == Source.CONTACT ? OrbitalRegionClient.dockingPose(level, id) : null;
        var peer = pose == null ? null : pose.inFrame(own.center().add(separation), own.velocity().subtract(velocity),
                inertialToFrame, elapsed);
        return new Relative(separation, velocity, own, peer, source);
    }

    static void addHudLines(List<Component> lines, AssembledShipEntity ship, float partialTick) {
        var hud = hudReading(ship, partialTick);
        if (hud == null) {
            return;
        }
        if (hud.capturing()) {
            lines.add(text("soft_capture").withStyle(ChatFormatting.GREEN));
        }
        var reading = hud.target();
        if (reading == null) {
            return;
        }
        lines.add(text("target", reading.label(), number(reading.separation().length()), number(reading.speed()),
                number(reading.closingSpeed())));
        var dock = hud.docking();
        if (dock == null) {
            return;
        }
        var geometry = dock.geometry();
        lines.add(text("docking_position", colored(geometry.lateralU(), dock.near(geometry.lateralU())),
                colored(geometry.lateralV(), dock.near(geometry.lateralV())), colored(geometry.axial(), dock.near(geometry.axial()))));
        lines.add(text("docking_alignment", colored(geometry.closing(), dock.slow()), colored(geometry.angleDegrees(), dock.aligned())));
    }

    static @Nullable HudReading hudReading(AssembledShipEntity ship, float partialTick) {
        boolean capturing = ship.isSoftCapturing();
        var target = reading(ship, partialTick, true);
        if (!capturing && target == null) {
            return null;
        }
        var approach = target == null ? null : target.docking();
        if (approach == null) {
            return new HudReading(target, capturing, null);
        }
        var threshold = softCaptureLimits == null ? limits : softCaptureLimits;
        if (threshold == null) {
            threshold = DockingLimits.configured();
        }
        var docking = new DockingReadout(approach.reading(), threshold == null ? -1 : threshold.distance(),
                threshold == null ? -1 : threshold.speed(), threshold == null ? -1 : threshold.angle());
        return new HudReading(target, capturing, docking);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("flight.blockspaceprogram.rendezvous." + key, args);
    }

    private static Component colored(double value, boolean withinLimit) {
        return Component.literal(number(value)).withStyle(withinLimit ? ChatFormatting.GREEN : ChatFormatting.WHITE);
    }

    static String number(double value) {
        return String.format(Locale.ROOT, "%.2f", Math.abs(value) < 0.005 ? 0 : value);
    }

    record HudReading(@Nullable Reading target, boolean capturing, @Nullable DockingReadout docking) {}

    record DockingReadout(DockingGeometry.Reading geometry, double distance, double speed, double angle) {
        boolean near(double offset) {
            return Math.abs(offset) <= distance;
        }

        boolean slow() {
            return geometry.speed() <= speed;
        }

        boolean aligned() {
            return geometry.angleDegrees() <= angle;
        }
    }

    record Reading(Component label, Vec3 separation, Vec3 velocity, double speed, @Nullable ShipDocking.Approach docking) {
        double closingSpeed() {
            return velocity.dot(separation.normalize());
        }
    }

    private record Relative(Vec3 separation, Vec3 velocity, ShipDocking.Craft own, @Nullable ShipDocking.Craft peer,
                            Source source) {}

    private record Candidate(UUID id, double distanceSquared) {}

    private record Pong(RendezvousPing payload, long receivedNanos) {}

    private enum Source { LOCAL, LOCAL_CONTACT, CONTACT, ORBIT }
}
