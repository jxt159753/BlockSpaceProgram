package io.github.jxt159753.blockspaceprogram.assembly;

import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.BuildMode;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;

/** The launched ship retains its graph and stages across saves. */
public final class AssembledShipEntity extends Entity {
    public static final int RCS_MAX_OPENING = 15;
    private static final String FIRING_ENGINES = "engines";
    private static final String RCS_OPENINGS = "rcs";
    private static final String AIR_DENSITY = "density";
    private static final String DYNAMIC_PRESSURE = "dynamic_pressure";
    private static final String NET_POWER = "net_power";
    private static final String IGNITION = "nodes";
    public static final String SAVED_OWNER_TAG = "ShipOwner";
    public static final String SAVED_DEBRIS_SINCE_TAG = "DebrisSince";
    public static final String SAVED_GRID_FINS_TAG = "GridFinsDeployed";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int NO_SAVED_STAGE = -2;
    private static final String DOCKING = BlockSpaceProgram.MOD_ID + ":docking";
    private static final String SEATS = BlockSpaceProgram.MOD_ID + ":seats";
    private static final String EDIT_VERSIONS = BlockSpaceProgram.MOD_ID + ":edit_versions";
    private long[] editVersions = new long[0];
    private static final String LAST_SEAT = BlockSpaceProgram.MOD_ID + ":last_seat";
    private static final String DAMAGE = "DamagedParts";
    private static final String SAVED_CONTROL_REFERENCE = "ControlReference";
    private static final int CONTROL_REFERENCE_NOTICE_DELAY_TICKS = 2;
    private static final String RELEASED_PORTS = "released_docking_ports";
    private static final String TARGET_ATTITUDE = "target_attitude";
    private static final String ORBITAL_ATTITUDE = "orbital_attitude";
    private static final String ACTIVE_DOCKING_PORTS = "active_docking_ports";
    private static final String ALIGNMENT_TARGET = "alignment_target";
    private static final String SOFT_CAPTURE_TARGET = "soft_capture_target";
    private static final String SOFT_CAPTURE_PORTS = "soft_capture_ports";
    private static final String DOCKING_MASS = "docking_mass";
    private static final String RETRACTED_LEGS = "RetractedLandingLegs";
    private static final String DEPLOYED_SOLAR_PANELS = "DeployedSolarPanels";
    private static final String BROKEN_SOLAR_PANELS = "BrokenSolarPanels";
    private static final EntityDataAccessor<ItemStack> BLUEPRINT = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Byte> LAUNCH_ROTATION = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Vector3f> SEAT = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> THROTTLE = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FUEL = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> ELECTRIC = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<CompoundTag> DAMAGED_PARTS = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> ACTIVE_STAGE = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ATTITUDE_MODE = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> THROTTLE_MODE = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> FLIGHT_EFFECTS = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> LANDING_REPORT = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Boolean> RCS_ENABLED = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ENGINES_ON = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> IGNITED_NODES = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> ENGINE_SETTINGS = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> JOINT_PLOTS = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> CONTROL_REFERENCE = SynchedEntityData.defineId(
            AssembledShipEntity.class, EntityDataSerializers.INT);
    private static final String MANEUVER_THROTTLE = "maneuver_throttle";

    private final ShipFlightControls flightControls = new ShipFlightControls();
    @Nullable
    private AABB localRenderBounds;
    @Nullable
    private UUID owner;
    @Nullable private GlobalPos launchPad;
    @Nullable
    private SableShipFlight flight;
    @Nullable
    private UUID bodyId;
    private CompoundTag savedJoints = new CompoundTag();
    @Nullable private int[] rigidSegments;
    private ShipPropellantData savedPropellant = ShipPropellantData.EMPTY;
    @Nullable private ShipDesign.SourceNodes savedSourceNodes;
    private ShipDockingState docking = ShipDockingState.EMPTY;
    @Nullable private CompoundTag engineSettingsTag;
    private ShipEngineSettings engineSettings = ShipEngineSettings.EMPTY;
    @Nullable private ShipDesign portDesign;
    @Nullable private CompoundTag portStatus;
    private List<ShipDocking.Port> openPorts = List.of();
    private List<ShipJoints.Reading> jointReadings = List.of();
    private final Set<ServerPlayer> jointObservers = new HashSet<>();

    public List<ShipJoints.Reading> jointReadings() {
        return jointReadings;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        jointObservers.add(player);
        if (!jointReadings.isEmpty()) {
            JointNetworking.send(player, new JointNetworking.Update(getId(), true, jointReadings));
        }
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        jointObservers.remove(player);
        super.stopSeenByPlayer(player);
    }

    void updateJoints(JointNetworking.Update update) {
        if (update.replace()) {
            jointReadings = update.changes();
            return;
        }
        var next = new java.util.ArrayList<>(jointReadings);
        for (var entry : update.changes()) {
            if (entry.number() > 0 && entry.number() <= next.size()) next.set(entry.number() - 1, entry);
        }
        jointReadings = List.copyOf(next);
    }

    private void syncJoints() {
        var next = flight.jointReadings();
        if (jointReadings.equals(next)) return;
        var update = JointNetworking.changes(getId(), jointReadings, next);
        if (!update.replace()) {
            for (var entry : update.changes()) {
                if (!entry.moving() && jointReadings.get(entry.number() - 1).moving()) {
                    flight.playJointStop(flight.jointConnections().get(entry.number() - 1));
                }
            }
        }
        jointReadings = next;
        for (var player : jointObservers) JointNetworking.send(player, update);
    }
    private ShipMilestoneProgress milestones = new ShipMilestoneProgress();
    private CompoundTag seats = new CompoundTag();
    private long debrisSince = -1;
    private boolean triedFlight;
    private boolean transferringBlueprint;
    private long controlReferenceNoticeAt = -1;

    public AssembledShipEntity(EntityType<? extends AssembledShipEntity> type, Level level) {
        super(type, level);
        blocksBuilding = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(BLUEPRINT, ItemStack.EMPTY);
        builder.define(LAUNCH_ROTATION, (byte) OctahedralGroup.IDENTITY.ordinal());
        builder.define(FLYING, false);
        builder.define(SEAT, new Vector3f());
        builder.define(THROTTLE, 0);
        builder.define(FUEL, 0.0F);
        builder.define(ELECTRIC, 0L);
        builder.define(DAMAGED_PARTS, new CompoundTag());
        builder.define(ACTIVE_STAGE, -1);
        builder.define(ATTITUDE_MODE, ShipFlightControl.AttitudeMode.MANUAL.syncId());
        builder.define(THROTTLE_MODE, ShipFlightControl.ThrottleMode.MANUAL.ordinal());
        builder.define(FLIGHT_EFFECTS, new CompoundTag());
        builder.define(LANDING_REPORT, new CompoundTag());
        builder.define(RCS_ENABLED, false);
        builder.define(ENGINES_ON, true);
        builder.define(IGNITED_NODES, new CompoundTag());
        builder.define(ENGINE_SETTINGS, new CompoundTag());
        builder.define(JOINT_PLOTS, new CompoundTag());
        builder.define(CONTROL_REFERENCE, ShipControlReference.PILOT_SEAT);
    }

    @Nullable
    public ShipDesign design() {
        var blueprint = entityData.get(BLUEPRINT);
        var benchmark = blueprint.get(BlockSpaceProgram.BENCHMARK_LAYOUT);
        return benchmark == null ? design(blueprint) : benchmark;
    }

    public boolean isBenchmark() {
        return entityData.get(BLUEPRINT).has(BlockSpaceProgram.BENCHMARK_LAYOUT);
    }

    @Nullable
    static ShipDesign design(ItemStack stack) {
        ShipDesign layout = stack.get(BlockSpaceProgram.FLIGHT_LAYOUT);
        return layout == null ? stack.get(BlockSpaceProgram.SHIP_DESIGN) : layout;
    }

    void setBlueprint(ItemStack stack) {
        entityData.set(BLUEPRINT, stack.copyWithCount(1));
    }

    long editVersion(int node) {
        return node >= 0 && node < editVersions.length ? editVersions[node] : 0;
    }

    Set<ServerPlayer> observers() {
        return Set.copyOf(jointObservers);
    }

    /** Late trackers get this complete stack. Existing trackers get a node patch, not a dirty BLUEPRINT. */
    void applyHullEdit(ShipDesign layout, int node, long version) {
        var versions = Arrays.copyOf(editVersions, layout.nodes().size());
        versions[node] = version;
        var stack = entityData.get(BLUEPRINT);
        stack.remove(BlockSpaceProgram.SHIP_DESIGN);
        stack.set(BlockSpaceProgram.FLIGHT_LAYOUT, layout);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.putLongArray(EDIT_VERSIONS, versions));
        onSyncedDataUpdated(BLUEPRINT);
    }

    void resendBlueprint(ServerPlayer player) {
        var value = SynchedEntityData.DataValue.create(BLUEPRINT, entityData.get(BLUEPRINT));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(getId(), List.of(value)));
    }

    void setFlightDesign(ShipDesign layout) {
        var stack = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        stack.set(BlockSpaceProgram.FLIGHT_LAYOUT, layout);
        var versions = new long[layout.nodes().size()];
        Arrays.fill(versions, random.nextLong() >>> 2);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> {
            if (!seats.isEmpty()) data.put(SEATS, seats.copy());
            data.putLongArray(EDIT_VERSIONS, versions);
        });
        setBlueprint(stack);
    }

    @Nullable
    public static AssembledShipEntity spawnBenchmark(ServerLevel level, ShipDesign design, Vec3 origin) {
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.BENCHMARK_LAYOUT, design);
        return spawn(level, blueprint, origin, OctahedralGroup.IDENTITY, null, ShipPropellantData.EMPTY);
    }

    @Nullable
    static AssembledShipEntity spawn(ServerLevel level, ItemStack blueprint, Vec3 origin, OctahedralGroup rotation,
            @Nullable UUID owner) {
        return spawn(level, blueprint, origin, rotation, owner, null);
    }

    @Nullable
    static AssembledShipEntity spawn(ServerLevel level, ItemStack blueprint, Vec3 origin, OctahedralGroup rotation,
            @Nullable UUID owner, @Nullable ShipPropellantData propellant) {
        var ship = new AssembledShipEntity(BlockSpaceProgram.ASSEMBLED_SHIP.get(), level);
        ship.owner = owner;
        ship.setBlueprint(blueprint);
        var design = ship.design();
        if (design == null) return null;
        ship.savedPropellant = propellant == null ? ShipPropellantData.launch(design) : propellant;
        if (!ModList.get().isLoaded("sable")) ship.syncStaticPropellant(design);
        ship.entityData.set(LAUNCH_ROTATION, (byte) rotation.ordinal());
        ship.setPos(origin);
        ship.triedFlight = true;
        if ((ModList.get().isLoaded("sable") && !ship.startFlight(level)) || !level.addFreshEntity(ship)) {
            ship.discard();
            return null;
        }
        return ship;
    }

    public OctahedralGroup launchRotation() {
        return PartPose.rotationById(entityData.get(LAUNCH_ROTATION));
    }

    public static void registerFlight() {
        NeoForge.EVENT_BUS.addListener(AssembledShipEntity::onPlayerTick);
        if (ModList.get().isLoaded("sable")) {
            SableShipFlight.register();
        }
        GroundPowerPortBlockEntity.register();
        PadFueling.register();
        NeoForge.EVENT_BUS.addListener(PlanetFlightProperties::register);
        PlanetEntityGravity.register();
    }

    private boolean startFlight(ServerLevel level) {
        ShipDesign design = design();
        if (design == null) {
            return false;
        }
        try {
            bindFlight(bodyId == null ? SableShipFlight.launch(this, level, design, savedPropellant)
                    : SableShipFlight.restore(this, level, design, bodyId, savedPropellant, activeStage()));
            return true;
        } catch (RuntimeException error) {
            LOGGER.warn("Could not initialize ship flight for {}", getUUID(), error);
            return false;
        }
    }

    @Nullable
    public SableShipFlight activeFlight() {
        return flight != null && flight.isActive() ? flight : null;
    }

    /** Center in dimension coordinates, including for ships whose entity sits in a Sable plot. */
    public Vec3 dimensionCenter() {
        var active = activeFlight();
        return WorldWrapping.in(level()).fold(active == null ? position() : active.motion().center());
    }

    @Nullable
    public ShipFlightControl flightControl() {
        var active = activeFlight();
        return active != null && !active.isDebris() ? active : null;
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public ShipMilestoneProgress milestones() {
        return milestones;
    }

    void rememberLaunchPad(@Nullable BlockPos pad) {
        launchPad = pad == null ? null : GlobalPos.of(level().dimension(), pad.immutable());
        if (pad == null && !docking.stages().isEmpty()) setDockingState(docking.withoutLaunchPads());
    }

    void inheritLaunchPad(AssembledShipEntity parent, int node) {
        var original = parent.dockingState().originalShip(node);
        launchPad = original.isPresent() ? original.get().launchPad().orElse(null) : parent.launchPad;
    }

    @Nullable BlockPos launchPad() {
        return launchPad != null && level().dimension().equals(launchPad.dimension()) ? launchPad.pos() : null;
    }

    void inheritOwner(AssembledShipEntity primary) {
        owner = primary.owner;
    }

    ShipDockingState.Identity dockingIdentity() {
        return new ShipDockingState.Identity(getUUID(), Optional.ofNullable(owner), Optional.ofNullable(getCustomName()),
                Optional.ofNullable(launchPad));
    }

    void restoreDockingIdentity(ShipDockingState.Identity identity) {
        setUUID(identity.id());
        owner = identity.owner().orElse(null);
        launchPad = identity.launchPad().orElse(null);
        setCustomName(identity.name().orElse(null));
    }

    public boolean mayRename(ServerPlayer player) {
        return isAlive() && !isBenchmark() && design() != null && ShipRemoval.canManage(player, owner);
    }

    ShipDockingState dockingState() {
        return docking;
    }

    void setDockingState(ShipDockingState docking) {
        this.docking = docking;
        var status = entityData.get(DAMAGED_PARTS).copy();
        if (docking.released().isEmpty()) {
            status.remove(RELEASED_PORTS);
        } else {
            status.putIntArray(RELEASED_PORTS, docking.released().stream()
                    .flatMapToInt(port -> IntStream.of(port.node(), port.marker())).toArray());
        }
        entityData.set(DAMAGED_PARTS, status);
        if (docking.equals(ShipDockingState.EMPTY)) {
            getPersistentData().remove(DOCKING);
        } else {
            var ops = registryAccess().createSerializationContext(NbtOps.INSTANCE);
            getPersistentData().put(DOCKING, ShipDockingState.Serialization.CODEC.encodeStart(ops, docking).getOrThrow());
        }
    }

    static ShipDockingState readSavedDockingState(HolderLookup.Provider registries, CompoundTag shipData,
            @Nullable ShipDesign.SourceNodes source) {
        var saved = shipData.getCompound("NeoForgeData").get(DOCKING);
        if (saved == null) {
            return ShipDockingState.EMPTY;
        }
        return ShipDockingState.Serialization.decode(saved, registries, source,
                error -> LOGGER.warn("Ignoring invalid docking state in orbit: {}", error));
    }

    @Nullable
    static ShipDockingState readEntityDockingState(HolderLookup.Provider registries, CompoundTag persistentData,
            @Nullable ShipDesign.SourceNodes source, UUID shipId) {
        var saved = persistentData.get(DOCKING);
        if (saved == null) {
            return null;
        }
        return ShipDockingState.Serialization.decode(saved, registries, source, error -> {
            LOGGER.warn("Ignoring invalid docking state for ship {}: {}", shipId, error);
            persistentData.remove(DOCKING);
        });
    }

    public List<ShipDocking.Port> dockingPorts() {
        var design = design();
        var status = entityData.get(DAMAGED_PARTS);
        if (design != portDesign || status != portStatus) {
            portDesign = design;
            portStatus = status;
            var released = new HashSet<ShipDocking.PortKey>();
            int[] keys = status.getIntArray(RELEASED_PORTS);
            for (int index = 0; index + 1 < keys.length; index += 2) {
                released.add(new ShipDocking.PortKey(keys[index], keys[index + 1]));
            }
            openPorts = design == null ? List.of() : List.copyOf(ShipDocking.openPorts(design, damagedParts(), released));
        }
        return openPorts;
    }

    public double dockingMass() {
        return entityData.get(FLIGHT_EFFECTS).getDouble(DOCKING_MASS);
    }

    public boolean hasDockingPilot() {
        return getFirstPassenger() instanceof Player pilot && pilot.isAlive() && !pilot.isSpectator();
    }

    ShipFlightControls flightControls() {
        return flightControls;
    }

    static List<AssembledShipEntity> ownedFlights(ServerLevel level, UUID owner) {
        return ModList.get().isLoaded("sable") ? SableShipFlight.ownedShips(level, owner) : List.of();
    }

    @Nullable
    public static AssembledShipEntity findOwnedFlight(MinecraftServer server, UUID id, UUID owner) {
        for (var level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof AssembledShipEntity ship && owner.equals(ship.owner())
                    && ship.flightControl() != null) {
                return ship;
            }
        }
        return null;
    }

    public CompoundTag orbitSnapshot() {
        var tag = new CompoundTag();
        // Players keep their own data and cross dimensions as the same server-side entity.
        if (!saveAsPassenger(tag) || snapshotSize(tag) != getSelfAndPassengers()
                .filter(member -> !(member instanceof Player)).count()) {
            throw new IllegalArgumentException("The ship and all of its passengers must be serializable");
        }
        return tag;
    }

    @Nullable
    static AssembledShipEntity restoreHandoff(ServerLevel level, AssembledShipEntity source,
            SableShipFlight.Motion motion, boolean reentry, BuildMode buildMode) {
        var flight = source.activeFlight();
        var queued = SableShipBuilds.find(level, source.getUUID());
        if (queued != null) return resume(level, queued, flight, motion, reentry, null);
        // Both levels share registries. Transfer the blueprint separately from the entity tag.
        var blueprint = source.entityData.get(BLUEPRINT).copy();
        CompoundTag tag;
        source.transferringBlueprint = true;
        try {
            tag = source.orbitSnapshot();
        } finally {
            source.transferringBlueprint = false;
        }
        var ship = BlockSpaceProgram.ASSEMBLED_SHIP.get().create(level);
        if (ship == null) {
            return null;
        }
        ship.setBlueprint(blueprint);
        ship.transferringBlueprint = true;
        try {
            ship.load(tag);
        } finally {
            ship.transferringBlueprint = false;
        }
        var passengers = tag.getList("Passengers", Tag.TAG_COMPOUND);
        for (int index = 0; index < passengers.size(); index++) {
            var passenger = EntityType.loadEntityRecursive(passengers.getCompound(index), level, loaded -> loaded);
            if (passenger != null) {
                passenger.startRiding(ship, true);
            }
        }
        return restoreFlight(level, source.getUUID(), tag, ship, motion, reentry,
                buildMode == BuildMode.BATCHED ? flight : null,
                () -> source.activeFlight() == flight, flight::releaseHold);
    }

    @Nullable
    public static AssembledShipEntity restoreFromOrbit(ServerLevel level, UUID id, CompoundTag tag,
            SableShipFlight.Motion motion, boolean reentry) {
        return restoreFromOrbit(level, id, tag, motion, reentry, null, () -> true);
    }

    @Nullable
    public static AssembledShipEntity restoreFromOrbit(ServerLevel level, UUID id, CompoundTag tag,
            SableShipFlight.Motion motion, boolean reentry, @Nullable Object source, BooleanSupplier valid) {
        return restoreFromOrbit(level, id, () -> tag, motion, reentry, source, valid);
    }

    @Nullable
    public static AssembledShipEntity restoreFromOrbit(ServerLevel level, UUID id, Supplier<CompoundTag> snapshot,
            SableShipFlight.Motion motion, boolean reentry, @Nullable Object source, BooleanSupplier valid) {
        var queued = SableShipBuilds.find(level, id);
        if (queued != null) {
            if (!queued.ready()) return null;
            // The region already propagated the orbit to now. Only the inertial spin is stored at entry.
            var advanced = motion.advance(queued.seconds());
            var now = reentry ? advanced : new SableShipFlight.Motion(motion.center(), motion.velocity(),
                    advanced.orientation(), motion.angularVelocity());
            return resume(level, queued, source, now, reentry, snapshot);
        }
        var tag = snapshot.get();
        var entity = EntityType.loadEntityRecursive(tag, level, loaded -> loaded);
        return entity instanceof AssembledShipEntity ship
                ? restoreFlight(level, id, tag, ship, motion, reentry, source, valid, () -> {}) : null;
    }

    @Nullable
    private static AssembledShipEntity resume(ServerLevel level, SableShipBuilds.Job queued, Object source,
            SableShipFlight.Motion motion, boolean reentry, @Nullable Supplier<CompoundTag> snapshot) {
        if (queued.source != source || queued.ship.level() != level || !queued.ready()) return null;
        try {
            if (snapshot != null) queued.ship.refreshOrbit(queued, snapshot.get());
            return publishFlight(level, queued.ship, motion, reentry, queued);
        } finally {
            queued.cancel();
        }
    }

    private void refreshOrbit(SableShipBuilds.Job queued, CompoundTag current) {
        queued.refreshPropellant(ShipPropellantData.read(current, savedSourceNodes));
        milestones = ShipMilestoneProgress.read(current);
        try {
            setCustomName(current.contains("CustomName")
                    ? Component.Serializer.fromJson(current.getString("CustomName"), registryAccess()) : null);
        } catch (JsonParseException error) {
            LOGGER.warn("Ignoring invalid name on orbital ship {}", getUUID(), error);
        }
    }

    @Nullable
    private static AssembledShipEntity restoreFlight(ServerLevel level, UUID id, CompoundTag tag, AssembledShipEntity ship,
            SableShipFlight.Motion motion, boolean reentry, @Nullable Object source, BooleanSupplier valid, Runnable aborted) {
        if (!id.equals(ship.getUUID()) || ship.bodyId == null) return null;
        ShipDesign design = ship.design();
        if (design == null || ship.getSelfAndPassengers().count() != snapshotSize(tag)) return null;
        // In-session handoffs keep the target. An ordinary entity load always starts folded.
        ship.setGridFinsDeployed(readGridFinsDeployed(tag));
        if (source != null && ShipServerConfig.incrementalBuild(design)) {
            SableShipBuilds.submit(ship, source, design, ship.damagedParts(),
                    aero -> SableShipFlight.savedState(ship, design, ship.savedPropellant, ship.activeStage(), aero), null,
                    ship.savedJoints(), valid, null, aborted);
            return null;
        }
        return publishFlight(level, ship, motion, reentry, null);
    }

    @Nullable
    private static AssembledShipEntity publishFlight(ServerLevel level, AssembledShipEntity ship,
            SableShipFlight.Motion motion, boolean reentry, @Nullable SableShipBuilds.Job queued) {
        var members = ship.getSelfAndPassengers().toList();
        if (members.stream().anyMatch(member -> level.getEntity(member.getUUID()) != null)) return null;
        boolean restored = false;
        try {
            ship.bindFlight(SableShipFlight.rebuild(ship, level, ship.design(), ship.savedPropellant, motion, queued));
            ship.flight.setMotion(motion);
            AABB bounds = ship.flight.worldBounds();
            if (!level.getWorldBorder().isWithinBounds(bounds) || (reentry && bounds.minY < level.getMaxBuildHeight())) {
                return null;
            }
            ship.setPos(ship.flight.plotPosition());
            for (Entity member : members) {
                if (member.isPassenger()) {
                    member.getVehicle().positionRider(member);
                }
                if (!level.addFreshEntity(member)) {
                    return null;
                }
            }
            restored = true;
            return ship;
        } finally {
            if (!restored) {
                members.reversed().forEach(Entity::discard);
                if (ship.flight != null) {
                    ship.flight.removeBodyNow();
                }
            }
        }
    }

    private static int snapshotSize(CompoundTag tag) {
        int size = 1;
        var passengers = tag.getList("Passengers", Tag.TAG_COMPOUND);
        for (int index = 0; index < passengers.size(); index++) {
            size += snapshotSize(passengers.getCompound(index));
        }
        return size;
    }

    void useFlightFragment(ShipDesign design, SableShipFlight flight) {
        setFlightDesign(design);
        setPos(flight.plotPosition());
        bindFlight(flight);
    }

    void bindFlight(SableShipFlight flight) {
        this.flight = flight;
        triedFlight = true;
        bodyId = flight.bodyId();
        entityData.set(JOINT_PLOTS, flight.jointPlotIds());
        savedJoints = new CompoundTag();
        savedPropellant = ShipPropellantData.EMPTY;
        savedSourceNodes = null;
        if (!flight.isDebris()) {
            debrisSince = -1;
        } else if (debrisSince < 0) {
            debrisSince = level().getGameTime();
        }
        entityData.set(FLYING, true);
        entityData.set(SEAT, flight.seat().toVector3f());
        setDamagedParts(flight.damagedParts());
        flight.syncStatus(true);
    }

    CompoundTag savedJoints() {
        return savedJoints;
    }

    void bindRestoredFlight(SableShipFlight restored) {
        var joints = savedJoints;
        var propellant = savedPropellant;
        try {
            bindFlight(restored);
            restored.attach();
        } catch (RuntimeException error) {
            // Keep the original snapshot serializable for the next load. Detach only the
            // runtime registration, leaving ownership of the saved plots with this entity.
            flight = null;
            savedJoints = joints;
            savedPropellant = propellant;
            restored.detach();
            throw error;
        }
    }

    public int rigidSegment(int node) {
        if (node < 0 || entityData.get(JOINT_PLOTS).isEmpty()) return 0;
        if (rigidSegments == null) {
            var layout = design();
            if (layout == null) return 0;
            rigidSegments = ShipJoints.segmentIndices(layout);
        }
        return node < rigidSegments.length ? rigidSegments[node] : 0;
    }

    @Nullable
    public UUID jointPlotId(int segment) {
        var plots = entityData.get(JOINT_PLOTS);
        var key = Integer.toString(segment);
        return plots.hasUUID(key) ? plots.getUUID(key) : null;
    }

    public int jointOriginY(int segment, int fallback) {
        var plots = entityData.get(JOINT_PLOTS);
        var name = "OriginY" + segment;
        return plots.contains(name) ? plots.getInt(name) : fallback;
    }

    public boolean isFlyingShip() {
        return entityData.get(FLYING);
    }

    public boolean isInsideCabin(Vec3 plotPosition) {
        var layout = design();
        if (!isFlyingShip() || layout == null || !layout.hasHull()) {
            return false;
        }
        var bounds = HullDismount.blockBounds(layout.bounds().move(position()));
        return HullDismount.isCabinAir(bounds, BlockPos.containing(plotPosition),
                pos -> !level().getBlockState(pos).isAir());
    }

    public int throttle() {
        return entityData.get(THROTTLE);
    }

    public float fuel() {
        return entityData.get(FUEL);
    }

    public double electric() {
        return Double.longBitsToDouble(entityData.get(ELECTRIC));
    }

    public @Nullable LandingReport landingReport() {
        return LandingReport.decode(entityData.get(LANDING_REPORT));
    }

    void setLandingReport(@Nullable LandingReport report) {
        if (report != null || !entityData.get(LANDING_REPORT).isEmpty()) {
            entityData.set(LANDING_REPORT, report == null ? new CompoundTag() : report.encode());
        }
    }

    public double netPower() {
        return entityData.get(FLIGHT_EFFECTS).getDouble(NET_POWER);
    }

    void setNetPower(double watts) {
        if (watts != netPower()) {
            var effects = entityData.get(FLIGHT_EFFECTS).copy();
            effects.putDouble(NET_POWER, watts);
            entityData.set(FLIGHT_EFFECTS, effects);
        }
    }

    public ShipFlightControl.Propellant propellant() {
        return flight == null ? new ShipFlightControl.Propellant(fuel(), electric()) : flight.propellant();
    }

    public int activeStage() {
        return entityData.get(ACTIVE_STAGE);
    }

    static int readFlightStage(CompoundTag shipData) {
        return shipData.contains("FlightStage") ? shipData.getInt("FlightStage") : NO_SAVED_STAGE;
    }

    /** Returns the synced stage-based ignition bits in design node order. */
    public BitSet ignitedNodes() {
        return BitSet.valueOf(entityData.get(IGNITED_NODES).getByteArray(IGNITION));
    }

    void setIgnitedNodes(BitSet ignited) {
        var status = new CompoundTag();
        if (!ignited.isEmpty()) {
            status.putByteArray(IGNITION, ignited.toByteArray());
        }
        entityData.set(IGNITED_NODES, status);
    }

    public ShipEngineSettings engineSettings() {
        var tag = entityData.get(ENGINE_SETTINGS);
        if (tag != engineSettingsTag) {
            engineSettings = ShipEngineSettings.read(tag, null);
            engineSettingsTag = tag;
        }
        return engineSettings;
    }

    void setEngineSettings(ShipEngineSettings settings) {
        if (settings != engineSettings()) {
            var tag = new CompoundTag();
            settings.write(tag);
            entityData.set(ENGINE_SETTINGS, tag);
            engineSettingsTag = entityData.get(ENGINE_SETTINGS);
            engineSettings = settings;
        }
    }

    public boolean isDebris() {
        ShipDesign design = design();
        return design != null && !design.hasCommandNode();
    }

    long debrisSince() {
        return debrisSince;
    }

    public static long readDebrisSince(CompoundTag tag) {
        return tag.contains(SAVED_DEBRIS_SINCE_TAG, Tag.TAG_LONG) ? tag.getLong(SAVED_DEBRIS_SINCE_TAG) : -1;
    }

    public int damagedPartCount() {
        return damagedParts().cardinality();
    }

    /** Returns a snapshot of the synced damage bits in design node order. */
    public BitSet damagedParts() {
        return BitSet.valueOf(entityData.get(DAMAGED_PARTS).getLongArray(DAMAGE));
    }

    void setDamagedParts(BitSet damage) {
        var tag = entityData.get(DAMAGED_PARTS).copy();
        if (damage.isEmpty()) {
            tag.remove(DAMAGE);
        } else {
            tag.putLongArray(DAMAGE, damage.toLongArray());
        }
        entityData.set(DAMAGED_PARTS, tag);
    }

    static BitSet readDamagedParts(CompoundTag tag) {
        return readNodeBits(tag, DAMAGE);
    }

    static BitSet readRetractedLandingLegs(CompoundTag tag, @Nullable ShipDesign.SourceNodes source) {
        var retracted = readNodeBits(tag, RETRACTED_LEGS);
        return source == null ? retracted : source.remap(retracted);
    }

    private static BitSet readNodeBits(CompoundTag tag, String name) {
        Tag saved = tag.get(name);
        if (saved instanceof LongArrayTag array && array.size() <= ShipDesign.MAX_NODE_WORDS) {
            var parts = BitSet.valueOf(array.getAsLongArray());
            if (parts.length() <= ShipDesign.MAX_MERGED_NODES) {
                return parts;
            }
        }
        if (saved != null) {
            LOGGER.warn("Ignoring invalid {} in saved ship data (tag type {})", name, saved.getType().getName());
        }
        return new BitSet();
    }

    public BitSet retractedLandingLegs() {
        return BitSet.valueOf(entityData.get(FLIGHT_EFFECTS).getLongArray(RETRACTED_LEGS));
    }

    public boolean gridFinsDeployed() {
        return entityData.get(FLIGHT_EFFECTS).getBoolean(SAVED_GRID_FINS_TAG);
    }

    public static boolean readGridFinsDeployed(CompoundTag tag) {
        return tag.contains(SAVED_GRID_FINS_TAG, Tag.TAG_BYTE) && tag.getByte(SAVED_GRID_FINS_TAG) == 1;
    }

    void setGridFinsDeployed(boolean deployed) {
        if (deployed != gridFinsDeployed()) {
            var effects = entityData.get(FLIGHT_EFFECTS).copy();
            effects.putBoolean(SAVED_GRID_FINS_TAG, deployed);
            entityData.set(FLIGHT_EFFECTS, effects);
        }
    }

    public BitSet deployedSolarPanels() {
        return BitSet.valueOf(entityData.get(FLIGHT_EFFECTS).getLongArray(DEPLOYED_SOLAR_PANELS));
    }

    public BitSet brokenSolarPanels() {
        return BitSet.valueOf(entityData.get(FLIGHT_EFFECTS).getLongArray(BROKEN_SOLAR_PANELS));
    }

    static BitSet readDeployedSolarPanels(CompoundTag tag, @Nullable ShipDesign.SourceNodes source) {
        var deployed = readNodeBits(tag, DEPLOYED_SOLAR_PANELS);
        return source == null ? deployed : source.remap(deployed);
    }

    static BitSet readBrokenSolarPanels(CompoundTag tag, ShipDesign design) {
        Tag saved = tag.get(BROKEN_SOLAR_PANELS);
        int count = design.nodes().stream().mapToInt(node -> node.solarPanels().size()).sum();
        // Discarded corrupt shell nodes have no panels, so their removal leaves these indices unchanged.
        if (saved instanceof LongArrayTag array && array.size() <= Math.ceilDiv(count, Long.SIZE)) {
            return BitSet.valueOf(array.getAsLongArray()).get(0, count);
        }
        if (saved != null) {
            LOGGER.warn("Ignoring invalid solar panel breakage in saved ship data");
        }
        return new BitSet();
    }

    void setSolarPanels(BitSet deployed, BitSet broken) {
        var current = entityData.get(FLIGHT_EFFECTS);
        long[] targets = deployed.toLongArray();
        long[] damage = broken.toLongArray();
        if (!Arrays.equals(current.getLongArray(DEPLOYED_SOLAR_PANELS), targets)
                || !Arrays.equals(current.getLongArray(BROKEN_SOLAR_PANELS), damage)) {
            var next = current.copy();
            next.putLongArray(DEPLOYED_SOLAR_PANELS, targets);
            next.putLongArray(BROKEN_SOLAR_PANELS, damage);
            entityData.set(FLIGHT_EFFECTS, next);
        }
    }

    void setRetractedLandingLegs(BitSet retracted) {
        var current = entityData.get(FLIGHT_EFFECTS);
        long[] bits = retracted.toLongArray();
        if (!Arrays.equals(current.getLongArray(RETRACTED_LEGS), bits)) {
            var tag = current.copy();
            tag.putLongArray(RETRACTED_LEGS, bits);
            entityData.set(FLIGHT_EFFECTS, tag);
        }
    }

    public byte[] parachuteStates() {
        return entityData.get(FLIGHT_EFFECTS).getByteArray("states");
    }

    void setParachuteStates(byte[] states) {
        if (!Arrays.equals(parachuteStates(), states)) {
            var tag = entityData.get(FLIGHT_EFFECTS).copy();
            tag.putByteArray("states", states);
            entityData.set(FLIGHT_EFFECTS, tag);
        }
    }

    public BitSet firingEngines() {
        return enginesOn() ? BitSet.valueOf(entityData.get(FLIGHT_EFFECTS).getByteArray(FIRING_ENGINES)) : new BitSet();
    }

    /** Quantized openings by nozzle index. Missing entries are closed. */
    public byte[] rcsOpenings() {
        return entityData.get(FLIGHT_EFFECTS).getByteArray(RCS_OPENINGS);
    }

    public float relativeAirDensity() {
        return entityData.get(FLIGHT_EFFECTS).getFloat(AIR_DENSITY);
    }

    /** Dynamic pressure in pascals. Older servers omit this key. */
    public float dynamicPressure() {
        return entityData.get(FLIGHT_EFFECTS).getFloat(DYNAMIC_PRESSURE);
    }

    void setPropulsionEffects(BitSet firing, double[] openings, float density, float dynamicPressure, boolean sample) {
        var current = entityData.get(FLIGHT_EFFECTS);
        byte[] engines = firing.toByteArray();
        boolean enginesChanged = !Arrays.equals(current.getByteArray(FIRING_ENGINES), engines);
        if (!sample && !enginesChanged) {
            return;
        }
        int count = openings.length;
        while (count > 0 && quantizeOpening(openings[count - 1]) == 0) {
            count--;
        }
        var rcs = new byte[count];
        for (int index = 0; index < count; index++) {
            rcs[index] = quantizeOpening(openings[index]);
        }
        if (enginesChanged || !Arrays.equals(current.getByteArray(RCS_OPENINGS), rcs)
                || current.getFloat(AIR_DENSITY) != density || current.getFloat(DYNAMIC_PRESSURE) != dynamicPressure) {
            var tag = current.copy();
            tag.putByteArray(FIRING_ENGINES, engines);
            tag.putByteArray(RCS_OPENINGS, rcs);
            tag.putFloat(AIR_DENSITY, density);
            tag.putFloat(DYNAMIC_PRESSURE, dynamicPressure);
            entityData.set(FLIGHT_EFFECTS, tag);
        }
    }

    private static byte quantizeOpening(double opening) {
        return (byte) Math.round(opening * RCS_MAX_OPENING);
    }

    public float reentryHeatRatio() {
        return entityData.get(FLIGHT_EFFECTS).getFloat("heat");
    }

    public Vector3f reentryWindward() {
        var tag = entityData.get(FLIGHT_EFFECTS);
        return new Vector3f(tag.getFloat("wind_x"), tag.getFloat("wind_y"), tag.getFloat("wind_z"));
    }

    void setReentryStatus(float ratio, Vector3fc windward) {
        var current = entityData.get(FLIGHT_EFFECTS);
        if (current.getFloat("heat") != ratio || current.getFloat("wind_x") != windward.x()
                || current.getFloat("wind_y") != windward.y() || current.getFloat("wind_z") != windward.z()) {
            var tag = current.copy();
            tag.putFloat("heat", ratio);
            tag.putFloat("wind_x", windward.x());
            tag.putFloat("wind_y", windward.y());
            tag.putFloat("wind_z", windward.z());
            entityData.set(FLIGHT_EFFECTS, tag);
        }
    }

    public ShipFlightControl.AttitudeMode attitudeMode() {
        var tag = entityData.get(FLIGHT_EFFECTS);
        int mode = tag.contains(TARGET_ATTITUDE) ? tag.getInt(TARGET_ATTITUDE)
                : tag.contains(ORBITAL_ATTITUDE) ? tag.getInt(ORBITAL_ATTITUDE) : entityData.get(ATTITUDE_MODE);
        return ShipFlightControl.AttitudeMode.fromSyncId(mode);
    }

    @Nullable
    public ShipDocking.PortPair aligningPorts(UUID target) {
        var status = entityData.get(FLIGHT_EFFECTS);
        return status.hasUUID(ALIGNMENT_TARGET) && status.getUUID(ALIGNMENT_TARGET).equals(target)
                ? readPorts(status, ACTIVE_DOCKING_PORTS) : null;
    }

    @Nullable
    private static ShipDocking.PortPair readPorts(CompoundTag status, String field) {
        int[] keys = status.getIntArray(field);
        return keys.length == 4 ? new ShipDocking.PortPair(new ShipDocking.PortKey(keys[0], keys[1]),
                new ShipDocking.PortKey(keys[2], keys[3])) : null;
    }

    private static void writePorts(CompoundTag status, String field, ShipDocking.PortPair pair) {
        status.putIntArray(field, new int[] {pair.own().node(), pair.own().marker(), pair.target().node(), pair.target().marker()});
    }

    public boolean isSoftCapturing() {
        return entityData.get(FLIGHT_EFFECTS).hasUUID(SOFT_CAPTURE_TARGET);
    }

    @Nullable
    public ShipDocking.PortPair softCapturePorts(UUID target) {
        var status = entityData.get(FLIGHT_EFFECTS);
        return status.hasUUID(SOFT_CAPTURE_TARGET) && status.getUUID(SOFT_CAPTURE_TARGET).equals(target)
                ? readPorts(status, SOFT_CAPTURE_PORTS) : null;
    }

    void setSoftCapture(@Nullable UUID target, @Nullable ShipDocking.PortPair pair) {
        var status = entityData.get(FLIGHT_EFFECTS).copy();
        if (target == null || pair == null) {
            status.remove(SOFT_CAPTURE_TARGET);
            status.remove(SOFT_CAPTURE_PORTS);
        } else {
            status.putUUID(SOFT_CAPTURE_TARGET, target);
            writePorts(status, SOFT_CAPTURE_PORTS, pair);
        }
        entityData.set(FLIGHT_EFFECTS, status);
    }

    void setDockingFlightStatus(ShipFlightControl.AttitudeMode mode, @Nullable UUID target,
            @Nullable ShipDocking.PortPair pair, double mass) {
        var status = entityData.get(FLIGHT_EFFECTS);
        var alignmentTarget = status.hasUUID(ALIGNMENT_TARGET) ? status.getUUID(ALIGNMENT_TARGET) : null;
        if (mode.needsTarget() != status.contains(TARGET_ATTITUDE)
                || mode.needsTarget() && status.getInt(TARGET_ATTITUDE) != mode.syncId()
                || !Objects.equals(pair == null ? null : target, alignmentTarget)
                || !Objects.equals(pair, readPorts(status, ACTIVE_DOCKING_PORTS)) || status.getDouble(DOCKING_MASS) != mass) {
            var next = status.copy();
            next.putDouble(DOCKING_MASS, mass);
            if (mode.needsTarget()) {
                next.putInt(TARGET_ATTITUDE, mode.syncId());
            } else {
                next.remove(TARGET_ATTITUDE);
            }
            if (pair == null) {
                next.remove(ACTIVE_DOCKING_PORTS);
                next.remove(ALIGNMENT_TARGET);
            } else {
                writePorts(next, ACTIVE_DOCKING_PORTS, pair);
                next.putUUID(ALIGNMENT_TARGET, target);
            }
            entityData.set(FLIGHT_EFFECTS, next);
        }
    }

    public ShipFlightControl.ThrottleMode throttleMode() {
        if (entityData.get(FLIGHT_EFFECTS).getBoolean(MANEUVER_THROTTLE)) {
            return ShipFlightControl.ThrottleMode.MANEUVER;
        }
        return ShipFlightControl.ThrottleMode.values()[entityData.get(THROTTLE_MODE)];
    }

    public boolean rcsEnabled() {
        return entityData.get(RCS_ENABLED);
    }

    public boolean enginesOn() {
        return entityData.get(ENGINES_ON);
    }

    private void syncStaticPropellant(ShipDesign design) {
        savedPropellant = savedPropellant.normalized(design);
        setPropellant(savedPropellant.fuel().stream().mapToDouble(tag -> ((DoubleTag) tag).getAsDouble()).sum(),
                savedPropellant.electric().stream().mapToDouble(tag -> ((DoubleTag) tag).getAsDouble()).sum());
    }

    double padFuel(int node) {
        return flight == null ? savedPropellant.fuel().getDouble(node) : flight.nodeFuel(node);
    }

    void acceptPadFuel(double[] amounts) {
        if (flight != null) {
            flight.acceptPadFuel(amounts);
        } else {
            savedPropellant = new ShipPropellantData(ShipPropellantData.encode(amounts), savedPropellant.electric());
            setPropellant(Arrays.stream(amounts).sum(), electric());
        }
    }

    public float fuelingRate() {
        return entityData.get(FLIGHT_EFFECTS).getFloat("PadRate");
    }

    public boolean onLaunchPad() {
        return entityData.get(FLIGHT_EFFECTS).contains("PadRate");
    }

    void setPadStatus(boolean onPad, float rate) {
        if (onLaunchPad() == onPad && (!onPad || fuelingRate() == rate)) return;
        var effects = entityData.get(FLIGHT_EFFECTS).copy();
        if (onPad) effects.putFloat("PadRate", rate);
        else effects.remove("PadRate");
        entityData.set(FLIGHT_EFFECTS, effects);
    }

    void setPropellant(double fuel, double electric) {
        entityData.set(FUEL, (float) fuel);
        entityData.set(ELECTRIC, Double.doubleToLongBits(electric));
    }

    void setFlightStatus(float fuel, double electric, int stage, boolean rcsEnabled, ShipFlightControl.AttitudeMode mode) {
        entityData.set(THROTTLE, (int) Math.round(100 * flightControls.throttle()));
        setPropellant(fuel, electric);
        entityData.set(ACTIVE_STAGE, stage);
        boolean normalOrRadial = mode.tracksNormalOrRadial();
        // Clients that only know the original modes read HOLD from the base field.
        var baseMode = mode.needsTarget() || normalOrRadial ? ShipFlightControl.AttitudeMode.HOLD : mode;
        entityData.set(ATTITUDE_MODE, baseMode.syncId());
        var throttleMode = flightControls.throttleMode();
        boolean maneuver = throttleMode == ShipFlightControl.ThrottleMode.MANEUVER;
        // The optional guidance channel can be absent on a client that knows the original throttle modes.
        entityData.set(THROTTLE_MODE, (maneuver ? ShipFlightControl.ThrottleMode.MANUAL : throttleMode).ordinal());
        var effects = entityData.get(FLIGHT_EFFECTS);
        int orbitalAttitude = normalOrRadial ? mode.syncId() : 0;
        if (effects.getBoolean(MANEUVER_THROTTLE) != maneuver || effects.getInt(ORBITAL_ATTITUDE) != orbitalAttitude) {
            var tag = effects.copy();
            if (maneuver) {
                tag.putBoolean(MANEUVER_THROTTLE, true);
            } else {
                tag.remove(MANEUVER_THROTTLE);
            }
            if (normalOrRadial) {
                tag.putInt(ORBITAL_ATTITUDE, orbitalAttitude);
            } else {
                tag.remove(ORBITAL_ATTITUDE);
            }
            entityData.set(FLIGHT_EFFECTS, tag);
        }
        entityData.set(RCS_ENABLED, rcsEnabled);
        entityData.set(ENGINES_ON, flightControls.enginesOn());
    }

    void acceptFlightInput(ServerPlayer pilot, int keys) {
        if (flight != null && canSelectFlightMode(pilot, flight)) {
            flight.updateInput(keys, level().getGameTime());
        }
    }

    void acceptFlightMode(ServerPlayer pilot, ShipFlightModeSelect selection) {
        if (flight != null && canSelectFlightMode(pilot, flight)) {
            flight.selectFlightMode(pilot, selection);
        }
    }

    boolean canSelectFlightMode(ServerPlayer pilot, SableShipFlight active) {
        return isPilot(pilot) && (!isProbePilot(pilot) || active.hasProbeControlPower());
    }

    void acceptManeuverGuidance(ServerPlayer pilot, @Nullable ManeuverThrottle.Guidance guidance) {
        if (flight != null && isPilot(pilot) && (!isProbePilot(pilot) || flight.hasProbeControlPower())) {
            flight.updateManeuverGuidance(pilot, guidance);
        }
    }

    void acceptRendezvousInput(ServerPlayer pilot, AssemblyNetworking.RendezvousInput input) {
        if (flight != null && isPilot(pilot)) {
            flight.updateRendezvousInput(input);
        }
    }

    @Override
    protected AABB makeBoundingBox() {
        ShipDesign design = design();
        if (design == null) {
            return super.makeBoundingBox();
        }
        // Flying hull blocks handle their own interactions. Part-mounted controls and static ships use entity targets.
        boolean flyingHull = isFlyingShip() && design.hasHull();
        var partControl = flyingHull ? partControlNode(design) : null;
        AABB bounds = !flyingHull ? design.bounds()
                : partControl == null ? new AABB(BlockPos.ZERO) : partControl.bounds();
        return (isFlyingShip() ? bounds : PartPose.rotateBounds(launchRotation(), bounds)).move(position());
    }

    @Nullable
    public AABB localRenderBounds() {
        return localRenderBounds;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        if (localRenderBounds == null) {
            return super.getBoundingBoxForCulling();
        }
        // Sable keeps flying entities in plot coordinates and applies the pose on the client.
        var bounds = isFlyingShip() ? localRenderBounds : PartPose.rotateBounds(launchRotation(), localRenderBounds);
        return bounds.move(position());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        if (localRenderBounds == null) {
            return super.shouldRenderAtSqrDistance(distance);
        }
        double range = localRenderBounds.getSize() * (64.0 * getViewScale());
        return distance < range * range;
    }

    @Nullable
    private static ShipDesign.Node partControlNode(ShipDesign design) {
        return design.nodes().stream().filter(node -> node.part() != null && ShipSeat.count(node) > 0).findFirst()
                .or(() -> design.nodes().stream().filter(node -> node.part() != null && node.isCommandNode()).findFirst())
                .orElse(null);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BLUEPRINT.equals(key)) {
            rigidSegments = null;
            var data = entityData.get(BLUEPRINT).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            seats = data.getCompound(SEATS);
            editVersions = data.getLongArray(EDIT_VERSIONS);
            var design = design();
            localRenderBounds = design == null ? null : design.bounds();
            reapplyPosition();
            if (level().isClientSide) {
                getPassengers().forEach(passenger -> updateSeatBodyYaw(passenger, true));
            }
        } else if (LAUNCH_ROTATION.equals(key)) {
            reapplyPosition();
        } else if (FLYING.equals(key)) {
            blocksBuilding = !isFlyingShip();
            reapplyPosition();
        }
    }

    @Override
    public boolean canBeCollidedWith() {
        return isAlive() && !isFlyingShip() && design() != null;
    }

    @Override
    public boolean isPickable() {
        var design = design();
        return isAlive() && design != null && (!isFlyingShip() || !design.hasHull() || partControlNode(design) != null);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        return interact(player, hand, null);
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 location, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!isBenchmark() && stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())
                && ShipWrenchSettings.get(stack).mode() == ShipWrenchSettings.Mode.CARRY) {
            return useCarryWrench(player, hand, location);
        }
        return super.interactAt(player, location, hand);
    }

    private InteractionResult useCarryWrench(Player player, InteractionHand hand, Vec3 local) {
        if (player instanceof ServerPlayer operator) {
            if (flight == null) {
                var key = ModList.get().isLoaded("sable") ? "carry_dimension" : "requires_sable";
                operator.displayClientMessage(Component.translatable("wrench.blockspaceprogram." + key), true);
            } else {
                flight.useCarryWrench(operator, hand, local);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private Component tryRefuel(ServerPlayer player) {
        if (!player.isCreative()) {
            return Component.translatable("wrench.blockspaceprogram.refuel_disabled");
        }
        if (!ModList.get().isLoaded("sable")) {
            return Component.translatable("wrench.blockspaceprogram.requires_sable");
        }
        return flight == null ? Component.translatable("wrench.blockspaceprogram.refuel_unavailable") : flight.refuel(player);
    }

    InteractionResult interact(Player player, InteractionHand hand, @Nullable BlockHitResult hullHit) {
        if (isBenchmark()) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND) {
            stack = player.getOffhandItem();
        }
        ShipDesign design = design();
        if (stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            if (player.getItemInHand(hand).isEmpty()) {
                return InteractionResult.PASS;
            }
            var mode = ShipWrenchSettings.get(stack).mode();
            if (mode == ShipWrenchSettings.Mode.CARRY && hullHit != null) {
                return useCarryWrench(player, hand, hullHit.getLocation().subtract(position()));
            }
            if (mode == ShipWrenchSettings.Mode.DELETE) {
                if (player instanceof ServerPlayer operator) {
                    var result = ShipRemoval.removeEntity(this, operator, ShipRemoveEvent.Source.WRENCH);
                    operator.displayClientMessage(result.message(), true);
                }
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            if (mode == ShipWrenchSettings.Mode.REFUEL) {
                if (player instanceof ServerPlayer operator) {
                    operator.displayClientMessage(tryRefuel(operator), true);
                }
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            if (mode == ShipWrenchSettings.Mode.DISASSEMBLE && player instanceof ServerPlayer operator
                    && !ModList.get().isLoaded("sable")) {
                operator.displayClientMessage(Component.translatable("wrench.blockspaceprogram.requires_sable"), true);
            }
            if (mode == ShipWrenchSettings.Mode.DISASSEMBLE
                    && isFlyingShip() && design != null && (hullHit != null || partControlNode(design) != null)) {
                if (player instanceof ServerPlayer serverPlayer && flight != null) {
                    flight.disassemble(serverPlayer);
                }
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            return hullHit == null ? InteractionResult.sidedSuccess(level().isClientSide) : InteractionResult.PASS;
        }
        if (stack.is(BlockSpaceProgram.SHIP_BLUEPRINT.get()) && !stack.has(BlockSpaceProgram.SHIP_DESIGN)
                && player.getAbilities().mayBuild && !player.isSpectator() && design != null && design.isValid()) {
            if (player instanceof ServerPlayer serverPlayer) {
                var rejection = ShipFacilityLimits.checkHullBlocks(serverPlayer, design);
                if (rejection != null) {
                    player.displayClientMessage(rejection, true);
                    return InteractionResult.FAIL;
                }
                stack.set(BlockSpaceProgram.SHIP_DESIGN, design);
                player.getInventory().setChanged();
                player.displayClientMessage(Component.translatable("assembly.blockspaceprogram.saved"), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        boolean emptyHands = stack.isEmpty() && (hullHit == null || player.getMainHandItem().isEmpty());
        if (design != null && design.hasHull() && !isDebris() && emptyHands
                && player.isSecondaryUseActive() && !player.isSpectator()) {
            if (player instanceof ServerPlayer serverPlayer) {
                AssemblyMenu.openFlight(serverPlayer, this);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (hullHit != null) {
            return emptyHands && !player.isSecondaryUseActive() && player instanceof ServerPlayer serverPlayer && flight != null
                    ? flight.boardFromHull(serverPlayer, hullHit) : InteractionResult.PASS;
        }
        return boardSeat(player, availableSeat(player), false);
    }

    InteractionResult boardSeat(Player player, @Nullable ShipSeat seat, boolean fromHull) {
        if (!isFlyingShip() || player.isSpectator() || player.isSecondaryUseActive()
                || flight != null && flight.isWrenchCarried()
                || seat == null || !canPilotFrom(seat) || !seatFree(seat)) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (flight != null && player instanceof ServerPlayer pilot
                && (fromHull ? flight.mount(pilot, seat) : pilot.startRiding(this))) {
            player.displayClientMessage(Component.translatable("flight.blockspaceprogram.controls",
                    Component.keybind("key.blockspaceprogram.throttle_up"), Component.keybind("key.blockspaceprogram.throttle_down"),
                    Component.keybind("key.blockspaceprogram.cutoff"), Component.keybind("key.blockspaceprogram.toggle_engines"),
                    Component.keybind("key.jump")), true);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !isBenchmark() && isFlyingShip() && (flight == null || !flight.isWrenchCarried())
                && passenger instanceof Player player && availableSeat(player) != null;
    }

    boolean hasSeatedPlayers() {
        return getSelfAndPassengers().anyMatch(Player.class::isInstance) || flight != null && flight.hasSeatedHullPlayers();
    }

    void removeFromWrenchOrCommand() {
        if (flight != null) {
            flight.removeWithStandingPlayers();
        } else {
            if (bodyId != null && level() instanceof ServerLevel level && ModList.get().isLoaded("sable")) {
                SableShipJoints.discardSaved(level, getUUID(), bodyId, savedJoints);
            }
            discard();
        }
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction callback) {
        // The passenger list may arrive before the blueprint. Keep the local rider at the
        // server's boarding position until assigned, including explicit assignments to seat zero.
        if (level().isClientSide && isFlyingShip() && passenger instanceof Player player && player.isLocalPlayer()
                && !seats.contains(player.getStringUUID())) {
            return;
        }
        super.positionRider(passenger, callback);
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
        var design = design();
        var seat = assignedSeat(passenger);
        if (seat.id() != 0 && design != null && seat.existsIn(design)) {
            var point = ShipFlightState.seat(design, seat);
            if (rigidSegment(seat.node()) != 0 && ModList.get().isLoaded("sable")) {
                return SableShipJoints.attachment(this, seat.node(), point);
            }
            return point;
        }
        return new Vec3(entityData.get(SEAT));
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (player.getVehicle() instanceof AssembledShipEntity ship) {
            ship.updateSeatBodyYaw(player, false);
        }
    }

    @Nullable
    public Direction seatForward(Player player) {
        var design = design();
        if (design == null || !seats.contains(player.getStringUUID())) {
            return null;
        }
        var seat = assignedSeat(player);
        // Sable applies the ship pose to both the seat and the passenger model.
        return seat.existsIn(design) ? seat.forward(design) : null;
    }

    private void updateSeatBodyYaw(Entity passenger, boolean initialize) {
        if (!(passenger instanceof Player player)) {
            return;
        }
        var forward = seatForward(player);
        if (forward == null) {
            return;
        }
        player.setYBodyRot(SeatBodyYaw.resolve(forward.toYRot(), player.getYHeadRot()));
        if (initialize) {
            player.yBodyRotO = player.yBodyRot;
        }
    }

    ShipSeat assignedSeat(Entity passenger) {
        return ShipSeat.fromId(seats.getInt(passenger.getStringUUID()));
    }

    public boolean isProbePilot(Entity player) {
        return player.getVehicle() == this && assignedSeat(player).isVirtual();
    }

    public static boolean isAtProbeControls(Entity player) {
        return player.getVehicle() instanceof AssembledShipEntity ship && ship.isProbePilot(player);
    }

    public static boolean isInPhysicalSeat(Player player) {
        if (!(player.getVehicle() instanceof AssembledShipEntity ship) || !ship.seats.contains(player.getStringUUID())) {
            return false;
        }
        var seat = ship.assignedSeat(player);
        return !seat.isVirtual() && ship.canPilotFrom(seat);
    }

    public boolean hasPhysicalPilot() {
        return getPassengers().stream().anyMatch(passenger -> passenger instanceof Player && !isProbePilot(passenger));
    }

    @Nullable ShipSeat availableSeat(Player player) {
        var remembered = player.getPersistentData().getCompound(LAST_SEAT);
        var preferred = ShipSeat.fromId(remembered.getInt("pod"));
        if (remembered.hasUUID("ship") && remembered.getUUID("ship").equals(getUUID())
                && !preferred.isVirtual() && canPilotFrom(preferred) && seatFree(preferred)) {
            return preferred;
        }
        return closestAvailableSeat(null);
    }

    @Nullable ShipSeat closestAvailableSeat(@Nullable Vec3 click) {
        ShipDesign design = design();
        if (design == null) {
            return null;
        }
        var damage = damagedParts();
        ShipSeat closest = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (node.hull() != null && damage.get(index)) {
                continue;
            }
            for (int slot = 0; slot < ShipSeat.count(node); slot++) {
                var seat = new ShipSeat(index, slot);
                if (!seatFree(seat)) {
                    continue;
                }
                if (click == null) {
                    return seat;
                }
                double distance = ShipFlightState.seatCenter(design, seat).distanceToSqr(click);
                if (distance < closestDistance) {
                    closest = seat;
                    closestDistance = distance;
                }
            }
        }
        return closest;
    }

    public boolean isPilot(Player player) {
        return getFirstPassenger() == player && player.isAlive() && !player.isSpectator()
                && canPilotFrom(assignedSeat(player)) && (!isProbePilot(player) || !hasPhysicalPilot());
    }

    /** The selected node index, or -1 for the pilot's seat. */
    public int controlReference() {
        int node = entityData.get(CONTROL_REFERENCE);
        return node >= 0 && ShipControlReference.isCandidate(design(), damagedParts(), node)
                ? node : ShipControlReference.PILOT_SEAT;
    }

    boolean setControlReference(int node) {
        if (node != ShipControlReference.PILOT_SEAT && !ShipControlReference.isCandidate(design(), damagedParts(), node)) {
            return false;
        }
        // HOLD stores a target in ship axes. Changing the input axes leaves that target intact.
        entityData.set(CONTROL_REFERENCE, node);
        if (node != ShipControlReference.PILOT_SEAT) {
            controlReferenceNoticeAt = -1;
        }
        return true;
    }

    void clearInvalidControlReference() {
        if (entityData.get(CONTROL_REFERENCE) != ShipControlReference.PILOT_SEAT
                && controlReference() == ShipControlReference.PILOT_SEAT) {
            setControlReference(ShipControlReference.PILOT_SEAT);
            queueControlReferenceLost();
        }
    }

    void queueControlReferenceLost() {
        // Passenger updates during a split display the vanilla mount prompt on the client.
        controlReferenceNoticeAt = level().getGameTime() + CONTROL_REFERENCE_NOTICE_DELAY_TICKS;
    }

    private void notifyControlReferenceLost(ServerLevel server) {
        var message = Component.translatable("flight.blockspaceprogram.control_reference_lost");
        for (var player : server.players()) {
            if (player.getRootVehicle() == this || flight != null && flight.carries(player)) {
                player.displayClientMessage(message, true);
            }
        }
    }

    @Nullable
    private ShipSeat pilotSeat() {
        return getFirstPassenger() instanceof Player player && isPilot(player) ? assignedSeat(player) : null;
    }

    public int pilotSeatNode() {
        var seat = pilotSeat();
        return seat == null ? -1 : seat.node();
    }

    /** Rotates control axes (right, up, back) into ship axes. */
    public Quaterniond pilotToShipRotation() {
        var layout = design();
        if (layout == null) {
            return new Quaterniond();
        }
        int reference = controlReference();
        var seat = pilotSeat();
        if (seat == null && reference == ShipControlReference.PILOT_SEAT) {
            seat = closestAvailableSeat(null);
        }
        var rotation = ShipControlReference.rotation(layout, reference, seat);
        int node = reference == ShipControlReference.PILOT_SEAT && seat != null ? seat.node() : reference;
        if (rigidSegment(node) != 0 && ModList.get().isLoaded("sable")) {
            SableShipJoints.rotateControls(this, node, rotation);
        }
        return rotation;
    }

    boolean canPilotFrom(ShipSeat seat) {
        ShipDesign design = design();
        return design != null && seat.existsIn(design)
                && (!damagedParts().get(seat.node()) || !seat.isVirtual() && design.nodes().get(seat.node()).hull() == null);
    }

    boolean seatFree(ShipSeat seat) {
        return getPassengers().stream().noneMatch(passenger -> assignedSeat(passenger).equals(seat));
    }

    private void syncSeats() {
        var stack = entityData.get(BLUEPRINT).copy();
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> {
            if (seats.isEmpty()) {
                data.remove(SEATS);
            } else {
                data.put(SEATS, seats.copy());
            }
        });
        setBlueprint(stack);
    }

    void assignSeat(Player player, ShipSeat seat) {
        seats.putInt(player.getStringUUID(), seat.id());
        syncSeats();
        if (seat.isVirtual()) {
            return;
        }
        var remembered = new CompoundTag();
        remembered.putUUID("ship", getUUID());
        remembered.putInt("pod", seat.id());
        player.getPersistentData().put(LAST_SEAT, remembered);
    }

    void clearSeat(Entity passenger) {
        if (seats.contains(passenger.getStringUUID())) {
            seats.remove(passenger.getStringUUID());
            syncSeats();
        }
    }

    @Override
    protected void addPassenger(Entity passenger) {
        if (!level().isClientSide && passenger instanceof Player player && !seats.contains(player.getStringUUID())) {
            var seat = availableSeat(player);
            if (seat != null) {
                assignSeat(player, seat);
            }
        }
        super.addPassenger(passenger);
        if (flight != null && passenger instanceof Player) flight.interruptRecovery();
        updateSeatBodyYaw(passenger, true);
    }

    public boolean tryDismountFromHull(ServerPlayer player, Runnable dismount) {
        return flight != null && flight.tryDismount(player, dismount);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if (flight != null) {
            var position = flight.dismountPosition(passenger);
            if (position != null) {
                return position;
            }
        }
        return getPassengerRidingPosition(passenger);
    }

    @Override
    protected void removePassenger(Entity passenger) {
        boolean wasPilot = getFirstPassenger() == passenger;
        boolean wasProbePilot = assignedSeat(passenger).isVirtual();
        super.removePassenger(passenger);
        if (!level().isClientSide) {
            clearSeat(passenger);
        }
        if (flight != null) {
            if (wasPilot) {
                flight.pilotDismounted(passenger, wasProbePilot);
            }
            if (!wasProbePilot && passenger instanceof ServerPlayer player && flight.isActive()) {
                flight.inheritDismountVelocity(player);
            }
        }
    }

    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        return getBoundingBox().getCenter();
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel server) {
            if (design() == null) {
                if (bodyId != null && ModList.get().isLoaded("sable")) {
                    SableShipJoints.discardSaved(server, getUUID(), bodyId, savedJoints);
                }
                discard();
                return;
            }
            if (!triedFlight && ModList.get().isLoaded("sable")) {
                triedFlight = true;
                if (bodyId != null && ShipServerConfig.incrementalBuild(design())) {
                    try {
                        SableShipFlight.loadInSlices(this, server, design(), bodyId, savedPropellant);
                    } catch (RuntimeException error) {
                        LOGGER.warn("Could not start construction for {}. Retaining saved ship for next load", getUUID(), error);
                    }
                } else if (startFlight(server)) {
                    flight.attach();
                } else if (bodyId != null) {
                    discard();
                }
            }
            if (flight != null) {
                flight.tickControls();
                if (flight != null && !isRemoved()) syncJoints();
            }
            if (controlReferenceNoticeAt >= 0 && server.getGameTime() >= controlReferenceNoticeAt) {
                controlReferenceNoticeAt = -1;
                notifyControlReferenceLost(server);
            }
        }
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level() instanceof ServerLevel server && !isBenchmark()) PadFueling.add(server, this);
        if (flight != null) {
            flight.attach();
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (level() instanceof ServerLevel server) PadFueling.remove(server, this);
        if (flight != null) {
            flight.detach();
        }
    }

    @Override
    public boolean shouldBeSaved() {
        return !isBenchmark() && super.shouldBeSaved();
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (flight != null && reason.shouldDestroy()) {
            flight.discard();
            // During shutdown Sable has no next physics tick to drain its removal queue before saving.
            if (isBenchmark() || level() instanceof ServerLevel server && !server.getServer().isRunning()) {
                flight.removeBodyNow();
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(LAUNCH_ROTATION, tag.getByte("LaunchRotation"));
        var blueprint = transferringBlueprint
                ? entityData.get(BLUEPRINT) : ItemStack.parseOptional(registryAccess(), tag.getCompound("Blueprint"));
        var layout = design(blueprint);
        var source = layout == null ? null : layout.sourceNodes();
        if (source != null) {
            var cleaned = new ShipDesign(layout.nodes(), layout.links(), layout.stageCount());
            blueprint.set(blueprint.has(BlockSpaceProgram.FLIGHT_LAYOUT) ? BlockSpaceProgram.FLIGHT_LAYOUT
                    : BlockSpaceProgram.SHIP_DESIGN, cleaned);
            CustomData.update(DataComponents.CUSTOM_DATA, blueprint, data -> {
                var saved = data.getCompound(SEATS);
                var remapped = new CompoundTag();
                for (String passenger : saved.getAllKeys()) {
                    var seat = ShipSeat.fromId(saved.getInt(passenger));
                    int index = source.index(seat.node());
                    if (index >= 0) {
                        remapped.putInt(passenger, seat.atNode(index).id());
                    }
                }
                if (remapped.isEmpty()) {
                    data.remove(SEATS);
                } else {
                    data.put(SEATS, remapped);
                }
            });
        }
        setBlueprint(blueprint);
        setEngineSettings(layout == null ? ShipEngineSettings.EMPTY : ShipEngineSettings.read(tag, layout));
        if (layout == null && tag.contains("Blueprint", Tag.TAG_COMPOUND)) {
            LOGGER.warn("Discarding ship {} with an invalid saved layout", getUUID());
        }
        owner = tag.hasUUID(SAVED_OWNER_TAG) ? tag.getUUID(SAVED_OWNER_TAG) : null;
        launchPad = tag.contains("LaunchPad", Tag.TAG_COMPOUND)
                ? GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("LaunchPad"))
                        .resultOrPartial(error -> LOGGER.warn("Invalid launch pad for {}: {}", getUUID(), error)).orElse(null)
                : null;
        var savedDocking = readEntityDockingState(registryAccess(), getPersistentData(), source, getUUID());
        if (savedDocking != null) {
            docking = savedDocking;
            if (source != null) {
                setDockingState(docking);
            }
        }
        savedPropellant = ShipPropellantData.read(tag, source);
        // The cleaned blueprint no longer carries the source mapping needed by an in-flight restore.
        savedSourceNodes = source;
        if (layout != null && !tag.hasUUID("FlightBody")) syncStaticPropellant(layout);
        if (tag.hasUUID("FlightBody")) {
            bodyId = tag.getUUID("FlightBody");
            savedJoints = tag.getCompound("FlightJoints");
            milestones = ShipMilestoneProgress.read(tag);
            entityData.set(FLYING, true);
            int savedStage = readFlightStage(tag);
            entityData.set(ACTIVE_STAGE, savedStage);
            if (layout != null) {
                int stage = ShipFlightState.restoredStage(layout, savedStage);
                setIgnitedNodes(ShipEngineIgnition.ignitedNodes(layout, stage, docking));
            }
            var damage = readDamagedParts(tag);
            setDamagedParts(source == null ? damage : source.remap(damage));
            setRetractedLandingLegs(readRetractedLandingLegs(tag, source));
            setGridFinsDeployed(false);
            if (layout != null) {
                setSolarPanels(readDeployedSolarPanels(tag, source), readBrokenSolarPanels(tag, layout));
            }
            debrisSince = readDebrisSince(tag);
        }
        if (tag.contains(SAVED_CONTROL_REFERENCE, Tag.TAG_INT)) {
            int savedNode = tag.getInt(SAVED_CONTROL_REFERENCE);
            int node = source == null ? savedNode : source.index(savedNode);
            if (node < 0 || !setControlReference(node)) {
                LOGGER.warn("Ignoring unavailable control reference node {} for ship {}", savedNode, getUUID());
                queueControlReferenceLost();
            }
        } else if (tag.contains(SAVED_CONTROL_REFERENCE)) {
            LOGGER.warn("Ignoring invalid control reference for ship {}", getUUID());
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (flight != null) flight.cancelEdits();
        if (!transferringBlueprint) {
            tag.put("Blueprint", entityData.get(BLUEPRINT).saveOptional(registryAccess()));
        }
        (flight == null ? savedPropellant : flight.savePropellant()).write(tag);
        tag.putByte("LaunchRotation", entityData.get(LAUNCH_ROTATION));
        if (owner != null) {
            tag.putUUID(SAVED_OWNER_TAG, owner);
        }
        if (launchPad != null) {
            tag.put("LaunchPad", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, launchPad).getOrThrow());
        }
        int reference = controlReference();
        if (reference != ShipControlReference.PILOT_SEAT) {
            tag.putInt(SAVED_CONTROL_REFERENCE, reference);
        }
        if (bodyId != null) {
            tag.putUUID("FlightBody", bodyId);
            var joints = flight == null ? savedJoints : flight.saveJoints();
            if (!joints.isEmpty()) tag.put("FlightJoints", joints);
            engineSettings().write(tag);
            milestones.write(tag);
            tag.putLongArray(DAMAGE, entityData.get(DAMAGED_PARTS).getLongArray(DAMAGE));
            tag.putLongArray(RETRACTED_LEGS, entityData.get(FLIGHT_EFFECTS).getLongArray(RETRACTED_LEGS));
            if (gridFinsDeployed()) tag.putBoolean(SAVED_GRID_FINS_TAG, true);
            var effects = entityData.get(FLIGHT_EFFECTS);
            if (effects.contains(DEPLOYED_SOLAR_PANELS)) {
                tag.putLongArray(DEPLOYED_SOLAR_PANELS, effects.getLongArray(DEPLOYED_SOLAR_PANELS));
            }
            if (effects.contains(BROKEN_SOLAR_PANELS)) {
                tag.putLongArray(BROKEN_SOLAR_PANELS, effects.getLongArray(BROKEN_SOLAR_PANELS));
            }
            if (activeStage() >= -1) {
                tag.putInt("FlightStage", activeStage());
            }
            if (debrisSince >= 0) {
                tag.putLong(SAVED_DEBRIS_SINCE_TAG, debrisSince);
            }
        }
    }
}
