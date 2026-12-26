package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransfer;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineSettings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipStageActions;
import io.github.jxt159753.blockspaceprogram.assembly.StagePerformance;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;

record FlightStagingReadouts(List<Stage> stages, int nextStage, int firstIgnitionStage, double gravity,
        double totalDeltaV, double currentFuel, double fuelFraction, List<Reserve> reserves) {
    private static @Nullable Input previous;
    private static @Nullable FlightStagingReadouts cached;

    static @Nullable FlightStagingReadouts capture(AssembledShipEntity ship, ClientLevel level) {
        var design = ship.design();
        if (design == null) {
            return null;
        }
        var fuel = FuelTransferClient.reading(ship);
        var input = new Input(design, ship.activeStage(), fuel, ship.damagedParts(), ship.ignitedNodes(),
                ship.engineSettings(), surfaceGravity(ship, level));
        if (previous == null || design != previous.design() || fuel != previous.fuel() || !input.equals(previous)) {
            previous = input;
            cached = calculate(input, ship.electric());
        }
        return cached;
    }

    static void clear() {
        previous = null;
        cached = null;
    }

    private static double surfaceGravity(AssembledShipEntity ship, ClientLevel level) {
        if (!level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            var planet = PlanetFlightProperties.clientIn(level.dimension().location());
            return planet != null ? planet.surfaceGravity() : 9.8;
        }
        var orbit = OrbitalRegionClient.flightOrbit(level, ship.getUUID());
        var view = PlanetSkyClient.orbitalViewIn(level);
        var reference = view == null ? null : view.reference().orElse(null);
        var center = orbit != null ? orbit.center() : reference != null ? reference.center() : null;
        var body = center == null ? null : ClientOrbitalState.system().findBody(center);
        return body == null ? Double.NaN : body.gravitationalParameter() / (body.radius() * body.radius());
    }

    private static FlightStagingReadouts calculate(Input input, double electric) {
        var design = input.design();
        var actions = ShipStageActions.calculate(design);
        var fuel = input.fuel();
        int current = input.stage();
        int start = Math.max(0, current);
        int first = start;
        if (current < 0 && actions.firstIgnitionStage() < design.stageCount()) {
            while (first < actions.firstIgnitionStage() && actions.stages().get(first).isEmpty()) {
                first++;
            }
        }
        var performance = fuel == null ? List.<StagePerformance>of() : StagePerformance.calculateRemaining(design, current,
                fuel.segments(), electric, input.damaged(), input.ignited(), input.settings());
        var selection = performance.isEmpty() ? FuelSelection.UNAVAILABLE
                : selectFuel(design, current, input.damaged(), input.ignited(), input.settings(), fuel.segments());
        double totalDeltaV = performance.isEmpty() ? Double.NaN : performance.stream().mapToDouble(StagePerformance::deltaV).sum();
        var stages = new ArrayList<Stage>();
        for (int stage = first; stage < design.stageCount(); stage++) {
            int ignitions = 0;
            boolean separation = false;
            boolean parachute = false;
            boolean fairing = false;
            for (var action : actions.stages().get(stage)) {
                switch (action.kind()) {
                    case IGNITION -> {
                        if (stage == current || !input.ignited().get(action.index())) {
                            ignitions += design.nodes().get(action.index()).engines().size();
                        }
                    }
                    case SEPARATION -> separation = true;
                    case PARACHUTE -> parachute = true;
                    case FAIRING -> fairing = true;
                }
            }
            var metrics = performance.isEmpty() ? null : performance.get(stage - start);
            stages.add(new Stage(stage, ignitions, separation, parachute, fairing, metrics));
        }
        return new FlightStagingReadouts(List.copyOf(stages), Math.max(first, current + 1), actions.firstIgnitionStage(), input.gravity(),
                totalDeltaV, selection.currentFuel(), selection.fraction(), selection.reserves());
    }

    static FuelSelection selectFuel(ShipDesign design, int currentStage, BitSet damaged, BitSet ignited,
            ShipEngineSettings settings, List<FuelTransfer.Segment> segments) {
        var active = new BitSet(design.nodes().size());
        var next = new BitSet(design.nodes().size());
        int nextIgnition = design.stageCount();
        for (int node = damaged.nextClearBit(0); node < design.nodes().size(); node = damaged.nextClearBit(node + 1)) {
            var part = design.nodes().get(node);
            if (!hasEnabledEngine(settings, node, part.engines().size())) {
                continue;
            }
            if (ignited.get(node)) {
                active.set(node);
            } else if (part.engineStage() > currentStage && part.engineStage() <= nextIgnition) {
                if (part.engineStage() < nextIgnition) {
                    next.clear();
                    nextIgnition = part.engineStage();
                }
                next.set(node);
            }
        }

        var selected = active.isEmpty() ? next : active;
        var reserves = new ArrayList<Reserve>();
        double minimum = Double.POSITIVE_INFINITY;
        double total = 0;
        for (var segment : segments) {
            if (segment.nodes().stream().anyMatch(selected::get)) {
                double fraction = segment.capacity() > 0 ? FlightInstrumentReadouts.fraction(segment.fuel(), segment.capacity()) : 0;
                minimum = Math.min(minimum, fraction);
                total += segment.fuel();
                if (segment.separationStage() > currentStage && segment.capacity() > 0) {
                    for (int node : segment.nodes()) {
                        var command = design.nodes().get(node);
                        var plan = command.recovery();
                        if (plan.enabled() && command.isCommandNode()) {
                            if (damaged.get(node)) break;
                            reserves.add(new Reserve(segment.id(), fraction,
                                    FlightInstrumentReadouts.fraction(plan.reserveKg(), segment.capacity())));
                            break;
                        }
                    }
                }
            }
        }
        double currentFuel = !active.isEmpty() || currentStage < 0 ? total : 0;
        return new FuelSelection(currentFuel, Double.isFinite(minimum) ? minimum : Double.NaN, List.copyOf(reserves));
    }

    private static boolean hasEnabledEngine(ShipEngineSettings settings, int node, int engines) {
        for (int engine = 0; engine < engines; engine++) {
            if (settings.get(node, engine).enabled()) {
                return true;
            }
        }
        return false;
    }

    record Stage(int index, int ignitions, boolean separation, boolean parachute, boolean fairing,
            @Nullable StagePerformance performance) {
        boolean hasReadouts() {
            return performance != null && (performance.burnTime() > 0 || performance.thrust().lengthSquared() > 0);
        }
    }

    record Reserve(int segment, double fuel, double threshold) {}

    record FuelSelection(double currentFuel, double fraction, List<Reserve> reserves) {
        private static final FuelSelection UNAVAILABLE = new FuelSelection(Double.NaN, Double.NaN, List.of());
    }

    private record Input(ShipDesign design, int stage, @Nullable FuelTransfer.Reading fuel, BitSet damaged, BitSet ignited,
            ShipEngineSettings settings, double gravity) {}
}
