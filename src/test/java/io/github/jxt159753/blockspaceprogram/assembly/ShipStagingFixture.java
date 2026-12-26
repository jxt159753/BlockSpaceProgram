package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;

public final class ShipStagingFixture {
    private ShipStagingFixture() {}

    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    public static ShipDesign rocket() {
        return new ShipDesign(List.of(node(120, 0, 0, 2).withStages(2, 3), node(300, 0, 0, 0),
                node(40, 0, 0, 0), node(40, 0, 0, 0)), List.of(link(0, 1, 2), link(1, 2, 1), link(1, 3, 1)), 4);
    }

    public static ShipDesign recoverableRocket() {
        var core = node(100, 0, 0, 0);
        var tank = node(40, 0, 0, 0);
        var engine = node(20, 0, 0, 0).part();
        var probe = new Part(engine.size(), engine.properties(), engine.centerOfMass(), engine.inertia(),
                Set.of(PartType.ENGINE, PartType.PROBE_CORE, PartType.FUEL_TANK), List.of(), engine.engines(),
                Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        var command = ShipDesign.Node.placed(probe, PartPose.ROOT);
        return new ShipDesign(List.of(core, tank, command), List.of(link(0, 1, 1), link(1, 2, -1)), 2);
    }

    static ShipDesign.Node node(double fuel, double electric, double draw, int stage) {
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        double isp = 1_000 / VacuumPropulsion.STANDARD_GRAVITY;
        var engine = new PartEngine(new PartEngine.Outlet(new Vec3(0.5, 0, 0.5), Direction.DOWN),
                new EnginePerformance(8_000, isp, isp), draw);
        var properties = new BlockPartProperties(100, Map.of(ResourceLocation.parse("blockspaceprogram:fuel"), fuel),
                8_000, isp, isp, 0, 0, electric, draw, 8);
        var part = new Part(sample.size(), properties, sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.ENGINE, PartType.FUEL_TANK), List.of(), List.of(engine), Optional.empty(), Optional.empty(),
                List.of(), List.of(), List.of());
        return ShipDesign.Node.placed(part, PartPose.ROOT).withStages(stage, -1);
    }

    static ShipDesign.Link link(int first, int second, int stage) {
        return new ShipDesign.Link(new ShipDesign.Endpoint(first, -1, Direction.UP, Vec3.ZERO),
                new ShipDesign.Endpoint(second, -1, Direction.DOWN, Vec3.ZERO), true, stage >= 0, stage);
    }

    public static List<FuelTransfer.Segment> segments(double core, double left, double right) {
        return List.of(segment(0, 120, 120), segment(1, core, 300), segment(2, left, 40), segment(3, right, 40));
    }

    static FuelTransfer.Segment segment(int node, double amount, double capacity) {
        return new FuelTransfer.Segment(node + 1, -1, List.of(node), amount, capacity);
    }

    public static ShipEngineSettings settings() {
        return ShipEngineSettings.EMPTY;
    }

    public static ShipEngineSettings setting(int node, boolean enabled, int limit) {
        return ShipEngineSettings.EMPTY.with(Map.of(new ShipEngineSettings.Key(node, 0), new ShipEngineSettings.Setting(enabled, limit)));
    }

    public static BitSet bits(int... nodes) {
        var result = new BitSet();
        for (int node : nodes) {
            result.set(node);
        }
        return result;
    }
}
