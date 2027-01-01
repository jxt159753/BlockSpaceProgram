package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LivingEntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSableSubLevelContainerReadyEvent;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.CaptureLimits;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Craft;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Port;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortKey;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortLayout;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortPair;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PositionedPort;
import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent.Stage;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.BuildMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.slf4j.Logger;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;

/** Binds a ship and its saved flight state to the Sable plots of its rigid segments. Loaded only with Sable present. */
public final class SableShipFlight implements ShipFlightControl {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OWNER = SableShipJoints.OWNER;
    private static final int MANEUVER_TIMEOUT = 5 * 20;
    private static final double STANDARD_AIR_DENSITY = 1.225;
    private static final double SEPARATION_SPEED = 2;
    private static final double LANDING_SPEED_SQUARED = 0.25;
    private static final int LANDING_CONTACT_TICKS = 5;
    private static final double GAME_TICK_SECONDS = 0.05;
    private static final int PROPULSION_SYNC_TICKS = 4;
    private static final int LANDING_REPORT_TICKS = 10;
    private static final double DISASSEMBLY_SPEED = 0.05;
    private static final double DISASSEMBLY_SPIN = 0.01;
    private static final double DISASSEMBLY_ANGLE = Math.toRadians(10);
    private static final double DISASSEMBLY_GROUND_GAP = 0.08;
    private static final int DISASSEMBLY_CONFIRM_TICKS = 60;
    private static final double WRENCH_GRAB_SPEED_SQUARED = 1;
    private static final double WRENCH_REACH_SQUARED = 40 * 40;
    private static final int WRENCH_PROTECTION_TICKS = 60;
    private static final double SWEEP_CONTACT_GAP = 1.0e-5;
    private static final double SWEEP_TIME_EPSILON = 1.0e-7;
    // Keep these bounded bodies loaded until the cleanup rules have removed them.
    private static final SubLevelLoadingTicketType<Unit> DEBRIS_TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "debris"), Unit.CODEC);
    private static final SubLevelLoadingTicketType<Unit> HANDOFF_TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "orbit_handoff"), Unit.CODEC);
    private static final SubLevelLoadingTicketType<Unit> REMOTE_TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "remote_flight"), Unit.CODEC);
    private static final SubLevelLoadingTicketType<Unit> RECOVERY_TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "booster_recovery"), Unit.CODEC);
    private static final SubLevelLoadingTicketType<Unit> WRENCH_TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "wrench_carry"), Unit.CODEC);
    private static final Map<ServerLevel, Flights> LEVELS = new IdentityHashMap<>();
    private static ToLongFunction<MinecraftServer> orbitClock = MinecraftServer::getTickCount;
    private static BiFunction<AssembledShipEntity, UUID, RendezvousTarget> orbitalTarget = (ship, id) -> null;
    private static ShipSunlight sunlight = (ship, center, seconds) -> null;
    @Nullable private static ProbeControlRequest probeControlRequest;
    private static Predicate<ServerPlayer> returnRemotePilot = player -> false;

    private final AssembledShipEntity ship;
    private final ShipCollisionBody body;
    private final SableShipJoints joints;
    private final ShipSoundMix.OneShots<Holder<SoundEvent>> soundBursts = new ShipSoundMix.OneShots<>();
    private long groundChargeTick;
    private double groundWatts;
    private ShipFlightState state;
    private final ShipDocking.Closure dockingClosure = new ShipDocking.Closure();
    private final ShipFlightControls controls;
    private ShipLandingGear landingGear;
    private ShipGridFins gridFins;
    private final Flights flights;
    private final List<PartImpact> partImpacts = new ArrayList<>();
    @Nullable private UnaryOperator<Vec3> orbitalGravity;
    @Nullable private UnaryOperator<Vec3> orbitalPosition;
    private Vec3 orbitalVelocity = Vec3.ZERO;
    private ManeuverThrottle maneuver = new ManeuverThrottle();
    private final Vector3d maneuverTranslation = new Vector3d();
    @Nullable private UUID maneuverPilot;
    private long maneuverExpiresAt;
    private long lastManeuverTick = Long.MIN_VALUE;
    @Nullable private AssemblyNetworking.ManeuverStatus lastManeuverStatus;
    @Nullable private UUID rendezvousTarget;
    @Nullable private PortPair aligningPorts;
    @Nullable private SoftCapture softCapture;
    private long lastRendezvousTick = Long.MIN_VALUE;
    private double previousHandoffY;
    private final ShipPilotInput pilotInput = new ShipPilotInput();
    private boolean stageRequested;
    private final Vector3d nonGravityAcceleration = new Vector3d();
    private boolean staging;
    private boolean disassembling;
    private boolean restoring;
    @Nullable private ServerLevel handoffTarget;
    private boolean outOfWorld;
    @Nullable private Dismount dismount;
    @Nullable private ServerPlayer handoffPilot;
    private final LandingSuspension.SupportedSpeed supportSpeed = new LandingSuspension.SupportedSpeed();
    private double settledSeconds;
    private final Map<UUID, Long> disassemblyConfirmations = new HashMap<>();
    @Nullable private ShipWrenchCarry wrenchCarry;
    private long wrenchProtectionUntil = Long.MIN_VALUE;
    private boolean remoteTicket;
    @Nullable private ShipRecovery recovery;
    private double thrust;
    private float relativeAirDensity;
    private float dynamicPressure;
    private boolean fuelDepleted;
    private boolean electricDepleted;
    private boolean probePowerLost;
    private long supportAt = Long.MIN_VALUE;
    private long lastGroundProbe = Long.MIN_VALUE;
    @Nullable private BlockPos assemblyPad;
    private boolean airborne;
    private boolean landed;
    private double previousMilestoneAltitude = Double.NaN;
    private double approachSpeed;
    private double touchdownSpeed;
    private final Vector3f reentryWindward = new Vector3f();

    SableShipFlight(AssembledShipEntity ship, SableShipJoints joints, ShipFlightState state, ShipDesign design,
            boolean restoring) {
        this.ship = ship;
        this.joints = joints;
        this.body = joints.root();
        this.state = state;
        this.restoring = restoring;
        this.controls = ship.flightControls();
        this.landingGear = joints.sections().getFirst().gear();
        this.gridFins = new ShipGridFins(design, ship.gridFinsDeployed());
        this.flights = LEVELS.get(body.subLevel().getLevel());
        this.previousHandoffY = body.subLevel().logicalPose().position().y();
    }

    static void register() {
        SableShipBuilds.register();
        // Let NeoForge load and transform the controller's records here. Resolving
        // Observation and Command on the first separation tick alone can cost over 1 ms.
        BoosterRecovery.class.getDeclaredClasses();
        NeoForge.EVENT_BUS.addListener((ForgeSableSubLevelContainerReadyEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                // The running Sable pipeline keeps the base gravity it received at initialization.
                LEVELS.put(level, new Flights(DimensionPhysicsData.getGravity(level)));
            }
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> LEVELS.remove(event.getLevel()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) ->
                LEVELS.values().forEach(flights -> List.copyOf(flights.active.values()).forEach(flight -> {
                    flight.finishRecovery(BoosterRecovery.Phase.ABORTED);
                    flight.setRemoteTicket(false);
                    flight.clearWrenchCarry();
                })));
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Pre event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                var flights = LEVELS.get(level);
                if (flights != null && !flights.active.isEmpty()
                        && (!level.tickRateManager().runsNormally() || SubLevelContainer.getContainer(level).physicsSystem().getPaused())) {
                    flights.checkForWrecks();
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                // After 300 empty ticks vanilla stops ticking entities even when a Sable
                // ticket keeps the rigid body moving. Drive each controller from the dimension.
                var flights = LEVELS.get(level);
                if (flights != null && !flights.recovering.isEmpty() && level.tickRateManager().runsNormally()) {
                    for (var flight : List.copyOf(flights.recovering)) flight.tickRecovery();
                }
                flushExplosions(level);
                checkDocking(level);
                if (level.getGameTime() % 20 == 0) {
                    cleanupDebris(level);
                }
            }
        });
        NeoForge.EVENT_BUS.addListener(ShipDockingCommands::register);
        SableHullInteractions.register();
        SableOrbitalEdits.register();
        NeoForge.EVENT_BUS.addListener((ForgeSablePrePhysicsTickEvent event) -> {
            var physics = event.getPhysicsSystem();
            var flights = LEVELS.get(physics.getLevel());
            if (flights != null) {
                for (SableShipFlight flight : flights.active.values()) {
                    if (!flight.body.subLevel().isRemoved() && !flight.building()) {
                        flight.step(event.getTimeStep());
                    }
                }
                flights.stepSoftCaptures(event.getTimeStep(), false);
                flights.captureImpactMotion(physics);
                flights.held.values().forEach(HeldPlot::isolate);
            }
        });
        NeoForge.EVENT_BUS.addListener((ForgeSablePostPhysicsTickEvent event) -> {
            var physics = event.getPhysicsSystem();
            var flights = LEVELS.get(physics.getLevel());
            if (flights != null) {
                flights.held.values().forEach(held -> held.advance(event.getTimeStep()));
                // Use the mass and inertia from this step before committing the tick's fuel changes.
                flights.stepSoftCaptures(event.getTimeStep(), true);
                boolean lastSubstep = physics.getPartialPhysicsTick() == 1;
                for (SableShipFlight flight : flights.active.values()) {
                    if (!flight.body.subLevel().isRemoved() && !flight.building()) {
                        for (var section : flight.joints.sections()) {
                            var plot = section.body().subLevel();
                            if (plot.isRemoved()) continue;
                            flight.sweepTerrain(section, physics, flights.impactMotions.get(plot));
                            if (!flight.wrenchProtected()) flight.probeHullImpacts(section);
                        }
                        if (!flight.wrenchProtected()) flight.probePartImpacts();
                        if (lastSubstep) {
                            flight.applyDamage();
                            flight.finishFuelTick();
                        }
                    }
                }
                if (lastSubstep) {
                    flights.checkForWrecks();
                }
            }
        });
    }

    public static void setOrbitClock(ToLongFunction<MinecraftServer> clock) {
        orbitClock = clock;
    }

    public static void setOrbitalTargetResolver(BiFunction<AssembledShipEntity, UUID, RendezvousTarget> resolver) {
        orbitalTarget = resolver;
    }

    public static void setSunlightResolver(ShipSunlight resolver) {
        sunlight = resolver;
    }

    public static void setProbeControlRequest(ProbeControlRequest request) {
        probeControlRequest = request;
    }

    public static void setRemotePilotReturn(Predicate<ServerPlayer> request) {
        returnRemotePilot = request;
    }

    @FunctionalInterface
    public interface ProbeControlRequest {
        void request(ServerPlayer player, AssembledShipEntity ship, BlockPos clickedHull);
    }

    private void applyDamage() {
        if (joints.articulated()) {
            for (var section : joints.sections()) section.state().forwardDamage(state, section.members());
        }
        var hits = state.applyDamage();
        if (hits.isEmpty()) {
            return;
        }
        ship.setDamagedParts(state.damagedParts());
        ship.clearInvalidControlReference();
        refreshSolarPower(ship.level().getGameTime());

        // Several Sable substeps can damage nodes in a single game tick.
        var batch = flights.explosions.computeIfAbsent(ship, ignored -> new ShipExplosionBatch());
        var nodes = ship.design().nodes();
        for (var hit : hits) {
            var node = nodes.get(hit.index());
            var center = hit.impactPoint() == null ? vector(worldPoint(hit.index(), node.bounds().getCenter())) : hit.impactPoint();
            batch.add(center, ShipExplosionBatch.strength(node.dryMass(), hit.remainingFuel()), hit.groundRadius());
        }
    }

    private static void flushExplosions(ServerLevel level) {
        var flights = LEVELS.get(level);
        if (flights == null || flights.explosions.isEmpty()) {
            return;
        }
        var profile = PlanetFlightProperties.profile(level.dimension().location());
        var planet = profile == null ? null : profile.flight();
        var wrapping = WorldWrapping.in(level);
        Predicate<BlockPos> protectedBlock = pos -> SableHullInteractions.inSubLevel(level, pos);
        for (var entry : flights.explosions.entrySet()) {
            var source = entry.getKey();
            var flight = source.activeFlight();
            for (var blast : entry.getValue().blasts()) {
                var position = wrapping.fold(vec(blast.center()));
                float density = (float) relativeDensity(level, planet, blast.center());
                var explosion = new AssemblyNetworking.ShipExplosion(position, blast.effectStrength(), density);
                AssemblyNetworking.sendShipExplosion(level, explosion, SableShipFlight::worldPosition,
                        player -> player.getRootVehicle() == source || flight != null && flight.carries(player));
                ShipExplosions.explode(level, position, blast.radius(), protectedBlock);
            }
        }
        flights.explosions.clear();
    }

    // The contact callback runs inside the solver. Apply changes only after the substep returns.
    static void recordImpact(ServerLevel level, BlockPos cell, @Nullable BlockPos otherCell, Vector3dc point, double speed) {
        var flights = LEVELS.get(level);
        if (flights != null) {
            var plot = Sable.HELPER.getContaining(level, cell);
            var flight = flights.plots.get(plot);
            if (flight != null) {
                var section = flight.joints.find(plot);
                if (section == null) return;
                var physical = flight.physicalState(section);
                if (!flight.wrenchProtected()) {
                    var localCell = cell.subtract(section.body().plotOrigin());
                    boolean terrain = otherCell != null && Sable.HELPER.getContaining(level, otherCell) == null;
                    double excess = physical.recordPartImpact(section.body().plotOrigin(), cell, point, speed, terrain);
                    double depth = ShipImpact.penetrationDepth(excess, ShipServerConfig.IMPACT_PENETRATION_SECONDS.get());
                    if (depth > 0 && otherCell != null) {
                        var bounds = physical.impactCellBox(localCell);
                        if (bounds != null) {
                            flight.partImpacts.add(new PartImpact(section, bounds, otherCell, new Vector3d(point), depth));
                        }
                    }
                }
                var pose = section.body().subLevel().logicalPose();
                if (pose.transformPosition(new Vector3d(point)).y < pose.position().y()) {
                    flight.recordSupport(level.getGameTime(), speed);
                }
            }
        }
    }

    static SableShipFlight launch(AssembledShipEntity ship, ServerLevel level, ShipDesign design,
            ShipPropellantData propellant) {
        if (design.nodes().stream().noneMatch(node -> node.dryMass() > 0)) {
            throw new IllegalArgumentException("A flying ship needs positive dry mass");
        }
        var state = new ShipFlightState(design, propellant, new BitSet(), ShipFlightState.initialStage(design),
                ship.dockingState(), ShipLandingLegs.nodes(design));
        var origin = new Vector3d(ship.getX(), ship.getY(), ship.getZ());
        var rotation = new Quaterniond(PartPose.orientation(ship.launchRotation())).normalize();
        var flight = spawn(ship, level, design, state, origin, rotation);
        // A world-assembled rocket may drop one scaffold block onto its pad before its first takeoff.
        var bounds = new BoundingBox3d(design.bounds().move(flight.plotPosition()))
                .transform(flight.body.subLevel().logicalPose()).toMojang();
        double belowY = Math.nextDown(bounds.minY);
        var below = new AABB(bounds.minX, belowY - 1, bounds.minZ,
                Math.nextDown(bounds.maxX), belowY, Math.nextDown(bounds.maxZ));
        flight.assemblyPad = BlockPos.betweenClosedStream(below)
                .filter(level::hasChunkAt)
                .filter(pos -> level.getBlockState(pos).is(BlockSpaceProgram.LAUNCH_PAD.get()))
                .findFirst().map(BlockPos::immutable).orElse(null);
        if (flight.assemblyPad != null) {
            // Prefer the block under the ship's centre over a corner of a multi-block pad.
            var center = bounds.getCenter();
            var pad = BlockPos.containing(center.x, flight.assemblyPad.getY(), center.z);
            ship.rememberLaunchPad(level.hasChunkAt(pad) && level.getBlockState(pad).is(BlockSpaceProgram.LAUNCH_PAD.get())
                    ? pad : flight.assemblyPad);
        }
        ship.setPos(flight.plotPosition());
        return flight;
    }

    static SableShipFlight spawn(AssembledShipEntity ship, ServerLevel level, ShipDesign design,
            ShipFlightState state, Vector3dc origin, Quaterniondc orientation) {
        return spawn(ship, level, design, state, origin, orientation, BuildMode.PER_BLOCK);
    }

    private static SableShipFlight spawn(AssembledShipEntity ship, ServerLevel level, ShipDesign design,
            ShipFlightState state, Vector3dc origin, Quaterniondc orientation, BuildMode buildMode) {
        return spawn(ship, level, design, state, origin, orientation, buildMode, ship.savedJoints());
    }

    private static SableShipFlight spawn(AssembledShipEntity ship, ServerLevel level, ShipDesign design,
            ShipFlightState state, Vector3dc origin, Quaterniondc orientation, BuildMode buildMode, CompoundTag saved) {
        var joints = new SableShipJoints(ship, level, design, state, origin, orientation, buildMode, null, saved);
        return new SableShipFlight(ship, joints, state, design, false);
    }

    ShipCollisionBody jointBody(int node) {
        return joints.body(node);
    }

    CompoundTag jointPlotIds() {
        return joints.ids();
    }

    CompoundTag saveJoints() {
        return joints.save();
    }

    public boolean commandJoint(int number, String mode, double value) {
        return commandJoint(number, mode, value, 0);
    }

    public boolean commandJoint(int number, String mode, double value, double speed) {
        return isActive() && joints.command(number, mode, value, speed, state.damagedParts());
    }

    @Override
    public List<ShipJoints.Connection> jointConnections() {
        return ShipJoints.connections(ship.design());
    }

    void playJointStop(ShipJoints.Connection joint) {
        var point = worldPoint(joint.motorNode(ship.design()), joint.joint().origin());
        playShipSound(body.subLevel().getLevel(), BlockSpaceProgram.SHIP_JOINT_STOP, point, 0.55F, this::carries);
    }

    @Override
    public List<ShipJoints.Reading> jointReadings() {
        return joints.readings();
    }

    void initializeLandingLegs() {
        // World assembly consumes the original blocks before probing the terrain.
        if (!joints.hasGroundContact(state, true)) {
            return;
        }
        if (!supported(0.5)) {
            state.landingLegs().startDeployed();
            ship.setRetractedLandingLegs(state.landingLegs().retracted());
        }
    }

    static boolean obstructs(Level level, AABB bounds) {
        return obstructs(level, bounds, null);
    }

    static boolean obstructs(Level level, AABB bounds, @Nullable AssembledShipEntity replaced) {
        var ignored = replaced == null ? null : replaced.activeFlight();
        var wrapping = WorldWrapping.in(level);
        var plots = Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(bounds));
        return PadContacts.obstructs(plots, ignored, ignored == null ? Map.of() : ignored.flights.plots,
                plot -> !plot.isRemoved() && wrapping.nearestCopy(bounds.getCenter(), plot.boundingBox().toMojang())
                        .intersects(bounds));
    }

    static List<AssembledShipEntity> groundPowerTargets(ServerLevel level) {
        var flights = LEVELS.get(level);
        if (flights == null) return List.of();
        return flights.active.values().stream().filter(flight -> flight.isActive() && flight.landed
                && !flight.isInSpace() && !flight.isWrenchCarried() && !flight.ship.isBenchmark()
                && flight.motion().velocity().lengthSqr() <= 0.25)
                .map(flight -> flight.ship).sorted(Comparator.comparing(AssembledShipEntity::getUUID)).toList();
    }

    double chargeFromGround(Vec3 port, double offered) {
        var level = body.subLevel().getLevel();
        var near = WorldWrapping.in(level).nearestCopy(motion().center(), port);
        // Include the upper face of the half-open AABB after the inverse pose transform.
        if (!withinHull(near, 1.5 + 1e-7)) return 0;
        double accepted = state.chargeFromGround(offered);
        if (accepted > 0) {
            // Report the last one-second sample without counting it as onboard generation in the next physics step.
            long tick = level.getGameTime();
            if (groundChargeTick != tick) groundWatts = 0;
            groundChargeTick = tick;
            groundWatts += accepted;
            syncStatus(false);
        }
        return accepted;
    }

    static List<AssembledShipEntity> onLaunchPads(ServerLevel level, Set<BlockPos> pads) {
        var flights = LEVELS.get(level);
        if (flights == null) return List.of();
        var wrapping = WorldWrapping.in(level);
        return flights.active.values().stream().filter(flight -> flight.isActive() && !flight.ship.isBenchmark()
                && flight.touchesLaunchPad(pads, wrapping)).map(flight -> flight.ship).limit(2).toList();
    }

    private boolean touchesLaunchPad(Set<BlockPos> pads, WorldWrapping.XAxis wrapping) {
        return visitSupports(wrapping, pads::contains);
    }

    void collectPadContacts(WorldWrapping.XAxis wrapping, java.util.function.Consumer<BlockPos> consumer) {
        if (isInSpace() || !landed && motion().velocity().lengthSqr() > 1) return;
        visitSupports(wrapping, pos -> {
            consumer.accept(pos);
            return false;
        });
    }

    private boolean visitSupports(WorldWrapping.XAxis wrapping, Predicate<BlockPos> visit) {
        Predicate<BlockPos> surface = pos -> visit.test(wrapping.fold(pos));
        return PadContacts.visit(joints.sections(),
                section -> section.gear().hasGroundContact(section.body(), state, false, surface),
                section -> new PadContacts.Hull(physicalState(section).collisionBoxes(), section.worldOrigin(),
                        section.body().subLevel().logicalPose().orientation()),
                feet -> padBoxes(feet, wrapping),
                box -> surface.test(BlockPos.containing(box.minX(), box.minY(), box.minZ())));
    }

    private List<GroundContact.Box> padBoxes(GroundContact.Box feet, WorldWrapping.XAxis wrapping) {
        var boxes = new ArrayList<GroundContact.Box>();
        for (var cell : BlockPos.betweenClosed(BlockPos.containing(feet.minX(), feet.minY(), feet.minZ()),
                BlockPos.containing(feet.maxX(), feet.maxY(), feet.maxZ()))) {
            var pos = wrapping.fold(cell);
            if (ship.level().hasChunkAt(pos) && ship.level().getBlockState(pos).is(BlockSpaceProgram.LAUNCH_PAD.get())) {
                boxes.add(contactBox(new AABB(cell)));
            }
        }
        return boxes;
    }

    BlockPos stackOrigin() {
        return BlockPos.containing(worldPoint(Vec3.ZERO).add(0.5, 0.5, 0.5));
    }

    @Nullable
    OctahedralGroup stackRotation() {
        return PartPose.nearestRotation(shipOrientation(), DISASSEMBLY_ANGLE);
    }

    @Nullable
    Component stackRejection(ServerPlayer player) {
        var rejection = stationaryWrenchRejection(player);
        if (rejection != null) return ShipDisassembly.message(rejection.disassemblyKey);
        if (!landed) return PadStacking.message("stack_landed");
        var rotation = stackRotation();
        if (rotation == null || rotation.rotate(Direction.UP) != ship.launchRotation().rotate(Direction.UP)) {
            return PadStacking.message("stack_upright");
        }
        if (ship.hasSeatedPlayers() || controls.remote() != null || aligningPorts != null || softCapture != null
                || ship.design().links().stream().anyMatch(ShipDesign.Link::docking)) {
            return PadStacking.message("stack_busy");
        }
        if (!state.damagedParts().isEmpty()) return PadStacking.message("stack_damaged");
        return null;
    }

    static SableShipFlight restore(AssembledShipEntity ship, ServerLevel level, ShipDesign design, UUID bodyId,
            ShipPropellantData savedPropellant, int savedStage) {
        var body = savedBody(ship, level, bodyId);
        var origin = body.plotOrigin();
        var subLevel = body.subLevel();
        var state = savedState(ship, design, savedPropellant, savedStage);
        var pose = subLevel.logicalPose();
        var world = pose.transformPosition(new Vector3d(origin.getX(), origin.getY(), origin.getZ()));
        var joints = new SableShipJoints(ship, level, design, state, world, new Quaterniond(pose.orientation()),
                BuildMode.PER_BLOCK, body, ship.savedJoints());
        var flight = new SableShipFlight(ship, joints, state, design, true);
        flight.selectAttitudeMode(AttitudeMode.HOLD);
        return flight;
    }

    private static ShipCollisionBody savedBody(AssembledShipEntity ship, ServerLevel level, UUID bodyId) {
        var container = SubLevelContainer.getContainer(level);
        if (!(container.getSubLevel(bodyId) instanceof ServerSubLevel subLevel) || subLevel.isRemoved()) {
            throw new IllegalStateException("Saved Sable sub-level is missing");
        }
        var origin = ship.blockPosition();
        var tag = subLevel.getUserDataTag();
        if (tag == null || !tag.hasUUID(OWNER) || !ship.getUUID().equals(tag.getUUID(OWNER))
                || !subLevel.getPlot().contains(ship.chunkPosition())) {
            throw new IllegalStateException("Saved Sable sub-level belongs to a different ship");
        }
        return new ShipCollisionBody(container, subLevel, origin);
    }

    static void loadInSlices(AssembledShipEntity ship, ServerLevel level, ShipDesign design, UUID bodyId,
            ShipPropellantData propellant) {
        var body = savedBody(ship, level, bodyId);
        var held = LEVELS.get(level).held;
        var plot = body.subLevel();
        var center = new Vector3d(plot.getMassTracker().getCenterOfMass());
        var start = motion(body);
        var parts = SableShipJoints.savedPlots(body, ship.savedJoints(), ship.getUUID());
        for (var part : parts) held.put(part.subLevel(), new HeldPlot(part));
        Runnable release = () -> parts.forEach(part -> held.remove(part.subLevel()));
        SableShipBuilds.submit(ship, ship, design, ship.damagedParts(),
                aero -> savedState(ship, design, propellant, ship.activeStage(), aero),
                body, ship.savedJoints(), () -> !ship.isRemoved() && !plot.isRemoved(), job -> {
                    var now = start.advance(job.seconds());
                    var origin = body.plotOrigin();
                    var offset = new Vector3d(origin.getX(), origin.getY(), origin.getZ()).sub(center);
                    var world = now.orientation().transform(offset).add(vector(now.center()));
                    release.run();
                    var flight = job.publish(world, now.orientation());
                    var shift = flight.motion().center().subtract(now.center());
                    var velocity = now.velocity().add(now.angularVelocity().cross(shift));
                    flight.setMotion(new Motion(flight.motion().center(), velocity, now.orientation(), now.angularVelocity()));
                    flight.selectAttitudeMode(AttitudeMode.HOLD);
                    ship.bindRestoredFlight(flight);
                }, release);
    }

    static boolean hasHullAt(ServerLevel level, BlockPos pos) {
        var flights = LEVELS.get(level);
        if (flights == null || flights.plots.isEmpty()) return false;
        var flight = flights.plots.get(Sable.HELPER.getContaining(level, pos));
        return flight != null && flight.isActive() && !flight.state.hull().isEmpty();
    }

    static InteractionResult interactWithHull(ServerPlayer player, InteractionHand hand, BlockHitResult hit) {
        var level = player.serverLevel();
        var pos = hit.getBlockPos();
        var flights = LEVELS.get(level);
        var flight = flights == null ? null : flights.plots.get(Sable.HELPER.getContaining(level, pos));
        if (flight == null || !flight.isActive()) {
            return InteractionResult.PASS;
        }
        var section = flight.joints.find(Sable.HELPER.getContaining(level, pos));
        if (section == null) return InteractionResult.PASS;
        var local = pos.subtract(section.body().plotOrigin());
        var stack = player.getItemInHand(hand);
        boolean partTarget = stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())
                && ShipWrenchSettings.get(stack).mode().targetsCollisionCells() && flight.state.cells().containsKey(local);
        if (!partTarget && !flight.state.hull().containsKey(local)) {
            return InteractionResult.PASS;
        }
        return flight.ship.interact(player, hand, hit);
    }

    InteractionResult boardFromHull(ServerPlayer player, BlockHitResult hit) {
        var pos = hit.getBlockPos();
        if (player.isSpectator() || player.getVehicle() == ship || isDebris()
                || HullAssembly.isInteractive(player.serverLevel().getBlockState(pos))) {
            return InteractionResult.PASS;
        }
        ShipSeat seat;
        var section = joints.find(Sable.HELPER.getContaining(player.serverLevel(), pos));
        if (section == null) return InteractionResult.PASS;
        if (joints.find(Sable.HELPER.getTrackingSubLevel(player)) != null) {
            seat = ShipSeat.atHullBlock(ship.design(), pos.subtract(section.body().plotOrigin()));
            if (seat == null) {
                return InteractionResult.PASS;
            }
            if (!ship.canPilotFrom(seat) || !ship.seatFree(seat)) {
                seat = null;
            }
        } else {
            seat = ship.closestAvailableSeat(hit.getLocation().subtract(Vec3.atLowerCornerOf(section.body().plotOrigin())));
        }
        if (seat == null) {
            var design = ship.design();
            if (probeControlRequest != null && design != null && design.hasWorkingProbeCore(ship.damagedParts())) {
                probeControlRequest.request(player, ship, pos);
            } else {
                player.displayClientMessage(Component.translatable("flight.blockspaceprogram.no_free_seat"), true);
            }
            return InteractionResult.CONSUME;
        }
        return ship.boardSeat(player, seat, true);
    }

    public boolean canReachHull(ServerPlayer player, BlockPos pos) {
        // Sable handles the plot transformation in the vanilla block reach check.
        var section = joints.find(Sable.HELPER.getContaining(player.serverLevel(), pos));
        return player.serverLevel() == ship.level() && section != null
                && section.state().hull().containsKey(pos.subtract(section.body().plotOrigin()))
                && player.canInteractWithBlock(pos, 0);
    }

    static void discardSavedBody(ServerLevel level, UUID bodyId, UUID shipId) {
        var container = SubLevelContainer.getContainer(level);
        if (container != null && container.getSubLevel(bodyId) instanceof ServerSubLevel subLevel && !subLevel.isRemoved()) {
            var owner = subLevel.getUserDataTag();
            if (owner != null && owner.hasUUID(OWNER) && owner.getUUID(OWNER).equals(shipId)) {
                new ShipCollisionBody(container, subLevel, subLevel.getPlot().getCenterBlock()).remove();
            }
        }
    }

    static SableShipFlight rebuild(AssembledShipEntity ship, ServerLevel level, ShipDesign design, ShipPropellantData savedPropellant,
            Motion motion, @Nullable SableShipBuilds.Job queued) {
        var flight = queued == null
                ? spawn(ship, level, design, savedState(ship, design, savedPropellant, ship.activeStage()),
                        vector(motion.center()), motion.orientation())
                : queued.publish(vector(motion.center()), motion.orientation());
        flight.selectAttitudeMode(AttitudeMode.HOLD);
        return flight;
    }

    private static ShipFlightState savedState(AssembledShipEntity ship, ShipDesign design, ShipPropellantData savedPropellant,
            int savedStage) {
        return savedState(ship, design, savedPropellant, savedStage, null);
    }

    static ShipFlightState savedState(AssembledShipEntity ship, ShipDesign design, ShipPropellantData savedPropellant,
            int savedStage, @Nullable AeroProjection prepared) {
        int stage = ShipFlightState.restoredStage(design, savedStage);
        var state = new ShipFlightState(design, savedPropellant, ship.damagedParts(), stage, ship.dockingState(),
                ship.retractedLandingLegs(), ship.engineSettings(), prepared);
        state.solarPanels().restore(ship.deployedSolarPanels(), ship.brokenSolarPanels());
        return state;
    }

    void attach() {
        controls.setRcs(false);
        flights.active.put(body.subLevel(), this);
        for (var section : joints.sections()) flights.plots.put(section.body().subLevel(), this);
        joints.ticket(WRENCH_TICKET, false);
        joints.ticket(RECOVERY_TICKET, false);
        if (isInSpace() || ship.isBenchmark()) {
            joints.ticket(HANDOFF_TICKET, true);
        }
        if (isDebris()) {
            joints.ticket(DEBRIS_TICKET, true);
        }
        if (controls.remote() != null) {
            setRemoteTicket(true);
        } else {
            // A persisted ticket from an unclean shutdown cannot still have a connected computer.
            joints.ticket(REMOTE_TICKET, false);
        }
    }

    void cancelEdits() {
        SableOrbitalEdits.cancel(ship);
    }

    void detach() {
        finishRecovery(BoosterRecovery.Phase.ABORTED);
        releaseHold();
        cancelEdits();
        setRemoteTicket(false);
        clearWrenchCarry();
        if (softCapture != null) {
            softCapture.stop(false);
        }
        joints.detach();
        for (var section : joints.sections()) flights.plots.remove(section.body().subLevel(), this);
        flights.active.remove(body.subLevel(), this);
    }

    void discard() {
        detach();
        if (isDebris()) {
            joints.ticket(DEBRIS_TICKET, false);
        }
        joints.ticket(HANDOFF_TICKET, false);
        for (var section : joints.sections()) section.body().subLevel().markRemoved();
    }

    /** A save can precede the next physics step, even during normal play. */
    public static void finishDiscardedPlots(ServerLevel level) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        // Removing a plot mutates the live list and can call Entity.remove on its occupants.
        // Only finish our own marked plots, outside the entity removal callback.
        for (var plot : List.copyOf(container.getAllSubLevels())) {
            if (!plot.isRemoved()) continue;
            var tag = plot.getUserDataTag();
            if (tag != null && tag.hasUUID(OWNER) && container.getSubLevel(plot.getUniqueId()) == plot) {
                container.removeSubLevel(plot, SubLevelRemovalReason.REMOVED);
            }
        }
    }

    static List<AssembledShipEntity> ownedShips(ServerLevel level, UUID owner) {
        var flights = LEVELS.get(level);
        return flights == null ? List.of() : flights.active.values().stream()
                .filter(flight -> flight.isActive() && !flight.isDebris() && owner.equals(flight.ship.owner()))
                .map(flight -> flight.ship).toList();
    }

    public void removeBodyNow() {
        // Handoffs can be followed by a save before Sable processes its removal queue.
        joints.detach();
        for (var section : joints.sections()) section.body().remove();
    }

    UUID bodyId() {
        return body.subLevel().getUniqueId();
    }

    Vec3 plotPosition() {
        return Vec3.atLowerCornerOf(body.plotOrigin());
    }

    public static List<AssembledShipEntity> takeAscents(ServerLevel level, double ascentY) {
        var flights = LEVELS.get(level);
        if (flights == null) {
            return List.of();
        }
        List<AssembledShipEntity> ascending = new ArrayList<>();
        for (var flight : flights.active.values()) {
            var subLevel = flight.body.subLevel();
            if (subLevel.isRemoved() || flight.ship.isBenchmark()
                    || flight.building() && flight.handoffTarget == null) {
                continue;
            }
            double y = subLevel.logicalPose().position().y();
            if (y < level.getMaxBuildHeight() && flight.previousHandoffY >= level.getMaxBuildHeight()) {
                flight.joints.ticket(HANDOFF_TICKET, false);
            }
            if (!flight.isWrenchCarried() && (!flight.building() && flight.previousHandoffY <= ascentY && y > ascentY
                    || flight.handoffTarget != null && flight.handoffReady())) {
                ascending.add(flight.ship);
            }
            flight.previousHandoffY = y;
        }
        return ascending;
    }

    public boolean carriesPlayer() {
        return ship.getSelfAndPassengers().anyMatch(Player.class::isInstance)
                || body.subLevel().getLevel().players().stream().anyMatch(this::carries);
    }

    public boolean carries(ServerPlayer player) {
        return player.getRootVehicle() == ship || joints.find(Sable.HELPER.getTrackingOrVehicleSubLevel(player)) != null
                || joints.find(Sable.HELPER.getContaining(player)) != null;
    }

    boolean hasSeatedHullPlayers() {
        return body.subLevel().getLevel().players().stream().anyMatch(player -> player.isPassenger() && carries(player));
    }

    @Nullable
    public static AssembledShipEntity carriedShip(ServerPlayer player) {
        if (player.getRootVehicle() instanceof AssembledShipEntity ship && ship.activeFlight() != null) {
            return ship;
        }
        var flights = LEVELS.get(player.serverLevel());
        if (flights == null) {
            return null;
        }
        var flight = flights.plots.get(Sable.HELPER.getTrackingOrVehicleSubLevel(player));
        if (flight == null) {
            flight = flights.plots.get(Sable.HELPER.getContaining(player));
        }
        return flight != null && flight.isActive() ? flight.ship : null;
    }

    private boolean isInSpace() {
        return ship.level().dimension().equals(BlockSpaceProgram.ORBITAL_SPACE);
    }

    public static List<AssembledShipEntity> activeShips(ServerLevel level) {
        var flights = LEVELS.get(level);
        return flights == null ? List.of() : flights.active.values().stream().filter(SableShipFlight::isActive)
                .map(flight -> flight.ship).toList();
    }

    public void setOrbitalFrame(UnaryOperator<Vec3> gravity, Vec3 referenceVelocity, UnaryOperator<Vec3> relativePosition) {
        orbitalGravity = gravity;
        orbitalVelocity = referenceVelocity;
        orbitalPosition = relativePosition;
    }

    public static boolean isCoasting(ServerLevel level) {
        var flights = LEVELS.get(level);
        return flights == null || flights.active.values().stream().filter(SableShipFlight::isActive)
                .noneMatch(flight -> flight.stagePending() || flight.controls.requestsThrust(flight.pilotInput.heldKeys())
                        || flight.state.fuelTransfer().order() != null);
    }

    public boolean isLandedAndStationary() {
        if (!landed || isWrenchCarried()) {
            return false;
        }
        var motion = motion();
        return stationary(motion);
    }

    OrbitalEditRules.Failure editFailure() {
        if (!isActive() || building() || ship.activeFlight() != this || isDebris() || ship.isBenchmark() || disassembling
                || restoring || outOfWorld || isWrenchCarried() || flights.frozenForWarp || stagePending()) {
            return OrbitalEditRules.Failure.UNAVAILABLE;
        }
        return OrbitalEditRules.flight(isInSpace() && orbitalGravity != null, isLandedAndStationary(),
                motion().angularVelocity().length(), thrust > 0 || !state.firingEngines().isEmpty(),
                jointReadings().stream().anyMatch(ShipJoints.Reading::moving), softCapture != null);
    }

    @Nullable
    ShipCollisionBody editBody(BlockPos hit) {
        var section = joints.find(Sable.HELPER.getContaining(ship.level(), hit));
        return section != null && section.state().hull().containsKey(hit.subtract(section.body().plotOrigin()))
                ? section.body() : null;
    }

    ShipFlightState editState() {
        return state;
    }

    private static ShipCollisionBody.HullLayout collision(ShipFlightState physical) {
        return new ShipCollisionBody.HullLayout(physical.cells(), SmoothTankHulls.plotBlocks(physical.layout(), physical.hull()),
                physical.airMass());
    }

    /** Prepare all replacement systems before touching a live plot. Preserve joints, pilots, tickets and control. */
    void applyHullEdit(ShipFlightState updated, int node, long version) {
        var original = state;
        var layout = updated.layout();
        var previousVersion = ship.editVersion(node);
        int segment = ship.rigidSegment(node);
        var old = joints.sections().get(segment);
        var replacement = joints.editedSection(segment, updated);
        var before = collision(old.state());
        var after = collision(replacement.state());
        var oldFins = gridFins;
        var fins = new ShipGridFins(layout, gridFins.deployed());
        fins.inheritEdited(gridFins);
        try {
            old.body().editHull(before.blocks(), after, () -> {
                // Committed fuel can differ from the mass at construction. Reconstruct only when rolling back.
                var restored = original.withGraph(original.layout(), original.stage(), ship.dockingState());
                return collision(joints.editedSection(segment, restored).state());
            }, () -> {
                state = updated;
                gridFins = fins;
                joints.sections().set(segment, replacement);
                joints.invalidateMass();
                landingGear = joints.sections().getFirst().gear();
                ship.applyHullEdit(layout, node, version);
                refreshSolarPower(ship.level().getGameTime());
                syncStatus(true);
                ship.clearInvalidControlReference();
            });
        } catch (RuntimeException error) {
            if (state == updated) {
                state = original;
                gridFins = oldFins;
                joints.sections().set(segment, old);
                joints.invalidateMass();
                landingGear = joints.sections().getFirst().gear();
                ship.applyHullEdit(original.layout(), node, previousVersion);
                syncStatus(true);
            }
            throw error;
        }
    }

    public static void freezeOrbitalPhysics(ServerLevel level, boolean freeze) {
        var flights = LEVELS.get(level);
        if (flights == null || flights.frozenForWarp == freeze) {
            return;
        }
        // Pausing this Sable solver retains the body poses and velocities and keeps its plots loaded.
        var physics = SubLevelContainer.getContainer(level).physicsSystem();
        if (freeze) {
            flights.pausedBeforeWarp = physics.getPaused();
        }
        physics.setPaused(freeze || flights.pausedBeforeWarp);
        flights.frozenForWarp = freeze;
    }

    /** Account for orbital time that passed while the Sable solver was paused. */
    public static void chargePausedPhysics(ServerLevel level, double from, double to) {
        var flights = LEVELS.get(level);
        if (flights != null && to > from) {
            for (var flight : flights.active.values()) {
                if (flight.isActive()) {
                    var state = flight.state;
                    flight.sampleSolarPower(level.getGameTime(), to);
                    state.charge(state.generation(), to - from);
                    flight.syncStatus(false);
                }
            }
        }
    }

    /** Change the local frame while keeping the existing Sable bodies, plots and mounts. */
    public static void shiftOrbitalFrame(ServerLevel level, Collection<Entity> members, @Nullable Predicate<Vec3> loose,
            Vec3 displacement, Vec3 velocityChange) {
        var ships = members.stream().filter(AssembledShipEntity.class::isInstance)
                .map(AssembledShipEntity.class::cast).toList();
        var plots = new HashSet<ServerSubLevel>();
        ships.forEach(ship -> ship.activeFlight().joints.sections().forEach(section -> plots.add(section.body().subLevel())));
        var tracked = new ArrayList<Entity>();
        var free = new ArrayList<Entity>();
        for (Entity entity : level.getAllEntities()) {
            // Passengers and entities in plot coordinates follow the body itself.
            if (entity.isPassenger() || Sable.HELPER.getContaining(entity) != null) {
                continue;
            }
            var tracking = Sable.HELPER.getTrackingSubLevel(entity);
            if (plots.contains(tracking)) {
                tracked.add(entity);
            } else if (entity instanceof ServerPlayer ? members.contains(entity)
                    : loose != null && tracking == null && loose.test(entity.position())) {
                free.add(entity);
            }
        }
        for (var ship : ships) {
            var flight = ship.activeFlight();
            // A change of frame preserves each segment's own joint velocity and spin.
            for (var section : flight.joints.sections()) {
                var part = section.body();
                var held = flight.flights.held.get(part.subLevel());
                var next = held == null ? motion(part).shifted(displacement, velocityChange)
                        : held.trajectory.shift(displacement, velocityChange);
                SableShipJoints.move(part, vector(next.center()), next.orientation(),
                        vector(next.velocity()), vector(next.angularVelocity()));
            }
            flight.previousHandoffY = flight.body.subLevel().logicalPose().position().y();
            ship.getPassengers().forEach(ship::positionRider);
        }
        // Moving the plots resets the server's previous poses. Move tracked entities here once.
        // Sable clients already follow the plot and send positions in its local coordinates.
        // A relative teleport would apply the frame displacement twice on the client.
        for (var entity : tracked) {
            entity.setPos(entity.position().add(displacement));
            if (entity instanceof ServerPlayer player) {
                player.connection.resetPosition();
            }
        }
        Vec3 boost = velocityChange.scale(1.0 / 20);
        for (var entity : free) {
            if (entity instanceof ServerPlayer player) {
                var velocity = player.getKnownMovement().add(boost);
                player.teleportRelative(displacement.x, displacement.y, displacement.z);
                // A teleport confirmed before the next connection tick must use the new movement baseline.
                player.connection.resetPosition();
                setPlayerVelocity(player, velocity);
            } else {
                entity.setPos(entity.position().add(displacement));
                entity.setDeltaMovement(entity.getDeltaMovement().add(boost));
                entity.hurtMarked = true;
            }
        }
    }

    public static Vec3 worldPosition(Entity entity) {
        return vec(Sable.HELPER.projectOutOfSubLevel(entity.level(), vector(entity.position())));
    }

    public static void clearTracking(ServerPlayer player) {
        ((EntityMovementExtension) player).sable$setTrackingSubLevel(null);
    }

    public static void clearPendingPlotTeleport(ServerPlayer player) {
        ((PlayerFreezeExtension) player).sable$freezeTo(null, null);
    }

    public static void clearRemoteTracking(Player player) {
        var movement = (EntityMovementExtension) player;
        movement.sable$setTrackingSubLevel(null);
        movement.sable$setLastTrackingSubLevelID(null);
        ((LivingEntityMovementExtension) player).sable$getInheritedVelocity().zero();
        ((PlayerFreezeExtension) player).sable$freezeTo(null, null);
    }

    private Vec3 seatPosition(ServerPlayer player, ShipSeat seat) {
        Vec3 local = ShipFlightState.seat(ship.design(), seat);
        var attachment = player.getVehicleAttachmentPoint(ship);
        return worldPoint(seat.node(), local.subtract(attachment));
    }

    boolean tryDismount(ServerPlayer player, Runnable stopRiding) {
        if (!isActive() || state.hull().isEmpty() || ship.isProbePilot(player)) {
            return false;
        }
        var design = ship.design();
        var seat = ship.assignedSeat(player);
        boolean validSeat = seat.existsIn(design);
        var seatBlock = validSeat ? seat.hullBlock(design) : null;
        Vec3 position = ship.getPassengerRidingPosition(player);
        Vec3 seatVelocity = null;
        if (isInSpace()) {
            seatVelocity = velocityAt(validSeat ? seatPosition(player, seat) : worldPosition(player));
        }
        boolean relocate = false;
        if (seatBlock != null) {
            var bounds = HullDismount.blockBounds(design.bounds());
            Predicate<BlockPos> occupied = pos -> state.hull().containsKey(pos) || state.cells().containsKey(pos);
            if (!HullDismount.reachesExterior(bounds, seatBlock.above(), occupied)) {
                position = findDismountPosition(player, seat.node(), seatBlock, bounds, occupied);
                if (position == null) {
                    player.displayClientMessage(Component.translatable("flight.blockspaceprogram.no_safe_exit"), true);
                    return true;
                }
                relocate = true;
            }
        }
        // Vanilla asks for the position after removePassenger clears the seat assignment.
        dismount = new Dismount(player, position);
        try {
            stopRiding.run();
        } finally {
            dismount = null;
        }
        if (player.getVehicle() == ship) {
            return true;
        }
        if (relocate) {
            // Sable restores the seat position when the client receives the passenger update.
            player.connection.send(new ClientboundSetPassengersPacket(ship));
            Vec3 velocity = seatVelocity == null ? player.getKnownMovement().scale(20) : seatVelocity;
            movePlayer(player, player.serverLevel(), position, velocity, player.getYRot(), player.getXRot());
            player.resetFallDistance();
        } else if (seatVelocity != null) {
            setPlayerVelocity(player, seatVelocity.scale(1.0 / 20));
        }
        return true;
    }

    @Nullable private Vec3 findDismountPosition(ServerPlayer player, int node, BlockPos seat,
            BoundingBox bounds, Predicate<BlockPos> occupied) {
        // Center the upright player in the two-cell opening. Even a resting hull can be slightly tilted.
        double halfHeight = player.getDimensions(Pose.STANDING).height() * 0.5;
        Function<BlockPos, Vec3> cabinPosition = feet ->
                worldPoint(node, Vec3.atBottomCenterOf(feet.above())).subtract(0, halfHeight, 0);
        var cabin = HullDismount.findCabinSpot(bounds, seat, occupied,
                pos -> SableHullInteractions.canStand(player, cabinPosition.apply(pos)));
        if (cabin != null) {
            return cabinPosition.apply(cabin);
        }
        var exit = HullDismount.findExit(bounds, seat,
                pos -> SableHullInteractions.canStand(player, worldPoint(Vec3.atBottomCenterOf(pos))));
        return exit == null ? null : worldPoint(Vec3.atBottomCenterOf(exit));
    }

    @Nullable Vec3 dismountPosition(LivingEntity passenger) {
        return dismount != null && dismount.player() == passenger ? dismount.position() : null;
    }

    public Vec3 velocityAt(Vec3 position) {
        var motion = motion();
        var arm = WorldWrapping.in(ship.level()).delta(motion.center(), position);
        return motion.velocity().add(motion.angularVelocity().cross(arm));
    }

    public void inheritDismountVelocity(ServerPlayer player) {
        // tryDismount sends the captured seat velocity after vanilla finishes moving the player.
        if (isInSpace() && (dismount == null || dismount.player() != player)) {
            setPlayerVelocity(player, velocityAt(worldPosition(player)).scale(1.0 / 20));
        }
    }

    public static void setPlayerVelocity(ServerPlayer player, Vec3 perTick) {
        player.setDeltaMovement(perTick);
        player.setKnownMovement(perTick);
        if (player.connection != null) {
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }

    public static boolean movePlayer(ServerPlayer player, ServerLevel level, Vec3 position, Vec3 velocity,
            float yaw, float pitch) {
        if (player.serverLevel() == level) {
            player.connection.teleport(position.x, position.y, position.z, yaw, pitch);
            player.connection.resetPosition();
        } else if (player.changeDimension(new DimensionTransition(level, position, velocity.scale(1.0 / 20),
                yaw, pitch, DimensionTransition.PLACE_PORTAL_TICKET)) == null) {
            return false;
        }
        clearTracking(player);
        setPlayerVelocity(player, velocity.scale(1.0 / 20));
        return true;
    }

    public boolean board(ServerPlayer player) {
        if (player.getVehicle() == ship) {
            return true;
        }
        var seat = ship.availableSeat(player);
        return seat != null && movePlayer(player, body.subLevel().getLevel(), seatPosition(player, seat),
                Vec3.ZERO, player.getYRot(), player.getXRot()) && mount(player, seat);
    }

    public boolean canBoardProbeCore() {
        return isActive() && !isWrenchCarried() && ship.getPassengers().isEmpty();
    }

    public boolean boardProbeCore(ServerPlayer player) {
        if (!canBoardProbeCore()) {
            return false;
        }
        int core = ship.design().firstWorkingProbeCore(ship.damagedParts());
        if (core < 0) {
            return false;
        }
        var seat = ShipSeat.probeCore(core);
        var position = seatPosition(player, seat);
        return movePlayer(player, body.subLevel().getLevel(), position, velocityAt(position), player.getYRot(), player.getXRot())
                && mount(player, seat);
    }

    boolean mount(ServerPlayer player, ShipSeat seat) {
        ship.assignSeat(player, seat);
        if (player.getVehicle() != ship && !player.startRiding(ship, true)) {
            ship.clearSeat(player);
            return false;
        }
        clearTracking(player);
        ship.positionRider(player);
        return true;
    }

    private boolean mountAfterTravel(ServerPlayer player, ShipSeat seat) {
        // changeDimension retains the old mount. Detach without searching its plot in the new level.
        if (player.isPassenger() && player.getVehicle() != ship) {
            player.removeVehicle();
            if (player.isPassenger()) {
                return false;
            }
        }
        return mount(player, seat);
    }

    /** Rebuild the body before moving its occupants, and leave the source intact if travel is rejected. */
    @Nullable
    public AssembledShipEntity transfer(ServerLevel target, Motion after, Quaterniondc rotation, boolean reentry,
            long orbitTicks, @Nullable AssemblyNetworking.HandoffRegion region, @Nullable Vec3 orbitalAcceleration,
            BuildMode buildMode) {
        if (building() && (handoffTarget != target || !handoffReady())) return null;
        var before = motion();
        var sourceAnchor = worldPoint(Vec3.ZERO);
        var source = body.subLevel().getLevel();
        boolean hasHull = ship.design().hasHull();
        List<Crew> crew = source.players().stream().filter(this::carries).map(player -> {
            Vec3 position = worldPosition(player);
            var seat = player.getVehicle() == ship ? ship.assignedSeat(player) : null;
            var section = joints.find(Sable.HELPER.getTrackingOrVehicleSubLevel(player));
            if (section == null) section = joints.find(Sable.HELPER.getContaining(player));
            int node = section == null || section.members().isEmpty() ? 0 : section.members().getFirst();
            return new Crew(player, seat, position, velocityAt(position),
                    player.getYRot(), player.getXRot(), hasHull && !player.isPassenger(), node);
        }).toList();
        AssembledShipEntity replacement;
        try {
            replacement = AssembledShipEntity.restoreHandoff(target, ship, after, reentry, buildMode);
        } finally {
            var job = SableShipBuilds.find(target, ship.getUUID());
            if (job != null && job.source == this && !building()) {
                hold();
                handoffTarget = target;
            } else if (job == null && building()) {
                releaseHold();
            }
        }
        if (replacement == null) return null;
        var next = replacement.activeFlight();
        next.pilotInput.copyForHandoff(pilotInput, source.getGameTime(), target.getGameTime());
        next.stageRequested = stageRequested;
        next.probePowerLost = probePowerLost;
        next.gridFins.inherit(gridFins, 0);
        for (int node = 0; node < ship.design().nodes().size(); node++) {
            next.state.solarPanels().copyNode(state.solarPanels(), node, node);
        }
        try {
            next.inheritHandoffControls(controls, rotation, after.orientation());
        } catch (RuntimeException error) {
            next.removeForOrbit();
            throw error;
        }
        Vec3 destinationGravity = orbitalAcceleration != null ? orbitalAcceleration
                : vec(next.gravityAt(PlanetFlightProperties.in(target), vector(after.center())));
        Vec3 acceleration = destinationGravity.add(vec(rotation.transform(nonGravityAcceleration, new Vector3d())));
        var preview = new AssemblyNetworking.HandoffState(orbitTicks, next.bodyId(), sourceAnchor,
                after.center(), next.worldPoint(Vec3.ZERO), new Quaternionf(after.orientation()), after.velocity(),
                acceleration, after.angularVelocity(), region,
                next.jointReadings().stream().map(ShipJoints.Reading::position).toList(),
                next.joints.sections().stream().skip(1).map(section -> section.body().subLevel().getUniqueId()).toList());
        // Preserve the pilot's inputs while moving between seats, including a return to the source on failure.
        var pilot = seatedPilot();
        handoffPilot = pilot;
        next.handoffPilot = pilot;
        var moved = new ArrayList<Crew>();
        try {
            for (var member : crew) {
                var player = member.player();
                Vec3 position = member.seat() != null ? next.seatPosition(player, member.seat())
                        : after.center().add(vec(rotation.transform(vector(member.position().subtract(before.center())))));
                Vec3 velocity = member.standing() ? Vec3.ZERO : next.velocityAt(position);
                if (next.moveCrew(member, ship, position, velocity, rotation, preview)) {
                    moved.add(member);
                    if (member.standing()) {
                        SableHullInteractions.awaitPlot(player, next.joints.body(member.node()).subLevel(), position);
                    }
                    if (member.seat() == null || next.mountAfterTravel(player, member.seat())) {
                        continue;
                    }
                }
                for (var previous : moved.reversed()) {
                    Vec3 savedVelocity = previous.standing() ? Vec3.ZERO : previous.velocity();
                    if (moveCrew(previous, replacement, previous.position(), savedVelocity, new Quaterniond(rotation).conjugate(), null)) {
                        if (previous.standing()) {
                            SableHullInteractions.awaitPlot(previous.player(), joints.body(previous.node()).subLevel(), previous.position());
                        } else if (previous.seat() != null) {
                            mountAfterTravel(previous.player(), previous.seat());
                        }
                    }
                }
                next.removeForOrbit();
                return null;
            }
            // A client that changed levels can reuse the source plot's network address in its new level.
            for (var section : joints.sections()) {
                var tracking = section.body().subLevel().getTrackingPlayers();
                moved.forEach(member -> tracking.remove(member.player().getUUID()));
            }
            removeForOrbit();
            return replacement;
        } finally {
            handoffPilot = null;
            next.handoffPilot = null;
        }
    }

    private boolean moveCrew(Crew member, AssembledShipEntity source, Vec3 position, Vec3 velocity, Quaterniondc rotation,
            @Nullable AssemblyNetworking.HandoffState preview) {
        var player = member.player();
        AssemblyNetworking.sendHandoff(player, ship, rotation, member.seat() != null, preview);
        if (movePlayer(player, body.subLevel().getLevel(), position, velocity, member.yaw(), member.pitch())) {
            return true;
        }
        // A veto leaves the player in the source dimension. Cancel the unused marker.
        AssemblyNetworking.sendHandoff(player, source, new Quaterniond(), member.seat() != null, null);
        return false;
    }

    public ShipFlightControls handoffControls(Quaterniondc rotation, Quaterniondc orientation) {
        var snapshot = new ShipFlightControls();
        snapshot.inheritForHandoff(controls, rotation, orientation);
        // The source still needs its controls if storing the orbit fails. Its
        // recovery program cannot follow the snapshot back into physical flight.
        if (recovery != null) snapshot.endRecovery(orientation);
        return snapshot;
    }

    public void inheritHandoffControls(ShipFlightControls source, Quaterniondc rotation) {
        inheritHandoffControls(source, rotation, shipOrientation());
    }

    private void inheritHandoffControls(ShipFlightControls source, Quaterniondc rotation, Quaterniondc orientation) {
        controls.inheritForHandoff(source, rotation, orientation);
        if (controls.remote() != null) {
            if (hasRemoteTicketCapacity()) {
                setRemoteTicket(true);
            } else {
                controls.disconnect(orientation);
            }
        }
        syncStatus(false);
    }

    public void removeForOrbit() {
        cancelEdits();
        ship.getSelfAndPassengers().filter(entity -> !(entity instanceof Player)).toList().reversed().forEach(Entity::discard);
        removeBodyNow();
    }

    void removeWithStandingPlayers() {
        var level = body.subLevel().getLevel();
        for (var player : level.players()) {
            if (carries(player) && !returnRemotePilot.test(player)) {
                movePlayer(player, level, worldPosition(player), Vec3.ZERO, player.getYRot(), player.getXRot());
            }
        }
        flights.explosions.remove(ship);
        removeForOrbit();
    }

    private void rescueCrew() {
        if (!isActive()) {
            return;
        }
        var level = body.subLevel().getLevel();
        var crew = level.players().stream().filter(this::carries).toList();
        var physicalCrew = new ArrayList<ServerPlayer>();
        boolean rescued = true;
        for (var player : crew) {
            if (returnRemotePilot.test(player)) {
                rescued &= !player.isPassenger();
            } else {
                physicalCrew.add(player);
            }
        }
        if (!physicalCrew.isEmpty()) {
            var column = WorldWrapping.in(level).fold(BlockPos.containing(currentImpactBounds(body.subLevel()).getCenter()));
            var surface = rescueSurface(level, column);
            for (var player : physicalCrew) {
                rescued &= rescuePlayer(player, surface);
            }
        }
        if (rescued && !outOfWorld) {
            outOfWorld = true;
            ShipRemoval.removeEntity(ship, null, ShipRemoveEvent.Source.OUT_OF_WORLD);
        }
    }

    @Nullable
    private static Vec3 rescueSurface(ServerLevel level, BlockPos column) {
        int x = column.getX();
        int z = column.getZ();
        int top = level.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
        var pos = column.mutable();
        for (int y = top; y >= level.getMinBuildHeight(); y--) {
            var position = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, pos.setY(y), true);
            if (position != null && !level.containsAnyLiquid(EntityType.PLAYER.getDimensions().makeBoundingBox(position))) {
                return position;
            }
        }
        return null;
    }

    private static boolean rescuePlayer(ServerPlayer player, @Nullable Vec3 surface) {
        var vehicle = player.getVehicle();
        player.removeVehicle();
        if (player.isPassenger()) {
            return false;
        }
        if (vehicle != null) {
            player.connection.send(new ClientboundSetPassengersPacket(vehicle));
        }
        clearPendingPlotTeleport(player);
        if (surface != null) {
            movePlayer(player, player.serverLevel(), surface, Vec3.ZERO, player.getYRot(), player.getXRot());
        } else {
            var destination = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.PLACE_PORTAL_TICKET);
            if (player.changeDimension(destination) == null) {
                return false;
            }
            clearTracking(player);
            setPlayerVelocity(player, Vec3.ZERO);
        }
        player.resetFallDistance();
        player.displayClientMessage(Component.translatable("flight.blockspaceprogram.ship_crashed"), true);
        return true;
    }

    void disassemble(ServerPlayer player) {
        player.displayClientMessage(tryDisassemble(player), true);
    }

    void useCarryWrench(ServerPlayer player, InteractionHand hand, Vec3 localGrab) {
        if (releaseWrenchCarry(player, hand)) {
            return;
        }
        var level = player.serverLevel();
        Component rejection = carryRejection(player);
        if (rejection != null) {
            player.displayClientMessage(rejection, true);
            return;
        }
        if (!Double.isFinite(localGrab.lengthSqr()) || !ship.design().bounds().inflate(0.25).contains(localGrab)) {
            return;
        }
        var wrapping = WorldWrapping.in(level);
        var motion = motion();
        var grab = worldPoint(localGrab);
        var eye = wrenchEye(player);
        float distance = (float) Math.clamp(wrapping.delta(eye, grab).length(), 2, 32);
        var assembled = new Quaterniond(PartPose.orientation(ship.launchRotation())).normalize();
        var bounds = state.collisionBoxes().stream().reduce(GroundContact.Box::union)
                .orElseGet(() -> contactBox(ship.design().bounds()));
        var up = motion.orientation().transformInverse(0, 1, 0, new Vector3d());
        double floor = carryTerrainSupport(0.25) ? worldPoint(Vec3.ZERO).y + bounds.bottom(up) : Double.NaN;
        interruptRecovery();
        ship.rememberLaunchPad(null);
        wrenchCarry = new ShipWrenchCarry(player, hand, localGrab, grab, distance, motion.orientation(),
                assembled, bounds, floor, level.getGameTime());
        flights.wrenchCarriers.put(player.getUUID(), this);
        joints.ticket(WRENCH_TICKET, true);
        clearInput();
        controls.setThrottle(ThrottleMode.MANUAL, 0);
        controls.clearPilot();
        state.clearPropulsionEffects();
        thrust = 0;
        landed = false;
        assemblyPad = null;
        partImpacts.clear();
        PacketDistributor.sendToPlayer(player, new AssemblyNetworking.WrenchCarryState(wrenchCarry.id, hand, distance));
    }

    @Nullable
    private Component carryRejection(ServerPlayer player) {
        if (!ShipRemoval.canManage(player, ship.owner())) {
            return Component.translatable("wrench.blockspaceprogram.carry_forbidden");
        }
        if (!isActive() || isInSpace()) {
            return Component.translatable("wrench.blockspaceprogram.carry_dimension");
        }
        if (wrenchCarry != null || flights.wrenchCarriers.containsKey(player.getUUID()) || disassembling || stagePending()) {
            return Component.translatable("wrench.blockspaceprogram.carry_busy");
        }
        if (ship.hasSeatedPlayers()) {
            return ShipRemoval.message("occupied");
        }
        if (body.pipeline().getLinearVelocity(body.subLevel(), new Vector3d()).lengthSquared() >= WRENCH_GRAB_SPEED_SQUARED) {
            return Component.translatable("wrench.blockspaceprogram.carry_moving");
        }
        return AssemblyNetworking.supportsCarry(player.connection) ? null
                : Component.translatable("wrench.blockspaceprogram.carry_client");
    }

    private static Vec3 wrenchEye(ServerPlayer player) {
        return vec(Sable.HELPER.projectOutOfSubLevel(player.serverLevel(), vector(player.getEyePosition())));
    }

    private static SableShipFlight wrenchCarrier(ServerPlayer player) {
        var flights = LEVELS.get(player.serverLevel());
        return flights == null ? null : flights.wrenchCarriers.get(player.getUUID());
    }

    static boolean releaseWrenchCarry(ServerPlayer player, InteractionHand hand) {
        var flight = wrenchCarrier(player);
        if (flight != null && flight.wrenchCarry.hand == hand && flight.wrenchCarry.operator == player) {
            flight.lowerWrenchCarry();
            return true;
        }
        return false;
    }

    static void updateWrenchCarry(ServerPlayer player, AssemblyNetworking.WrenchCarryTarget target) {
        var flight = wrenchCarrier(player);
        long now = player.serverLevel().getGameTime();
        if (flight != null && flight.wrenchCarry.operator == player && flight.wrenchCarry.id.equals(target.id())
                && flight.wrenchCarry.canFollow(player.serverLevel(), now)) {
            if (target.distance() == 0) {
                flight.lowerWrenchCarry();
            } else {
                flight.wrenchCarry.accept(target.distance(), target.yawOffset(), now);
            }
        }
    }

    private void lowerWrenchCarry() {
        var carry = wrenchCarry;
        var player = carry.operator;
        if (player != null) {
            carry.operator = null;
            flights.wrenchCarriers.remove(player.getUUID(), this);
            if (player.connection.isAcceptingMessages()) {
                PacketDistributor.sendToPlayer(player, new AssemblyNetworking.WrenchCarryState(carry.id, carry.hand, 0));
            }
        }
    }

    private void clearWrenchCarry() {
        if (wrenchCarry != null) {
            lowerWrenchCarry();
            wrenchCarry = null;
            joints.ticket(WRENCH_TICKET, false);
        }
    }

    public boolean isWrenchCarried() {
        return wrenchCarry != null;
    }

    private boolean wrenchProtected() {
        return isWrenchCarried() || ship.level().getGameTime() < wrenchProtectionUntil;
    }

    private boolean carryTerrainSupport(double reach) {
        var pose = body.subLevel().logicalPose();
        var origin = pose.transformPosition(vector(plotPosition()));
        return joints.grounded()
                || GroundContact.supported(state.collisionBoxes(), origin, pose.orientation(), reach, this::terrainBoxes);
    }

    private void tickWrenchCarry() {
        var carry = wrenchCarry;
        var level = body.subLevel().getLevel();
        var operator = carry.operator;
        long now = level.getGameTime();
        if (operator != null) {
            if (carry.canFollow(level, now)) {
                var wrapping = WorldWrapping.in(level);
                var eye = wrenchEye(operator);
                var grab = worldPoint(carry.grab);
                if (wrapping.delta(eye, grab).lengthSqr() <= WRENCH_REACH_SQUARED) {
                    carry.target = eye.add(operator.getViewVector(1).scale(carry.distance));
                    carry.updateOrientation(operator.getYRot());
                    return;
                }
            }
            lowerWrenchCarry();
        }
        boolean supported = body.pipeline().getLinearVelocity(body.subLevel(), new Vector3d()).lengthSquared()
                <= LANDING_SPEED_SQUARED && carryTerrainSupport(DISASSEMBLY_GROUND_GAP);
        if (supported || worldBounds().maxY < level.getMinBuildHeight()) {
            clearWrenchCarry();
            wrenchProtectionUntil = now + WRENCH_PROTECTION_TICKS;
            landed = supported;
            airborne = false;
            supportAt = supported ? now : Long.MIN_VALUE;
            approachSpeed = touchdownSpeed = 0;
            previousMilestoneAltitude = Double.NaN;
            if (supported) {
                ship.milestones().landed();
                state.parachutes().recover();
            }
            if (controls.attitudeMode() == AttitudeMode.HOLD) {
                selectAttitudeMode(AttitudeMode.HOLD);
            }
        }
    }

    private Component tryDisassemble(ServerPlayer player) {
        if (!joints.atZero()) return ShipDisassembly.message("disassemble_joints");
        var rejection = stationaryWrenchRejection(player);
        if (rejection != null) {
            return ShipDisassembly.message(rejection.disassemblyKey);
        }
        var rotation = PartPose.nearestRotation(shipOrientation(), DISASSEMBLY_ANGLE);
        if (rotation == null) {
            return ShipDisassembly.message("disassemble_angle");
        }
        var level = player.serverLevel();
        long now = level.getGameTime();
        disassemblyConfirmations.values().removeIf(until -> until <= now);
        if (disassemblyConfirmations.remove(player.getUUID()) == null) {
            disassemblyConfirmations.put(player.getUUID(), now + DISASSEMBLY_CONFIRM_TICKS);
            return ShipDisassembly.message("disassemble_confirm");
        }
        if (!hasTerrainSupport(level)) {
            return ShipDisassembly.message("disassemble_ground");
        }

        BlockPos origin = BlockPos.containing(worldPoint(Vec3.ZERO).add(0.5, 0.5, 0.5));
        var design = ship.design();
        BitSet damaged = state.damagedParts();
        cancelEdits();
        disassembling = true;
        try {
            var placementRejection = ShipDisassembly.place(player, design, damaged, origin, rotation,
                    () -> isActive() && !stagePending() && design.equals(ship.design()) && damaged.equals(state.damagedParts()),
                    () -> {
                        ship.ejectPassengers();
                        removeForOrbit();
                    });
            return placementRejection == null ? ShipDisassembly.message("disassemble_done") : placementRejection;
        } finally {
            disassembling = false;
        }
    }

    double nodeFuel(int index) {
        return state.nodeFuel(index);
    }

    void acceptPadFuel(double[] amounts) {
        for (int i = 0; i < amounts.length; i++) state.setFuel(i, amounts[i]);
        state.commitFuelMass(joints);
        syncStatus(false);
    }

    Component refuel(ServerPlayer player) {
        var rejection = stationaryWrenchRejection(player);
        if (rejection != null) {
            return Component.translatable(rejection.refuelKey);
        }
        var added = state.refillPropellant();
        if (added.fuel() == 0 && added.electric() == 0) {
            return Component.translatable("wrench.blockspaceprogram.refuel_full");
        }
        state.commitFuelMass(joints);
        syncStatus(false);
        return Component.translatable("wrench.blockspaceprogram.refuel_done",
                String.format(Locale.ROOT, "%.2f", added.fuel()), String.format(Locale.ROOT, "%.2f", added.electric()));
    }

    @Nullable
    private StationaryWrenchRejection stationaryWrenchRejection(ServerPlayer player) {
        if (!isActive() || disassembling) {
            return StationaryWrenchRejection.UNAVAILABLE;
        }
        if (!player.getAbilities().mayBuild || player.isSpectator()) {
            return StationaryWrenchRejection.PERMISSION;
        }
        if (isInSpace() || PlanetFlightProperties.in(player.serverLevel()) == null) {
            return StationaryWrenchRejection.DIMENSION;
        }
        if (stagePending()) {
            return StationaryWrenchRejection.STAGING;
        }
        if (isWrenchCarried()) {
            return StationaryWrenchRejection.CARRIED;
        }
        if (settledSeconds < 1 - 1.0e-9) {
            return StationaryWrenchRejection.MOVING;
        }
        Motion motion = motion();
        return stationary(motion)
                ? null : StationaryWrenchRejection.MOVING;
    }

    private enum StationaryWrenchRejection {
        UNAVAILABLE("disassemble_changed", "refuel_unavailable"),
        PERMISSION("world_permission", "refuel_permission"),
        DIMENSION("disassemble_dimension", "refuel_dimension"),
        STAGING("disassemble_staging", "refuel_staging"),
        CARRIED("disassemble_moving", "refuel_carried"),
        MOVING("disassemble_moving", "refuel_moving");

        final String disassemblyKey;
        final String refuelKey;

        StationaryWrenchRejection(String disassemblyKey, String refuelKey) {
            this.disassemblyKey = disassemblyKey;
            this.refuelKey = "wrench.blockspaceprogram." + refuelKey;
        }
    }

    private boolean stagePending() {
        return building() || stageRequested || staging || pilotInput.stagePending();
    }

    private boolean stationary(Motion motion) {
        var velocity = motion.velocity();
        return stationary(supportSpeed.current(joints.grounded(), velocity.x, velocity.y, velocity.z),
                motion.angularVelocity().lengthSqr());
    }

    private static boolean stationary(double speedSquared, double spinSquared) {
        return speedSquared < DISASSEMBLY_SPEED * DISASSEMBLY_SPEED && spinSquared < DISASSEMBLY_SPIN * DISASSEMBLY_SPIN;
    }

    private boolean supported(double gap) {
        for (var section : joints.sections()) {
            var pose = section.body().subLevel().logicalPose();
            var physical = joints.articulated() ? section.state() : state;
            if (GroundContact.supported(physical.collisionBoxes(), section.worldOrigin(), pose.orientation(), gap, this::terrainBoxes)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasTerrainSupport(ServerLevel level) {
        if (joints.grounded()) {
            return true;
        }
        for (var section : joints.sections()) {
            for (var cell : section.state().collisionBoxes()) {
                if (terrainBelow(level, section.body(), bounds(cell))) return true;
            }
        }
        return false;
    }

    private static AABB bounds(GroundContact.Box box) {
        return new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
    }

    private static GroundContact.Box contactBox(AABB box) {
        return new GroundContact.Box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    private List<GroundContact.Box> terrainBoxes(GroundContact.Box search) {
        // World coordinates see terrain. A query in a Sable plot sees its stored blocks instead.
        var boxes = new ArrayList<GroundContact.Box>();
        for (var shape : body.subLevel().getLevel().getBlockCollisions(null, bounds(search))) {
            shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> boxes.add(new GroundContact.Box(x1, y1, z1, x2, y2, z2)));
        }
        return boxes;
    }

    private static AABB currentImpactBounds(SubLevel subLevel) {
        // Sable's cached world bounds can still reflect the pose before the physics substeps.
        return new BoundingBox3d(subLevel.getPlot().getBoundingBox().toAABB()).transform(subLevel.logicalPose()).toMojang();
    }

    private ShipFlightState physicalState(SableShipJoints.Section section) {
        return joints.articulated() ? section.state() : state;
    }

    private void sweepTerrain(SableShipJoints.Section section, SubLevelPhysicsSystem physics, @Nullable ImpactMotion motion) {
        var body = section.body();
        var state = physicalState(section);
        if (motion == null || motion.previousPose().position().distanceSquared(motion.currentPose().position())
                <= ShipImpact.REACH * ShipImpact.REACH) {
            return;
        }
        var previous = motion.previousPose();
        var travel = motion.currentPose().position().sub(previous.position(), new Vector3d());
        var subLevel = body.subLevel();
        var level = subLevel.getLevel();
        var start = new BoundingBox3d(subLevel.getPlot().getBoundingBox().toAABB()).transform(previous).toMojang();
        var search = start.expandTowards(travel.x, travel.y, travel.z).inflate(SWEEP_CONTACT_GAP);
        double minY = Math.max(search.minY, level.getMinBuildHeight());
        double maxY = Math.min(search.maxY, level.getMaxBuildHeight() + 1.0);
        if (minY >= maxY || !hasSweepTerrain(level, search, minY, maxY)) {
            return;
        }
        var terrain = terrainBoxes(new GroundContact.Box(search.minX, minY, search.minZ, search.maxX, maxY, search.maxZ));
        if (terrain.isEmpty()) {
            return;
        }
        var occupied = terrain.getFirst();
        for (int i = 1; i < terrain.size(); i++) {
            occupied = occupied.union(terrain.get(i));
        }
        var sweep = new ShipImpact.Sweep(previous.transformPosition(vector(Vec3.atLowerCornerOf(section.body().plotOrigin()))), previous.orientation(), travel);
        var hits = new ArrayList<SweptImpact>();
        for (var hull : state.hullImpactBoxes()) {
            collectSweptImpact(sweep, hull.bounds(), occupied, terrain, hull, null, hits);
        }
        for (var entry : state.cells().entrySet()) {
            var cell = entry.getKey();
            collectSweptImpact(sweep, ShipFlightState.impactCellBox(cell, entry.getValue()), occupied, terrain, null, cell, hits);
        }
        if (hits.isEmpty()) {
            return;
        }
        var first = hits.stream().map(SweptImpact::geometry).min(Comparator.comparingDouble(ShipImpact.SweepContact::time)).orElseThrow();
        var center = new Vector3d(previous.position()).fma(first.time(), travel)
                .fma(first.initialOverlap() + SWEEP_CONTACT_GAP, first.contact().normal());
        var pipeline = body.pipeline();
        // Rewind the translational sweep at its starting orientation. Sable still integrates angular velocity.
        pipeline.teleport(subLevel, center, previous.orientation());
        var velocity = pipeline.getLinearVelocity(subLevel, new Vector3d());
        var correction = new Vector3d();
        for (var hit : hits) {
            var normal = hit.geometry().contact().normal();
            double inward = velocity.dot(normal);
            if (inward < 0) {
                velocity.fma(-inward, normal);
                correction.fma(-inward, normal);
            }
        }
        pipeline.addLinearAndAngularVelocity(subLevel, correction, new Vector3d());
        physics.updatePose(subLevel);
        subLevel.updateBoundingBox();
        for (var hit : hits) {
            recordSweptImpact(section, motion, hit);
        }
    }

    private static boolean hasSweepTerrain(ServerLevel level, AABB search, double minY, double maxY) {
        // Match the one-block border vanilla checks for shapes that extend out of their cells.
        int minX = SectionPos.blockToSectionCoord(Mth.floor(search.minX) - 1);
        int maxX = SectionPos.blockToSectionCoord(Mth.floor(search.maxX) + 1);
        int minZ = SectionPos.blockToSectionCoord(Mth.floor(search.minZ) - 1);
        int maxZ = SectionPos.blockToSectionCoord(Mth.floor(search.maxZ) + 1);
        int from = Math.max(0, level.getSectionIndex(Mth.floor(minY) - 1));
        int to = Math.min(level.getSectionsCount() - 1, level.getSectionIndex(Mth.floor(maxY) + 1));
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                var blocks = level.getChunkForCollisions(x, z);
                if (blocks instanceof ChunkAccess chunk) {
                    for (int section = from; section <= to; section++) {
                        if (!chunk.getSection(section).hasOnlyAir()) {
                            return true;
                        }
                    }
                } else if (blocks != null) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void collectSweptImpact(ShipImpact.Sweep sweep, GroundContact.Box cell, GroundContact.Box occupied,
            List<GroundContact.Box> terrain, @Nullable ShipFlightState.HullImpactBox hull, @Nullable BlockPos partCell,
            List<SweptImpact> hits) {
        var search = sweep.select(cell);
        if (!search.intersects(occupied)) {
            return;
        }
        for (var obstacle : terrain) {
            if (!search.intersects(obstacle)) {
                continue;
            }
            double earliest = hits.isEmpty() ? 1 : hits.getFirst().geometry().time();
            var contact = sweep.hit(obstacle, Math.min(1, earliest + SWEEP_TIME_EPSILON));
            if (contact != null) {
                if (contact.time() < earliest - SWEEP_TIME_EPSILON) {
                    hits.clear();
                }
                hits.add(new SweptImpact(contact, hull, partCell));
            }
        }
    }

    private void recordSweptImpact(SableShipJoints.Section section, ImpactMotion motion, SweptImpact hit) {
        var body = section.body();
        var state = physicalState(section);
        var contact = hit.geometry().contact();
        var point = contact.point();
        var normal = contact.normal();
        double speed = motion.closingSpeed(point, normal, new Vector3d());
        if (normal.y() > 0.5) {
            recordSupport(ship.level().getGameTime(), speed);
        }
        if (wrenchProtected()) {
            return;
        }
        var pose = motion.currentPose();
        if (hit.hull() != null) {
            recordHullImpact(section, pose, hit.hull(), point, normal, speed, true,
                    ShipServerConfig.IMPACT_PENETRATION_SECONDS.get());
        } else {
            var origin = body.plotOrigin();
            var localPoint = pose.transformPositionInverse(point, new Vector3d());
            double excess = state.recordPartImpact(origin, origin.offset(hit.partCell()), localPoint, speed, true);
            recordPenetration(state, pose, localPoint.sub(origin.getX(), origin.getY(), origin.getZ()), normal,
                    ShipImpact.penetrationDepth(excess, ShipServerConfig.IMPACT_PENETRATION_SECONDS.get()));
        }
    }

    private void probeHullImpacts(SableShipJoints.Section section) {
        var body = section.body();
        var state = physicalState(section);
        double penetrationSeconds = ShipServerConfig.IMPACT_PENETRATION_SECONDS.get();
        double resistance = state.weakestHullImpact(penetrationSeconds > 0);
        var subLevel = body.subLevel();
        var motion = flights.impactMotions.get(subLevel);
        if (motion == null) {
            return;
        }
        double speed = motion.speedBound();
        boolean canHitTerrain = speed > resistance;
        boolean canHitShip = flights.impactMotions.size() > 1 && speed + flights.fastestImpactMotion > resistance;
        if (!canHitTerrain && !canHitShip) {
            return;
        }
        var worldBounds = currentImpactBounds(subLevel);
        if (canHitTerrain) {
            // Only terrain within contact reach can matter, even when a tick's travel is much longer.
            double expansion = Math.min(speed * GAME_TICK_SECONDS, ShipImpact.REACH + 1.0e-6);
            var search = worldBounds.inflate(expansion);
            var level = subLevel.getLevel();
            if (search.minY < level.getMaxBuildHeight() + 1 && search.maxY > level.getMinBuildHeight()) {
                probeHullContacts(section, motion, null, speed, search, penetrationSeconds);
            }
        }
        if (canHitShip) {
            var search = worldBounds.inflate(ShipImpact.REACH + 1.0e-6);
            var candidates = new BoundingBox3d(search.inflate(flights.fastestImpactMotion * GAME_TICK_SECONDS));
            for (var candidate : body.container().queryIntersecting(candidates)) {
                var other = flights.impactMotions.get(candidate);
                if (candidate == subLevel || other == null || candidate.isRemoved() || joints.adjacent(subLevel, candidate)) {
                    continue;
                }
                double relativeSpeed = motion.linear().distance(other.linear()) + motion.spinSpeed() + other.spinSpeed();
                if (relativeSpeed <= resistance) {
                    continue;
                }
                var otherBounds = currentImpactBounds(candidate);
                if (search.intersects(otherBounds)) {
                    var localSearch = new BoundingBox3d(search.intersect(otherBounds))
                            .transformInverse(other.currentPose()).toMojang();
                    probeHullContacts(section, motion, other, relativeSpeed, localSearch, penetrationSeconds);
                }
            }
        }
    }

    private void probeHullContacts(SableShipJoints.Section section, ImpactMotion motion, @Nullable ImpactMotion other, double speedBound,
            AABB search, double penetrationSeconds) {
        var state = physicalState(section);
        var nearby = terrainBoxes(contactBox(search));
        if (nearby.isEmpty()) {
            return;
        }
        var occupied = nearby.getFirst();
        for (int i = 1; i < nearby.size(); i++) {
            occupied = occupied.union(nearby.get(i));
        }
        var pose = motion.currentPose();
        var frame = other == null ? null : other.currentPose();
        var probe = impactProbe(section, pose, frame);
        var previousPoint = new Vector3d();
        for (var cell : state.hullImpactBoxes()) {
            if (speedBound <= cell.resistance() || penetrationSeconds == 0 && state.isDamaged(cell.part())) {
                continue;
            }
            var reach = probe.select(cell.bounds());
            if (!reach.intersects(occupied)) {
                continue;
            }
            var obstacles = terrainBoxes(reach);
            for (var obstacle : obstacles) {
                var contact = probe.nearestFace(obstacle, obstacles);
                if (contact != null) {
                    var point = frame == null ? contact.point() : frame.transformPosition(contact.point(), new Vector3d());
                    var normal = frame == null ? contact.normal() : frame.orientation().transform(contact.normal(), new Vector3d());
                    double speed = motion.closingSpeed(point, normal, previousPoint);
                    if (other != null) {
                        speed -= other.closingSpeed(point, normal, previousPoint);
                    }
                    recordHullImpact(section, pose, cell, point, normal, speed, other == null, penetrationSeconds);
                }
            }
        }
    }

    private static ShipImpact.Probe impactProbe(SableShipJoints.Section section, Pose3dc pose, @Nullable Pose3dc frame) {
        var origin = pose.transformPosition(vector(Vec3.atLowerCornerOf(section.body().plotOrigin())));
        var rotation = new Quaterniond(pose.orientation());
        if (frame != null) {
            frame.transformPositionInverse(origin);
            rotation.premul(new Quaterniond(frame.orientation()).conjugate());
        }
        return new ShipImpact.Probe(origin, rotation);
    }

    private void recordHullImpact(SableShipJoints.Section section, Pose3dc pose, ShipFlightState.HullImpactBox cell,
            Vector3dc point, Vector3dc normal, double speed, boolean terrain, double penetrationSeconds) {
        double excess = ShipImpact.excess(speed, cell.resistance());
        if (excess <= 0) return;
        var state = physicalState(section);
        var localPoint = localContact(section, pose, point);
        double depth = ShipImpact.penetrationDepth(excess, penetrationSeconds);
        if (terrain) {
            // A sphere that covers the entire segment already visited all penetration targets.
            if (state.recordGroundImpact(cell.part(), point, localPoint, excess) >= depth) return;
        } else {
            state.recordImpact(cell.part(), point, excess);
        }
        recordPenetration(state, pose, localPoint, normal, depth);
    }

    private static Vector3d localContact(SableShipJoints.Section section, Pose3dc pose, Vector3dc point) {
        var origin = section.body().plotOrigin();
        return pose.transformPositionInverse(point, new Vector3d()).sub(origin.getX(), origin.getY(), origin.getZ());
    }

    private static void recordPenetration(ShipFlightState state, Pose3dc pose, Vector3dc localPoint, Vector3dc normal, double depth) {
        if (depth > 0) {
            var localNormal = pose.orientation().transformInverse(normal, new Vector3d());
            state.recordPenetration(new ShipImpact.Penetration(localPoint, localNormal, depth));
        }
    }

    private void probePartImpacts() {
        if (partImpacts.isEmpty()) {
            return;
        }
        for (var impact : partImpacts) {
            var section = impact.section();
            var subLevel = section.body().subLevel();
            var pose = subLevel.logicalPose();
            // The callback supplies a point and speed but no normal. Recover the face of the struck cell.
            var other = Sable.HELPER.getContaining(subLevel.getLevel(), impact.otherCell());
            var frame = other == null ? null : other.logicalPose();
            var probe = impactProbe(section, pose, frame);
            var obstacles = terrainBoxes(probe.select(impact.bounds()));
            var target = contactBox(new AABB(impact.otherCell()));
            var point = pose.transformPosition(impact.point(), new Vector3d());
            var contactPoint = frame == null ? point : frame.transformPositionInverse(point, new Vector3d());
            ShipImpact.Contact closest = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (var obstacle : obstacles) {
                if (obstacle.intersects(target)) {
                    var contact = probe.nearestFace(obstacle, obstacles);
                    if (contact != null) {
                        double distance = contact.point().distanceSquared(contactPoint);
                        if (distance < nearest) {
                            nearest = distance;
                            closest = contact;
                        }
                    }
                }
            }
            if (closest != null) {
                var normal = frame == null ? closest.normal()
                        : frame.orientation().transform(closest.normal(), new Vector3d());
                recordPenetration(physicalState(section), pose, localContact(section, pose, point), normal, impact.depth());
            }
        }
        partImpacts.clear();
    }

    private static boolean terrainBelow(ServerLevel level, ShipCollisionBody body, AABB local) {
        var box = new BoundingBox3d(local.move(body.plotOrigin())).transform(body.subLevel().logicalPose()).toMojang();
        var feet = new AABB(box.minX, box.minY - DISASSEMBLY_GROUND_GAP, box.minZ, box.maxX, box.minY, box.maxZ);
        return level.getBlockCollisions(null, feet).iterator().hasNext();
    }

    boolean isActive() {
        return !body.subLevel().isRemoved() && flights.active.get(body.subLevel()) == this;
    }

    public boolean building() {
        return flights.held.containsKey(body.subLevel());
    }

    private void hold() {
        // Docking and handoff freeze the old body before the replacement is published.
        finishRecovery(BoosterRecovery.Phase.ABORTED);
        cancelEdits();
        if (softCapture != null) softCapture.stop(false);
        joints.detach();
        for (var section : joints.sections()) {
            var plot = section.body();
            flights.held.put(plot.subLevel(), new HeldPlot(plot));
        }
    }

    void releaseHold() {
        handoffTarget = null;
        for (var section : joints.sections()) flights.held.remove(section.body().subLevel());
    }

    private boolean handoffReady() {
        var job = SableShipBuilds.find(handoffTarget, ship.getUUID());
        return job != null && job.source == this && job.ready();
    }

    AABB worldBounds() {
        var bounds = body.subLevel().boundingBox().toMojang();
        for (int i = 1; i < joints.sections().size(); i++) {
            bounds = bounds.minmax(joints.sections().get(i).body().subLevel().boundingBox().toMojang());
        }
        return bounds;
    }

    /** Radius about the center of mass, independent of the orientation at the destination. */
    public double handoffRadius() {
        if (joints.articulated()) {
            var bounds = worldBounds();
            var center = body.subLevel().logicalPose().position();
            double x = Math.max(bounds.maxX - center.x(), center.x() - bounds.minX);
            double y = Math.max(bounds.maxY - center.y(), center.y() - bounds.minY);
            double z = Math.max(bounds.maxZ - center.z(), center.z() - bounds.minZ);
            return Math.sqrt(x * x + y * y + z * z);
        }
        var subLevel = body.subLevel();
        var bounds = subLevel.getPlot().getBoundingBox().toAABB();
        var center = subLevel.logicalPose().rotationPoint();
        double x = Math.max(bounds.maxX - center.x, center.x - bounds.minX);
        double y = Math.max(bounds.maxY - center.y, center.y - bounds.minY);
        double z = Math.max(bounds.maxZ - center.z, center.z - bounds.minZ);
        return Math.sqrt(x * x + y * y + z * z);
    }

    public Motion motion() {
        return motion(body);
    }

    private static Motion motion(ShipCollisionBody body) {
        var subLevel = body.subLevel();
        var pose = subLevel.logicalPose();
        var pipeline = body.pipeline();
        return new Motion(vec(pose.position()), vec(pipeline.getLinearVelocity(subLevel, new Vector3d())),
                new Quaterniond(pose.orientation()), vec(pipeline.getAngularVelocity(subLevel, new Vector3d())));
    }

    public Craft dockingCraft() {
        var motion = motion();
        var origin = worldPoint(Vec3.ZERO);
        var ports = ship.dockingPorts();
        if (joints.articulated()) {
            ports = ports.stream().map(port -> {
                var part = joints.body(port.key().node());
                if (part == body) return port;
                var sample = samplePort(port, motion(part));
                return ShipDocking.mounted(port, motion.center(), origin, motion.velocity(), motion.angularVelocity(),
                        motion.orientation(), sample.position(), sample.velocity(), sample.orientation());
            }).toList();
        }
        return new Craft(ship.getUUID(), hasPilot(), mass(), ship.design().hasHull(), motion.center(),
                origin, motion.velocity(), motion.angularVelocity(), motion.orientation(), ports);
    }

    record RendezvousClock(double tick, float tickRate) {}

    RendezvousClock rendezvousClock() {
        var server = body.subLevel().getLevel().getServer();
        var tracker = body.container().trackingSystem();
        float rate = server.tickRateManager().tickrate();
        double remaining = (server.getNextTickTime() - Util.getNanos()) * rate * 1e-9;
        // Sable increments the index after publishing a snapshot.
        return new RendezvousClock(tracker.getInterpolationTick() - Math.clamp(remaining, 0, 1), rate);
    }

    @Nullable
    public static PortLayout savedPortLayout(HolderLookup.Provider registries, CompoundTag shipData) {
        var design = OrbitalShipPropulsion.readSavedLayout(registries, shipData);
        if (design == null) {
            return null;
        }
        var source = design.sourceNodes();
        var damage = AssembledShipEntity.readDamagedParts(shipData);
        if (source != null) {
            damage = source.remap(damage);
        }
        var docking = AssembledShipEntity.readSavedDockingState(registries, shipData, source);
        var ports = ShipDocking.openPorts(design, damage, docking.released());
        if (ports.isEmpty()) {
            return null;
        }
        var frames = JointSnapshot.frames(design, shipData);
        ports = ports.stream().map(port -> {
            var frame = frames.at(port.key().node());
            if (frame == frames.at(0)) return port;
            return port.mounted(new ShipDocking.Mount(vec(frame.point(vector(port.center()))), frame.rotation(), Vec3.ZERO));
        }).toList();
        var root = ShipJoints.segments(design).getFirst();
        var all = new ShipFlightState(design, ShipPropellantData.read(shipData, source), damage, -1);
        var state = all;
        if (root.size() != design.nodes().size()) {
            var layout = design.subset(root, ShipJoints.activeLinks(design), BlockPos.ZERO);
            state = all.fragment(layout, root, ShipDesign.indices(design.nodes().size(), root), -1, ShipDockingState.EMPTY);
        }
        var blocks = SmoothTankHulls.plotBlocks(state.layout(), state.hull());
        var weightedCenter = new Vector3d();
        var cellCenter = MassTracker.BLOCK_CENTER_OF_MASS.apply(EmptyBlockGetter.INSTANCE,
                BlockSpaceProgram.SHIP_COLLISION_CELL.get().defaultBlockState());
        var airCenter = MassTracker.BLOCK_CENTER_OF_MASS.apply(EmptyBlockGetter.INSTANCE, Blocks.AIR.defaultBlockState());
        double mass = 0;
        for (var entry : state.cells().entrySet()) {
            var pos = entry.getKey();
            double cellMass = entry.getValue().mass();
            weightedCenter.fma(cellMass, new Vector3d(pos.getX(), pos.getY(), pos.getZ()).add(cellCenter));
            mass += cellMass;
        }
        for (var entry : blocks.entrySet()) {
            var pos = entry.getKey();
            var block = entry.getValue();
            var center = MassTracker.BLOCK_CENTER_OF_MASS.apply(EmptyBlockGetter.INSTANCE, block.state());
            weightedCenter.fma(block.mass(), new Vector3d(pos.getX(), pos.getY(), pos.getZ()).add(center));
            mass += block.mass();
        }
        for (var air : state.airMass()) {
            var pos = air.position();
            weightedCenter.fma(air.mass(), new Vector3d(pos.getX(), pos.getY(), pos.getZ()).add(airCenter));
            mass += air.mass();
        }
        double total = state == all ? mass : design.nodes().stream().mapToDouble(ShipDesign.Node::dryMass).sum()
                + all.remainingFuel();
        return mass > 0 ? new PortLayout(total, design.hasHull(), vec(weightedCenter.div(mass)), List.copyOf(ports)) : null;
    }

    public boolean containsCrewPosition(Vec3 world) {
        return withinHull(world, 1);
    }

    private boolean withinHull(Vec3 world, double margin) {
        for (var section : joints.sections()) {
            var plot = section.body();
            var local = plot.subLevel().logicalPose().transformPositionInverse(vector(world));
            var layout = joints.articulated() ? section.state().layout() : ship.design();
            var point = vec(local).subtract(Vec3.atLowerCornerOf(plot.plotOrigin()));
            if (layout.bounds().inflate(margin).contains(point)) return true;
        }
        return false;
    }

    private Vec3 worldPoint(int node, Vec3 local) {
        var plot = joints.body(node);
        return vec(plot.subLevel().logicalPose().transformPosition(vector(local.add(Vec3.atLowerCornerOf(plot.plotOrigin())))));
    }

    private Vec3 worldPoint(Vec3 local) {
        return vec(body.subLevel().logicalPose().transformPosition(vector(local.add(plotPosition()))));
    }

    private void playShipSound(ServerLevel level, Holder<SoundEvent> sound, Vec3 position, float volume,
            Predicate<ServerPlayer> onboard) {
        float density = (float) relativeDensity(level, PlanetFlightProperties.in(level), vector(position));
        double range = sound.value().getRange(volume);
        // Motors can settle a few ticks apart or briefly cross their position tolerance again.
        int quietTicks = sound == BlockSpaceProgram.SHIP_JOINT_STOP ? 6 : 1;
        long seed = level.random.nextLong();
        var wrapping = WorldWrapping.in(level);
        for (var player : level.players()) {
            Vec3 listener = worldPosition(player);
            Vec3 center = wrapping.nearestCopy(listener, position);
            if (listener.distanceToSqr(center) >= range * range) {
                continue;
            }
            boolean carried = onboard.test(player);
            float gain = volume * ShipSoundMix.gain(density, carried);
            if (gain > 0 && soundBursts.first(player.getId(), sound, level.getGameTime(), quietTicks)) {
                player.connection.send(new ClientboundSoundPacket(sound, SoundSource.NEUTRAL, center.x, center.y, center.z,
                        gain, ShipSoundMix.pitch(density, carried), seed));
            }
        }
    }

    private double mass() {
        return joints.mass();
    }

    private ShipMomentum momentum(Vector3dc reference, WorldWrapping.XAxis wrapping) {
        var total = new ShipMomentum(new Vector3d(), new Vector3d());
        for (var section : joints.sections()) {
            var motion = motion(section.body());
            var mass = section.body().subLevel().getMassTracker();
            var center = wrapping.nearestCopy(vec(reference), motion.center());
            total = total.add(ShipMomentum.of(mass.getMass(), mass.getInertiaTensor(), motion.orientation(), vector(center),
                    vector(motion.velocity()), vector(motion.angularVelocity()), reference));
        }
        return total;
    }

    private List<Rider> riders() {
        return ship.getPassengers().stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast)
                .map(player -> new Rider(player, ship.assignedSeat(player))).toList();
    }

    private List<HullRider> hullRiders(ShipDesign design) {
        if (!design.hasHull()) {
            return List.of();
        }
        var result = new ArrayList<HullRider>();
        for (ServerPlayer player : body.subLevel().getLevel().players()) {
            if (player.isPassenger() || !carries(player)) {
                continue;
            }
            var plot = joints.find(Sable.HELPER.getTrackingOrVehicleSubLevel(player));
            if (plot == null) plot = joints.find(Sable.HELPER.getContaining(player));
            var floorBody = plot == null ? body : plot.body();
            var position = floorBody.subLevel().logicalPose().transformPositionInverse(vector(worldPosition(player)));
            Vec3 local = vec(position).subtract(Vec3.atLowerCornerOf(floorBody.plotOrigin()));
            BlockPos floor = BlockPos.containing(local.add(0, -0.05, 0));
            int hull = -1;
            for (int index = 0; index < design.nodes().size(); index++) {
                var node = design.nodes().get(index);
                if (node.hull() != null && joints.body(index) == floorBody) {
                    if (node.hull().contains(floor.subtract(node.hullOrigin()))) {
                        hull = index;
                        break;
                    }
                    if (node.bounds().inflate(0.05).contains(local)) {
                        hull = index;
                    }
                }
            }
            if (hull >= 0) {
                result.add(new HullRider(player, hull, local));
            }
        }
        return result;
    }

    private void moveRider(ServerPlayer player, ShipSeat seat) {
        if (!mount(player, seat)) {
            player.stopRiding();
            var position = seatPosition(player, seat);
            movePlayer(player, body.subLevel().getLevel(), position, velocityAt(position), player.getYRot(), player.getXRot());
        }
    }

    private void moveHullRider(ServerPlayer player, int node, Vec3 local) {
        Vec3 position = worldPoint(node, local);
        if (movePlayer(player, body.subLevel().getLevel(), position, Vec3.ZERO, player.getYRot(), player.getXRot())) {
            SableHullInteractions.awaitPlot(player, joints.body(node).subLevel(), position);
        }
    }

    private boolean hasPilot() {
        return ship.hasDockingPilot();
    }

    private boolean dampsUnattended(double wheelTorque) {
        return controls.dampsUnattended(hasPilot() || handoffPilot != null, wheelTorque);
    }

    private Quaterniondc shipOrientation() {
        return body.subLevel().logicalPose().orientation();
    }

    public void setMotion(Motion motion) {
        var subLevel = body.subLevel();
        joints.setMotion(motion);
        previousHandoffY = motion.center().y;
        // A high-altitude handoff can happen far from every player. Let Sable keep its flight and terrain loaded.
        if (isInSpace() || ship.isBenchmark() || motion.center().y >= subLevel.getLevel().getMaxBuildHeight()) {
            joints.ticket(HANDOFF_TICKET, true);
        } else {
            joints.ticket(HANDOFF_TICKET, false);
        }
    }

    Vec3 seat() {
        return state.seat();
    }

    ShipPropellantData savePropellant() {
        return state.savePropellant();
    }

    Propellant propellant() {
        return new Propellant(state.remainingFuel(), state.remainingElectric());
    }

    @Override
    public FuelTransfer.Reading fuelStatus() {
        return state.fuelTransfer().reading(state.availableDeltaV(mass()));
    }

    @Override
    public ShipEngineControl.Reading engineReading() {
        var subLevel = body.subLevel();
        var massData = subLevel.getMassTracker();
        var origin = body.plotOrigin();
        var center = new Vector3d(massData.getCenterOfMass()).sub(origin.getX(), origin.getY(), origin.getZ());
        var level = subLevel.getLevel();
        double control = probePower();
        var jets = controls.rcsEnabled() && !dampsUnattended(state.wheelTorque())
                ? state.attitudeRcs(control) : AttitudeRateController.JetTorque.NONE;
        double gravity = gravityAt(PlanetFlightProperties.in(level), subLevel.logicalPose().position()).length();
        var dynamics = joints.sample(level.getGameTime(), state);
        return state.engineReading(controls.enginesOn(), control, mass(), gravity, dynamics == null ? center : dynamics.center(),
                ship.pilotToShipRotation(), jets);
    }

    @Override
    public boolean setEngine(int number, @Nullable Boolean enabled, @Nullable Integer limit) {
        return configureEngines(state.fuelTransfer().layout(),
                List.of(new ShipEngineControl.Change(ShipEngineControl.Target.ENGINE, number, enabled, limit)));
    }

    boolean configureEngines(long layout, List<ShipEngineControl.Change> changes) {
        if (!isActive() || !state.configureEngines(layout, changes)) {
            return false;
        }
        ship.setEngineSettings(state.engineSettings());
        return true;
    }

    @Override
    public int getControlReference() {
        return ship.controlReference() + 1;
    }

    @Override
    public boolean setControlReference(int number) {
        return isActive() && number >= 0 && ship.setControlReference(number - 1);
    }

    boolean configureControlReference(long layout, int number) {
        return layout == state.fuelTransfer().layout() && setControlReference(number);
    }

    @Override
    public boolean startFuelTransfer(long layout, int source, int target) {
        return isActive() && state.fuelTransfer().start(layout, source, target);
    }

    @Override
    public boolean stopFuelTransfer(long layout) {
        return isActive() && state.fuelTransfer().stop(layout);
    }

    private void finishFuelTick() {
        if (state.fuelTransfer().order() != null) {
            state.transferFuel(ShipServerConfig.FUEL_TRANSFER_RATE.get() * GAME_TICK_SECONDS);
        }
        state.commitFuelMass(joints);
    }

    boolean isDebris() {
        return state.isDebris();
    }

    BitSet damagedParts() {
        return state.damagedParts();
    }

    void updateInput(int keys, long gameTime) {
        pilotInput.update(keys, gameTime);
    }

    void pilotDismounted(Entity passenger, boolean probePilot) {
        if (passenger != handoffPilot) {
            if (probePilot && isActive()) {
                stopProbeControls();
            } else {
                clearInput();
                clearRendezvous();
            }
        }
    }

    void updateRendezvousInput(AssemblyNetworking.RendezvousInput input) {
        UUID id = input.target().orElse(null);
        var pilot = seatedPilot();
        if (!isActive() || isWrenchCarried() || pilot == null || probePowerLost && ship.isProbePilot(pilot)) {
            return;
        }
        if (!Objects.equals(id, rendezvousTarget)) {
            clearRendezvous();
        }
    }

    void selectFlightMode(ServerPlayer pilot, ShipFlightModeSelect selection) {
        if (!isActive() || isWrenchCarried()) {
            return;
        }
        String unavailable = switch (selection.category()) {
            case ATTITUDE -> selectPilotAttitude(selection);
            case THROTTLE -> selectPilotThrottle(selection.throttleMode());
        };
        if (unavailable != null) {
            pilot.displayClientMessage(Component.translatable(unavailable), true);
        }
    }

    @Nullable
    private String selectPilotAttitude(ShipFlightModeSelect selection) {
        var mode = selection.attitudeMode();
        if (mode == null) {
            return "flight.blockspaceprogram.mode_unknown";
        }
        var target = mode.needsTarget() ? resolveTarget(selection.target()) : null;
        var pair = selection.ports();
        var approach = mode == AttitudeMode.ALIGN_DOCKING_PORT ? dockingApproach(target, pair) : null;
        String unavailable = ShipFlightControls.attitudeModeUnavailable(mode, controls.hasManeuverDirection(),
                target != null, approach != null);
        if (unavailable != null) {
            return unavailable;
        }
        selectAttitudeMode(mode);
        if (target != null) {
            rendezvousTarget = selection.target();
            aligningPorts = approach == null ? null : pair;
            guideToTarget(mode, target, approach);
        }
        return null;
    }

    @Nullable
    private String selectPilotThrottle(@Nullable ThrottleMode mode) {
        if (mode == null) {
            return "flight.blockspaceprogram.mode_unknown";
        }
        String unavailable = ShipFlightControls.throttleModeUnavailable(mode, controls.hasManeuverDirection());
        if (unavailable != null) {
            return unavailable;
        }
        switch (mode) {
            case VERTICAL_SPEED -> setThrottle(mode, motion().velocity().y);
            case THRUST_TO_WEIGHT -> {
                var reading = telemetry();
                double target = reading.thrustToWeight();
                if (!reading.enginesOn() && reading.gravity() > 0) {
                    target = reading.throttle() * reading.availableThrust() / (reading.mass() * reading.gravity());
                }
                setThrottle(mode, target);
            }
            case MANEUVER -> {
                if (controls.throttleMode() != mode) {
                    controls.engageManeuverThrottle(0);
                }
            }
            default -> setThrottle(mode, 0);
        }
        return null;
    }

    private void updateRendezvous() {
        var mode = controls.attitudeMode();
        if (!mode.needsTarget() || rendezvousTarget == null || seatedPilot() == null) {
            clearRendezvous();
            return;
        }
        var target = resolveTarget(rendezvousTarget);
        var approach = dockingApproach(target, aligningPorts);
        if (target == null || mode == AttitudeMode.ALIGN_DOCKING_PORT && approach == null) {
            clearRendezvous();
        } else {
            guideToTarget(mode, target, approach);
        }
    }

    private void clearRendezvous() {
        rendezvousTarget = null;
        aligningPorts = null;
        if (controls.attitudeMode().needsTarget()) {
            selectAttitudeMode(AttitudeMode.HOLD);
        }
    }

    @Nullable
    private RendezvousTarget resolveTarget(@Nullable UUID id) {
        if (id == null || id.equals(ship.getUUID())) {
            return null;
        }
        var level = body.subLevel().getLevel();
        if (!isInSpace() && level.getEntity(id) instanceof AssembledShipEntity other && other.activeFlight() != null) {
            return localRendezvous(ship, other);
        }
        return orbitalTarget.apply(ship, id);
    }

    public static RendezvousTarget localRendezvous(AssembledShipEntity ship, AssembledShipEntity other) {
        var own = ship.activeFlight().motion();
        var peer = other.activeFlight().dockingCraft();
        return new RendezvousTarget(WorldWrapping.in(ship.level()).delta(own.center(), peer.center()),
                own.velocity().subtract(peer.velocity()), peer);
    }

    @Nullable
    private ShipDocking.Approach dockingApproach(@Nullable RendezvousTarget target, @Nullable PortPair pair) {
        return pair == null || target == null || target.craft() == null
                || target.separation().lengthSqr() > ShipDocking.READING_RANGE * ShipDocking.READING_RANGE
                ? null : ShipDocking.approach(dockingCraft(), target.craft(), WorldWrapping.in(ship.level()), pair);
    }

    private void guideToTarget(AttitudeMode mode, RendezvousTarget target, @Nullable ShipDocking.Approach approach) {
        Vec3 direction = mode == AttitudeMode.TARGET_RETROGRADE ? target.relativeVelocity().scale(-1) : target.separation();
        double minimum = mode == AttitudeMode.TARGET_RETROGRADE ? ShipFlightControls.MIN_TRACKING_SPEED_SQUARED : 1e-12;
        controls.setTargetGuidance(direction.lengthSqr() >= minimum ? vector(direction).normalize() : null,
                approach == null ? null : approach.ownHeading());
    }

    private void stopProbeControls() {
        clearInput();
        clearRendezvous();
        clearManeuverGuidance(seatedPilot());
        controls.holdAtZeroThrottle(shipOrientation());
        controls.setRcs(false);
        stageRequested = false;
    }

    boolean hasProbeControlPower() {
        return !probePowerLost;
    }

    private void clearInput() {
        pilotInput.clear();
        controls.clearPilot();
    }

    @Nullable
    private ServerPlayer seatedPilot() {
        return ship.getFirstPassenger() instanceof ServerPlayer player && ship.isPilot(player) ? player : null;
    }

    void updateManeuverGuidance(ServerPlayer pilot, @Nullable ManeuverThrottle.Guidance guidance) {
        if (guidance == null) {
            clearManeuverGuidance(pilot);
            maneuver.forgetNode();
            lastManeuverStatus = null;
            return;
        }
        if (guidance.sampleTick() > orbitClock.applyAsLong(pilot.getServer())) {
            return;
        }
        if (maneuverPilot != null && !maneuverPilot.equals(pilot.getUUID())) {
            clearManeuverGuidance(pilot);
            maneuver = new ManeuverThrottle();
            lastManeuverStatus = null;
        }
        long now = ship.level().getGameTime();
        if (maneuver.accept(guidance, now)) {
            maneuverTranslation.zero();
            if (controls.throttleMode() == ThrottleMode.MANEUVER) {
                // The new node must be ignited independently of the preceding one.
                controls.engageManeuverThrottle(0);
            }
        }
        maneuverPilot = pilot.getUUID();
        maneuverExpiresAt = now + MANEUVER_TIMEOUT;
        controls.setManeuverDirection(maneuver.direction());
    }

    private void clearManeuverGuidance(@Nullable ServerPlayer pilot) {
        maneuver.clearGuidance();
        maneuverTranslation.zero();
        controls.setManeuverHoldsHeading(false, shipOrientation());
        controls.setManeuverDirection(null);
        boolean holdsHeading = controls.attitudeMode() == AttitudeMode.MANEUVER;
        if (holdsHeading) {
            selectAttitudeMode(AttitudeMode.HOLD);
        }
        if (controls.releaseManeuverThrottle()) {
            notifyManeuverThrottleReleased(pilot);
        } else if (holdsHeading && pilot != null) {
            pilot.displayClientMessage(Component.translatable("flight.blockspaceprogram.maneuver_lost"), true);
        }
    }

    private static void notifyManeuverThrottleReleased(@Nullable ServerPlayer pilot) {
        if (pilot != null) {
            pilot.displayClientMessage(Component.translatable("flight.blockspaceprogram.maneuver.throttle_released"), true);
        }
    }

    void tickControls() {
        if (!isActive() || recovery != null) {
            return;
        }
        if (isWrenchCarried()) {
            ship.setLandingReport(null);
            tickWrenchCarry();
            syncStatus(false);
            return;
        }
        checkRemoteControl();
        long now = ship.level().getGameTime();
        var seated = seatedPilot();
        if (controls.hasManeuverDirection() && (now >= maneuverExpiresAt
                || seated != null && !seated.getUUID().equals(maneuverPilot))) {
            clearManeuverGuidance(seated);
        }
        if (handoffPilot == null || seated == handoffPilot) {
            if (seated == null || probePowerLost && ship.isProbePilot(seated)) {
                clearInput();
            } else {
                tickPilotInput(seated, now);
            }
        }
        if (flights.frozenForWarp) {
            tickManeuver(seated, now);
            updateRendezvous();
        }
        updateFlightEvents();
        syncStatus(false);
        updateLandingReport(now);
        if (seated != null) {
            int reserve = state.crossedRecoveryReserve();
            if (reserve >= 0) {
                seated.displayClientMessage(Component.translatable("flight.blockspaceprogram.recovery.reserve", reserve), true);
            }
        }
        if (stageRequested && !flights.frozenForWarp && !building()) {
            stageRequested = false;
            ShipFlightEvent event;
            staging = true;
            try {
                event = advanceStage();
            } catch (RuntimeException error) {
                LOGGER.warn("Could not advance stage for {}", ship.getUUID(), error);
                if (ship.getFirstPassenger() instanceof ServerPlayer pilot) {
                    pilot.displayClientMessage(Component.translatable("flight.blockspaceprogram.stage_failed"), true);
                }
                return;
            } finally {
                staging = false;
            }
            if (event != null) {
                NeoForge.EVENT_BUS.post(event);
            }
        }
    }

    private void updateLandingReport(long now) {
        if (landed || isDebris() || isInSpace() || !hasPilot() && controls.remote() == null) {
            ship.setLandingReport(null);
            return;
        }
        if (predictionDue(now)) ship.setLandingReport(predictLanding(motion(), mass()));
    }

    private boolean predictionDue(long now) {
        // Spread concurrent pilots and recovering stages over the same ten-tick interval.
        return (now + ship.getId()) % LANDING_REPORT_TICKS == 0;
    }

    private @Nullable LandingReport predictLanding(Motion motion, double mass) {
        var level = body.subLevel().getLevel();
        var profile = PlanetFlightProperties.profile(level.dimension().location());
        if (profile == null) return null;
        var windward = vector(motion.velocity());
        if (windward.lengthSquared() == 0) windward.set(0, -1, 0);
        motion.orientation().transformInverse(windward.normalize());
        double dragArea = state.aerodynamics().dragArea(windward);
        if (recovery != null) dragArea = recovery.predictionArea(motion.velocity().y, dragArea);
        return LandingReport.sample(level, profile, motion.center(), motion.velocity(), dragArea / mass);
    }

    public static boolean recovering(MinecraftServer server) {
        for (var level : server.getAllLevels()) {
            var flights = LEVELS.get(level);
            if (flights != null && !flights.recovering.isEmpty()) return true;
        }
        return false;
    }

    private void beginRecovery(@Nullable ServerPlayer pilot, int command) {
        if (!isActive() || carriesPlayer() || isDebris() || isInSpace()) return;
        var node = ship.design().nodes().get(command);
        if (flights.recovering.size() >= ShipServerConfig.RECOVERY.maxActive.get()) {
            ShipRecovery.warn(pilot, "limit");
            return;
        }
        var motion = motion();
        var mode = node.recovery().target();
        // Only a downrange target needs the impact point at separation. A short coast
        // may end before the first regular prediction, so sample that case immediately too.
        var tuning = ShipServerConfig.RECOVERY.tuning();
        var initial = mode == RecoveryPlan.Target.DOWNRANGE || tuning.separationSeconds() < LANDING_REPORT_TICKS * 0.05
                ? predictLanding(motion, mass()) : null;
        var target = ShipRecovery.target(ship, mode, initial, pilot);
        if (target == null) return;
        var thrust = state.availableThrust(probePower());
        if (thrust.lengthSquared() == 0 || !state.landingLegs().hasWorkingLegs(state.damagedParts())) {
            ShipRecovery.warn(pilot, "unavailable");
            return;
        }
        var center = motion.orientation().transformInverse(vector(motion.center().subtract(worldPoint(Vec3.ZERO))));
        double area = state.aerodynamics().dragArea(thrust.normalize(new Vector3d()).negate());
        for (var fin : gridFins.mounts()) {
            if (!state.isDamaged(fin.node())) area += fin.performance().area() * fin.performance().dragCoefficient();
        }
        recovery = new ShipRecovery(ship, command, target, pilot, motion.orientation(), thrust, center, area, tuning);
        recovery.updatePrediction(initial, motion.center(), motion.velocity());
        flights.recovering.add(this);
        joints.ticket(RECOVERY_TICKET, true);
        controls.holdAtZeroThrottle(motion.orientation());
        setEngines(true);
        setRcs(true);
        recovery.report(BoosterRecovery.Phase.SEPARATE);
    }

    private void tickRecovery() {
        if (recovery == null || !isActive()) return;
        checkRemoteControl();
        if (carriesPlayer()) {
            interruptRecovery();
            return;
        }
        updateFlightEvents();
        if (recovery == null) return;
        var motion = motion();
        double mass = mass();
        long now = ship.level().getGameTime();
        if (landed || predictionDue(now)) {
            recovery.updatePrediction(landed ? null : predictLanding(motion, mass), motion.center(), motion.velocity());
        }
        var phase = recovery.tick(this, state, motion.center(), motion.velocity(), motion.orientation(),
                state.availableThrust(probePower()), mass, joints.consumeLegSupport(),
                landed && joints.grounded() && stationary(motion));
        if (phase == BoosterRecovery.Phase.ABORTED || phase == BoosterRecovery.Phase.LANDED) finishRecovery(phase);
        syncStatus(false);
    }

    void interruptRecovery() {
        if (recovery != null && !recovery.applying()) finishRecovery(BoosterRecovery.Phase.ABORTED);
    }

    private void finishRecovery(BoosterRecovery.Phase result) {
        var previous = recovery;
        if (previous == null) return;
        controls.endRecovery(shipOrientation());
        state.clearPropulsionEffects();
        thrust = 0;
        recovery = null;
        flights.recovering.remove(this);
        joints.ticket(RECOVERY_TICKET, false);
        previous.report(result);
    }

    private void tickPilotInput(ServerPlayer seated, long now) {
        var input = pilotInput.consume(now, !flights.frozenForWarp);
        if (input.pressed(ALIGN_MANEUVER)) {
            var mode = controls.toggledManeuverMode();
            if (mode == null) {
                seated.displayClientMessage(Component.translatable("flight.blockspaceprogram.maneuver_missing"), true);
            } else {
                selectAttitudeMode(mode);
            }
        }
        if (input.pressed(TOGGLE_RCS)) {
            controls.setRcs(!controls.rcsEnabled());
        }
        if (input.pressed(TOGGLE_ENGINES)) {
            setEngines(!controls.enginesOn());
        }
        if (input.pressed(TOGGLE_LANDING_LEGS)) {
            setLandingLegs(!state.landingLegs().deploying(state.damagedParts()));
        }
        if (input.pressed(TOGGLE_SOLAR_PANELS)) {
            setSolarPanels(!state.solarPanels().deploying(state.damagedParts()));
        }
        if ((input.throttleKeys() & CUTOFF) != 0) {
            maneuver.cancel();
            maneuverTranslation.zero();
        } else if (input.throttlePressed()) {
            maneuver.takeManualControl();
        }
        if (input.pressed(TRANSLATION_KEYS)) {
            maneuver.takeTranslationControl();
            maneuverTranslation.zero();
        }
        controls.tickPilot(input.throttleKeys(), input.throttleUpPresses(), input.throttleDownPresses(), GAME_TICK_SECONDS,
                ShipServerConfig.THROTTLE_TAP_STEP.get(), ShipServerConfig.THROTTLE_HOLD_DELAY_SECONDS.get(),
                ShipServerConfig.THROTTLE_HOLD_RATE.get());
        stageRequested |= input.pressed(STAGE);
    }

    private void tickManeuver(@Nullable ServerPlayer pilot, long gameTick) {
        if (lastManeuverTick == gameTick) {
            return;
        }
        lastManeuverTick = gameTick;
        boolean selected = controls.throttleMode() == ThrottleMode.MANEUVER;
        if (!selected && !controls.hasManeuverDirection()) {
            return;
        }
        var subLevel = body.subLevel();
        var orientation = subLevel.logicalPose().orientation();
        var thrustAxis = new Quaterniond(orientation).mul(ship.pilotToShipRotation()).transformPositiveY(new Vector3d());
        double requested = controls.pilotThrottle();
        var massData = subLevel.getMassTracker();
        var dynamics = joints.sample(gameTick, state);
        double mass = dynamics == null ? massData.getMass() : dynamics.mass();
        boolean guidedPilot = pilot != null && pilot.getUUID().equals(maneuverPilot);
        boolean rcsEnabled = controls.rcsEnabled();
        var origin = body.plotOrigin();
        var center = dynamics == null ? new Vector3d(massData.getCenterOfMass())
                .sub(origin.getX(), origin.getY(), origin.getZ()) : dynamics.center();
        var translation = rcsEnabled && guidedPilot ? state.rcsTranslation(center, mass, probePower()) : null;
        var rcs = new ManeuverThrottle.Rcs(rcsEnabled, translation != null && translation.available(),
                ShipServerConfig.MANEUVER_RCS_MAX_SECONDS.get(), ShipServerConfig.MANEUVER_RCS_TOLERANCE.get(),
                (pilotInput.heldKeys() & TRANSLATION_KEYS) != 0,
                (unit, pure) -> translation == null ? 0 : translation.acceleration(orientation.transformInverse(unit, new Vector3d()), pure));
        double maxAcceleration = maneuver.needsThrustEstimate(selected)
                ? state.availableThrust(probePower()).length() / mass : 0;
        double ignitionAngle = Math.toRadians(ShipServerConfig.MANEUVER_IGNITION_DEGREES.get());
        double burnAngle = Math.max(ignitionAngle, Math.toRadians(ShipServerConfig.MANEUVER_BURN_DEGREES.get()));
        boolean trackingThrust = controls.attitudeMode() == AttitudeMode.MANEUVER && thrust > 0;
        var decision = maneuver.update(gameTick, orbitClock.applyAsLong(subLevel.getLevel().getServer()),
                flights.frozenForWarp, guidedPilot, selected, requested, controls.enginesOn(), trackingThrust,
                thrustAxis, maxAcceleration, ignitionAngle, burnAngle, rcs);
        maneuverTranslation.set(decision.translation());
        boolean holdHeading = maneuver.plan().method() == ManeuverThrottle.Method.RCS
                || decision.phase() == ManeuverThrottle.Phase.NEEDS_RCS;
        controls.setManeuverHoldsHeading(holdHeading, orientation);
        controls.setManeuverDirection(maneuver.direction());
        if (controls.applyManeuverThrottle(decision)) {
            notifyManeuverThrottleReleased(pilot);
        }
        if (!guidedPilot) {
            return;
        }
        if (decision.align()) {
            selectAttitudeMode(AttitudeMode.MANEUVER);
            if (!holdHeading) {
                pilot.displayClientMessage(Component.translatable("flight.blockspaceprogram.maneuver.auto_align"), true);
            }
        }
        if (Double.isFinite(maneuver.nodeSeconds())) {
            var direction = maneuver.direction();
            var status = new AssemblyNetworking.ManeuverStatus(ship.getId(), maneuver.nodeSeconds(), decision.phase(),
                    direction == null ? Vec3.ZERO : vec(direction), vec(maneuver.residualVelocity()),
                    maneuver.plan(), maneuver.ignitionSeconds());
            if (!status.equals(lastManeuverStatus)) {
                status.send(pilot);
                if (status.phase() == ManeuverThrottle.Phase.NEEDS_RCS
                        && (lastManeuverStatus == null || lastManeuverStatus.nodeSeconds() != status.nodeSeconds()
                                || lastManeuverStatus.phase() != status.phase())) {
                    pilot.displayClientMessage(Component.translatable("flight.blockspaceprogram.maneuver.needs_rcs",
                            String.format(Locale.ROOT, "%.2f", maneuver.mainTolerance())), true);
                }
                lastManeuverStatus = status;
            }
        }
    }

    void syncStatus(boolean newFlightState) {
        boolean damp = dampsUnattended(state.wheelTorque());
        var mode = controls.effectiveAttitudeMode(damp);
        var power = state.power();
        if (newFlightState || ship.activeStage() != state.stage()) {
            ship.setIgnitedNodes(state.ignitedNodes());
        }
        ship.setFlightStatus((float) state.remainingFuel(), power.stored(), state.stage(),
                controls.rcsEnabled() && !damp, mode);
        ship.setNetPower(power.net() + (ship.level().getGameTime() - groundChargeTick < 20 ? groundWatts : 0));
        ship.setParachuteStates(state.parachutes().snapshot());
        if (newFlightState) {
            ship.setRetractedLandingLegs(state.landingLegs().retracted());
            syncSolarPanels();
            ship.setGridFinsDeployed(gridFins.deployed());
            ship.setEngineSettings(state.engineSettings());
        }
        long tick = ship.level().getGameTime();
        ship.setDockingFlightStatus(mode, rendezvousTarget, aligningPorts,
                newFlightState || tick % 4 == 0 ? mass() : ship.dockingMass());
        if (tick % 4 == 0 || ship.reentryHeatRatio() == 0) {
            float heat = state.reentryHeatRatio();
            if (joints.articulated()) {
                for (var section : joints.sections()) heat = Math.max(heat, section.state().reentryHeatRatio());
            }
            ship.setReentryStatus(heat, reentryWindward);
        }
        ship.setPropulsionEffects(state.firingEngines(), state.rcsOpenings(), relativeAirDensity, dynamicPressure,
                newFlightState || tick % PROPULSION_SYNC_TICKS == 0);
    }

    @Override
    public Power power() {
        return state.power();
    }

    @Override
    public Telemetry telemetry() {
        var subLevel = body.subLevel();
        var level = subLevel.getLevel();
        var planet = PlanetFlightProperties.in(level);
        var motion = motion();
        double y = motion.center().y;
        double gravity = gravityAt(planet, subLevel.logicalPose().position()).length();
        double mass = mass();
        var attitude = Attitude.fromOrientation(motion.orientation());
        boolean damp = dampsUnattended(state.wheelTorque());
        return new Telemetry(ship.getUUID(), level.dimension().location(), WorldWrapping.in(level).fold(motion.center()), motion.velocity(),
                y - (planet == null ? 0 : planet.seaLevel()), attitude, motion.angularVelocity(),
                mass, state.remainingFuel(), state.remainingElectric(), thrust, state.availableThrust(probePower()).length(), gravity,
                gravity > 0 ? thrust / (mass * gravity) : 0, controls.throttle(), controls.enginesOn(), state.stage(),
                controls.effectiveAttitudeMode(damp), controls.throttleMode(), vec(controls.axes()), landed, planet, motion.velocity().y,
                !damp && controls.rcsEnabled(), damp ? Vec3.ZERO : vec(controls.resolveTranslation(pilotInput.heldKeys())),
                state.landingLegs().status(state.damagedParts()), state.solarPanels().status(state.damagedParts()),
                state.solarPanels().broken().cardinality(), gridFins.deployed(), recovery == null ? "idle" : recovery.phase());
    }

    @Override
    public void setThrottle(ThrottleMode mode, double target) {
        interruptRecovery();
        controls.setThrottle(mode, target);
    }

    @Override
    public void setEngines(boolean enabled) {
        controls.setEngines(enabled);
        if (!enabled) {
            thrust = 0;
        }
    }

    @Override
    public void setAxes(double pitch, double yaw, double roll) {
        interruptRecovery();
        var previous = controls.attitudeMode();
        controls.setAxes(pitch, yaw, roll);
        stopManeuverAfterAttitudeChange(previous);
        controls.useComputerAttitude();
        clearRendezvous();
    }

    @Override
    public void setRcs(boolean enabled) {
        controls.setRcs(enabled);
    }

    @Override
    public void setTranslation(double x, double y, double z) {
        controls.setTranslation(x, y, z);
    }

    @Override
    public void setAttitudeMode(AttitudeMode mode) {
        interruptRecovery();
        if (mode.needsTarget()) {
            throw new IllegalArgumentException("Target attitude requires pilot guidance");
        }
        controls.useComputerAttitude();
        selectAttitudeMode(mode);
    }

    private void selectAttitudeMode(AttitudeMode mode) {
        selectAttitudeMode(mode, shipOrientation());
    }

    private void selectAttitudeMode(AttitudeMode mode, Quaterniondc orientation) {
        var previous = controls.attitudeMode();
        rendezvousTarget = null;
        aligningPorts = null;
        controls.setAttitudeMode(mode, orientation);
        stopManeuverAfterAttitudeChange(previous);
    }

    private void stopManeuverAfterAttitudeChange(AttitudeMode previous) {
        if (previous == AttitudeMode.MANEUVER && controls.attitudeMode() != AttitudeMode.MANEUVER) {
            controls.cancelAutomaticManeuver(maneuver);
        }
    }

    @Override
    public void holdAttitude(double pitch, double yaw, double roll) {
        holdShipOrientation(ShipFlightControls.heading(pitch, yaw, roll).div(ship.pilotToShipRotation()));
    }

    @Override
    public void holdShipOrientation(Quaterniondc orientation) {
        interruptRecovery();
        controls.useComputerAttitude();
        selectAttitudeMode(AttitudeMode.HOLD, orientation);
    }

    @Override
    public boolean requestStage() {
        if (isWrenchCarried() || ship.dockingState().nextStage(state.stage()) >= ship.design().stageCount()) {
            return false;
        }
        stageRequested = true;
        return true;
    }

    @Override
    public boolean setLandingLegs(boolean deployed) {
        var legs = state.landingLegs();
        var damaged = state.damagedParts();
        if (!isActive() || !legs.hasWorkingLegs(damaged)) {
            return false;
        }
        if (!deployed && joints.hasGroundContact(state, false)) {
            if (ship.getFirstPassenger() instanceof ServerPlayer pilot) {
                pilot.displayClientMessage(Component.translatable("flight.blockspaceprogram.landing_legs_grounded"), true);
            }
            return false;
        }
        legs.request(deployed, damaged);
        ship.setRetractedLandingLegs(legs.retracted());
        return true;
    }

    @Override
    public boolean setSolarPanels(boolean deployed) {
        var sound = deployed ? BlockSpaceProgram.SOLAR_PANEL_DEPLOY : BlockSpaceProgram.SOLAR_PANEL_RETRACT;
        if (!isActive() || !state.solarPanels().request(deployed, state.damagedParts(), panel -> solarPanelSound(panel, sound))) {
            return false;
        }
        refreshSolarPower(ship.level().getGameTime());
        syncSolarPanels();
        return true;
    }

    private void refreshSolarPower(long tick) {
        if (state.solarPanels().refreshDue(tick)) {
            sampleSolarPower(tick, orbitClock.applyAsLong(body.subLevel().getLevel().getServer()) / 20.0);
        }
    }

    private void sampleSolarPower(long tick, double orbitSeconds) {
        var pose = body.subLevel().logicalPose();
        if (joints.articulated()) {
            state.solarPanels().refreshSegments(tick, node -> joints.body(node).subLevel().logicalPose().orientation(),
                    state.damagedParts(), () -> sunlight.direction(ship, vec(pose.position()), orbitSeconds));
        } else {
            state.solarPanels().refresh(tick, pose.orientation(), state.damagedParts(),
                    () -> sunlight.direction(ship, vec(pose.position()), orbitSeconds));
        }
    }

    private void syncSolarPanels() {
        var panels = state.solarPanels();
        ship.setSolarPanels(panels.deployed(), panels.broken());
    }

    private void solarPanelSound(ShipSolarPanel panel, Holder<SoundEvent> sound) {
        playShipSound(body.subLevel().getLevel(), sound, worldPoint(panel.node(), panel.root()), 0.8F, this::carries);
    }

    @Override
    public RemoteResult claimRemote(BooleanSupplier connection) {
        var result = claimRemoteForRead(connection);
        if (result == RemoteResult.CONNECTED) interruptRecovery();
        return result;
    }

    @Override
    public RemoteResult claimRemoteForRead(BooleanSupplier connection) {
        checkRemoteControl();
        if (controls.remote() == connection) {
            return RemoteResult.CONNECTED;
        }
        if (controls.remote() != null) {
            return RemoteResult.BUSY;
        }
        if (!hasRemoteTicketCapacity()) {
            return RemoteResult.TICKET_LIMIT;
        }
        controls.connect(connection);
        setRemoteTicket(true);
        return RemoteResult.CONNECTED;
    }

    @Override
    public boolean releaseRemote(BooleanSupplier connection) {
        if (!controls.releaseRemote(connection, recovery == null ? shipOrientation() : null)) {
            return false;
        }
        setRemoteTicket(false);
        return true;
    }

    private boolean hasRemoteTicketCapacity() {
        return flights.active.values().stream().filter(flight -> flight.remoteTicket).count()
                < ShipServerConfig.MAX_REMOTE_SHIPS.get();
    }

    private void checkRemoteControl() {
        if (controls.remote() != null && controls.checkConnection(recovery == null ? shipOrientation() : null)) {
            setRemoteTicket(false);
        }
    }

    private void setRemoteTicket(boolean active) {
        if (remoteTicket == active) {
            return;
        }
        if (active) {
            joints.ticket(REMOTE_TICKET, true);
        } else {
            joints.ticket(REMOTE_TICKET, false);
        }
        remoteTicket = active;
    }

    private void updateFlightEvents() {
        if (electricDepleted) {
            electricDepleted = false;
            postFlightEvent(ShipFlightEvent.Kind.ELECTRIC_DEPLETED, state.stage());
        }
        boolean debris = isDebris();
        if (restoring || debris && state.parachutes().mounts().isEmpty() && gridFins.mounts().isEmpty()) {
            return;
        }
        if (fuelDepleted && !debris) {
            fuelDepleted = false;
            postFlightEvent(ShipFlightEvent.Kind.FUEL_DEPLETED, state.stage());
        }
        long now = ship.level().getGameTime();
        long cutoff = now - LANDING_CONTACT_TICKS;
        var velocity = body.pipeline().getLinearVelocity(body.subLevel(), new Vector3d());
        boolean quiet = wrenchProtected();
        boolean trackMilestones = !quiet && !debris && !isInSpace() && !ship.isBenchmark();
        boolean slow = velocity.lengthSquared() <= LANDING_SPEED_SQUARED;
        if (joints.grounded()) {
            supportAt = now;
        }
        if (slow && supportAt <= cutoff && lastGroundProbe <= cutoff) {
            lastGroundProbe = now;
            if (supported(GroundContact.REACH)) {
                recordSupport(now, velocity.length());
            }
        }
        if (supportAt < cutoff) {
            // A settled body can miss one probe while Sable re-establishes contacts after loading its plot.
            if (landed && supportAt >= cutoff - LANDING_CONTACT_TICKS) {
                return;
            }
            if (assemblyPad != null && (velocity.y > 0 && !slow
                    || velocity.x * velocity.x + velocity.z * velocity.z > LANDING_SPEED_SQUARED
                    || !ship.level().getBlockState(assemblyPad).is(BlockSpaceProgram.LAUNCH_PAD.get()))) {
                assemblyPad = null;
            }
            if (!slow && assemblyPad == null) {
                airborne = true;
            }
            landed = false;
        } else if (slow) {
            assemblyPad = null;
            landed = true;
            if (airborne) {
                airborne = false;
                state.parachutes().recover();
                if (!debris) {
                    if (trackMilestones) {
                        ship.milestones().landed();
                        reportMilestone(Stage.LANDED, Stage.LANDED.captionWithDetails(
                                String.format(Locale.ROOT, "%.1f", touchdownSpeed)));
                    }
                    if (!quiet) {
                        postFlightEvent(ShipFlightEvent.Kind.LANDED, state.stage());
                    }
                }
                approachSpeed = 0;
                touchdownSpeed = 0;
            }
        }
        if (trackMilestones) {
            updateMilestones(supportAt >= cutoff || assemblyPad != null, velocity.y);
        }
    }

    private void recordSupport(long now, double contactSpeed) {
        if (airborne && supportAt < now - LANDING_CONTACT_TICKS) {
            touchdownSpeed = approachSpeed > 0 ? approachSpeed : contactSpeed;
        }
        supportAt = now;
    }

    private void updateMilestones(boolean supported, double verticalSpeed) {
        var progress = ship.milestones();
        if (supported) {
            progress.onGround();
        }
        if (progress.liftoff(airborne, verticalSpeed)) {
            reportMilestone(Stage.LIFTOFF, Stage.LIFTOFF.caption());
        }
        var dimension = ship.level().dimension().location();
        var profile = PlanetFlightProperties.profile(dimension);
        if (profile == null || !profile.flight().hasAtmosphere()) {
            previousMilestoneAltitude = Double.NaN;
            return;
        }
        double peak = progress.takeMaxQ(dimension);
        if (peak > 0) {
            reportMilestone(Stage.MAX_Q, Stage.MAX_Q.captionWithDetails(String.format(Locale.ROOT, "%.1f", peak / 1_000)));
        }
        var planet = profile.flight();
        double altitude = body.subLevel().logicalPose().position().y() - planet.seaLevel();
        double previous = previousMilestoneAltitude;
        previousMilestoneAltitude = altitude;
        var karman = profile.karmanLine();
        if (karman.isPresent() && progress.cross(dimension, Stage.KARMAN_LINE, previous, altitude, karman.get())) {
            reportMilestone(Stage.KARMAN_LINE, Stage.KARMAN_LINE.captionWithDetails(
                    String.format(Locale.ROOT, "%.2f", altitude / 1_000)));
        }
        if (progress.cross(dimension, Stage.LEFT_ATMOSPHERE, previous, altitude, planet.atmosphereTop())) {
            reportMilestone(Stage.LEFT_ATMOSPHERE, Stage.LEFT_ATMOSPHERE.caption());
        }
        if (progress.cross(dimension, Stage.REENTRY, previous, altitude, planet.atmosphereTop())) {
            reportMilestone(Stage.REENTRY, Stage.REENTRY.caption());
        }
    }

    private void reportMilestone(Stage stage, Component caption) {
        ShipMilestoneEvent.report(ship, stage, ship.level().dimension().location(), caption);
    }

    private void postFlightEvent(ShipFlightEvent.Kind kind, int stage) {
        NeoForge.EVENT_BUS.post(new ShipFlightEvent(ship, kind, stage));
    }

    private static void checkDocking(ServerLevel level) {
        var flights = LEVELS.get(level);
        if (flights == null || flights.frozenForWarp) {
            return;
        }
        var wrapping = WorldWrapping.in(level);
        var limits = ShipServerConfig.dockingLimits();
        var softLimits = ShipServerConfig.softCaptureLimits(limits);
        var candidates = new ArrayList<DockingShip>();
        for (var flight : flights.active.values()) {
            if (flight.isActive() && !flight.building() && !flight.isWrenchCarried()) {
                var ship = flight.dockingCandidate();
                if (ship != null) {
                    candidates.add(ship);
                }
            }
        }
        if (softLimits == null) {
            flights.timedOutDocking.clear();
        }
        if (!flights.rejectedDocking.isEmpty() || !flights.timedOutDocking.isEmpty()) {
            var byFlight = new IdentityHashMap<SableShipFlight, DockingShip>();
            candidates.forEach(candidate -> byFlight.put(candidate.flight, candidate));
            var warningRange = softLimits == null ? limits : softLimits;
            flights.rejectedDocking.keySet().removeIf(contact -> !contact.isAligned(byFlight, warningRange, wrapping));
            if (softLimits != null) {
                flights.timedOutDocking.removeIf(contact -> !contact.isWithinRange(byFlight, softLimits, wrapping));
            }
        }
        candidates.sort(Comparator.comparing((DockingShip candidate) -> candidate.flight.ship.getUUID()));
        if (!scanDocking(candidates, limits, wrapping, false) && softLimits != null
                && !SubLevelContainer.getContainer(level).physicsSystem().getPaused()) {
            scanDocking(candidates, softLimits, wrapping, true);
        }
    }

    private static boolean scanDocking(List<DockingShip> candidates, CaptureLimits limits, WorldWrapping.XAxis wrapping,
            boolean soft) {
        // Leave the exact distance check to the port centers, including contacts right on the soft limit.
        double distance = limits.distance() + (soft ? 1e-6 : 0);
        for (int i = 0; i < candidates.size(); i++) {
            var first = candidates.get(i);
            if (soft && first.flight.softCapture != null) {
                continue;
            }
            for (int j = i + 1; j < candidates.size(); j++) {
                var second = candidates.get(j);
                if (soft && second.flight.softCapture != null || !first.bounds.inflate(distance)
                        .intersects(wrapping.nearestCopy(first.motion.center(), second.bounds))) {
                    continue;
                }
                boolean firstPrimary = first.flight.isDockingPrimary(second.flight);
                var primary = firstPrimary ? first : second;
                var incoming = firstPrimary ? second : first;
                if (primary.flight.tryDocking(primary, incoming, limits, wrapping, soft)) {
                    if (!soft) {
                        return true;
                    }
                    break;
                }
            }
        }
        return false;
    }

    private boolean isDockingPrimary(SableShipFlight other) {
        return ShipDocking.isPrimary(ship.getUUID(), hasPilot(), mass(), other.ship.getUUID(), other.hasPilot(), other.mass());
    }

    @Nullable
    private DockingShip dockingCandidate() {
        ShipDesign design = ship.design();
        var ports = ship.dockingPorts();
        ShipDesign closed = dockingClosure.close(design, ports, ShipJoints.configuredLimit(), ship.registryAccess());
        if (closed != design) {
            var link = closed.links().get(design.links().size());
            int node = link.first().node();
            Vec3 contact = worldPoint(node, design.nodes().get(node).point(link.first().anchor()));
            updateGraph(closed, state.stage(), ship.dockingState());
            playShipSound(body.subLevel().getLevel(), BlockSpaceProgram.SHIP_DOCK, contact, 0.9F, this::carries);
            design = closed;
            ports = ship.dockingPorts();
        }
        if (ports.isEmpty()) {
            return null;
        }
        var motion = motion();
        return new DockingShip(this, design, motion, worldBounds(), ports.stream()
                .map(port -> samplePort(port, motion(joints.body(port.key().node())))).toList());
    }

    private boolean tryDocking(DockingShip primary, DockingShip incoming, CaptureLimits limits, WorldWrapping.XAxis wrapping,
            boolean soft) {
        var rejection = dockingCountLimit(primary.layout, incoming.layout);
        for (var first : primary.ports) {
            for (var second : incoming.ports) {
                var frame = dockingFrame(first, second, limits, wrapping, incoming.layout.hasHull());
                if (frame == null) {
                    continue;
                }
                var contact = DockingContact.of(this, first.port().key(), incoming.flight, second.port().key());
                if (rejection != null) {
                    rejectDocking(primary, incoming, contact, rejection, null);
                    continue;
                }
                if (soft && flights.timedOutDocking.contains(contact)) {
                    continue;
                }
                try {
                    var plan = prepareDocking(primary, incoming, frame, first.port(), second.port(), contact, wrapping);
                    if (plan == null) {
                        continue;
                    }
                    cancelEdits();
                    incoming.flight.cancelEdits();
                    if (soft) {
                        new SoftCapture(primary, incoming, first.port(), second.port(), contact, frame, wrapping).start();
                    } else {
                        dock(primary, incoming, frame, first.port(), plan, wrapping);
                    }
                    return true;
                } catch (RuntimeException error) {
                    LOGGER.warn("Could not dock ships {} and {}", ship.getUUID(), incoming.flight.ship.getUUID(), error);
                    return false;
                }
            }
        }
        return false;
    }

    @Nullable
    private static PartPose dockingFrame(PositionedPort first, PositionedPort second, CaptureLimits limits,
            WorldWrapping.XAxis wrapping, boolean incomingHull) {
        return ShipDocking.capture(first.port(), second.port(), second.relativeTo(first), wrapping.delta(first.position(), second.position()),
                second.velocity().subtract(first.velocity()), limits, incomingHull);
    }

    @Nullable
    private static Component dockingCountLimit(ShipDesign primary, ShipDesign incoming) {
        int parts = primary.partCount() + incoming.partCount();
        int maxParts = ShipServerConfig.MAX_MERGED_PARTS.get();
        if (parts > maxParts) {
            return Component.translatable("docking.blockspaceprogram.parts_limit", parts, maxParts);
        }
        int hulls = primary.hullNodeCount() + incoming.hullNodeCount();
        int maxHulls = ShipServerConfig.MAX_MERGED_HULL_NODES.get();
        if (hulls > maxHulls) {
            return Component.translatable("docking.blockspaceprogram.hulls_limit", hulls, maxHulls);
        }
        long blocks = (long) primary.hullBlockCount() + incoming.hullBlockCount();
        int maxBlocks = ShipServerConfig.MAX_MERGED_HULL_BLOCKS.get();
        if (blocks > maxBlocks) {
            return Component.translatable("docking.blockspaceprogram.blocks_limit", blocks, maxBlocks);
        }
        int nodes = primary.nodes().size() + incoming.nodes().size();
        if (nodes > ShipDesign.MAX_MERGED_NODES) {
            return Component.translatable("docking.blockspaceprogram.nodes_limit", nodes, ShipDesign.MAX_MERGED_NODES);
        }
        int stages = primary.stageCount() + incoming.stageCount();
        int maxStages = ShipServerConfig.MAX_MERGED_STAGES.get();
        return stages > maxStages ? Component.translatable("docking.blockspaceprogram.stages_limit", stages, maxStages) : null;
    }

    private void rejectDocking(DockingShip primary, DockingShip incoming, DockingContact contact, Component message,
            @Nullable DockingLayoutKey layout) {
        boolean alreadyWarned = flights.rejectedDocking.containsKey(contact);
        flights.rejectedDocking.put(contact, layout);
        if (!alreadyWarned) {
            for (var candidate : List.of(primary, incoming)) {
                candidate.flight.riders().forEach(rider -> rider.player().displayClientMessage(message, true));
                candidate.flight.hullRiders(candidate.layout).forEach(rider -> rider.player().displayClientMessage(message, true));
            }
        }
    }

    @Nullable
    private DockingPlan prepareDocking(DockingShip primary, DockingShip incoming, PartPose frame, Port first, Port second,
            DockingContact contact, WorldWrapping.XAxis wrapping) {
        var other = incoming.flight;
        var level = body.subLevel().getLevel();
        var ownDocking = ship.dockingState();
        var peerDocking = other.ship.dockingState();
        var damage = state.dockedDamage(other.state);
        int jointLimit = ShipJoints.configuredLimit();
        var key = new DockingLayoutKey(primary.layout, incoming.layout, frame, damage, ownDocking.released(), peerDocking.released(),
                jointLimit);
        if (key.equals(flights.rejectedDocking.get(contact))) {
            return null;
        }
        int offset = primary.layout.nodes().size();
        var layout = ShipDocking.merge(primary.layout, incoming.layout, frame, first, second);
        if (layout == null) {
            return null;
        }
        var bounds = layout.bounds();
        double length = Math.max(bounds.getXsize(), Math.max(bounds.getYsize(), bounds.getZsize()));
        int maxLength = ShipServerConfig.MAX_MERGED_LENGTH.get();
        if (length > maxLength) {
            rejectDocking(primary, incoming, contact, Component.translatable("docking.blockspaceprogram.length_limit",
                    length, maxLength), key);
            return null;
        }
        if (!layout.isValidLayout()) return null;
        var ownState = ownDocking.snapshot(primary.layout, state.stage(), ship.dockingIdentity());
        var peerState = peerDocking.snapshot(incoming.layout, other.state.stage(), other.ship.dockingIdentity());
        var docking = ownState.merge(peerState, offset);
        layout = ShipDocking.closeAlignedPorts(layout, damage, docking.released());
        var jointProblem = ShipJoints.check(layout, jointLimit);
        if (jointProblem != null) {
            rejectDocking(primary, incoming, contact, jointProblem.message(), key);
            return null;
        }
        if (!fitsDockedLayout(layout, offset, other, wrapping)) return null;
        int bytes = layout.flightLayoutBytes(level.registryAccess());
        if (bytes > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            rejectDocking(primary, incoming, contact, Component.translatable("docking.blockspaceprogram.layout_limit",
                    bytes, ShipDesign.MAX_FLIGHT_LAYOUT_BYTES), key);
            return null;
        }
        return new DockingPlan(layout, docking, damage);
    }

    private void dock(DockingShip primary, DockingShip incoming, PartPose frame, Port first, DockingPlan plan,
            WorldWrapping.XAxis wrapping) {
        var other = incoming.flight;
        if (!ShipServerConfig.incrementalBuild(plan.layout)) {
            var next = spawn(ship, body.subLevel().getLevel(), plan.layout,
                    state.docked(plan.layout, other.state, plan.damage, plan.docking),
                    vector(worldPoint(Vec3.ZERO)), primary.motion.orientation(), BuildMode.PER_BLOCK, joints.docked(other.joints));
            finishDocking(primary, incoming, frame, first, plan, wrapping, next, primary.motion.orientation());
            return;
        }
        var saved = joints.docked(other.joints);
        hold();
        other.hold();
        Runnable release = () -> {
            releaseHold();
            other.releaseHold();
        };
        SableShipBuilds.submit(ship, plan, plan.layout, plan.damage,
                aero -> state.docked(plan.layout, other.state, plan.damage, plan.docking, aero),
                null, saved, () -> isActive() && other.isActive() && ship.design() == primary.layout
                        && other.ship.design() == incoming.layout, job -> {
                    var rotation = motion().orientation();
                    var next = job.publish(vector(worldPoint(Vec3.ZERO)), rotation);
                    release.run();
                    finishDocking(primary, incoming, frame, first, plan, wrapping, next, rotation);
                    // A crossing during construction still has to be observed by takeAscents().
                    next.previousHandoffY = previousHandoffY;
                }, release);
    }

    private void finishDocking(DockingShip primary, DockingShip incoming, PartPose frame, Port first, DockingPlan plan,
            WorldWrapping.XAxis wrapping, SableShipFlight next, Quaterniond orientation) {
        var other = incoming.flight;
        var level = body.subLevel().getLevel();
        int offset = primary.layout.nodes().size();
        var layout = plan.layout;
        try {
            var subLevel = next.body.subLevel();
            var center = subLevel.logicalPose().position();
            var dynamics = next.joints.sample(level.getGameTime(), next.state);
            var reference = dynamics == null ? center : vector(next.worldPoint(vec(dynamics.center())));
            var total = momentum(reference, wrapping).add(other.momentum(reference, wrapping));
            var inverse = dynamics == null ? subLevel.getMassTracker().getInverseInertiaTensor() : dynamics.inverse();
            var spin = total.spin(inverse, orientation);
            var velocity = total.velocity(next.mass()).add(spin.cross(center.sub(reference, new Vector3d()), new Vector3d()));
            next.setMotion(new Motion(vec(center), vec(velocity), orientation, vec(spin)));
        } catch (RuntimeException error) {
            next.removeBodyNow();
            throw error;
        }

        next.pilotInput.copyFrom(pilotInput);
        next.stageRequested = stageRequested;
        next.airborne = airborne;
        next.landed = landed;
        next.gridFins.inherit(gridFins, 0);
        next.gridFins.inherit(other.gridFins, gridFins.mounts().size());
        next.wrenchProtectionUntil = Math.max(wrenchProtectionUntil, other.wrenchProtectionUntil);
        next.rendezvousTarget = rendezvousTarget;
        next.aligningPorts = aligningPorts;
        if (other.ship.getUUID().equals(rendezvousTarget)) {
            next.clearRendezvous();
        }
        var existing = riders();
        var standing = hullRiders(primary.layout);
        var incomingStanding = other.hullRiders(incoming.layout);
        int reference = ShipControlReference.merge(ship.controlReference(), other.ship.controlReference(), offset);
        ship.useFlightFragment(layout, next);
        ship.setDockingState(plan.docking);
        ship.setControlReference(reference);
        ship.milestones().merge(other.ship.milestones());
        detach();
        next.attach();
        existing.forEach(rider -> next.moveRider(rider.player(), rider.seat()));
        other.riders().forEach(rider -> next.moveRider(rider.player(), rider.seat().atNode(rider.seat().node() + offset)));
        standing.forEach(rider -> next.moveHullRider(rider.player(), rider.node(), rider.local()));
        incomingStanding.forEach(rider -> next.moveHullRider(rider.player(), offset + rider.node(), frame.point(rider.local())));
        other.removeForOrbit();
        removeBodyNow();
        playShipSound(level, BlockSpaceProgram.SHIP_DOCK, next.worldPoint(first.key().node(), first.center()), 0.9F, next::carries);
    }

    private boolean fitsDockedLayout(ShipDesign layout, int offset, SableShipFlight other, WorldWrapping.XAxis wrapping) {
        var level = body.subLevel().getLevel();
        var positions = new ArrayList<Double>();
        for (var reading : jointReadings()) positions.add(reading.position());
        for (var reading : other.jointReadings()) positions.add(reading.position());
        var frames = JointFrames.inShip(layout, positions);
        for (int index = offset; index < layout.nodes().size(); index++) {
            var local = layout.nodes().get(index).bounds();
            var frame = frames.at(index);
            var center = worldPoint(vec(frame.point(vector(local.getCenter()))));
            AABB world = new AABB(center, center);
            for (double x : new double[]{local.minX, local.maxX}) {
                for (double y : new double[]{local.minY, local.maxY}) {
                    for (double z : new double[]{local.minZ, local.maxZ}) {
                        Vec3 corner = worldPoint(vec(frame.point(new Vector3d(x, y, z))));
                        world = world.minmax(new AABB(corner, corner));
                    }
                }
            }
            // Ports can touch other colliders at their surfaces.
            AABB interior = world.deflate(1.0e-6);
            if (!level.getWorldBorder().isWithinBounds(world) || world.minY < level.getMinBuildHeight()
                    || level.getBlockCollisions(null, interior).iterator().hasNext()) {
                return false;
            }
            for (var neighbor : Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(interior))) {
                if (joints.find(neighbor) == null && other.joints.find(neighbor) == null && !neighbor.isRemoved()
                        && wrapping.nearestCopy(world.getCenter(), neighbor.boundingBox().toMojang()).intersects(interior)) {
                    return false;
                }
            }
        }
        return true;
    }

    ShipDesign layout() {
        return ship.design();
    }

    @Nullable
    UUID owner() {
        return ship.owner();
    }

    void armDocking() {
        ship.setDockingState(new ShipDockingState(ship.dockingState().stages(), Set.of()));
    }

    boolean releaseDocking(int index) {
        var layout = layout();
        if (building() || isWrenchCarried() || index < 0 || index >= layout.links().size() || !layout.links().get(index).docking()) {
            return false;
        }
        cancelEdits();
        var cuts = Set.of(index);
        var components = layout.components(cuts);
        var link = layout.links().get(index);
        int pilotPod = hasPilot() ? ship.assignedSeat(ship.getFirstPassenger()).node() : 0;
        var pilotComponent = components.stream().filter(parts -> parts.contains(pilotPod)).findFirst().orElseThrow();
        var endpoint = pilotComponent.contains(link.first().node()) ? link.first() : link.second();
        var docking = ship.dockingState().release(new PortKey(endpoint.node(), endpoint.marker()));
        cutLinks(layout, cuts, components, state.stage(), docking, false);
        return true;
    }

    private void updateGraph(ShipDesign updated, int stage, ShipDockingState docking) {
        cancelEdits();
        state = state.withGraph(updated, stage, docking);
        ship.setFlightDesign(updated);
        ship.setDockingState(docking);
        syncStatus(true);
    }

    @Nullable
    private ShipFlightEvent advanceStage() {
        ShipDesign design = ship.design();
        int stage = ship.dockingState().nextStage(state.stage());
        if (stage >= design.stageCount() || body.subLevel().isRemoved()) {
            return null;
        }
        cancelEdits();
        Set<Integer> cuts = new HashSet<>();
        Vec3 separation = Vec3.ZERO;
        for (int index = 0; index < design.links().size(); index++) {
            var link = design.links().get(index);
            if (link.separable() && link.separationStage() == stage) {
                cuts.add(index);
                int node = link.first().node();
                separation = separation.add(worldPoint(node, design.nodes().get(node).point(link.first().anchor())));
            }
        }
        List<UUID> separatedShipIds = List.of();
        if (cuts.isEmpty()) {
            state.setStage(stage, ship.dockingState());
            syncStatus(false);
        } else {
            var level = body.subLevel().getLevel();
            Vec3 position = separation.scale(1.0 / cuts.size());
            var passengers = level.players().stream().filter(this::carries).toList();
            separatedShipIds = cutLinks(design, cuts, design.components(cuts), stage, ship.dockingState(), true);
            if (!separatedShipIds.isEmpty() || cuts.stream().map(design.links()::get).anyMatch(link ->
                    EnvelopeFairings.isLobe(design.nodes().get(link.first().node()))
                            || EnvelopeFairings.isLobe(design.nodes().get(link.second().node())))) {
                playShipSound(level, BlockSpaceProgram.SHIP_STAGE_SEPARATE, position, 1, passengers::contains);
            }
        }
        return new ShipFlightEvent(ship, ShipFlightEvent.Kind.STAGE_CHANGED, ship.activeStage(), separatedShipIds);
    }

    private List<UUID> cutLinks(ShipDesign design, Set<Integer> cuts, List<List<Integer>> components, int stage,
            ShipDockingState docking, boolean staged) {
        if (components.size() == 1) {
            updateGraph(design.withoutLinks(cuts), stage, docking);
            return List.of();
        }
        var level = body.subLevel().getLevel();
        var pilot = seatedPilot();
        var riders = riders();
        var standing = hullRiders(design);
        int reference = ship.controlReference();
        int[] componentForPart = new int[design.nodes().size()];
        Arrays.fill(componentForPart, -1);
        List<Fragment> fragments = new ArrayList<>(components.size());
        var shellDebris = new ArrayList<Integer>();
        try {
            for (var component : components) {
                if (component.size() == 1 && EnvelopeFairings.isLobe(design.nodes().get(component.getFirst()))) {
                    shellDebris.add(component.getFirst());
                    continue;
                }
                int index = fragments.size();
                var members = new ArrayList<>(component);
                for (int part : members) {
                    componentForPart[part] = index;
                }
                var original = docking.rootIn(members);
                int root = original == null ? members.getFirst() : original.root();
                members.remove(Integer.valueOf(root));
                members.addFirst(root);
                var owner = index == 0 ? ship : new AssembledShipEntity(BlockSpaceProgram.ASSEMBLED_SHIP.get(), level);
                if (index != 0) {
                    if (original != null && original.identity().isPresent()) {
                        owner.restoreDockingIdentity(original.identity().get());
                    } else {
                        owner.inheritOwner(ship);
                        owner.inheritLaunchPad(ship, root);
                    }
                    owner.milestones().merge(ship.milestones());
                }
                // A hull fragment stays on the block grid even if its root pod is tilted or off-grid.
                boolean hasHull = members.stream().anyMatch(member -> design.nodes().get(member).hull() != null);
                boolean keepOrigin = index == 0 && (!design.hasHull() || hasHull);
                var frame = original != null && !hasHull ? design.nodes().get(root).pose() : keepOrigin ? PartPose.ROOT
                        : new PartPose(BlockPos.containing(design.nodes().get(root).bounds().getCenter()).multiply(4),
                                PartPose.ROOT.rotation());
                int[] indices = ShipDesign.indices(design.nodes().size(), members);
                var projection = docking.project(indices, stage, design.stageCount());
                var layout = design.subset(members, cuts, frame, projection.stageCount(), projection::mapStage);
                var source = motion(joints.body(root));
                var orientation = new Quaterniond(source.orientation())
                        .mul(new Quaterniond(PartPose.orientation(frame.rotation()))).normalize();
                var fragmentState = state.fragment(layout, members, indices, projection.stage(), projection.state());
                var next = spawn(owner, level, layout, fragmentState, vector(worldPoint(root, frame.position())), orientation,
                        BuildMode.PER_BLOCK, joints.fragment(indices));
                next.gridFins.inheritFragment(gridFins, indices);
                next.airborne = airborne;
                next.wrenchProtectionUntil = wrenchProtectionUntil;
                fragments.add(new Fragment(next, layout, indices, projection.state(), frame));
                var center = next.body.subLevel().logicalPose().position();
                var offset = center.sub(vector(source.center()), new Vector3d());
                var linear = vector(source.angularVelocity()).cross(offset).add(vector(source.velocity()));
                next.setMotion(new Motion(vec(center), vec(linear), orientation, source.angularVelocity()));
            }
            for (int index : cuts) {
                var link = design.links().get(index);
                int first = componentForPart[link.first().node()];
                int second = componentForPart[link.second().node()];
                if (first >= 0 && second >= 0 && first != second) {
                    var node = design.nodes().get(link.first().node());
                    var normal = node.pose().rotation().rotate(link.first().normal());
                    var from = fragments.get(first);
                    var to = fragments.get(second);
                    double impulse = SEPARATION_SPEED / (1 / from.flight.mass() + 1 / to.flight.mass());
                    int a = link.first().node();
                    int b = link.second().node();
                    var rotation = joints.body(a).subLevel().logicalPose().orientation();
                    var push = rotation.transform(new Vector3d(normal.getStepX(), normal.getStepY(), normal.getStepZ())).mul(impulse);
                    var anchor = worldPoint(a, node.point(link.first().anchor()));
                    from.flight.push(from.indices[a], anchor, push.negate(new Vector3d()));
                    to.flight.push(to.indices[b], anchor, push);
                }
            }
            for (int index = 1; index < fragments.size(); index++) {
                var fragment = fragments.get(index);
                var owner = fragment.flight.ship;
                owner.useFlightFragment(fragment.layout, fragment.flight);
                owner.setDockingState(fragment.docking);
                owner.setControlReference(ShipControlReference.remap(reference, fragment.indices));
                if (!level.addFreshEntity(owner)) {
                    throw new IllegalStateException("Unable to spawn separated ship");
                }
            }
        } catch (RuntimeException error) {
            for (var fragment : fragments) {
                if (fragment.flight.ship != ship) {
                    fragment.flight.ship.discard();
                }
                fragment.flight.removeBodyNow();
            }
            throw error;
        }

        var primary = fragments.getFirst();
        primary.flight.rendezvousTarget = rendezvousTarget;
        if (aligningPorts != null) {
            int portNode = primary.indices[aligningPorts.own().node()];
            if (portNode < 0) {
                primary.flight.clearRendezvous();
            } else {
                primary.flight.aligningPorts = new PortPair(aligningPorts.own().at(portNode), aligningPorts.target());
            }
        }
        primary.flight.landed = landed;
        if (pilot != null && componentForPart[ship.assignedSeat(pilot).node()] == 0) {
            primary.flight.pilotInput.copyForSeparation(pilotInput);
        }
        if (pilot != null && (maneuverPilot == null || maneuverPilot.equals(pilot.getUUID()))) {
            var pilotFlight = fragments.get(componentForPart[ship.assignedSeat(pilot).node()]).flight;
            pilotFlight.inheritManeuverAfterSeparation(this);
            if (pilotFlight != primary.flight) {
                primary.flight.clearManeuverGuidance(null);
            }
        }
        ship.useFlightFragment(primary.layout, primary.flight);
        ship.setDockingState(primary.docking);
        ship.setControlReference(ShipControlReference.remap(reference, primary.indices));
        detach();
        primary.flight.attach();
        for (var rider : riders) {
            var seat = rider.seat();
            var fragment = fragments.get(componentForPart[seat.node()]);
            fragment.flight.moveRider(rider.player(), seat.atNode(fragment.indices[seat.node()]));
        }
        for (var rider : standing) {
            var fragment = fragments.get(componentForPart[rider.node()]);
            fragment.flight.moveHullRider(rider.player(), fragment.indices[rider.node()], fragment.frame.localPoint(rider.local()));
        }
        for (int node : shellDebris) {
            if (!state.isDamaged(node)) {
                ejectShell(level, node, design.nodes().get(node));
            }
        }
        removeBodyNow();
        if (reference != ShipControlReference.PILOT_SEAT) {
            for (var fragment : fragments) {
                if (fragment.flight.ship.controlReference() == ShipControlReference.PILOT_SEAT) {
                    fragment.flight.ship.queueControlReferenceLost();
                }
            }
        }
        if (staged) {
            for (int index = 1; index < fragments.size(); index++) {
                var fragment = fragments.get(index);
                int command = state.recoveryCommand(fragment.indices, stage);
                if (command >= 0) fragment.flight.beginRecovery(pilot, command);
            }
        }
        cleanupDebris(level);
        return fragments.subList(1, fragments.size()).stream().map(fragment -> fragment.flight.ship.getUUID()).toList();
    }

    private void inheritManeuverAfterSeparation(SableShipFlight source) {
        maneuver = source.maneuver;
        maneuverPilot = source.maneuverPilot;
        maneuverExpiresAt = source.maneuverExpiresAt;
        controls.setManeuverDirection(maneuver.direction());
        if (controls != source.controls) {
            controls.inheritManeuverThrottle(source.controls);
            if (source.controls.attitudeMode() == AttitudeMode.MANEUVER && maneuver.direction() != null) {
                selectAttitudeMode(AttitudeMode.MANEUVER);
            }
        }
    }

    private void ejectShell(ServerLevel level, int index, ShipDesign.Node node) {
        var previous = motion(joints.body(index));
        var shell = node.shell();
        var center = shell.sampleCenter();
        var worldCenter = worldPoint(index, node.point(new Vec3(center.x(), center.y(), center.z())));
        var rotation = new Quaterniond(previous.orientation()).mul(new Quaterniond(PartPose.orientation(node.pose().rotation())));
        var radial = rotation.transform(new Vector3d(0, 0, 1));
        var axis = rotation.transform(new Vector3d(0, 1, 0));
        var velocity = previous.velocity().add(previous.angularVelocity().cross(worldCenter.subtract(previous.center())))
                .add(vec(radial).scale(SEPARATION_SPEED));
        var spin = FairingSeparation.spin(axis, radial, SEPARATION_SPEED, center.y()).add(vector(previous.angularVelocity()));
        level.addFreshEntity(ShellDebris.create(level, shell, worldCenter, rotation, velocity, spin));
    }

    static void skipShipPlots(ClipContext ray) {
        // With projection disabled Sable keeps the center ray in terrain coordinates.
        ((ClipContextExtension) ray).sable$setDoNotProject(true);
    }

    private void push(int node, Vec3 worldAnchor, Vector3dc worldImpulse) {
        var body = joints.body(node);
        var subLevel = body.subLevel();
        var pose = subLevel.logicalPose();
        var mass = subLevel.getMassTracker();
        var impulse = pose.orientation().transformInverse(worldImpulse, new Vector3d());
        var arm = pose.transformPositionInverse(vector(worldAnchor)).sub(mass.getCenterOfMass());
        // Rapier installs the new mass at the first step. Convert with the available mass and inertia.
        var angular = pose.orientation().transform(mass.getInverseInertiaTensor().transform(arm.cross(impulse)));
        body.pipeline().addLinearAndAngularVelocity(subLevel, worldImpulse.mul(mass.getInverseMass(), new Vector3d()), angular);
    }

    private static void cleanupDebris(ServerLevel level) {
        var flights = LEVELS.get(level);
        if (flights == null) {
            return;
        }
        int distance = level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE) ? 0 : ShipServerConfig.DISTANCE.get();
        long lifetime = ShipServerConfig.debrisLifetimeTicks();
        double rangeSquared = (double) distance * distance;
        var wrapping = WorldWrapping.in(level);
        var debris = flights.active.values().stream()
                .filter(flight -> !flight.ship.isBenchmark() && flight.isDebris() && !flight.body.subLevel().isRemoved()
                        && !flight.isWrenchCarried())
                .toList();
        List<SableShipFlight> remaining = new ArrayList<>();
        for (var flight : debris) {
            var center = vec(flight.body.subLevel().logicalPose().position());
            boolean expired = lifetime > 0 && level.getGameTime() - flight.ship.debrisSince() >= lifetime;
            boolean tooFar = distance > 0 && !level.players().isEmpty() && level.players().stream().noneMatch(player -> {
                var position = Sable.HELPER.projectOutOfSubLevel(level, player.position());
                return wrapping.delta(center, position).lengthSqr() <= rangeSquared;
            });
            if (expired || tooFar) {
                flight.ship.discard();
            } else {
                remaining.add(flight);
            }
        }
        int excess = remaining.size() - ShipServerConfig.MAX_DEBRIS.get();
        if (excess > 0) {
            remaining.sort(Comparator.comparingLong((SableShipFlight flight) -> flight.ship.debrisSince())
                    .thenComparing(flight -> flight.ship.getUUID()));
            for (int index = 0; index < excess; index++) {
                remaining.get(index).ship.discard();
            }
        }
    }

    private Vector3dc gravityAt(@Nullable PlanetFlightProperties planet, Vector3dc position) {
        if (orbitalGravity != null) {
            return vector(orbitalGravity.apply(vec(position)));
        }
        return planet == null ? flights.baseGravity : new Vector3d(0, -planet.gravityAt(position.y()), 0);
    }

    private static double relativeDensity(ServerLevel level, @Nullable PlanetFlightProperties planet, Vector3dc position) {
        return planet == null ? Math.max(0, DimensionPhysicsData.getAirPressure(level, position))
                : planet.relativeDensityAt(position.y());
    }

    static double referenceAirDensity(ServerLevel level) {
        return relativeDensity(level, null, new Vector3d(0, level.getSeaLevel(), 0)) * STANDARD_AIR_DENSITY;
    }

    static double referenceGravity(ServerLevel level) {
        return DimensionPhysicsData.getGravity(level).length();
    }

    private double probePower() {
        if (ship.getFirstPassenger() instanceof ServerPlayer pilot && ship.isProbePilot(pilot) && ship.isPilot(pilot)) {
            return ship.design().nodes().get(ship.assignedSeat(pilot).node()).controlPower();
        }
        return 0;
    }

    private void updateProbePower(double generation, double watts) {
        if (!(ship.getFirstPassenger() instanceof ServerPlayer pilot) || !ship.isProbePilot(pilot)) {
            probePowerLost = false;
            return;
        }
        if (!ship.isPilot(pilot)) {
            if (!probePowerLost) {
                stopProbeControls();
            }
            probePowerLost = true;
            return;
        }
        boolean powered = generation >= watts || state.remainingElectric() > 0;
        if (!powered && !probePowerLost) {
            stopProbeControls();
            pilot.displayClientMessage(Component.translatable("remote.blockspaceprogram.power_lost"), true);
        }
        probePowerLost = !powered;
    }

    private void step(double seconds) {
        var subLevel = body.subLevel();
        var pipeline = body.pipeline();
        var pose = subLevel.logicalPose();
        var orientation = pose.orientation();
        checkRemoteControl();
        var profile = PlanetFlightProperties.profile(subLevel.getLevel().dimension().location());
        var planet = profile == null ? null : profile.flight();
        double pressure = relativeDensity(subLevel.getLevel(), planet, pose.position());
        relativeAirDensity = (float) pressure;
        double density = pressure * (planet == null ? STANDARD_AIR_DENSITY : planet.seaLevelDensity());
        var linearVelocity = pipeline.getLinearVelocity(subLevel, new Vector3d());
        dynamicPressure = (float) (0.5 * density * linearVelocity.lengthSquared());
        var panels = state.solarPanels();
        var damage = state.damagedParts();
        if (panels.step(seconds, dynamicPressure, damage, panel -> solarPanelSound(panel, BlockSpaceProgram.SOLAR_PANEL_BREAK))) {
            syncSolarPanels();
            ship.setPropulsionEffects(state.firingEngines(), state.rcsOpenings(), relativeAirDensity, dynamicPressure, true);
        }
        long gameTick = subLevel.getLevel().getGameTime();
        var dynamics = joints.sample(gameTick, state);
        var rootPhysics = dynamics == null ? state : joints.sections().getFirst().state();
        refreshSolarPower(gameTick);
        double generation = state.generation();
        double controlPower = probePower();
        updateProbePower(generation, controlPower);
        int throttleKeys = pilotInput.throttleKeys();
        if ((rendezvousTarget != null || controls.attitudeMode().needsTarget()) && lastRendezvousTick != gameTick) {
            lastRendezvousTick = gameTick;
            updateRendezvous();
        }
        if (lastManeuverTick != gameTick && !isDebris() && (throttleKeys & CUTOFF) == 0) {
            // Resolve the maneuver before the first impulse of this tick.
            tickManeuver(seatedPilot(), gameTick);
        }
        var gravityVector = gravityAt(planet, pose.position());
        double gravity = gravityVector.length();
        double mass = dynamics == null ? subLevel.getMassTracker().getMass() : dynamics.mass();
        var angularVelocity = pipeline.getAngularVelocity(subLevel, new Vector3d());
        double speedSquared = supportSpeed.sample(joints.grounded(), pose.position(), linearVelocity, seconds);
        settledSeconds = stationary(speedSquared, angularVelocity.lengthSquared())
                ? Math.min(1, settledSeconds + seconds) : 0;
        if (wrenchCarry != null) {
            state.charge(generation, seconds);
            if (joints.articulated()) joints.step(seconds, damage);
            stepWrenchCarry(wrenchCarry, linearVelocity, angularVelocity, gravityVector, seconds);
            return;
        }
        var drag = new Vector3d();
        Vector3d windward = null;
        double speed = 0;
        if (density > 0 && linearVelocity.lengthSquared() > 0) {
            windward = orientation.transformInverse(linearVelocity, new Vector3d());
            speed = windward.length();
            windward.div(speed);
            double force = rootPhysics.aerodynamics().dragForce(windward, density, speed,
                    subLevel.getMassTracker().getMass() * speed / seconds);
            drag.set(windward).mul(-force);
        }
        if (airborne && linearVelocity.y < 0 && supportAt < subLevel.getLevel().getGameTime() - LANDING_CONTACT_TICKS
                && (approachSpeed == 0 || linearVelocity.lengthSquared() > LANDING_SPEED_SQUARED)) {
            // Retain an approach sample before the solver stops a body with no collision-cell callback.
            approachSpeed = linearVelocity.length();
        }
        if (!wrenchProtected() && planet != null && planet.hasAtmosphere() && !isDebris() && !ship.isBenchmark()) {
            ship.milestones().samplePressure(subLevel.getLevel().dimension().location(), dynamicPressure,
                    linearVelocity.y > 0, seconds);
        }
        double heatMultiplier = profile == null ? ReentryTemperature.DEFAULT_MULTIPLIER : profile.reentryHeatMultiplier();
        if (rootPhysics.updateHeating(windward, density, speed, heatMultiplier, seconds)) {
            reentryWindward.set(windward);
        } else {
            reentryWindward.zero();
        }
        var massData = subLevel.getMassTracker();
        var origin = body.plotOrigin();
        var center = new Vector3d(massData.getCenterOfMass()).sub(origin.getX(), origin.getY(), origin.getZ());
        var fins = gridFins.step(planet != null && planet.hasAtmosphere() && !isInSpace(), landed, seconds, density,
                orientation, linearVelocity, angularVelocity, center, damage, dynamics);
        ship.setGridFinsDeployed(gridFins.deployed());
        var combinedDrag = drag.add(fins.drag(), new Vector3d());
        var parachuteForce = new Vector3d();
        var parachuteMoment = new Vector3d();
        stepParachutes(body, planet, pressure, density, seconds, linearVelocity, angularVelocity, combinedDrag.length(),
                parachuteForce, parachuteMoment);
        double hoverAcceleration = 0;
        double maxUpAcceleration = 0;
        double maxThrustToWeight = 0;
        if (controls.needsThrustEstimate()) {
            var available = orientation.transform(state.availableThrust(controlPower));
            var totalDrag = combinedDrag.add(parachuteForce, new Vector3d());
            hoverAcceleration = -gravityVector.y() - orientation.transform(totalDrag).y / mass;
            maxUpAcceleration = available.y / mass;
            maxThrustToWeight = gravity > 0 ? available.length() / (mass * gravity) : 0;
        }
        double throttle = controls.resolveThrottle(throttleKeys, linearVelocity.y, hoverAcceleration, maxUpAcceleration, maxThrustToWeight);
        var pilotToShip = ship.pilotToShipRotation();
        // The local physics velocity omits the orbital frame's translation around the planet.
        var attitudeVelocity = orbitalGravity == null ? linearVelocity : vector(orbitalVelocity).add(linearVelocity);
        double wheelTorque = state.wheelTorque();
        boolean damp = dampsUnattended(wheelTorque);
        var attitudeMode = controls.effectiveAttitudeMode(damp);
        var attitudePosition = orbitalPosition != null && attitudeMode.tracksNormalOrRadial()
                ? vector(orbitalPosition.apply(vec(pose.position()))) : FlightAttitudeDirections.SURFACE_UP;
        boolean rcsEnabled = controls.rcsEnabled() && !damp;
        var controlCenter = dynamics == null ? center : dynamics.center();
        var inertia = dynamics == null ? massData.getInertiaTensor() : dynamics.inertia();
        var inverse = dynamics == null ? massData.getInverseInertiaTensor() : dynamics.inverse();
        var wheel = new AttitudeRateController.Authority(inertia, pilotToShip, wheelTorque,
                AttitudeRateController.JetTorque.NONE);
        var limits = new AttitudeRateController.Limits(Math.toRadians(ShipServerConfig.ATTITUDE_STOP_DEGREES.get()),
                Math.toRadians(ShipServerConfig.ATTITUDE_RATE_CAP_DEGREES_PER_SECOND.get()));
        int keys = pilotInput.heldKeys();
        int reference = ship.controlReference() < 0 ? ship.pilotSeatNode() : ship.controlReference();
        var controlSpin = dynamics == null || reference < 0 ? angularVelocity
                : pipeline.getAngularVelocity(joints.body(reference).subLevel(), new Vector3d());
        var attitude = controls.prepareAttitude(keys, orientation, attitudePosition, attitudeVelocity, controlSpin,
                seconds, limits, pilotToShip, attitudeMode);
        double ratedPower = wheelTorque > 0 ? state.wheelPower() : 0;
        var usage = new AttitudeRateController.WheelUsage(ratedPower, inverse, wheel);
        var translation = controls.resolveTranslation(keys);
        if (translation.lengthSquared() > 0) {
            // Keys and CC continue to request full translation along their combined direction.
            translation.normalize();
        }
        if (controls.throttleMode() == ThrottleMode.MANEUVER && (throttleKeys & (CUTOFF | TRANSLATION_KEYS)) == 0
                && maneuverTranslation.lengthSquared() > 0) {
            new Quaterniond(orientation).mul(pilotToShip).transformInverse(maneuverTranslation, translation);
        }
        var steering = new ShipFlightState.Steering(rcsEnabled, controlCenter, pilotToShip.transform(translation),
                wheel, usage, attitude, damp, fins.actuators());
        var burn = state.burn(controls.enginesOn() ? throttle : 0, Math.min(1, pressure), seconds, generation, controlPower, steering,
                joints.demand(SeatPower.forPassengers(ship, seconds)));
        if (joints.articulated()) joints.step(seconds, damage);
        updateProbePower(generation, controlPower);
        fuelDepleted |= burn.depletion().fuel();
        electricDepleted |= burn.depletion().electric();
        var impulse = burn.impulse();
        var moment = burn.moment();
        thrust = impulse.length() / seconds;
        if (!isDebris() && (thrust > 0 || burn.rcsImpulse().lengthSquared() > 0)) {
            // Trajectory samples are stamped after the orbital clock advances at the end of the server tick.
            long endTick = orbitClock.applyAsLong(subLevel.getLevel().getServer()) + 1;
            var propulsiveImpulse = impulse.add(burn.rcsImpulse(), new Vector3d());
            maneuver.record(endTick, orientation.transform(propulsiveImpulse).div(mass));
        }

        boolean lifting = orientation.transform(impulse, new Vector3d()).dot(gravityVector)
                < -mass * gravity * gravity * seconds;
        if (dynamics != null) {
            stepSegments(dynamics, planet, heatMultiplier, seconds, lifting, linearVelocity, angularVelocity,
                    windward, drag, parachuteForce, parachuteMoment);
            restoring = false;
            return;
        }
        // Side forces steer the body but are not a commanded maneuver burn.
        impulse.add(burn.sideImpulse()).fma(seconds, parachuteForce);
        moment.add(burn.sideMoment()).fma(seconds, parachuteMoment);
        moment.sub(center.cross(impulse, new Vector3d()));
        impulse.add(burn.rcsImpulse());
        moment.add(burn.rcsMoment().sub(center.cross(burn.rcsImpulse(), new Vector3d()))).add(burn.wheelImpulse());
        boolean powered = impulse.lengthSquared() > 0 || moment.lengthSquared() > 0;
        if (orbitalGravity != null || planet != null) {
            // Apply only the difference from Sable's gravity, in the body's axes.
            var correction = gravityVector.sub(flights.baseGravity, new Vector3d());
            powered |= orbitalGravity != null && correction.lengthSquared() > 0;
            impulse.fma(massData.getMass() * seconds, orientation.transformInverse(correction));
        }
        // Allow the small downward velocity Sable can acquire before the restored ship is attached.
        double loadFallSpeed = restoring && angularVelocity.lengthSquared() < DISASSEMBLY_SPIN * DISASSEMBLY_SPIN
                ? 2 * flights.baseGravity.length() * GAME_TICK_SECONDS : 0;
        powered |= landingGear.addImpulse(joints.sections().getFirst(), state, center, linearVelocity, angularVelocity,
                gravityVector, lifting, wrenchProtected(), loadFallSpeed, seconds, impulse, moment);
        if (windward != null) {
            double torqueTime = seconds * ShipServerConfig.AERO_TORQUE_MULTIPLIER.get();
            state.aerodynamics().addDragMoment(windward, drag, center, torqueTime, moment);
        }
        impulse.fma(seconds, combinedDrag);
        moment.fma(seconds, fins.moment());
        // The destination has its own gravity. Carry only the acceleration from the ship's applied forces.
        orientation.transform(impulse, nonGravityAcceleration).div(mass * seconds)
                .add(flights.baseGravity).sub(gravityVector);
        applyImpulse(body, impulse, moment, powered);
        restoring = false;
    }

    private void applyImpulse(ShipCollisionBody body, Vector3d impulse, Vector3d moment, boolean powered) {
        var subLevel = body.subLevel();
        var pipeline = body.pipeline();
        var orientation = subLevel.logicalPose().orientation();
        var massData = subLevel.getMassTracker();
        if (impulse.lengthSquared() > 0 || moment.lengthSquared() > 0) {
            if (restoring) {
                // Rapier uses the restored mass and inertia after its next step. Apply the equivalent
                // velocity change now, using the already rebuilt ship mass instead of the plot defaults.
                var velocityChange = orientation.transform(impulse.mul(massData.getInverseMass()));
                var spinChange = orientation.transform(massData.getInverseInertiaTensor().transform(moment));
                pipeline.addLinearAndAngularVelocity(subLevel, velocityChange, spinChange);
            } else {
                pipeline.applyLinearAndAngularImpulse(subLevel, impulse, moment, powered);
            }
        }
    }

    /** The controller works in root axes. The solver takes one impulse pair per plot in that plot's axes. */
    private void stepSegments(JointDynamics dynamics, @Nullable PlanetFlightProperties planet, double heatMultiplier,
            double seconds, boolean lifting, Vector3dc rootVelocity, Vector3dc rootSpin, @Nullable Vector3dc rootWind,
            Vector3dc rootDrag, Vector3d parachuteForce, Vector3d parachuteMoment) {
        nonGravityAcceleration.zero();
        for (var section : joints.sections()) {
            var part = section.body();
            var plot = part.subLevel();
            var pose = plot.logicalPose();
            var rotation = pose.orientation();
            int node = section.members().getFirst();
            var local = dynamics.body(node);
            var load = dynamics.load(node);
            var impulse = load.linear(local);
            var moment = load.angular(local);
            var center = local.center();
            var physical = section.state();
            var pipeline = part.pipeline();
            var velocity = part == body ? rootVelocity : pipeline.getLinearVelocity(plot, new Vector3d());
            var spin = part == body ? rootSpin : pipeline.getAngularVelocity(plot, new Vector3d());
            var windward = rootWind;
            var drag = rootDrag;
            if (part != body) {
                double pressure = relativeDensity(plot.getLevel(), planet, pose.position());
                double density = pressure * (planet == null ? STANDARD_AIR_DENSITY : planet.seaLevelDensity());
                double speed = velocity.length();
                windward = density > 0 && speed > 0 ? rotation.transformInverse(velocity, new Vector3d()).div(speed) : null;
                drag = windward == null ? new Vector3d() : windward.mul(-physical.aerodynamics().dragForce(windward,
                        density, speed, local.mass() * speed / seconds), new Vector3d());
                if (physical.updateHeating(windward, density, speed, heatMultiplier, seconds)) {
                    reentryWindward.set(local.frame().rotation().transform(windward, new Vector3d()));
                }
                stepParachutes(part, planet, pressure, density, seconds, velocity, spin, drag.length(),
                        parachuteForce.zero(), parachuteMoment.zero());
            }
            impulse.fma(seconds, parachuteForce);
            moment.fma(seconds, parachuteMoment.sub(center.cross(parachuteForce, new Vector3d())));
            var gravity = gravityAt(planet, pose.position());
            boolean powered = impulse.lengthSquared() > 0 || moment.lengthSquared() > 0;
            double fall = restoring && spin.lengthSquared() < DISASSEMBLY_SPIN * DISASSEMBLY_SPIN
                    ? 2 * flights.baseGravity.length() * GAME_TICK_SECONDS : 0;
            powered |= section.gear().addImpulse(section, state, center, velocity, spin,
                    gravity, lifting, wrenchProtected(), fall, seconds, impulse, moment);
            if (windward != null) {
                physical.aerodynamics().addDragMoment(windward, drag, center,
                        seconds * ShipServerConfig.AERO_TORQUE_MULTIPLIER.get(), moment);
            }
            impulse.fma(seconds, drag);
            nonGravityAcceleration.add(rotation.transform(impulse, new Vector3d()));
            if (orbitalGravity != null || planet != null) {
                var correction = gravity.sub(flights.baseGravity, new Vector3d());
                powered |= orbitalGravity != null && correction.lengthSquared() > 0;
                impulse.fma(local.mass() * seconds, rotation.transformInverse(correction));
            }
            applyImpulse(part, impulse, moment, powered);
        }
        nonGravityAcceleration.div(dynamics.mass() * seconds);
    }

    private void stepWrenchCarry(ShipWrenchCarry carry, Vector3dc velocity, Vector3dc spin,
            Vector3dc gravity, double seconds) {
        var subLevel = body.subLevel();
        var pose = subLevel.logicalPose();
        var orientation = pose.orientation();
        var mass = subLevel.getMassTracker();
        var origin = body.plotOrigin();
        var center = new Vector3d(mass.getCenterOfMass()).sub(origin.getX(), origin.getY(), origin.getZ());
        boolean lowering = carry.operator == null;
        Vector3d targetVelocity;
        if (lowering) {
            targetVelocity = ShipCarryMotion.lower(velocity);
        } else {
            double height = Math.min(carry.startHeight + ShipServerConfig.CARRY_MAX_HEIGHT.get(),
                    Math.max(carry.target.y, carry.clearanceHeight(orientation)));
            var target = new Vec3(carry.target.x, height, carry.target.z);
            var error = WorldWrapping.in(subLevel.getLevel()).delta(worldPoint(carry.grab), target);
            var arm = orientation.transform(vector(carry.grab).sub(center));
            targetVelocity = ShipCarryMotion.follow(vector(error), arm, spin, ShipServerConfig.CARRY_MAX_SPEED.get());
        }
        var acceleration = ShipCarryMotion.acceleration(velocity, targetVelocity, ShipServerConfig.CARRY_MAX_ACCELERATION.get(), seconds);
        // The base gravity is the acceleration Sable will apply in this substep.
        var impulse = orientation.transformInverse(acceleration.sub(flights.baseGravity)).mul(mass.getMass() * seconds);
        var angularAcceleration = ShipCarryMotion.angularAcceleration(orientation, carry.orientation, spin, seconds);
        var moment = mass.getInertiaTensor().transform(orientation.transformInverse(angularAcceleration)).mul(seconds);
        landingGear.addImpulse(joints.sections().getFirst(), state, center, velocity, spin, gravity, !lowering, true, 0,
                seconds, impulse, moment);
        body.pipeline().applyLinearAndAngularImpulse(subLevel, impulse, moment, true);
        restoring = false;
    }

    private void stepParachutes(ShipCollisionBody body, @Nullable PlanetFlightProperties planet, double pressure,
            double density, double seconds,
            Vector3dc linearVelocity, Vector3dc angularVelocity, double bodyDrag, Vector3d force, Vector3d moment) {
        var mounts = state.parachutes().mounts();
        if (mounts.isEmpty()) {
            return;
        }
        var subLevel = body.subLevel();
        var pose = subLevel.logicalPose();
        var level = subLevel.getLevel();
        var mass = subLevel.getMassTracker();
        var origin = body.plotOrigin();
        var center = new Vector3d(mass.getCenterOfMass()).sub(origin.getX(), origin.getY(), origin.getZ());
        var velocity = pose.orientation().transformInverse(linearVelocity, new Vector3d());
        var spin = pose.orientation().transformInverse(angularVelocity, new Vector3d());
        var docking = ship.dockingState();
        for (var mount : mounts) {
            if (joints.body(mount.node) != body) continue;
            boolean armed = mount.stage >= 0 && docking.actionStage(mount.node, state.stage()) >= mount.stage;
            boolean disabled = landed || state.isDamaged(mount.node);
            var arm = mount.point.sub(center, new Vector3d());
            // Wind at the attachment includes its motion as the body rotates.
            var airVelocity = spin.cross(arm, new Vector3d()).add(velocity);
            double speed = airVelocity.length();
            double height = Double.POSITIVE_INFINITY;
            if (armed && !disabled && pressure > 0 && mount.deployment.readyForFull()) {
                var position = pose.transformPosition(mount.point.add(origin.getX(), origin.getY(), origin.getZ(), new Vector3d()));
                height = heightAboveGround(level, planet, position);
            }
            var previous = mount.deployment;
            mount.deployment = previous.advance(mount.performance, armed, disabled, pressure, speed, height, seconds);
            var phase = mount.deployment.phase();
            if (phase != previous.phase() && (phase == ParachuteDeployment.Phase.SEMI_OPEN
                    || phase == ParachuteDeployment.Phase.FULL_OPEN)) {
                playShipSound(level, BlockSpaceProgram.SHIP_PARACHUTE_OPEN, worldPoint(mount.node, vec(mount.point)), 0.8F, this::carries);
            }
            double area = mount.deployment.dragArea(mount.performance);
            if (area > 0 && density > 0 && speed > 0) {
                var direction = airVelocity.div(speed);
                var lever = arm.cross(direction, new Vector3d());
                double inverseMassAtMount = mass.getInverseMass()
                        + lever.dot(mass.getInverseInertiaTensor().transform(new Vector3d(lever)));
                double drag = Math.min(0.5 * density * speed * speed * area, speed / (seconds * inverseMassAtMount));
                direction.mul(-drag);
                force.add(direction);
                moment.add(mount.point.cross(direction, new Vector3d()));
            }
        }
        double speed = velocity.length();
        if (speed > 0) {
            // All parachutes share the braking budget left after hull drag.
            double braking = -force.dot(velocity) / speed;
            double remaining = Math.max(0, mass.getMass() * speed / seconds - bodyDrag);
            if (braking > remaining) {
                force.mul(remaining / braking);
                moment.mul(remaining / braking);
            }
        }
    }

    private static double heightAboveGround(ServerLevel level, @Nullable PlanetFlightProperties planet, Vector3dc point) {
        double ground = LandingReport.ground(level, WorldWrapping.in(level), point.x(), point.z());
        if (Double.isNaN(ground)) ground = planet == null ? level.getSeaLevel() : planet.seaLevel();
        return point.y() - ground;
    }

    private record Fragment(SableShipFlight flight, ShipDesign layout, int[] indices, ShipDockingState docking, PartPose frame) {}

    private record DockingPlan(ShipDesign layout, ShipDockingState docking, BitSet damage) {}

    private record DockingShip(SableShipFlight flight, ShipDesign layout, Motion motion, AABB bounds, List<PositionedPort> ports) {
        @Nullable PositionedPort port(PortKey key) {
            return ports.stream().filter(port -> port.port().key().equals(key)).findFirst().orElse(null);
        }
    }

    private record DockingContact(SableShipFlight first, PortKey firstPort, SableShipFlight second, PortKey secondPort) {
        static DockingContact of(SableShipFlight first, PortKey firstPort, SableShipFlight second, PortKey secondPort) {
            return first.ship.getUUID().compareTo(second.ship.getUUID()) < 0
                    ? new DockingContact(first, firstPort, second, secondPort)
                    : new DockingContact(second, secondPort, first, firstPort);
        }

        boolean isAligned(Map<SableShipFlight, DockingShip> candidates, CaptureLimits limits, WorldWrapping.XAxis wrapping) {
            var a = candidates.get(first);
            var b = candidates.get(second);
            if (a == null || b == null) {
                return false;
            }
            var start = a.port(firstPort);
            var end = b.port(secondPort);
            return start != null && end != null && ShipDocking.capture(start.port(), end.port(), end.relativeTo(start),
                    wrapping.delta(start.position(), end.position()), Vec3.ZERO, limits) != null;
        }

        boolean isWithinRange(Map<SableShipFlight, DockingShip> candidates, CaptureLimits limits, WorldWrapping.XAxis wrapping) {
            var a = candidates.get(first);
            var b = candidates.get(second);
            if (a == null || b == null) {
                return false;
            }
            var start = a.port(firstPort);
            var end = b.port(secondPort);
            if (start == null || end == null) {
                return false;
            }
            return first.isDockingPrimary(second)
                    ? dockingFrame(start, end, limits, wrapping, b.layout.hasHull()) != null
                    : dockingFrame(end, start, limits, wrapping, a.layout.hasHull()) != null;
        }
    }

    private record DockingLayoutKey(ShipDesign primary, ShipDesign incoming, PartPose frame, BitSet damage,
                                    Set<PortKey> primaryReleased, Set<PortKey> incomingReleased, int jointLimit) {}

    private static final class SoftCapture {
        private final DockingShip primary;
        private final DockingShip incoming;
        private final Port firstPort;
        private final Port secondPort;
        private final DockingContact contact;
        private final Quaterniondc alignment;
        private final boolean canSwapPrimary;
        private final WorldWrapping.XAxis wrapping;
        private double remaining = ShipServerConfig.SOFT_CAPTURE_SECONDS.get();

        SoftCapture(DockingShip primary, DockingShip incoming, Port firstPort, Port secondPort,
                DockingContact contact, PartPose frame, WorldWrapping.XAxis wrapping) {
            this.primary = primary;
            this.incoming = incoming;
            this.firstPort = firstPort;
            this.secondPort = secondPort;
            this.contact = contact;
            this.alignment = new Quaterniond(PartPose.orientation(frame.rotation())).normalize();
            this.canSwapPrimary = !primary.layout.hasHull() || ShipDocking.hullAligned(frame);
            this.wrapping = wrapping;
        }

        void start() {
            primary.flight.softCapture = this;
            incoming.flight.softCapture = this;
            primary.flight.ship.setSoftCapture(incoming.flight.ship.getUUID(), new PortPair(firstPort.key(), secondPort.key()));
            incoming.flight.ship.setSoftCapture(primary.flight.ship.getUUID(), new PortPair(secondPort.key(), firstPort.key()));
        }

        void stop(boolean timedOut) {
            primary.flight.softCapture = null;
            incoming.flight.softCapture = null;
            primary.flight.ship.setSoftCapture(null, null);
            incoming.flight.ship.setSoftCapture(null, null);
            if (timedOut) {
                primary.flight.flights.timedOutDocking.add(contact);
            }
        }

        void step(double seconds, boolean afterStep) {
            if (ShipServerConfig.SOFT_CAPTURE_DISTANCE.get() == 0 || !canPull(primary, firstPort)
                    || !canPull(incoming, secondPort) || !canSwapPrimary && !primary.flight.isDockingPrimary(incoming.flight)) {
                stop(false);
                return;
            }
            double maxSpeed = Math.max(ShipServerConfig.SOFT_CAPTURE_SPEED.get(), ShipServerConfig.DOCK_SPEED.get());
            var firstBody = primary.flight.joints.body(firstPort.key().node());
            var secondBody = incoming.flight.joints.body(secondPort.key().node());
            var firstMotion = motion(firstBody);
            var secondMotion = motion(secondBody);
            var first = primary.flight.samplePort(firstPort, firstMotion);
            var second = incoming.flight.samplePort(secondPort, secondMotion);
            if (!afterStep || second.velocity().distanceToSqr(first.velocity()) > maxSpeed * maxSpeed) {
                var nearestSecond = wrapping.nearestCopy(first.position(), second.position());
                var a = primary.flight.softCaptureBody(firstMotion, first, Vec3.ZERO);
                var b = incoming.flight.softCaptureBody(secondMotion, second, nearestSecond.subtract(second.position()));
                SoftCaptureDynamics.Pull pull;
                if (afterStep) {
                    // Rotation and contact forces during the solver step can change port speed again.
                    pull = SoftCaptureDynamics.limitSpeed(a, b, maxSpeed);
                } else {
                    double duration = Math.min(seconds, remaining);
                    // Avoid an extra solver step from rounding at an exact multiple of the step size.
                    remaining = remaining <= seconds + 1e-9 ? 0 : remaining - seconds;
                    pull = SoftCaptureDynamics.pull(a, b, alignment, duration, maxSpeed);
                }
                applySoftCapture(firstBody, firstMotion.orientation(), pull.first());
                applySoftCapture(secondBody, secondMotion.orientation(), pull.second());
            }
            if (afterStep && remaining <= 0) {
                stop(true);
            }
        }

        private static boolean canPull(DockingShip candidate, Port port) {
            var flight = candidate.flight;
            return flight.isActive() && !flight.isWrenchCarried() && flight.ship.design() == candidate.layout
                    && flight.ship.dockingPorts().contains(port);
        }
    }

    private PositionedPort samplePort(Port port, Motion motion) {
        return ShipDocking.place(port, motion.center(), worldPoint(port.key().node(), Vec3.ZERO), motion.velocity(),
                motion.angularVelocity(), motion.orientation());
    }

    private SoftCaptureDynamics.Body softCaptureBody(Motion motion, PositionedPort port, Vec3 offset) {
        var mass = joints.body(port.port().key().node()).subLevel().getMassTracker();
        return new SoftCaptureDynamics.Body(vector(motion.center().add(offset)), vector(port.position().add(offset)),
                vector(port.velocity()), motion.orientation(), vector(motion.angularVelocity()), mass.getInverseMass(),
                mass.getInverseInertiaTensor());
    }

    private static void applySoftCapture(ShipCollisionBody body, Quaterniondc orientation, SoftCaptureDynamics.Impulse impulse) {
        body.pipeline().applyLinearAndAngularImpulse(body.subLevel(), orientation.transformInverse(impulse.linear()),
                orientation.transformInverse(impulse.angular()), true);
    }

    private static Vec3 vec(Vector3dc value) {
        return new Vec3(value.x(), value.y(), value.z());
    }

    private static Vector3d vector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }

    public record Motion(Vec3 center, Vec3 velocity, Quaterniond orientation, Vec3 angularVelocity) {
        Motion shifted(Vec3 displacement, Vec3 velocityChange) {
            return new Motion(center.add(displacement), velocity.add(velocityChange), orientation, angularVelocity);
        }

        Motion advance(double seconds) {
            var spin = angularVelocity;
            var rotation = new Quaterniond(orientation).integrate(seconds, spin.x, spin.y, spin.z).normalize();
            return new Motion(center.add(velocity.scale(seconds)), velocity, rotation, spin);
        }
    }

    static final class HeldMotion {
        private Motion initial;
        private double elapsed;

        HeldMotion(Motion initial) {
            this.initial = initial;
        }

        Motion advance(double seconds) {
            elapsed += seconds;
            return initial.advance(elapsed);
        }

        Motion shift(Vec3 displacement, Vec3 velocityChange) {
            // Only time after this instant should use the new frame's velocity.
            initial = initial.advance(elapsed).shifted(displacement, velocityChange);
            elapsed = 0;
            return initial;
        }
    }

    /** Keep the authoritative source and its riders visible until the replacement can be committed.
     * During the solver step each held body is isolated at its own empty plot address. */
    private static final class HeldPlot {
        private final ShipCollisionBody body;
        private final HeldMotion trajectory;

        HeldPlot(ShipCollisionBody body) {
            this.body = body;
            trajectory = new HeldMotion(motion(body));
        }

        void isolate() {
            var plot = body.subLevel();
            if (plot.isRemoved()) return;
            body.pipeline().resetVelocity(plot);
            body.pipeline().teleport(plot, body.isolationPosition(), trajectory.initial.orientation());
        }

        void advance(double seconds) {
            var plot = body.subLevel();
            if (plot.isRemoved()) return;
            var next = trajectory.advance(seconds);
            var pipeline = body.pipeline();
            pipeline.teleport(plot, vector(next.center()), next.orientation());
            pipeline.resetVelocity(plot);
            pipeline.addLinearAndAngularVelocity(plot, vector(next.velocity()), vector(next.angularVelocity()));
            plot.updateBoundingBox();
        }
    }

    public record RendezvousTarget(Vec3 separation, Vec3 relativeVelocity, @Nullable Craft craft) {}

    private record Crew(ServerPlayer player, @Nullable ShipSeat seat, Vec3 position, Vec3 velocity, float yaw, float pitch,
            boolean standing, int node) {}

    private record Rider(ServerPlayer player, ShipSeat seat) {}

    private record Dismount(ServerPlayer player, Vec3 position) {}

    private record PartImpact(SableShipJoints.Section section, GroundContact.Box bounds, BlockPos otherCell, Vector3dc point, double depth) {}

    private record SweptImpact(ShipImpact.SweepContact geometry, @Nullable ShipFlightState.HullImpactBox hull,
                               @Nullable BlockPos partCell) {}

    private record HullRider(ServerPlayer player, int node, Vec3 local) {}

    private record ImpactMotion(Pose3dc currentPose, Pose3dc previousPose, Vector3dc linear, Vector3dc angular,
                                double spinSpeed) {
        static ImpactMotion capture(SubLevelPhysicsSystem physics, ServerSubLevel subLevel) {
            var pose = subLevel.logicalPose();
            var linear = physics.getPipeline().getLinearVelocity(subLevel, new Vector3d());
            var angular = physics.getPipeline().getAngularVelocity(subLevel, new Vector3d());
            var box = subLevel.getPlot().getBoundingBox();
            var center = pose.rotationPoint();
            double x = Math.max(Math.abs(box.minX() - center.x()), Math.abs(box.maxX() + 1 - center.x()));
            double y = Math.max(Math.abs(box.minY() - center.y()), Math.abs(box.maxY() + 1 - center.y()));
            double z = Math.max(Math.abs(box.minZ() - center.z()), Math.abs(box.maxZ() + 1 - center.z()));
            double radius = Math.sqrt(x * x + y * y + z * z) + ShipImpact.REACH;
            return new ImpactMotion(pose, new Pose3d(pose), linear, angular, angular.length() * radius);
        }

        double speedBound() {
            return linear.length() + spinSpeed;
        }

        double closingSpeed(Vector3dc point, Vector3dc normal, Vector3d previousPoint) {
            // Measure the previous velocity of the same point on the rigid body.
            currentPose.transformPositionInverse(point, previousPoint);
            previousPose.transformPosition(previousPoint);
            return ShipImpact.closingSpeed(linear, angular, previousPose.position(), previousPoint, normal);
        }
    }

    private static final class Flights {
        final Vector3dc baseGravity;
        // Iterate controls once per ship. Plot interactions may target any rigid segment.
        final Map<ServerSubLevel, SableShipFlight> active = new IdentityHashMap<>();
        final Map<ServerSubLevel, HeldPlot> held = new IdentityHashMap<>();
        final Map<ServerSubLevel, SableShipFlight> plots = new IdentityHashMap<>();
        final Set<SableShipFlight> recovering = new HashSet<>();
        final Map<UUID, SableShipFlight> wrenchCarriers = new HashMap<>();
        final Map<AssembledShipEntity, ShipExplosionBatch> explosions = new IdentityHashMap<>();
        final Map<DockingContact, DockingLayoutKey> rejectedDocking = new HashMap<>();
        final Set<DockingContact> timedOutDocking = new HashSet<>();
        final Map<ServerSubLevel, ImpactMotion> impactMotions = new IdentityHashMap<>();
        double fastestImpactMotion;
        boolean frozenForWarp;
        boolean pausedBeforeWarp;

        Flights(Vector3dc baseGravity) {
            this.baseGravity = baseGravity;
        }

        void stepSoftCaptures(double seconds, boolean afterStep) {
            for (var flight : active.values()) {
                var capture = flight.softCapture;
                if (capture != null && capture.primary.flight == flight) {
                    capture.step(seconds, afterStep);
                }
            }
        }

        void captureImpactMotion(SubLevelPhysicsSystem physics) {
            var level = physics.getLevel();
            impactMotions.clear();
            fastestImpactMotion = 0;
            boolean penetrate = ShipServerConfig.IMPACT_PENETRATION_SECONDS.get() > 0;
            if (active.isEmpty()) {
                return;
            }
            boolean probeOtherShips = active.values().stream().anyMatch(flight -> Double.isFinite(flight.state.weakestHullImpact(penetrate)));
            var bodies = probeOtherShips ? SubLevelContainer.getContainer(level).getAllSubLevels() : plots.keySet();
            // Capture each substep after the ship's forces, before the solver changes its velocity.
            for (var subLevel : bodies) {
                if (!subLevel.isRemoved() && !held.containsKey(subLevel)) {
                    var motion = ImpactMotion.capture(physics, subLevel);
                    impactMotions.put(subLevel, motion);
                    fastestImpactMotion = Math.max(fastestImpactMotion, motion.speedBound());
                }
            }
        }

        void checkForWrecks() {
            List<SableShipFlight> wrecks = null;
            for (var flight : active.values()) {
                var subLevel = flight.body.subLevel();
                if (!subLevel.isRemoved() && currentImpactBounds(subLevel).maxY < subLevel.getLevel().getMinBuildHeight()) {
                    if (wrecks == null) {
                        wrecks = new ArrayList<>();
                    }
                    wrecks.add(flight);
                } else {
                    flight.outOfWorld = false;
                }
            }
            // Removing a wreck detaches it from active flights.
            if (wrecks != null) {
                wrecks.forEach(SableShipFlight::rescueCrew);
            }
        }
    }
}
