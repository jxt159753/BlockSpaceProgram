package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.AirMass;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldBlock;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Propellant, part damage, and the ship-local locations at which the flight systems act. */
final class ShipFlightState {
    private static final double MASSLESS_FRAGMENT_DRY_MASS = 0.01;
    private static final AABB FULL_BLOCK = new AABB(0, 0, 0, 1, 1, 1);
    private final ShipDesign design;
    private final List<Engine> engines = new ArrayList<>();
    private List<ShipRcs.Thruster> rcsThrusters;
    @Nullable private JointDynamics dynamics;
    private List<Engine> restEngines;
    private List<ShipRcs.Thruster> restThrusters;
    private final BitSet firingEngines = new BitSet();
    private final double[] rcsOpenings;
    private final List<Tank> tanks = new ArrayList<>();
    private final ShipParachutes parachutes;
    private final FuelTransfer fuelTransfer;
    private final BitSet recoveryNodes = new BitSet();
    private final BitSet aboveReserve = new BitSet();
    private final double[] fuel;
    private final double[] committedFuel;
    private final double[] electric;
    private final double[] electricCapacity;
    private final double[] partWheelTorque;
    private final double[] partWheelPower;
    private final double[] groupFuel;
    private final PropellantFlow supply;
    private final ImpactPart[] impactParts;
    private final ImpactRegion[] impactRegions;
    private final BitSet penetrationTargets = new BitSet();
    private final Map<BlockPos, Cell> cells;
    private final Map<BlockPos, SolidBlock> hull;
    private final List<AirMass> shellMass = new ArrayList<>();
    private final BitSet shells = new BitSet();
    private final List<GroundContact.Box> collisionBoxes = new ArrayList<>();
    private final List<HullImpactBox> hullImpactBoxes = new ArrayList<>();
    private final double[] hullResistance;
    private final double weakestHullSurface;
    private final Vec3 seat;
    private AeroProjection aerodynamics;
    private final ReentryHeating reentry;
    private final double weakestPart;
    private final boolean debris;
    private final BitSet seatedNodes = new BitSet();
    private final BitSet damagedParts;
    private final ShipLandingLegs landingLegs;
    private final ShipSolarPanels solarPanels;
    private final BitSet pendingDamage = new BitSet();
    private final ImpactHit[] pendingImpacts;
    private boolean fuelMassDirty;
    private double weakestHullImpact;
    private int stage;
    private BitSet ignitedNodes;
    private ShipEngineSettings engineSettings;
    private List<ShipRcs.Thruster> suppliedRcs = List.of();
    private List<ShipRcs.Firing> fullRcsOpenings = List.of();
    private AttitudeRateController.JetTorque rcsTorque = AttitudeRateController.JetTorque.NONE;
    @Nullable private RcsRequest lastRcsRequest;
    private ShipRcs.Command lastRcsCommand = ShipRcs.Command.IDLE;
    private double demand;

    ShipFlightState(ShipDesign design, ShipPropellantData saved, BitSet savedDamage, int stage) {
        this(design, saved, savedDamage, stage, ShipDockingState.EMPTY, new BitSet());
    }

    ShipFlightState(ShipDesign design, ShipPropellantData saved, BitSet savedDamage, int stage,
            ShipDockingState docking, BitSet retractedLegs) {
        this(design, saved, savedDamage, stage, docking, retractedLegs, ShipEngineSettings.EMPTY);
    }

    ShipFlightState(ShipDesign design, ShipPropellantData saved, BitSet savedDamage, int stage,
            ShipDockingState docking, BitSet retractedLegs, ShipEngineSettings engineSettings) {
        this(design, saved, savedDamage, stage, docking, retractedLegs, engineSettings, null);
    }

    ShipFlightState(ShipDesign design, ShipPropellantData saved, BitSet savedDamage, int stage,
            ShipDockingState docking, BitSet retractedLegs, ShipEngineSettings engineSettings, @Nullable AeroProjection prepared) {
        this.design = design;
        this.engineSettings = engineSettings;
        int count = design.nodes().size();
        parachutes = new ShipParachutes(design);
        landingLegs = new ShipLandingLegs(design, retractedLegs);
        fuel = new double[count];
        electric = new double[count];
        electricCapacity = new double[count];
        partWheelTorque = new double[count];
        partWheelPower = new double[count];
        groupFuel = new double[count];
        supply = new PropellantFlow(count);
        impactParts = new ImpactPart[count];
        impactRegions = new ImpactRegion[count];
        pendingImpacts = new ImpactHit[count];
        hullResistance = new double[count];
        Arrays.fill(hullResistance, Double.POSITIVE_INFINITY);
        setStage(stage, docking);
        damagedParts = savedDamage.get(0, count);
        int[] groups = StagePerformance.tankGroups(design);
        double[] capacities = new double[count];
        rcsThrusters = ShipRcs.mounts(design, groups);
        rcsOpenings = new double[rcsThrusters.size()];
        double dryMass = design.nodes().stream().mapToDouble(ShipDesign.Node::dryMass).sum();
        if (!Double.isFinite(dryMass)) {
            throw new IllegalArgumentException("A flying ship needs finite dry mass");
        }
        // A zero-mass fragment still needs a valid rigid body once its fuel is gone.
        double extraMass = flightDryMass(dryMass) - dryMass;
        double weakest = Double.POSITIVE_INFINITY;
        cells = new LinkedHashMap<>();
        var hullBlocks = new LinkedHashMap<BlockPos, SolidBlock>();
        for (int index = 0; index < count; index++) {
            var node = design.nodes().get(index);
            var impactCells = new ArrayList<GroundContact.Box>();
            var properties = node.properties();
            partWheelTorque[index] = properties == null ? 0 : properties.wheelTorque();
            partWheelPower[index] = properties == null ? 0 : properties.wheelPower();
            int group = groups[index];
            double capacity = StagePerformance.fuelCapacity(node);
            capacities[index] = capacity;
            fuel[index] = ShipPropellantData.initialAmount(saved.fuel(), count, index, capacity, isDamaged(index));
            electricCapacity[index] = isDamaged(index) ? 0 : StagePerformance.electricCapacity(node);
            electric[index] = ShipPropellantData.initialAmount(saved.electric(), count, index, electricCapacity[index], isDamaged(index));

            if (node.shell() != null) {
                shells.set(index);
                addShellMass(node);
            } else if (node.hull() != null) {
                int part = index;
                var storage = new LinkedHashMap<BlockPos, Double>();
                double remaining = fuel[index];
                BlockPos origin = node.hullOrigin();
                double unassigned = node.hull().unassignedFuelPerBlock(capacity);
                node.hull().forEach((pos, material) -> {
                    BlockPos cell = origin.offset(pos);
                    double fraction = capacity > 0 ? (material.fuelCapacity() + unassigned) / capacity : 0;
                    hullBlocks.put(cell, new SolidBlock(material.state(), material.mass() + remaining * fraction));
                    var shape = material.state().getCollisionShape(EmptyBlockGetter.INSTANCE, cell);
                    var unit = boxAt(cell, FULL_BLOCK);
                    // Penetration through the one-metre shield must travel past its marker to hit the hull.
                    if (!(material.state().getBlock() instanceof HeatShieldBlock)) {
                        impactCells.add(unit);
                    }
                    if (ShellMarkerBlock.isMarker(material.state())) {
                        collisionBoxes.add(unit);
                        hullImpactBoxes.add(new HullImpactBox(part, unit, Double.POSITIVE_INFINITY));
                    } else if (!shape.isEmpty()) {
                        double resistance = BlockPartProperties.get(material.state()).impactResistance();
                        hullResistance[part] = Math.min(hullResistance[part], resistance);
                        // Most large hulls use full cubes. Reuse the immutable penetration box
                        // instead of enumerating and allocating the same geometry a second time.
                        if (shape == Shapes.block()) {
                            collisionBoxes.add(unit);
                            hullImpactBoxes.add(new HullImpactBox(part, unit, resistance));
                        } else {
                            shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
                                var box = addCollisionBox(cell, new AABB(minX, minY, minZ, maxX, maxY, maxZ));
                                hullImpactBoxes.add(new HullImpactBox(part, box, resistance));
                            });
                        }
                    }
                    if (fraction > 0) {
                        storage.put(cell, fraction);
                    }
                });
                if (capacity > 0) {
                    tanks.add(new Tank(index, group, Map.of(), storage));
                }
            } else {
                var partCells = ShipCollisionLayout.rasterize(node.part(), node.pose().origin(), node.pose().rotation());
                partCells.forEach((pos, cell) -> impactCells.add(impactCellBox(pos, cell)));
                ShipCollisionLayout.addPart(cells, partCells, node.dryMass() + fuel[index] + extraMass);
                extraMass = 0;
                if (capacity > 0) {
                    tanks.add(new Tank(index, group, partCells, Map.of()));
                }
                impactParts[index] = new ImpactPart(node.bounds(), properties.impactResistance());
                weakest = Math.min(weakest, properties.impactResistance());
            }
            setImpactRegion(index, impactCells);
            // Keep every outlet in design order so the client uses the same indices.
            var nodeEngines = node.engines();
            for (int ordinal = 0; ordinal < nodeEngines.size(); ordinal++) {
                var engine = nodeEngines.get(ordinal);
                Vec3 direction = node.thrustDirection(engine);
                Vec3 outlet = node.point(engine.outlet().point());
                var axis = new Vector3d(direction.x, direction.y, direction.z);
                var point = new Vector3d(outlet.x, outlet.y, outlet.z);
                engines.add(new Engine(new ShipEngineSettings.Key(index, ordinal), group, engine, axis, point,
                        point.cross(axis, new Vector3d()), engine.performance().lateralThrust()));
            }
            if (ShipSeat.count(node) > 0) {
                seatedNodes.set(index);
            }
        }
        committedFuel = fuel.clone();
        int[] separation = StagePerformance.separationStages(design, groups);
        fuelTransfer = new FuelTransfer(groups, separation, capacities, fuel, damagedParts);
        var plannedGroups = new BitSet();
        for (int i = 0; i < count; i++) {
            var node = design.nodes().get(i);
            if (node.recovery().enabled() && separation[groups[i]] > stage && node.isCommandNode()
                    && !plannedGroups.get(groups[i])) {
                plannedGroups.set(groups[i]);
                recoveryNodes.set(i);
                aboveReserve.set(i, fuelTransfer.fuelForNode(i) > node.recovery().reserveKg());
            }
        }
        if (extraMass > 0) {
            var first = hullBlocks.firstEntry();
            hullBlocks.put(first.getKey(), new SolidBlock(first.getValue().state(), first.getValue().mass() + extraMass));
        }
        hull = hullBlocks;
        var shellCell = new Cell(BlockPos.ZERO, new BlockPos(4, 4, 4), 0);
        for (int index = 0; index < count; index++) {
            var node = design.nodes().get(index);
            if (MarkerShellAssembly.hasCells(node)) {
                var impactCells = new ArrayList<GroundContact.Box>();
                double resistance = ShellMaterial.get(node.shell().kind()).impactResistance();
                hullResistance[index] = resistance;
                for (var pos : MarkerShellAssembly.cells(node)) {
                    var existing = hullBlocks.get(pos);
                    if (existing == null) {
                        if (cells.putIfAbsent(pos, shellCell) != null) {
                            continue;
                        }
                    } else if (!Double.isFinite(resistance) || !ShellMarkerBlock.isMarker(existing.state())) {
                        continue;
                    }
                    var box = impactCellBox(pos, shellCell);
                    if (Double.isFinite(resistance)) {
                        hullImpactBoxes.add(new HullImpactBox(index, box, resistance));
                    }
                    impactCells.add(box);
                }
                setImpactRegion(index, impactCells);
            }
        }
        cells.forEach((pos, cell) -> collisionBoxes.add(impactCellBox(pos, cell)));
        solarPanels = new ShipSolarPanels(design);
        debris = !design.hasCommandNode();
        int firstSeatNode = seatedNodes.nextSetBit(0);
        seat = firstSeatNode < 0 ? Vec3.ZERO : seat(design, new ShipSeat(firstSeatNode, 0));
        weakestPart = weakest;
        weakestHullSurface = Arrays.stream(hullResistance).min().orElse(Double.POSITIVE_INFINITY);
        updateWeakestHullImpact();
        if (prepared == null) updateAerodynamics();
        else aerodynamics = prepared;
        reentry = new ReentryHeating(design, aerodynamics, ShipServerConfig.DEFAULT_HEAT_RESISTANCE.get(), this::isDamaged);
    }

    private void addShellMass(ShipDesign.Node node) {
        var shell = node.shell();
        if (shell.mass() == 0) {
            return;
        }
        var weights = new LinkedHashMap<BlockPos, Double>();
        double area = 0;
        for (var sample : shell.massSamples()) {
            var p = sample.position();
            var cell = BlockPos.containing(node.point(new Vec3(p.x(), p.y(), p.z())));
            weights.merge(cell, sample.weight(), Double::sum);
            area += sample.weight();
        }
        double massPerArea = shell.mass() / area;
        weights.forEach((pos, weight) -> shellMass.add(new AirMass(pos, weight * massPerArea, Vec3.ZERO)));
    }

    private long projectionNanos;

    long projectionNanos() {
        return projectionNanos;
    }

    private void updateAerodynamics() {
        long start = System.nanoTime();
        aerodynamics = ShipAerodynamics.project(design, index -> shells.get(index) && isDamaged(index));
        projectionNanos = System.nanoTime() - start;
    }

    static int initialStage(ShipDesign design) {
        int engineStage = design.nodes().stream().filter(ShipFlightState::hasEngine)
                .mapToInt(ShipDesign.Node::engineStage).min().orElse(0);
        int firstCut = design.links().stream().filter(link -> link.separationStage() >= 0)
                .mapToInt(ShipDesign.Link::separationStage).min().orElse(design.stageCount());
        int firstParachute = design.nodes().stream().mapToInt(ShipDesign.Node::parachuteStage)
                .filter(stage -> stage >= 0).min().orElse(design.stageCount());
        return Math.min(engineStage, Math.min(firstCut, firstParachute) - 1);
    }

    static int restoredStage(ShipDesign design, int savedStage) {
        return savedStage < -1 ? initialStage(design) : Math.min(savedStage, design.stageCount() - 1);
    }

    static double flightDryMass(double dryMass) {
        return dryMass == 0 ? MASSLESS_FRAGMENT_DRY_MASS : dryMass;
    }

    static boolean hasEngine(ShipDesign.Node node) {
        return node.engineStage() >= 0 && !node.engines().isEmpty();
    }

    static Vec3 seat(ShipDesign design, ShipSeat seat) {
        var root = design.nodes().get(seat.node());
        if (seat.isVirtual()) {
            return root.point(Vec3.atCenterOf(root.probeCore().pos())).add(0, 0.55, 0);
        }
        if (root.hull() != null) {
            return root.point(Vec3.atCenterOf(root.hull().commandSeats().get(seat.slot()).pos()).add(0, 0.55, 0));
        }
        var cabin = root.bounds();
        Vec3 marker = cabin.getCenter();
        var up = root.pose().rotation().rotate(Direction.UP);
        Vec3 position = exposedSeat(design, marker, up);
        if (cabin.distanceToSqr(position) > 0.01
                && design.nodes().stream().filter(node -> ShipSeat.count(node) > 0).limit(2).count() == 2) {
            // Stacked pods can share a column. Move the covered seat to the closest exposed side.
            for (Direction side : Direction.values()) {
                if (side.getAxis() != up.getAxis()) {
                    Vec3 candidate = exposedSeat(design, marker, side);
                    if (candidate.distanceToSqr(marker) < position.distanceToSqr(marker)) {
                        position = candidate;
                    }
                }
            }
        }
        return position;
    }

    static Vec3 seatCenter(ShipDesign design, ShipSeat seat) {
        var block = seat.hullBlock(design);
        return block == null ? design.nodes().get(seat.node()).bounds().getCenter() : Vec3.atCenterOf(block);
    }

    private static Vec3 exposedSeat(ShipDesign design, Vec3 marker, Direction direction) {
        var normal = Vec3.atLowerCornerOf(direction.getNormal());
        double surface = marker.dot(normal);
        for (var node : design.nodes()) {
            var bounds = node.bounds();
            var box = bounds.inflate(0.30);
            Vec3 column = marker.add(normal.scale(box.getCenter().subtract(marker).dot(normal)));
            if (box.contains(column)) {
                var min = new Vec3(bounds.minX, bounds.minY, bounds.minZ);
                var max = new Vec3(bounds.maxX, bounds.maxY, bounds.maxZ);
                surface = Math.max(surface, Math.max(min.dot(normal), max.dot(normal)));
            }
        }
        return marker.add(normal.scale(surface - marker.dot(normal) + 0.05));
    }

    private GroundContact.Box addCollisionBox(BlockPos pos, AABB box) {
        var placed = boxAt(pos, box);
        collisionBoxes.add(placed);
        return placed;
    }

    private static GroundContact.Box boxAt(BlockPos pos, AABB box) {
        return new GroundContact.Box(pos.getX() + box.minX, pos.getY() + box.minY, pos.getZ() + box.minZ,
                pos.getX() + box.maxX, pos.getY() + box.maxY, pos.getZ() + box.maxZ);
    }

    static GroundContact.Box impactCellBox(BlockPos pos, Cell cell) {
        return boxAt(pos, new AABB(PartPose.fromQuarters(cell.min()), PartPose.fromQuarters(cell.max())));
    }

    @Nullable
    GroundContact.Box impactCellBox(BlockPos pos) {
        var cell = cells.get(pos);
        return cell == null ? null : impactCellBox(pos, cell);
    }

    private void setImpactRegion(int part, List<GroundContact.Box> cells) {
        if (!cells.isEmpty()) {
            var bounds = cells.stream().reduce(GroundContact.Box::union).orElseThrow();
            impactRegions[part] = new ImpactRegion(bounds, cells);
            if (!isDamaged(part)) {
                penetrationTargets.set(part);
            }
        }
    }

    List<GroundContact.Box> collisionBoxes() {
        return collisionBoxes;
    }

    List<HullImpactBox> hullImpactBoxes() {
        return hullImpactBoxes;
    }

    double weakestHullImpact(boolean penetrate) {
        return penetrate && !penetrationTargets.isEmpty() ? weakestHullSurface : weakestHullImpact;
    }

    private void updateWeakestHullImpact() {
        weakestHullImpact = Double.POSITIVE_INFINITY;
        for (int index = 0; index < hullResistance.length; index++) {
            if (!isDamaged(index)) {
                weakestHullImpact = Math.min(weakestHullImpact, hullResistance[index]);
            }
        }
    }

    Map<BlockPos, Cell> cells() {
        return cells;
    }

    Map<BlockPos, SolidBlock> hull() {
        return hull;
    }

    List<AirMass> airMass() {
        return new ArrayList<>(shellMass);
    }

    Vec3 seat() {
        return seat;
    }

    boolean isDebris() {
        return debris;
    }

    int stage() {
        return stage;
    }

    void setStage(int stage, ShipDockingState docking) {
        this.stage = stage;
        ignitedNodes = ShipEngineIgnition.ignitedNodes(design, stage, docking);
    }

    BitSet ignitedNodes() {
        return ignitedNodes;
    }

    ShipParachutes parachutes() {
        return parachutes;
    }

    ShipLandingLegs landingLegs() {
        return landingLegs;
    }

    ShipSolarPanels solarPanels() {
        return solarPanels;
    }

    ShipFlightState withGraph(ShipDesign design, int stage, ShipDockingState docking) {
        return withGraph(design, stage, docking, -1);
    }

    // Match by the mounted device, not by its ordinal: inserting a wing may shift all later wings.
    static <T> int[] previousMounts(List<T> before, List<T> after) {
        var indices = HashMap.<T, Integer>newHashMap(before.size());
        for (int i = 0; i < before.size(); i++) indices.put(before.get(i), i);
        return after.stream().mapToInt(mount -> indices.getOrDefault(mount, -1)).toArray();
    }

    ShipFlightState withGraph(ShipDesign design, int stage, ShipDockingState docking, int edited) {
        var settings = engineSettings;
        if (edited >= 0) {
            settings = settings.editNode(edited, previousMounts(this.design.nodes().get(edited).engines(),
                    design.nodes().get(edited).engines()));
        }
        var updated = new ShipFlightState(design, savePropellant(), damagedParts, stage, docking, landingLegs.retracted(), settings);
        updated.fuelTransfer.inherit(fuelTransfer.order());
        for (int index = 0; index < fuel.length; index++) {
            updated.reentry.copyNode(reentry, index, index);
            if (index == edited) {
                var before = this.design.nodes().get(index);
                var after = design.nodes().get(index);
                updated.parachutes.editNode(parachutes, index, previousMounts(before.parachutes(), after.parachutes()));
                updated.landingLegs.editNode(landingLegs, index, previousMounts(before.landingLegs(), after.landingLegs()));
                updated.solarPanels.editNode(solarPanels, index, previousMounts(before.solarPanels(), after.solarPanels()));
                continue;
            }
            updated.parachutes.copyNode(parachutes, index, index);
            updated.landingLegs.copyProgress(landingLegs, index, index);
            updated.solarPanels.copyNode(solarPanels, index, index);
        }
        return updated;
    }

    ShipFlightState fragment(ShipDesign design, List<Integer> members, int[] indices, int stage, ShipDockingState docking) {
        var remainingFuel = new ListTag();
        var remainingElectric = new ListTag();
        for (int part : members) {
            remainingFuel.add(DoubleTag.valueOf(fuel[part]));
            remainingElectric.add(DoubleTag.valueOf(electric[part]));
        }
        var fragment = new ShipFlightState(design, new ShipPropellantData(remainingFuel, remainingElectric),
                ShipNodeBits.remap(damagedParts, indices), stage, docking, ShipNodeBits.remap(landingLegs.retracted(), indices),
                engineSettings.remap(indices));
        fragment.fuelTransfer.inherit(fuelTransfer.order(), indices);
        for (int index = 0; index < members.size(); index++) {
            fragment.parachutes.copyNode(parachutes, members.get(index), index);
            fragment.reentry.copyNode(reentry, members.get(index), index);
            fragment.landingLegs.copyProgress(landingLegs, members.get(index), index);
            fragment.solarPanels.copyNode(solarPanels, members.get(index), index);
        }
        return fragment;
    }

    BitSet dockedDamage(ShipFlightState incoming) {
        var combined = ShipNodeBits.shifted(incoming.damagedParts, fuel.length);
        combined.or(damagedParts);
        return combined;
    }

    ShipFlightState docked(ShipDesign design, ShipFlightState incoming, BitSet damage, ShipDockingState docking) {
        return docked(design, incoming, damage, docking, null);
    }

    ShipFlightState docked(ShipDesign design, ShipFlightState incoming, BitSet damage, ShipDockingState docking,
            @Nullable AeroProjection prepared) {
        var combined = savePropellant();
        var added = incoming.savePropellant();
        combined.fuel().addAll(added.fuel());
        combined.electric().addAll(added.electric());
        var retracted = ShipNodeBits.shifted(incoming.landingLegs.retracted(), fuel.length);
        retracted.or(landingLegs.retracted());
        var docked = new ShipFlightState(design, combined, damage, stage, docking, retracted,
                engineSettings.append(incoming.engineSettings, fuel.length), prepared);
        for (int index = 0; index < fuel.length; index++) {
            docked.parachutes.copyNode(parachutes, index, index);
            docked.reentry.copyNode(reentry, index, index);
            docked.landingLegs.copyProgress(landingLegs, index, index);
            docked.solarPanels.copyNode(solarPanels, index, index);
        }
        for (int index = 0; index < incoming.fuel.length; index++) {
            docked.parachutes.copyNode(incoming.parachutes, index, fuel.length + index);
            docked.reentry.copyNode(incoming.reentry, index, fuel.length + index);
            docked.landingLegs.copyProgress(incoming.landingLegs, index, fuel.length + index);
            docked.solarPanels.copyNode(incoming.solarPanels, index, fuel.length + index);
        }
        return docked;
    }

    void setDynamics(JointDynamics current) {
        if (dynamics == current) return;
        if (dynamics == null) {
            restEngines = List.copyOf(engines);
            restThrusters = rcsThrusters;
        }
        dynamics = current;
        for (int i = 0; i < restEngines.size(); i++) {
            var engine = restEngines.get(i);
            var frame = current.frame(engine.key.node());
            var point = frame.point(engine.point);
            var direction = frame.rotation().transform(engine.direction, new Vector3d());
            engines.set(i, new Engine(engine.key, engine.group, engine.spec, direction, point,
                    point.cross(direction, new Vector3d()), engine.lateral));
        }
        rcsThrusters = restThrusters.stream().map(jet -> {
            var frame = current.frame(jet.part());
            var point = frame.point(jet.point());
            var direction = frame.rotation().transform(jet.direction(), new Vector3d());
            return new ShipRcs.Thruster(jet.index(), jet.part(), jet.group(), point, direction,
                    point.cross(direction, new Vector3d()), jet.thrust(), jet.fuelFlow(), jet.electricPower());
        }).toList();
        lastRcsRequest = null;
    }

    private void distributeWheelImpulse(Vector3dc impulse) {
        if (dynamics == null || impulse.lengthSquared() == 0) return;
        double total = wheelTorque();
        if (total <= 0) return;
        double seatTorque = ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get();
        for (int i = 0; i < partWheelTorque.length; i++) {
            if (!isDamaged(i)) {
                double torque = partWheelTorque[i] + (seatedNodes.get(i) ? seatTorque : 0);
                if (torque > 0) dynamics.load(i).torque(impulse, torque / total);
            }
        }
    }

    double wheelTorque() {
        double torque = ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get() * ShipNodeBits.workingCount(seatedNodes, damagedParts);
        for (int i = 0; i < partWheelTorque.length; i++) {
            if (!isDamaged(i)) {
                torque += partWheelTorque[i];
            }
        }
        return torque;
    }

    double wheelPower() {
        int seats = ShipNodeBits.workingCount(seatedNodes, damagedParts);
        double power = seats * ShipServerConfig.COMMAND_POD_WHEEL_POWER.get();
        for (int node = damagedParts.nextClearBit(0); node < partWheelPower.length; node = damagedParts.nextClearBit(node + 1)) {
            power += partWheelPower[node];
        }
        return power;
    }

    double generation() {
        double watts = solarPanels.generation();
        for (int node = damagedParts.nextClearBit(0); node < electric.length; node = damagedParts.nextClearBit(node + 1)) {
            watts += design.nodes().get(node).generatorPower();
        }
        return watts;
    }

    ShipFlightControl.Power power() {
        return new ShipFlightControl.Power(remainingElectric(), Arrays.stream(electricCapacity).sum(), generation(), demand);
    }

    double chargeFromGround(double offered) {
        return ElectricalPower.charge(electric, electricCapacity, offered);
    }

    void charge(double generation, double seconds) {
        ElectricalPower.balance(electric, electricCapacity, generation * seconds);
        demand = 0;
    }

    /** Callers inspect these bits or take a snapshot before retaining them. */
    BitSet damagedParts() {
        return damagedParts;
    }

    boolean isDamaged(int part) {
        return damagedParts.get(part);
    }

    double recordPartImpact(BlockPos origin, BlockPos cell, Vector3dc point, double speed, boolean terrain) {
        if (speed <= weakestPart) {
            return 0;
        }
        var contact = new Vec3(point.x() - origin.getX(), point.y() - origin.getY(), point.z() - origin.getZ());
        BlockPos local = cell.subtract(origin);
        double nearestDistance = Double.POSITIVE_INFINITY;
        double excess = 0;
        var hits = new BitSet();
        for (int i = 0; i < impactParts.length; i++) {
            ImpactPart part = impactParts[i];
            if (part == null || !part.bounds.intersects(local.getX(), local.getY(), local.getZ(),
                    local.getX() + 1, local.getY() + 1, local.getZ() + 1)) {
                continue;
            }
            // Several parts can share a collision cell. Use the closest part bounds to the contact point.
            double distance = part.bounds.distanceToSqr(contact);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                hits.clear();
                excess = 0;
            }
            if (distance == nearestDistance && speed > part.resistance) {
                hits.set(i);
                excess = Math.max(excess, ShipImpact.excess(speed, part.resistance));
            }
        }
        if (terrain && !hits.isEmpty()) {
            var localPoint = new Vector3d(contact.x, contact.y, contact.z);
            for (int part = hits.nextSetBit(0); part >= 0; part = hits.nextSetBit(part + 1)) {
                // Template parts still explode at their centers, but damage spreads from the contact.
                recordGroundImpact(part, null, localPoint, ShipImpact.excess(speed, impactParts[part].resistance));
            }
        } else {
            pendingDamage.or(hits);
        }
        return excess;
    }

    double recordGroundImpact(int part, @Nullable Vector3dc point, Vector3dc localPoint, double excess) {
        double radius = ShipImpact.groundImpactRadius(excess, ShipServerConfig.IMPACT_PENETRATION_SECONDS.get(),
                ShipServerConfig.MAX_GROUND_IMPACT_RADIUS.get());
        recordImpact(part, point, excess, radius);
        if (radius > 0) {
            recordDamageWithin(box -> ShipImpact.withinRadius(box, localPoint, radius));
        }
        return radius;
    }

    void recordImpact(int part, Vector3dc point, double excess) {
        recordImpact(part, point, excess, 0);
    }

    private void recordImpact(int part, @Nullable Vector3dc point, double excess, double radius) {
        var previous = pendingImpacts[part];
        if (excess > 0 && !isDamaged(part) && (previous == null || excess > previous.excess())) {
            pendingImpacts[part] = new ImpactHit(point, excess, radius);
            pendingDamage.set(part);
        }
    }

    void forwardDamage(ShipFlightState target, List<Integer> members) {
        if (target == this) return;
        for (int part = pendingDamage.nextSetBit(0); part >= 0; part = pendingDamage.nextSetBit(part + 1)) {
            int node = members.get(part);
            var impact = pendingImpacts[part];
            if (impact == null) target.pendingDamage.set(node);
            else target.recordImpact(node, impact.point(), impact.excess(), impact.groundRadius());
        }
        applyDamage();
    }

    void recordPenetration(ShipImpact.Penetration penetration) {
        recordDamageWithin(penetration::reaches);
    }

    private void recordDamageWithin(Predicate<GroundContact.Box> reaches) {
        for (int part = penetrationTargets.nextSetBit(0); part >= 0; part = penetrationTargets.nextSetBit(part + 1)) {
            if (pendingDamage.get(part)) {
                continue;
            }
            var region = impactRegions[part];
            if (reaches.test(region.bounds()) && region.cells().stream().anyMatch(reaches)) {
                pendingDamage.set(part);
            }
        }
    }

    boolean updateHeating(@Nullable Vector3dc windward, double density, double speed, double multiplier, double seconds) {
        pendingDamage.or(reentry.step(windward, density, speed, multiplier, seconds, fuel));
        return reentry.hotWindwardSurface();
    }

    float reentryHeatRatio() {
        return reentry.heatRatio();
    }

    List<DamagedNode> applyDamage() {
        pendingDamage.andNot(damagedParts);
        if (pendingDamage.isEmpty()) {
            return List.of();
        }
        damagedParts.or(pendingDamage);
        solarPanels.invalidatePower();
        penetrationTargets.andNot(pendingDamage);
        updateWeakestHullImpact();
        if (pendingDamage.intersects(shells)) {
            updateAerodynamics();
        }
        reentry.updateProjection(this::isDamaged);
        var hits = new ArrayList<DamagedNode>(pendingDamage.cardinality());
        for (int part = pendingDamage.nextSetBit(0); part >= 0; part = pendingDamage.nextSetBit(part + 1)) {
            var impact = pendingImpacts[part];
            hits.add(new DamagedNode(part, fuel[part], impact == null ? null : impact.point(),
                    impact == null ? 0 : impact.groundRadius()));
            pendingImpacts[part] = null;
            electric[part] = 0;
            electricCapacity[part] = 0;
            setFuel(part, 0);
        }
        pendingDamage.clear();
        return hits;
    }

    record DamagedNode(int index, double remainingFuel, @Nullable Vector3dc impactPoint, double groundRadius) {}

    ShipDesign layout() {
        return design;
    }

    AeroProjection aerodynamics() {
        return aerodynamics;
    }

    FuelTransfer fuelTransfer() {
        return fuelTransfer;
    }

    /** Map only a plan on a connection cut by this stage, not a later stage still attached to it. */
    int recoveryCommand(int[] indices, int separationStage) {
        for (int i = recoveryNodes.nextSetBit(0); i >= 0; i = recoveryNodes.nextSetBit(i + 1)) {
            if (indices[i] >= 0 && fuelTransfer.separationStage(i) == separationStage && !isDamaged(i)) {
                return indices[i];
            }
        }
        return -1;
    }

    /** Emit only a downward crossing, never an alert while an empty launch pad is filling. */
    int crossedRecoveryReserve() {
        int crossed = -1;
        for (int i = recoveryNodes.nextSetBit(0); i >= 0; i = recoveryNodes.nextSetBit(i + 1)) {
            if (isDamaged(i)) continue;
            int reserve = design.nodes().get(i).recovery().reserveKg();
            boolean above = fuelTransfer.fuelForNode(i) > reserve;
            if (!above && aboveReserve.get(i)) crossed = reserve;
            aboveReserve.set(i, above);
        }
        return crossed;
    }

    void transferFuel(double limit) {
        fuelTransfer.tick(limit, this::setFuel);
    }

    ShipFlightControl.Propellant refillPropellant() {
        double addedFuel = 0;
        double addedElectric = 0;
        for (int index = damagedParts.nextClearBit(0); index < fuel.length; index = damagedParts.nextClearBit(index + 1)) {
            var node = design.nodes().get(index);
            double fuelCapacity = StagePerformance.fuelCapacity(node);
            double electricCapacity = StagePerformance.electricCapacity(node);
            addedFuel += fuelCapacity - fuel[index];
            addedElectric += electricCapacity - electric[index];
            setFuel(index, fuelCapacity);
            electric[index] = electricCapacity;
        }
        return new ShipFlightControl.Propellant(addedFuel, addedElectric);
    }

    double availableDeltaV(double mass) {
        collectGroupFuel();
        var propulsion = new VacuumPropulsion.Builder(fuel.length);
        for (int index = ignitedNodes.nextSetBit(0); index >= 0; index = ignitedNodes.nextSetBit(index + 1)) {
            StagePerformance.addControlledVacuumEngines(propulsion, fuelTransfer.group(index), design.nodes().get(index),
                    index, true, isDamaged(index), engineSettings, dynamics == null ? null : dynamics.frame(index).rotation());
        }
        return propulsion.build(mass, groupFuel, remainingElectric()).estimate(Double.POSITIVE_INFINITY).deltaV();
    }

    double nodeFuel(int node) {
        return fuel[node];
    }

    double nodeElectric(int node) {
        return electric[node];
    }

    double remainingFuel() {
        return Arrays.stream(fuel).sum();
    }

    double remainingElectric() {
        return Arrays.stream(electric).sum();
    }

    ShipPropellantData savePropellant() {
        return new ShipPropellantData(ShipPropellantData.encode(fuel), ShipPropellantData.encode(electric));
    }

    /** Replace the amounts captured at the start of an orbital build, before binding the body. */
    void refreshPropellant(ShipPropellantData current) {
        for (int i = 0; i < fuel.length; i++) {
            setFuel(i, ShipPropellantData.initialAmount(current.fuel(), fuel.length, i,
                    StagePerformance.fuelCapacity(design.nodes().get(i)), isDamaged(i)));
            electric[i] = ShipPropellantData.initialAmount(current.electric(), electric.length, i,
                    electricCapacity[i], isDamaged(i));
        }
    }

    private void collectGroupFuel() {
        Arrays.fill(groupFuel, 0);
        for (Tank tank : tanks) {
            groupFuel[tank.group] += fuel[tank.part];
        }
    }

    Vector3d availableThrust(double control) {
        var thrust = new Vector3d();
        collectGroupFuel();
        double scale = ElectricalPower.allocate(remainingElectric(), generation(), control, fullThrottleDraw()).deviceScale();
        for (Engine engine : engines) {
            thrust.fma(engine.spec.performance().thrust() * opening(engine, groupFuel[engine.group] > 0)
                    * engine.powerScale(scale), engine.direction);
        }
        return thrust;
    }

    private double fullThrottleDraw() {
        double draw = 0;
        for (var engine : engines) {
            draw += engine.spec.electricPower() * opening(engine, groupFuel[engine.group] > 0);
        }
        return draw;
    }

    private double opening(Engine engine, boolean fueled) {
        var setting = engineSettings.get(engine.key);
        return status(engine, setting, true, fueled, true) == ShipEngineControl.Status.WORKING ? setting.opening() : 0;
    }

    private ShipEngineControl.Status status(Engine engine, ShipEngineSettings.Setting setting,
            boolean enginesOn, boolean fueled, boolean powered) {
        int node = engine.key.node();
        return ShipEngineIgnition.status(ignitedNodes.get(node), isDamaged(node), setting, enginesOn, fueled, powered);
    }

    ShipEngineSettings engineSettings() {
        return engineSettings;
    }

    boolean configureEngines(long layout, List<ShipEngineControl.Change> changes) {
        if (layout != fuelTransfer.layout()) {
            return false;
        }
        var updates = new HashMap<ShipEngineSettings.Key, ShipEngineSettings.Setting>();
        for (var change : changes) {
            if (!change.valid()) {
                return false;
            }
            boolean matched = false;
            for (int i = 0; i < engines.size(); i++) {
                var engine = engines.get(i);
                int id = switch (change.target()) {
                    case ENGINE -> i + 1;
                    case NODE -> engine.key.node();
                    case SEGMENT -> engine.group + 1;
                };
                if (change.id() == id) {
                    var key = engine.key;
                    var previous = updates.getOrDefault(key, engineSettings.get(key));
                    updates.put(key, change.apply(previous));
                    matched = true;
                }
            }
            if (!matched) {
                return false;
            }
        }
        engineSettings = engineSettings.with(updates);
        return true;
    }

    ShipEngineControl.Reading engineReading(boolean enginesOn, double control, double mass, double gravity,
            Vector3dc center, Quaterniondc pilotToShip, AttitudeRateController.JetTorque jets) {
        collectGroupFuel();
        double draw = enginesOn ? fullThrottleDraw() : 0;
        double generation = generation();
        double charge = remainingElectric();
        double scale = ElectricalPower.allocate(charge, generation, control, draw).deviceScale();
        var entries = new ArrayList<ShipEngineControl.Engine>(engines.size());
        var thrust = new Vector3d();
        var moment = new Vector3d();
        var gimbal = new Vector3d();
        boolean working = false;
        for (int i = 0; i < engines.size(); i++) {
            var engine = engines.get(i);
            var setting = engineSettings.get(engine.key);
            double engineScale = engine.powerScale(scale);
            var status = status(engine, setting, enginesOn, groupFuel[engine.group] > 0, engineScale > 0);
            int node = engine.key.node();
            double rated = engine.spec.performance().thrust();
            if (status == ShipEngineControl.Status.WORKING) {
                working = true;
                double force = rated * setting.opening() * engineScale;
                thrust.fma(force, engine.direction);
                moment.fma(force, engine.moment);
                if (engine.lateral > 0) {
                    engine.gimbal(setting.opening() * engineScale).addTorqueLimits(center, gimbal);
                }
            }
            entries.add(new ShipEngineControl.Engine(i + 1, node, engine.group + 1, design.nodes().get(node).engineStage(),
                    status, setting, rated, new Vec3(engine.direction.x(), engine.direction.y(), engine.direction.z()),
                    engine.spec.performance().gimbalDegrees()));
        }
        var balance = ShipEngineControl.Balance.UNAVAILABLE;
        if (working) {
            double wheelPower = wheelPower();
            double wheelScale = wheelPower == 0 ? 1 : ElectricalPower.allocate(charge, generation, control, draw + wheelPower).deviceScale();
            var torque = moment.sub(center.cross(thrust, new Vector3d()));
            balance = ShipEngineControl.balance(thrust, torque, pilotToShip, mass, gravity,
                    wheelTorque() * wheelScale, jets.withSymmetric(gimbal));
        }
        return new ShipEngineControl.Reading(fuelTransfer.layout(), entries, balance);
    }

    private void updateRcsSupply(IntPredicate fueled, boolean powered) {
        var supplied = rcsThrusters.stream()
                .filter(mount -> !isDamaged(mount.part()) && fueled.test(mount.group()) && (powered || mount.electricPower() == 0))
                .toList();
        if (!supplied.equals(suppliedRcs)) {
            suppliedRcs = supplied;
            fullRcsOpenings = supplied.stream().map(mount -> new ShipRcs.Firing(mount, 1)).toList();
            var origin = new Vector3d();
            rcsTorque = AttitudeRcsAuthority.solve(supplied.stream().map(mount -> mount.jet(origin)).toList());
            lastRcsRequest = null;
        }
    }

    AttitudeRateController.JetTorque attitudeRcs(double control) {
        collectGroupFuel();
        updateRcsSupply(group -> groupFuel[group] > 0, remainingElectric() > 0 || generation() > control);
        return rcsTorque;
    }

    ShipRcs.Translation rcsTranslation(Vector3dc center, double mass, double control) {
        attitudeRcs(control);
        return ShipRcs.translationAuthority(suppliedRcs, center, mass, wheelTorque(), wheelPower(),
                remainingElectric(), generation(), control);
    }

    private List<RcsAllocator.Actuator> actuators(Steering steering, double throttle, double scale) {
        if (steering.damp()) return List.of();
        if (throttle <= 0) return steering.actuators();
        List<RcsAllocator.Actuator> result = null;
        for (var engine : engines) {
            if (engine.lateral == 0) continue;
            double output = throttle * opening(engine, supply.fuel(engine.group) > 0) * engine.powerScale(scale);
            if (output <= 0) continue;
            if (result == null) result = new ArrayList<>(steering.actuators());
            result.add(engine.gimbal(output));
        }
        return result == null ? steering.actuators() : result;
    }

    private ShipRcs.Command rcsCommand(Steering steering, boolean powered, List<RcsAllocator.Actuator> actuators) {
        double wheelScale = powered || steering.usage().watts() == 0 ? 1 : 0;
        double wheelLimit = steering.wheel().wheelTorque() * wheelScale;
        if (steering.rcsEnabled()) updateRcsSupply(group -> supply.fuel(group) > 0, powered);
        var torque = steering.torque(rcsTorque, wheelScale, actuators);
        if (!steering.rcsEnabled() || !actuators.isEmpty()) {
            // Gimbal and aerodynamic authority change with the current thrust and airflow.
            return ShipRcs.allocate(steering.rcsEnabled() ? fullRcsOpenings : List.of(), steering.center(),
                    steering.translation(), torque, wheelLimit, 1, actuators);
        }
        var request = new RcsRequest(steering.center(), steering.translation(), torque, wheelLimit);
        if (!request.equals(lastRcsRequest)) {
            lastRcsRequest = request;
            lastRcsCommand = ShipRcs.allocate(fullRcsOpenings, request.center(), request.translation(), request.torque(),
                    request.wheelLimit(), 1);
        }
        return lastRcsCommand;
    }

    private ShipRcs.Command limitRcsCommand(Steering steering, ShipRcs.Command nominal, double wheelDraw, double scale,
            List<RcsAllocator.Actuator> actuators) {
        double wheelScale = steering.usage().watts() > 0 ? scale : 1;
        var target = steering.torque(rcsTorque, wheelScale, actuators);
        var wheel = new Vector3d(target);
        for (var side : nominal.deflections()) {
            wheel.sub(side.point().sub(steering.center(), new Vector3d()).cross(side.force()));
        }
        for (var firing : nominal.firings()) {
            var jet = firing.thruster();
            var arm = jet.point().sub(steering.center(), new Vector3d());
            wheel.fma(-jet.thrust() * firing.actualOpening(scale), arm.cross(jet.direction()));
        }
        RcsAllocator.limit(wheel, steering.wheel().wheelTorque() * wheelScale);
        steering.usage().limitDraw(wheel, wheelDraw * scale);
        // Electric nozzles can use their share of the original load. Fuel-only nozzles can cover the remaining wrench.
        var limits = new ArrayList<ShipRcs.Firing>();
        for (var limit : steering.rcsEnabled() ? fullRcsOpenings : List.<ShipRcs.Firing>of()) {
            if (limit.thruster().electricPower() == 0) {
                limits.add(limit);
            }
        }
        if (scale > 0) {
            for (var firing : nominal.firings()) {
                if (firing.thruster().electricPower() > 0) {
                    limits.add(firing);
                }
            }
        }
        var residual = ShipRcs.allocate(limits, steering.center(), steering.translation(), target.sub(wheel), 0, scale,
                actuators);
        return new ShipRcs.Command(residual.firings(), wheel, residual.deflections());
    }

    BitSet firingEngines() {
        return firingEngines;
    }

    double[] rcsOpenings() {
        return rcsOpenings;
    }

    void clearPropulsionEffects() {
        firingEngines.clear();
        Arrays.fill(rcsOpenings, 0);
    }

    Burn burn(double throttle, double pressure, double seconds, double generation, double control, @Nullable Steering steering) {
        return burn(throttle, pressure, seconds, generation, control, steering, SeatPower.NONE);
    }

    Burn burn(double throttle, double pressure, double seconds, double generation, double control,
            @Nullable Steering steering, SeatPower seats) {
        clearPropulsionEffects();
        collectGroupFuel();
        double charge = remainingElectric();
        supply.reset(charge, Arrays.stream(electricCapacity).sum());
        for (int group = 0; group < groupFuel.length; group++) {
            supply.addFuel(group, groupFuel[group]);
        }
        var impulse = new Vector3d();
        var moment = new Vector3d();
        var rcsImpulse = new Vector3d();
        var rcsMoment = new Vector3d();
        var sideImpulse = new Vector3d();
        var sideMoment = new Vector3d();
        var wheelImpulse = new Vector3d();
        boolean fuelDepleted = false;
        boolean electricDepleted = false;
        double drawn = 0;
        for (double remaining = seconds; remaining > 0; ) {
            // A fuel group or the battery can run dry partway through a physics step.
            boolean controlPowered = supply.electric() > 0 || generation >= control;
            double activeThrottle = controlPowered ? throttle : 0;
            supply.clearEngines();
            addEngineRates(activeThrottle, pressure);
            boolean powered = supply.electric() > 0 || generation > control;
            var actuators = steering != null && controlPowered
                    ? actuators(steering, activeThrottle, powered ? 1 : 0) : List.<RcsAllocator.Actuator>of();
            var command = steering != null && controlPowered
                    ? rcsCommand(steering, powered, actuators) : ShipRcs.Command.IDLE;
            double wheelDraw = steering == null ? 0 : steering.usage().demand(command.wheelTorque());
            double jetDraw = command.firings().stream().mapToDouble(ShipRcs.Firing::electricDraw).sum();
            var allocation = supply.allocate(generation, control, wheelDraw + jetDraw + seats.watts());
            double scale = allocation.deviceScale();
            if (steering != null && controlPowered && scale < 1 && (wheelDraw + jetDraw > 0 || !actuators.isEmpty())) {
                command = limitRcsCommand(steering, command, wheelDraw, scale, actuators(steering, activeThrottle, scale));
                wheelDraw = steering.usage().demand(command.wheelTorque());
            }
            for (var firing : command.firings()) {
                var jet = firing.thruster();
                supply.addEngine(jet.group(), jet.fuelFlow() * firing.opening(), firing.electricDraw());
            }
            double duration = supply.nextSegment(remaining, generation, allocation, wheelDraw + seats.watts() * scale);
            if (!(duration > 0)) {
                break;
            }
            seats.supply(duration * scale);
            applyEngineImpulses(activeThrottle, scale, duration, impulse, moment);
            for (var firing : command.firings()) {
                var jet = firing.thruster();
                double opening = firing.actualOpening(scale);
                double magnitude = jet.thrust() * opening * duration;
                rcsImpulse.fma(magnitude, jet.direction());
                rcsMoment.fma(magnitude, jet.moment());
                if (dynamics != null) dynamics.load(jet.part()).add(jet.direction(), jet.moment(), magnitude);
                rcsOpenings[jet.index()] += opening * (duration / seconds);
            }
            for (var side : command.deflections()) {
                sideImpulse.fma(duration, side.force());
                var torque = side.point().cross(side.force(), new Vector3d());
                sideMoment.fma(duration, torque);
                if (dynamics != null) dynamics.load(side.part()).add(side.force(), torque, duration);
            }
            wheelImpulse.fma(duration, command.wheelTorque());
            drawn += supply.demand() * duration;
            double before = supply.electric();
            fuelDepleted |= supply.consume(duration);
            if (before > 0 && supply.electric() == 0) {
                electricDepleted = true;
                Arrays.fill(electric, 0);
            } else {
                ElectricalPower.balance(electric, electricCapacity, supply.electric() - before);
            }
            remaining -= duration;
        }
        for (Tank tank : tanks) {
            int group = tank.group;
            if (fuel[tank.part] > 0 && supply.fuel(group) < groupFuel[group]) {
                setFuel(tank.part, fuel[tank.part] * (supply.fuel(group) / groupFuel[group]));
            }
        }
        demand = drawn / seconds;
        var depletion = fuelDepleted || electricDepleted ? new Depletion(fuelDepleted, electricDepleted) : Depletion.NONE;
        distributeWheelImpulse(wheelImpulse);
        return new Burn(impulse, moment, rcsImpulse, rcsMoment, wheelImpulse, sideImpulse, sideMoment, depletion);
    }

    private void addEngineRates(double throttle, double pressure) {
        for (Engine engine : engines) {
            double output = throttle > 0 ? throttle * opening(engine, supply.fuel(engine.group) > 0) : 0;
            if (output == 0) {
                continue;
            }
            var rating = engine.spec.performance();
            double vacuum = rating.vacuumSpecificImpulse();
            double seaLevel = rating.seaLevelSpecificImpulse() > 0 ? rating.seaLevelSpecificImpulse() : vacuum;
            double isp = Mth.lerp(pressure, vacuum, seaLevel);
            supply.addEngine(engine.group, StagePerformance.fuelFlow(rating.thrust(), isp) * output,
                    engine.spec.electricPower() * output);
        }
    }

    private void applyEngineImpulses(double throttle, double scale, double seconds, Vector3d impulse, Vector3d moment) {
        for (int index = 0; index < engines.size(); index++) {
            Engine engine = engines.get(index);
            double output = throttle > 0 ? throttle * opening(engine, supply.feeding(engine.group)) * engine.powerScale(scale) : 0;
            if (output > 0) {
                double magnitude = engine.spec.performance().thrust() * output * seconds;
                impulse.fma(magnitude, engine.direction);
                moment.fma(magnitude, engine.moment);
                if (dynamics != null) dynamics.load(engine.key.node()).add(engine.direction, engine.moment, magnitude);
                firingEngines.set(index);
            }
        }
    }

    private record RcsRequest(Vector3dc center, Vector3dc translation, Vector3dc torque, double wheelLimit) {}

    record Steering(boolean rcsEnabled, Vector3dc center, Vector3dc translation, AttitudeRateController.Authority wheel,
            AttitudeRateController.WheelUsage usage, Function<AttitudeRateController.Authority, Vector3d> acceleration,
            boolean damp, List<RcsAllocator.Actuator> actuators) {
        Steering(boolean rcsEnabled, Vector3dc center, Vector3dc translation, AttitudeRateController.Authority wheel,
                AttitudeRateController.WheelUsage usage, Function<AttitudeRateController.Authority, Vector3d> acceleration) {
            this(rcsEnabled, center, translation, wheel, usage, acceleration, false, List.of());
        }

        Vector3d torque(AttitudeRateController.JetTorque jets, double wheelScale, List<RcsAllocator.Actuator> active) {
            if (!rcsEnabled) jets = AttitudeRateController.JetTorque.NONE;
            var limits = active.isEmpty() ? List.<AttitudeRateController.SteeringTorque>of()
                    : active.stream().map(actuator -> actuator.torque(center)).toList();
            var authority = new AttitudeRateController.Authority(wheel.inertia(), wheel.pilotToShipRotation(),
                    wheel.wheelTorque(), jets, wheelScale, limits);
            return authority.inertia().transform(acceleration.apply(authority));
        }
    }

    record Burn(Vector3d impulse, Vector3d moment, Vector3d rcsImpulse, Vector3d rcsMoment, Vector3d wheelImpulse,
            Vector3d sideImpulse, Vector3d sideMoment, Depletion depletion) {}

    void setFuel(int part, double remaining) {
        if (fuel[part] != remaining) {
            fuel[part] = remaining;
            fuelMassDirty = true;
        }
    }

    void commitFuelMass(SableShipJoints joints) {
        if (!fuelMassDirty) {
            return;
        }
        // Apply each tank's net change after all substeps. Add mass before removing it.
        for (Tank tank : tanks) {
            double change = fuel[tank.part] - committedFuel[tank.part];
            if (change > 0) {
                applyFuelMassChange(tank, joints.body(tank.part), change);
            }
        }
        for (Tank tank : tanks) {
            double change = fuel[tank.part] - committedFuel[tank.part];
            if (change < 0) {
                applyFuelMassChange(tank, joints.body(tank.part), change);
            }
        }
        for (var section : joints.sections()) {
            section.body().subLevel().updateMergedMassData(0);
            for (int i = 0; i < section.members().size(); i++) {
                // The local thermal model needs current propellant, while the ship owns all fuel transfers.
                section.state().fuel[i] = fuel[section.members().get(i)];
            }
        }
        joints.invalidateMass();
        fuelMassDirty = false;
    }

    private void applyFuelMassChange(Tank tank, ShipCollisionBody body, double change) {
        tank.cells.forEach((pos, cell) -> body.changeCellMass(pos, cells.get(pos), change * cell.mass()));
        tank.hullFuelFractions.forEach((pos, fraction) -> body.changeHullBlockMass(pos, change * fraction));
        committedFuel[tank.part] = fuel[tank.part];
    }

    private record ImpactPart(AABB bounds, double resistance) {}
    private record ImpactRegion(GroundContact.Box bounds, List<GroundContact.Box> cells) {}
    private record ImpactHit(@Nullable Vector3dc point, double excess, double groundRadius) {}
    record HullImpactBox(int part, GroundContact.Box bounds, double resistance) {}

    private record Tank(int part, int group, Map<BlockPos, Cell> cells, Map<BlockPos, Double> hullFuelFractions) {}

    private record Engine(ShipEngineSettings.Key key, int group, PartEngine spec, Vector3dc direction, Vector3dc point,
            Vector3dc moment, double lateral) {
        RcsAllocator.Actuator gimbal(double opening) {
            return RcsAllocator.Actuator.gimbal(key.node(), point, direction, lateral * opening);
        }

        double powerScale(double scale) {
            return spec.electricPower() == 0 ? 1 : scale;
        }
    }

    record Depletion(boolean fuel, boolean electric) {
        private static final Depletion NONE = new Depletion(false, false);
    }
}
