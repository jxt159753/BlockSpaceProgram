package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.math.OctahedralGroup;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.Part.InertiaTensor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Properties fixed when a hull node is assembled, in its local block coordinates. */
public record PartSummary(BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia, Set<PartType> types,
        List<PartEngine> engines, List<PartParachute> parachutes, List<PartRcsThruster> rcs, List<TankCavity> fuelCavities,
        List<PartLandingLeg> landingLegs, List<PartSolarPanel> solarPanels, List<HullDockingPort> dockingPorts) {
    public static final Codec<PartSummary> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPartProperties.CODEC.fieldOf("properties").forGetter(PartSummary::properties),
            Vec3.CODEC.fieldOf("center_of_mass").forGetter(PartSummary::centerOfMass),
            InertiaTensor.CODEC.fieldOf("inertia").forGetter(PartSummary::inertia),
            PartType.CODEC.listOf().xmap(Set::copyOf, types -> types.stream().sorted().toList())
                    .fieldOf("types").forGetter(PartSummary::types),
            PartEngine.CODEC.listOf().optionalFieldOf("engines", List.of()).forGetter(PartSummary::engines),
            PartParachute.CODEC.listOf().optionalFieldOf("parachutes", List.of()).forGetter(PartSummary::parachutes),
            PartRcsThruster.CODEC.listOf().optionalFieldOf("rcs", List.of()).forGetter(PartSummary::rcs),
            TankCavity.CODEC.listOf().optionalFieldOf("fuel_cavities", List.of()).forGetter(PartSummary::fuelCavities),
            PartLandingLeg.CODEC.listOf().optionalFieldOf("landing_legs", List.of()).forGetter(PartSummary::landingLegs),
            PartSolarPanel.CODEC.listOf().optionalFieldOf("solar_panels", List.of()).forGetter(PartSummary::solarPanels),
            HullDockingPort.CODEC.listOf().optionalFieldOf("docking_ports", List.of()).forGetter(PartSummary::dockingPorts)
    ).apply(instance, PartSummary::new));

    public PartSummary {
        types = Set.copyOf(types);
        engines = List.copyOf(engines);
        parachutes = List.copyOf(parachutes);
        rcs = List.copyOf(rcs);
        fuelCavities = List.copyOf(fuelCavities);
        landingLegs = List.copyOf(landingLegs);
        solarPanels = List.copyOf(solarPanels);
        dockingPorts = List.copyOf(dockingPorts);
    }

    /** Hull collision resistance is read per block when the flight state is built. */
    public static Optional<PartSummary> calculateHull(List<HullBlock> blocks) {
        return calculateHull(blocks, rejected -> {});
    }

    public static Optional<PartSummary> calculateHull(List<HullBlock> blocks, Consumer<DockingRingLayout.Rejected> rejected) {
        return calculateHull(blocks, PartRcsThruster::lookup, TankWallProperties::lookup, rejected);
    }

    static Optional<PartSummary> calculateHull(List<HullBlock> blocks,
            Function<BlockState, PartRcsThruster.Performance> rcsProfiles, Function<BlockState, TankWallProperties> tankWalls) {
        return calculateHull(blocks, rcsProfiles, tankWalls, rejected -> {});
    }

    private static Optional<PartSummary> calculateHull(List<HullBlock> blocks,
            Function<BlockState, PartRcsThruster.Performance> rcsProfiles, Function<BlockState, TankWallProperties> tankWalls,
            Consumer<DockingRingLayout.Rejected> rejected) {
        var materialProperties = new HashMap<BlockState, BlockPartProperties>();
        List<BlockPartProperties> contributions = blocks.stream()
                .map(block -> materialProperties.computeIfAbsent(block.state(), BlockPartProperties::get)).toList();
        boolean hasChamber = blocks.stream().anyMatch(block -> ModularEngines.isChamber(block.state()));

        double mass = 0;
        double legacyThrust = 0;
        var blockRatings = new ArrayList<EnginePerformance>();
        double heat = Double.POSITIVE_INFINITY;
        double electricCapacity = 0;
        double electricPower = 0;
        double wheelTorque = 0;
        double controlPower = 0;
        double generatorPower = 0;
        double wheelPower = 0;
        Map<ResourceLocation, Double> fuelCapacity = new HashMap<>();
        for (int i = 0; i < contributions.size(); i++) {
            BlockPartProperties contribution = contributions.get(i);
            BlockState state = blocks.get(i).state();
            mass += contribution.mass();
            if (!hasChamber && contribution.thrust() > 0 && !(state.getBlock() instanceof NozzleSegmentBlock)) {
                double combinedThrust = legacyThrust + contribution.thrust();
                electricPower = electricPower * (legacyThrust / combinedThrust)
                        + contribution.electricPower() * (contribution.thrust() / combinedThrust);
                legacyThrust = combinedThrust;
                blockRatings.add(new EnginePerformance(contribution.thrust(), contribution.vacuumSpecificImpulse(),
                        contribution.seaLevelSpecificImpulse()));
            }
            if (contribution.heatResistance() > 0) {
                heat = Math.min(heat, contribution.heatResistance());
            }
            electricCapacity += contribution.electricCapacity();
            wheelTorque += contribution.wheelTorque();
            generatorPower += contribution.generatorPower();
            wheelPower += contribution.wheelPower();
            if (PartType.isProbeCore(state)) {
                controlPower += contribution.controlPower();
            }
            contribution.fuelCapacity().forEach((fuel, amount) -> fuelCapacity.merge(fuel, amount, Double::sum));
        }
        var cavities = TankCavities.find(blocks, tankWalls);
        for (var cavity : cavities) {
            if (cavity.capacity() > 0) {
                fuelCapacity.merge(cavity.fuel(), cavity.capacity(), Double::sum);
            }
        }
        List<PartEngine> engines;
        EnginePerformance rating;
        if (hasChamber) {
            engines = ModularEngines.bake(blocks);
            rating = EnginePerformance.combine(engines.stream().map(PartEngine::performance).toList());
            electricPower = engines.stream().mapToDouble(PartEngine::electricPower).sum();
        } else {
            rating = EnginePerformance.combine(blockRatings);
            engines = PartEngine.fromRatedBlocks(blocks, rating, electricPower);
        }
        if (!finite(mass, rating.thrust(), rating.vacuumSpecificImpulse(), rating.seaLevelSpecificImpulse(),
                electricCapacity, electricPower, wheelTorque, controlPower, generatorPower, wheelPower)
                || fuelCapacity.values().stream().anyMatch(value -> !Double.isFinite(value))) {
            return Optional.empty();
        }

        double centerX = 0, centerY = 0, centerZ = 0;
        for (int i = 0; i < blocks.size(); i++) {
            var pos = blocks.get(i).pos();
            double weight = mass == 0 ? 1.0 / blocks.size() : contributions.get(i).mass() / mass;
            centerX += (pos.getX() + 0.5) * weight;
            centerY += (pos.getY() + 0.5) * weight;
            centerZ += (pos.getZ() + 0.5) * weight;
        }
        var center = new Vec3(centerX, centerY, centerZ);

        double xx = 0;
        double yy = 0;
        double zz = 0;
        double xy = 0;
        double xz = 0;
        double yz = 0;
        for (int i = 0; i < blocks.size(); i++) {
            double blockMass = contributions.get(i).mass();
            var pos = blocks.get(i).pos();
            double x = pos.getX() + 0.5 - centerX;
            double y = pos.getY() + 0.5 - centerY;
            double z = pos.getZ() + 0.5 - centerZ;
            // Each block contributes its unit-cube inertia plus the parallel-axis terms.
            xx += blockMass * (1.0 / 6.0 + y * y + z * z);
            yy += blockMass * (1.0 / 6.0 + x * x + z * z);
            zz += blockMass * (1.0 / 6.0 + x * x + y * y);
            xy -= blockMass * x * y;
            xz -= blockMass * x * z;
            yz -= blockMass * y * z;
        }
        if (!finite(xx, yy, zz, xy, xz, yz)) {
            return Optional.empty();
        }

        BlockPartProperties properties = new BlockPartProperties(mass, fuelCapacity, rating.thrust(), rating.vacuumSpecificImpulse(),
                rating.seaLevelSpecificImpulse(), BlockPartProperties.DEFAULT_DRAG_COEFFICIENT, Double.isFinite(heat) ? heat : 0,
                electricCapacity, electricPower,
                BlockPartProperties.DEFAULT.impactResistance(),
                wheelTorque, controlPower, generatorPower, wheelPower);
        var parachutes = PartParachute.bake(blocks);
        var rcs = PartRcsThruster.bake(blocks, rcsProfiles);
        return Optional.of(new PartSummary(properties, center, new InertiaTensor(xx, yy, zz, xy, xz, yz),
                PartType.classify(blocks.stream().map(HullBlock::state).toList(), !engines.isEmpty(),
                        !parachutes.isEmpty(), fuelCapacity.values().stream().anyMatch(capacity -> capacity > 0)),
                engines, parachutes, rcs, cavities, PartLandingLeg.bake(blocks), PartSolarPanel.collect(blocks),
                HullDockingPort.bake(blocks, rejected)));
    }

    static boolean finite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    /** Rotates a captured hull summary along with its blocks during docking. */
    public PartSummary rotateYaw(OctahedralGroup rotation) {
        if (rotation == OctahedralGroup.IDENTITY) {
            return this;
        }
        var axes = new Matrix3d(new Vector3d(rotation.rotate(Direction.EAST).step()),
                new Vector3d(rotation.rotate(Direction.UP).step()), new Vector3d(rotation.rotate(Direction.SOUTH).step()));
        var tensor = new Matrix3d(inertia.xx(), inertia.xy(), inertia.xz(), inertia.xy(), inertia.yy(), inertia.yz(),
                inertia.xz(), inertia.yz(), inertia.zz());
        tensor = new Matrix3d(axes).mul(tensor).mul(new Matrix3d(axes).transpose());
        return new PartSummary(properties, rotate(axes, centerOfMass),
                new InertiaTensor(tensor.m00(), tensor.m11(), tensor.m22(), tensor.m01(), tensor.m02(), tensor.m12()), types,
                engines.stream().map(engine -> new PartEngine(rotate(axes, rotation, engine.outlet()),
                        engine.performance(), engine.electricPower(), engine.exitArea())).toList(),
                parachutes.stream().map(chute -> new PartParachute(rotate(axes, chute.center()), chute.performance())).toList(),
                rcs.stream().map(thruster -> new PartRcsThruster(rotate(axes, rotation, thruster.outlet()),
                        thruster.performance())).toList(),
                fuelCavities.stream().map(cavity -> cavity.rotateYaw(pos ->
                        BlockPos.containing(rotate(axes, Vec3.atCenterOf(pos))))).toList(),
                landingLegs.stream().map(leg -> new PartLandingLeg(rotate(axes, leg.anchor()),
                        rotation.rotate(leg.down()), rotation.rotate(leg.facing()), leg.performance())).toList(),
                solarPanels.stream().map(panel -> new PartSolarPanel(rotate(axes, panel.root()),
                        rotation.rotate(panel.facing()), rotation.rotate(PartSolarPanel.positive(panel.axis())).getAxis(),
                        panel.performance())).toList(),
                dockingPorts.stream().map(port -> new HullDockingPort(rotate(axes, port.center()),
                        rotation.rotate(port.normal()), rotation.rotate(port.tangent()), port.size(), port.hollow())).toList());
    }

    private static PartEngine.Outlet rotate(Matrix3d axes, OctahedralGroup rotation, PartEngine.Outlet outlet) {
        return new PartEngine.Outlet(rotate(axes, outlet.point()), rotation.rotate(outlet.exhaust()));
    }

    private static Vec3 rotate(Matrix3d axes, Vec3 point) {
        Vector3dc rotated = axes.transform(new Vector3d(point.x, point.y, point.z));
        return new Vec3(rotated.x(), rotated.y(), rotated.z());
    }
}
