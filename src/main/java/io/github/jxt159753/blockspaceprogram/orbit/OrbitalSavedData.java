package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortLayout;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.Propellant;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControls;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoval;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoveEvent.Source;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** One star system, orbit clock and ship store for all dimensions. Access it on the server thread. */
public final class OrbitalSavedData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int TICKS_PER_SECOND = 20;
    static final String STORAGE_ID = "blockspaceprogram_orbits";
    private static final Codec<List<OrbitingShip>> SHIPS_CODEC = OrbitingShip.CODEC.listOf();

    private final StarSystem starSystem;
    private final OrbitalSystem system;
    private final OrbitalTimeWarp timeWarp = new OrbitalTimeWarp();
    private final Map<UUID, OrbitingShip> ships = new HashMap<>();
    // Recovered from the saved crossing conic and orbit clock after a restart.
    private final Map<UUID, OrbitalDescent> pendingDescents = new HashMap<>();
    // Drafts and physics setpoints are session state. Only armed burns belong in the save.
    private final Map<UUID, ManeuverNode> maneuverDrafts = new HashMap<>();
    private final Map<UUID, ShipFlightControls> handoffControls = new HashMap<>();
    // A build survives orbital propagation and charging, but never a replacement with the same UUID.
    private final Map<UUID, RestoreSource> restoreSources = new HashMap<>();
    private final Map<UUID, CachedPorts> dockingPorts = new HashMap<>();
    private final Set<UUID> activeShips = new HashSet<>();
    private final Set<UUID> checkCharge = new HashSet<>();
    private final Map<UUID, OrbitalShipPropulsion> charging = new HashMap<>();
    private final Map<UUID, Double> powerDemand = new HashMap<>();
    private final Set<UUID> changes = new HashSet<>();
    private Set<UUID> lastChanges = Set.of();
    private long orbitTicks;
    @Nullable private OrbitalRegion orbitalRegions;

    OrbitalSavedData(StarSystem starSystem, OrbitalSystem system) {
        this.starSystem = starSystem.withOrbits(system);
        this.system = system;
    }

    public static OrbitalSavedData get(MinecraftServer server) {
        var overworld = server.overworld();
        // The save caches the system across resource reloads. Only its factory reads definitions.
        var factory = factory(() -> server.getWorldData().overworldData().isInitialized()
                        ? StarSystem.LEGACY : StarSystem.forNewWorld(overworld.getSeed(), server.getResourceManager()),
                () -> CelestialBodyDefinition.read(server.getResourceManager()));
        return getOrCreate(overworld.getDataStorage(), server.getWorldPath(LevelResource.ROOT), factory);
    }

    static OrbitalSavedData getOrCreate(DimensionDataStorage storage, Path worldDirectory, Factory<OrbitalSavedData> factory) {
        var data = storage.get(factory, STORAGE_ID);
        if (data != null) {
            return data;
        }
        // DimensionDataStorage.get returns null for both a missing file and a failed read.
        Path file = worldDirectory.resolve("data").resolve(STORAGE_ID + ".dat");
        if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Could not load orbital saved data at " + file.toAbsolutePath().normalize()
                    + ". The original was left in place. Restore a readable copy before starting the world.");
        }
        data = factory.constructor().get();
        storage.set(STORAGE_ID, data);
        return data;
    }

    static Factory<OrbitalSavedData> factory(Supplier<StarSystem> newWorld,
            Supplier<List<CelestialBodyDefinition>> definitions) {
        return new Factory<>(() -> {
            var data = create(newWorld.get(), definitions);
            data.setDirty();
            return data;
        }, (tag, registries) -> load(tag, registries, definitions));
    }

    private static OrbitalSavedData create(StarSystem profile, Supplier<List<CelestialBodyDefinition>> definitions) {
        OrbitalSystem system;
        try {
            system = profile.createSystem(definitions.get());
        } catch (IllegalArgumentException error) {
            LOGGER.error("Invalid celestial body data, using the bundled system: {}", error.getMessage());
            system = profile.createSystem(CelestialBodyDefinition.builtIn());
        }
        return new OrbitalSavedData(profile, system);
    }

    public OrbitalSystem system() {
        return system;
    }

    OrbitalTimeWarp timeWarp() {
        return timeWarp;
    }

    OrbitalRegion orbitalRegions(DimensionDataStorage storage) {
        if (orbitalRegions == null) {
            orbitalRegions = new OrbitalRegion(storage);
        }
        return orbitalRegions;
    }

    StarSystem starSystem() {
        return starSystem;
    }

    public long orbitTicks() {
        return orbitTicks;
    }

    public double orbitSeconds() {
        return orbitTicks / (double) TICKS_PER_SECOND;
    }

    public Collection<OrbitingShip> ships() {
        return Collections.unmodifiableCollection(ships.values());
    }

    @Nullable
    public OrbitingShip ship(UUID id) {
        return ships.get(id);
    }

    @Nullable
    OrbitingShip flyingShip(UUID id) {
        return pendingDescents.containsKey(id) ? null : ships.get(id);
    }

    @Nullable
    OrbitalDescent pendingDescent(UUID id) {
        return pendingDescents.get(id);
    }

    public void put(OrbitingShip ship) {
        restoreSources.remove(ship.id());
        update(ship);
    }

    private void update(OrbitingShip ship) {
        pendingDescents.remove(ship.id());
        index(ship);
        maneuverDrafts.remove(ship.id());
        changes.add(ship.id());
        setDirty();
    }

    void store(OrbitingShip ship, ShipFlightControls controls) {
        put(ship);
        handoffControls.put(ship.id(), controls);
    }

    void updateShipData(OrbitingShip ship, CompoundTag shipData) {
        if (ships.get(ship.id()) != ship) return;
        var updated = ship.withShipData(shipData);
        if (!ship.sameStructure(updated)) {
            restoreSources.remove(ship.id());
        }
        if (!ship.samePropellant(updated)) {
            charging.remove(ship.id());
            if (!pendingDescents.containsKey(ship.id())) checkCharge.add(ship.id());
        }
        ships.put(ship.id(), updated);
        setDirty();
    }

    void renameShip(OrbitingShip ship, String name, HolderLookup.Provider registries) {
        var tag = ship.shipData();
        if (name.isEmpty()) {
            tag.remove("CustomName");
        } else {
            tag.putString("CustomName", Component.Serializer.toJson(Component.literal(name), registries));
        }
        updateShipData(ship, tag);
        changes.add(ship.id());
    }

    @Nullable
    ShipFlightControls handoffControls(UUID id) {
        return handoffControls.get(id);
    }

    @Nullable
    RestoreSource restoreSource(OrbitingShip ship) {
        if (ships.get(ship.id()) != ship) return null;
        return restoreSources.computeIfAbsent(ship.id(), RestoreSource::new);
    }

    final class RestoreSource {
        private final UUID id;

        private RestoreSource(UUID id) {
            this.id = id;
        }

        boolean valid() {
            return restoreSources.get(id) == this;
        }

        CompoundTag snapshot() {
            if (!valid()) throw new IllegalStateException("Stale orbital restore for " + id);
            return ships.get(id).shipData();
        }
    }

    @Nullable
    PortLayout dockingPorts(HolderLookup.Provider registries, OrbitingShip ship) {
        var cached = dockingPorts.get(ship.id());
        if (cached == null || !cached.ship().samePortGeometry(ship)) {
            PortLayout layout = null;
            try {
                layout = SableShipFlight.savedPortLayout(registries, ship.shipData());
            } catch (RuntimeException error) {
                LOGGER.warn("Ignoring invalid docking geometry for ship {}", ship.id(), error);
            }
            cached = new CachedPorts(ship, layout);
            dockingPorts.put(ship.id(), cached);
        }
        return cached.layout();
    }

    private record CachedPorts(OrbitingShip ship, @Nullable PortLayout layout) {}

    @Nullable
    public OrbitingShip remove(UUID id) {
        OrbitingShip removed = ships.remove(id);
        if (removed != null) {
            activeShips.remove(id);
            pendingDescents.remove(id);
            checkCharge.remove(id);
            charging.remove(id);
            powerDemand.remove(id);
            maneuverDrafts.remove(id);
            handoffControls.remove(id);
            restoreSources.remove(id);
            dockingPorts.remove(id);
            changes.add(id);
            setDirty();
        }
        return removed;
    }

    void removeExpiredDebris(long gameTime, long lifetimeTicks) {
        if (lifetimeTicks > 0) {
            ships.values().stream().filter(ship -> ship.debrisExpired(gameTime, lifetimeTicks))
                    .map(OrbitingShip::id).toList().forEach(this::remove);
        }
    }

    ShipRemoval.Result requestRemoval(HolderLookup.Provider registries, UUID id, @Nullable ServerPlayer operator,
            Source source, boolean confirmPressed) {
        var ship = ships.get(id);
        if (ship == null) {
            return ShipRemoval.missing();
        }
        var layout = source == Source.MAP ? OrbitalShipPropulsion.readSavedLayout(registries, ship.shipData()) : null;
        return ShipRemoval.request(id, ship.ownerId(), layout == null ? 0 : layout.nodes().size(), operator, source,
                confirmPressed, () -> ships.get(id) == ship ? null : ShipRemoval.message("missing"), () -> remove(id));
    }

    ManeuverResult commandManeuver(UUID id, Optional<ManeuverNode> command, HolderLookup.Provider registries) {
        OrbitingShip ship = ships.get(id);
        if (ship == null) {
            return ManeuverResult.MISSING_SHIP;
        }
        if (command.isEmpty()) {
            if (ship.maneuver().isEmpty()) {
                return maneuverDrafts.remove(id) == null ? ManeuverResult.NO_NODE : ManeuverResult.CANCELED;
            }
            update(ship.withManeuver(Optional.empty()));
            return ManeuverResult.CANCELED;
        }
        return submitManeuver(ship, command.get(), registries, true);
    }

    ManeuverResult planManeuver(OrbitingShip ship, ManeuverNode node, HolderLookup.Provider registries) {
        return submitManeuver(ship, node, registries, false);
    }

    ManeuverResult executeManeuver(OrbitingShip ship, HolderLookup.Provider registries) {
        if (ship.maneuver().isPresent()) {
            return ManeuverResult.ALREADY_QUEUED;
        }
        var draft = maneuverDrafts.get(ship.id());
        return draft == null ? ManeuverResult.NO_NODE : submitManeuver(ship, draft, registries, true);
    }

    Optional<ManeuverNode> maneuverDraft(UUID id) {
        return Optional.ofNullable(maneuverDrafts.get(id));
    }

    private ManeuverResult submitManeuver(OrbitingShip ship, ManeuverNode node, HolderLookup.Provider registries,
            boolean queue) {
        if (pendingDescents.containsKey(ship.id())) {
            return ManeuverResult.FORBIDDEN;
        }
        if (ship.maneuver().isPresent()) {
            return ManeuverResult.ALREADY_QUEUED;
        }
        double now = orbitSeconds();
        if (!node.valid() || node.seconds() <= now || node.seconds() > now + ManeuverNode.MAX_LEAD_SECONDS
                || node.deltaV().lengthSqr() == 0) {
            return ManeuverResult.INVALID_NODE;
        }
        var snapshot = OrbitalShipPropulsion.read(registries, ship.shipData());
        double deltaV = node.deltaV().length();
        if (snapshot == null) {
            return ManeuverResult.INSUFFICIENT_FUEL;
        }
        var propulsion = snapshot.propulsion();
        if (propulsion.thrustCancels()) {
            return ManeuverResult.NO_THRUST;
        }
        if (!propulsion.estimate(deltaV).supplies(deltaV)) {
            return propulsion.electricityLimits(deltaV) ? ManeuverResult.INSUFFICIENT_ELECTRICITY
                    : ManeuverResult.INSUFFICIENT_FUEL;
        }
        try {
            node.preview(system, ship.orbit(), now);
        } catch (IllegalArgumentException exception) {
            return ManeuverResult.INVALID_NODE;
        }
        if (queue) {
            update(ship.withManeuver(Optional.of(node)));
            return ManeuverResult.QUEUED;
        }
        maneuverDrafts.put(ship.id(), node);
        return ManeuverResult.PLANNED;
    }

    AdvanceResult advanceTicks(HolderLookup.Provider registries, int ticks) {
        return advanceTicks(registries, ticks, Map.of());
    }

    AdvanceResult advanceTicks(HolderLookup.Provider registries, int ticks, Map<ResourceLocation, Double> descentRadii) {
        long fromTick = orbitTicks;
        double from = orbitSeconds();
        orbitTicks += ticks;
        double to = orbitSeconds();
        var crossings = new ArrayList<ShipOrbitEvent>();
        var failures = new ArrayList<ManeuverFailure>();
        var impacts = new ArrayList<UUID>();
        for (UUID id : checkCharge) {
            var snapshot = OrbitalShipPropulsion.read(registries, ships.get(id).shipData());
            if (snapshot != null && snapshot.canCharge()) {
                charging.put(id, snapshot);
            }
        }
        checkCharge.clear();
        var candidates = activeShips.iterator();
        while (candidates.hasNext()) {
            UUID id = candidates.next();
            OrbitingShip ship = ships.get(id);
            ManeuverNode node = ship.maneuver().orElse(null);
            OrbitingShip advanced;
            if (node != null && node.seconds() < to) {
                charging.remove(id);
                advanced = advanceManeuver(ship, node, registries, fromTick, descentRadii, crossings, failures);
                if (advanced.maneuver().isEmpty() && !pendingDescents.containsKey(id)) {
                    checkCharge.add(id);
                }
            } else {
                var propagated = OrbitalDescent.advance(system, ship.orbit(), from, to, descentRadii, (before, after) ->
                        crossings.add(ShipOrbitEvent.soiChanged(ship, registries, before, after)));
                var next = propagated.orbit();
                advanced = next == ship.orbit() ? ship : ship.withOrbit(next);
                if (propagated.descent() != null) {
                    queueDescent(id, propagated.descent());
                    if (node != null && system.body(next.center()).star() == null) {
                        advanced = advanced.withManeuver(Optional.empty());
                    }
                }
            }
            if (advanced != ship) {
                ships.put(id, advanced);
                changes.add(id);
            }
            if (pendingDescents.containsKey(id)) {
                candidates.remove();
                if (system.body(advanced.orbit().center()).star() != null) {
                    impacts.add(id);
                }
            } else if (advanced != ship && !needsAdvancing(advanced)) {
                candidates.remove();
            }
        }
        if (!descentRadii.isEmpty()) {
            detectCoastingDescents(descentRadii, to);
        }
        double seconds = ticks / (double) TICKS_PER_SECOND;
        boolean publishCharge = fromTick / TICKS_PER_SECOND != orbitTicks / TICKS_PER_SECOND;
        var batteries = charging.entrySet().iterator();
        while (seconds > 0 && batteries.hasNext()) {
            var entry = batteries.next();
            var ship = ships.get(entry.getKey());
            var snapshot = entry.getValue();
            var descent = pendingDescent(ship.id());
            double until = descent == null ? to : Math.min(to, descent.seconds());
            double elapsed = descent == null ? seconds : until - from;
            if (descent != null) {
                batteries.remove();
            }
            if (elapsed <= 0) {
                continue;
            }
            double solar = OrbitalSunlight.powerAt(system, ship, snapshot, until);
            if (solar == 0 && snapshot.propulsion().generation() == 0) {
                continue;
            }
            ships.put(ship.id(), ship.charge(snapshot, elapsed, solar));
            boolean full = !snapshot.canCharge();
            if (full || publishCharge) {
                changes.add(ship.id());
            }
            if (full && descent == null) {
                batteries.remove();
            }
        }
        setDirty();
        return new AdvanceResult(crossings, failures, impacts);
    }

    private void detectCoastingDescents(Map<ResourceLocation, Double> radii, double now) {
        for (var ship : ships.values()) {
            if (activeShips.contains(ship.id()) || pendingDescents.containsKey(ship.id())) {
                continue;
            }
            var orbit = ship.orbit();
            double crossing = OrbitalDescent.firstTime(system, orbit, radii.getOrDefault(orbit.center(), 0.0));
            if (OrbitalDescent.reached(crossing, now)) {
                queueDescent(ship.id(), new OrbitalDescent(orbit, crossing));
            }
        }
    }

    private void queueDescent(UUID id, OrbitalDescent descent) {
        // A pending region entry cannot be published in the surface dimension.
        restoreSources.remove(id);
        pendingDescents.put(id, descent);
        maneuverDrafts.remove(id);
        powerDemand.remove(id);
        changes.add(id);
    }

    private OrbitingShip advanceManeuver(OrbitingShip ship, ManeuverNode node, HolderLookup.Provider registries,
            long fromTick, Map<ResourceLocation, Double> descentRadii, List<ShipOrbitEvent> crossings,
            List<ManeuverFailure> failures) {
        var shipData = ship.shipData();
        var snapshot = OrbitalShipPropulsion.read(registries, shipData);
        double from = fromTick / (double) TICKS_PER_SECOND;
        double to = orbitSeconds();
        double solar = snapshot == null ? 0 : OrbitalSunlight.maneuverPower(system, ship, snapshot, from, to);
        var burn = snapshot == null ? null : snapshot.startBurn(solar);
        BiConsumer<Orbit, Orbit> onCrossing = (before, after) -> {
            var remaining = burn == null ? new Propellant(0, 0) : new Propellant(burn.remainingFuel(), burn.remainingElectric());
            crossings.add(ShipOrbitEvent.soiChanged(ship.id(), ship.ownerId(), before, after, remaining));
        };
        var outcome = ManeuverBurn.advance(system, ship, node, burn, fromTick, orbitTicks,
                (orbit, start, end) -> OrbitalDescent.advance(system, orbit, start, end, descentRadii, onCrossing));
        if (outcome.failure() != null) {
            double delivered = outcome.progress().deltaV();
            LOGGER.info("Orbiting ship {} stopped its burn after delivering {} m/s: {}", ship.id(), delivered, outcome.failure());
            failures.add(new ManeuverFailure(ship.id(), ship.ownerId(), outcome.failure(), delivered));
        }
        if (burn != null) {
            var consumed = burn.result();
            if (consumed.seconds() > 0 || burn.remainingElectric() != snapshot.propulsion().electric()) {
                shipData = snapshot.afterBurn(consumed);
            }
        }
        if (outcome.descent() != null) {
            queueDescent(ship.id(), outcome.descent());
        } else if (burn != null && !outcome.finished() && burn.demand() > 0) {
            powerDemand.put(ship.id(), burn.demand());
        } else {
            powerDemand.remove(ship.id());
        }
        return ship.afterBurn(outcome, shipData);
    }

    double powerDemand(UUID id) {
        return powerDemand.getOrDefault(id, 0.0);
    }

    Set<UUID> takeChanges() {
        lastChanges = Set.copyOf(changes);
        changes.clear();
        return lastChanges;
    }

    /** Changes committed by the orbital tick, for later server tick listeners. */
    public Set<UUID> lastChanges() {
        return lastChanges;
    }

    private void index(OrbitingShip ship) {
        boolean advancing = needsAdvancing(ship);
        ships.put(ship.id(), ship);
        checkCharge.add(ship.id());
        charging.remove(ship.id());
        powerDemand.remove(ship.id());
        if (advancing) {
            activeShips.add(ship.id());
        } else {
            activeShips.remove(ship.id());
        }
    }

    private boolean needsAdvancing(OrbitingShip ship) {
        var orbit = ship.orbit();
        var body = system.body(orbit.center());
        return ship.maneuver().isPresent() || system.mayCross(orbit)
                || body.star() != null && orbit.elements().periapsis() < body.radius();
    }

    private static OrbitalSavedData load(CompoundTag tag, HolderLookup.Provider registries,
            Supplier<List<CelestialBodyDefinition>> definitions) {
        // Vanilla also supplies an empty compound when the file has no readable data payload.
        if (tag.isEmpty()) {
            throw new IllegalArgumentException("Missing orbital saved data payload");
        }
        StarSystem starSystem;
        try {
            var storedSystem = tag.get("star_system");
            if (storedSystem == null) {
                throw new IllegalArgumentException("Missing star_system");
            }
            starSystem = StarSystem.CODEC.parse(NbtOps.INSTANCE, storedSystem)
                    .getOrThrow(IllegalArgumentException::new);
            var oldMoon = tag.getCompound("star_system").get("moon_orbit");
            if (oldMoon != null && !starSystem.orbits().containsKey(OrbitalSystem.MOON)) {
                // A pre-#454 world may have retained the fixed M3 orbit instead of a seeded one.
                var moon = OrbitElements.CODEC.parse(NbtOps.INSTANCE, oldMoon).resultOrPartial(
                        error -> LOGGER.warn("Regenerating invalid legacy moon orbit: {}", error));
                if (moon.isPresent()) {
                    var orbits = new HashMap<>(starSystem.orbits());
                    orbits.put(OrbitalSystem.MOON, moon.get());
                    starSystem = new StarSystem(starSystem.spacing(), starSystem.shape(), starSystem.seed(), orbits);
                }
            }
        } catch (IllegalArgumentException exception) {
            LOGGER.warn("Discarding saved orbital ships and clock after an invalid star_system ({})",
                    exception.getMessage());
            var reset = create(StarSystem.LEGACY, definitions);
            reset.setDirty();
            return reset;
        }
        var data = create(starSystem, definitions);
        for (var id : starSystem.orbits().keySet()) {
            if (data.system.findBody(id) == null) {
                LOGGER.warn("Discarding saved orbit for missing celestial body {}", id);
            }
        }
        if (!data.starSystem.orbits().equals(starSystem.orbits()) || tag.getCompound("star_system").contains("moon_orbit")) {
            data.setDirty();
        }
        data.orbitTicks = tag.getLong("orbit_ticks");
        if (!(tag.get("ships") instanceof ListTag entries)) {
            throw new IllegalArgumentException("Expected a ships list in orbital saved data");
        }
        for (int index = 0; index < entries.size(); index++) {
            var entry = entries.get(index);
            try {
                var ship = OrbitingShip.CODEC.parse(NbtOps.INSTANCE, entry).getOrThrow();
                data.system.body(ship.orbit().center());
                var shipData = ship.shipData();
                // The automatic descent timer restarts folded after a cold load, including on-rails ships.
                if (shipData.contains(AssembledShipEntity.SAVED_GRID_FINS_TAG)) {
                    shipData.remove(AssembledShipEntity.SAVED_GRID_FINS_TAG);
                    ship = ship.withShipData(shipData);
                    data.setDirty();
                }
                if (shipData.contains("Blueprint")) {
                    var layout = OrbitalShipPropulsion.readSavedLayout(registries, shipData);
                    if (layout == null) {
                        throw new IllegalArgumentException("Invalid saved layout");
                    }
                    // Older flights kept the debris timestamp when docking added a command node.
                    if (AssembledShipEntity.readDebrisSince(shipData) >= 0 && layout.hasCommandNode()) {
                        shipData.remove(AssembledShipEntity.SAVED_DEBRIS_SINCE_TAG);
                        ship = ship.withShipData(shipData);
                        data.setDirty();
                    }
                }
                data.index(ship);
            } catch (RuntimeException exception) {
                var id = entry instanceof CompoundTag shipTag && shipTag.hasUUID("id")
                        ? shipTag.getUUID("id").toString() : "unavailable";
                LOGGER.warn("Skipping orbital ship record #{} (UUID {}): {}", index + 1, id, exception.toString());
                data.setDirty();
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("orbit_ticks", orbitTicks);
        tag.put("ships", SHIPS_CODEC.encodeStart(NbtOps.INSTANCE, List.copyOf(ships.values())).getOrThrow());
        tag.put("star_system", StarSystem.CODEC.encodeStart(NbtOps.INSTANCE, starSystem).getOrThrow());
        return tag;
    }

    public enum ManeuverResult {
        QUEUED, CANCELED, FORBIDDEN, MISSING_SHIP, NO_NODE, ALREADY_QUEUED, INVALID_NODE, INSUFFICIENT_FUEL,
        PLANNED, NO_THRUST, INSUFFICIENT_ELECTRICITY
    }

    record AdvanceResult(List<ShipOrbitEvent> crossings, List<ManeuverFailure> failures, List<UUID> starImpacts) {}

    record ManeuverFailure(UUID ship, @Nullable UUID owner, ManeuverResult reason, double deltaV) {}
}
