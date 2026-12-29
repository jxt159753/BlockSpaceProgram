package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** One server-thread ledger per level. Pipe pushes and the end-of-tick pull share the same allocations. */
final class PadFueling {
    private static final Map<ServerLevel, PadFueling> LEVELS = new IdentityHashMap<>();
    private final Set<AssembledShipEntity> ships = new HashSet<>();
    private final Map<BlockPos, Network> pads = new Object2ObjectOpenHashMap<>();
    private final PadTopology.Cache topology = new PadTopology.Cache();
    private final List<Network> active = new ArrayList<>();
    // Rounding credit stays with one pad cell, even when a network splits or merges.
    private final Map<BlockPos, Map<ResourceLocation, Double>> credits = new HashMap<>();
    private long tick = Long.MIN_VALUE;

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> LEVELS.remove(event.getLevel()));
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (!(event.getLevel() instanceof ServerLevel level) || !level.tickRateManager().runsNormally()) return;
            var ledger = LEVELS.get(level);
            if (ledger != null) ledger.finish(level);
        });
    }

    static void add(ServerLevel level, AssembledShipEntity ship) {
        LEVELS.computeIfAbsent(level, ignored -> new PadFueling()).ships.add(ship);
    }

    static void remove(ServerLevel level, AssembledShipEntity ship) {
        var ledger = LEVELS.get(level);
        if (ledger != null) ledger.ships.remove(ship);
    }

    private Network network(ServerLevel level, BlockPos pos, WorldWrapping.XAxis wrapping) {
        var network = pads.get(pos);
        if (network != null) return network;
        var layout = topology.resolve(pos, wrapping, cell -> isPad(level, cell),
                () -> PadStacking.connectedPads(level, pos));
        network = new Network(layout);
        for (var cell : layout.cells) pads.put(cell, network);
        active.add(network);
        return network;
    }

    private void prepare(ServerLevel level) {
        if (tick == level.getGameTime()) return;
        tick = level.getGameTime();
        pads.clear();
        active.clear();
        topology.nextTick();
        var wrapping = WorldWrapping.in(level);
        boolean sable = ModList.get().isLoaded("sable");
        for (var ship : ships) {
            var design = ship.design();
            if (ship.isRemoved() || design == null) continue;
            var flight = ship.activeFlight();
            if (design.fuelCapacity() <= 0 || !ship.isVehicle() && !needsFuel(ship)) {
                ship.setPadStatus(false, 0);
                continue;
            }
            Set<BlockPos> contacts = new HashSet<>();
            if (flight != null) {
                flight.collectPadContacts(wrapping, contacts::add);
            } else if (!sable && !ship.isFlyingShip()) {
                for (var node : design.nodes()) {
                    if (node.hull() == null) continue;
                    node.hull().forEach((pos, material) -> {
                        var local = Vec3.atCenterOf(node.hullOrigin().offset(pos));
                        var world = ship.position().add(PartPose.rotate(ship.launchRotation(), local));
                        contacts.add(wrapping.fold(BlockPos.containing(world).below()));
                    });
                }
            }
            Map<Network, Integer> counts = new HashMap<>();
            for (var pos : contacts) {
                if (isPad(level, pos)) counts.merge(network(level, pos, wrapping), 1, Integer::sum);
            }
            var best = PadFlow.select(counts, Comparator.comparing(n -> n.first, PadTopology.ORDER));
            if (best == null) ship.setPadStatus(false, 0);
            else if (flight != null && !flight.isLandedAndStationary()) ship.setPadStatus(true, -1);
            else best.ships.add(new Receiver(ship, flight));
        }
    }

    private void finish(ServerLevel level) {
        prepare(level);
        for (var network : active) {
            network.pull(level);
            for (var receiver : network.ships) {
                receiver.ship.setPadStatus(true, receiver.ready() ? (float) (receiver.delivered * 20) : -1);
            }
        }
        if (tick % 200 == 0) credits.keySet().removeIf(pos -> level.hasChunkAt(pos) && !isPad(level, pos));
    }

    private static boolean needsFuel(AssembledShipEntity ship) {
        var nodes = ship.design().nodes();
        var damage = ship.damagedParts();
        for (int i = 0; i < nodes.size(); i++) {
            if (!damage.get(i) && ship.padFuel(i) + 1e-9 < StagePerformance.fuelCapacity(nodes.get(i))) return true;
        }
        return false;
    }

    private static boolean isPad(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos).is(BlockSpaceProgram.LAUNCH_PAD.get());
    }

    private static final class Receiver {
        final AssembledShipEntity ship;
        final SableShipFlight flight;
        double delivered;

        Receiver(AssembledShipEntity ship, SableShipFlight flight) {
            this.ship = ship;
            this.flight = flight;
        }

        boolean ready() {
            return ship.isAlive() && ship.activeFlight() == flight && (flight == null || flight.isLandedAndStationary());
        }

        double missing(ResourceLocation fuel) {
            if (!ready()) return 0;
            double missing = 0;
            var design = ship.design();
            var damage = ship.damagedParts();
            for (int i = 0; i < design.nodes().size(); i++) {
                if (!damage.get(i)) missing += deficit(design.nodes().get(i), fuel, ship.padFuel(i));
            }
            return missing;
        }

        private static double deficit(ShipDesign.Node node, ResourceLocation fuel, double amount) {
            var properties = node.properties();
            if (properties == null || !properties.fuelCapacity().containsKey(fuel)) return 0;
            double missing = StagePerformance.fuelCapacity(node) - amount;
            return missing > 1e-9 ? missing : 0;
        }

        void accept(ResourceLocation fuel, double kg) {
            var nodes = ship.design().nodes();
            var damage = ship.damagedParts();
            double[] amounts = new double[nodes.size()];
            double[] deficits = new double[nodes.size()];
            for (int i = 0; i < amounts.length; i++) {
                amounts[i] = ship.padFuel(i);
                if (!damage.get(i)) deficits[i] = deficit(nodes.get(i), fuel, amounts[i]);
            }
            PadFlow.distribute(amounts, deficits, kg);
            ship.acceptPadFuel(amounts);
            delivered += kg;
        }
    }

    private final class Network {
        final BlockPos first;
        final PadTopology layout;
        final List<Receiver> ships = new ArrayList<>();
        double budget = ShipServerConfig.FUELING_RATE.get() * 0.05;
        boolean transferring;

        Network(PadTopology layout) {
            this.first = layout.first;
            this.layout = layout;
        }

        double missing(ResourceLocation id) {
            return ships.stream().mapToDouble(receiver -> receiver.missing(id)).sum();
        }

        void deliver(ResourceLocation id, double kg) {
            var deficits = ships.stream().mapToDouble(receiver -> receiver.missing(id)).toArray();
            var shares = PadFlow.shares(Math.min(kg, budget), deficits);
            for (int i = 0; i < shares.length; i++) {
                if (shares[i] > 0) ships.get(i).accept(id, shares[i]);
            }
            double used = Arrays.stream(shares).sum();
            budget = Math.max(0, budget - used);
            var balance = credits.computeIfAbsent(first, ignored -> new LinkedHashMap<>());
            if (kg > used + 1e-10) balance.put(id, kg - used);
            else balance.remove(id);
            if (balance.isEmpty()) credits.remove(first);
        }

        int fill(FluidStack resource, FluidAction action, IFluidHandler source) {
            if (transferring || resource.isEmpty() || budget <= 0 || ships.isEmpty()) return 0;
            var mapping = RocketFuel.lookup(resource.getFluid());
            if (mapping == null) return 0;
            var id = mapping.fuel();
            double paid = credits.getOrDefault(first, Map.of()).getOrDefault(id, 0.0);
            int count = Math.min(resource.getAmount(), PadFlow.request(budget, missing(id), mapping.kgPerMb(), paid));
            if (count == 0 || action.simulate()) return count;
            transferring = true;
            try {
                if (source != null) {
                    var drained = source.drain(resource.copyWithAmount(count), FluidAction.EXECUTE);
                    count = drained.getAmount();
                }
                deliver(id, count * mapping.kgPerMb() + paid);
                return count;
            } finally {
                transferring = false;
            }
        }

        void pull(ServerLevel level) {
            if (ships.isEmpty() || budget <= 0) return;
            if (!credits.isEmpty()) {
                for (var pos : layout.cells) {
                    if (pos.equals(first)) continue;
                    var old = credits.remove(pos);
                    if (old != null) old.forEach((id, kg) -> credits.computeIfAbsent(first,
                            ignored -> new LinkedHashMap<>()).merge(id, kg, Double::sum));
                }
            }
            var balance = credits.get(first);
            if (balance != null) new LinkedHashMap<>(balance).forEach(this::deliver);
            if (budget <= 0 || ships.stream().noneMatch(r -> needsFuel(r.ship))) return;
            layout.visitBoundary((pos, side) -> pullFrom(level, pos, side));
        }

        private boolean pullFrom(ServerLevel level, BlockPos pos, Direction side) {
            if (!level.hasChunkAt(pos)) return false;
            var source = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
            if (source == null || source instanceof LaunchPadBlock.Inlet) return false;
            for (int tank = 0; tank < source.getTanks(); tank++) {
                var available = source.getFluidInTank(tank);
                if (available.isEmpty() || RocketFuel.lookup(available.getFluid()) == null) continue;
                var offered = source.drain(available.copy(), FluidAction.SIMULATE);
                fill(offered, FluidAction.EXECUTE, source);
                if (budget <= 0) return true;
            }
            return false;
        }
    }

    static int push(ServerLevel level, BlockPos pos, FluidStack stack, FluidAction action) {
        if (!level.tickRateManager().runsNormally() || !isPad(level, pos)) return 0;
        var ledger = LEVELS.get(level);
        if (ledger == null) return 0;
        ledger.prepare(level);
        var network = ledger.pads.get(pos);
        return network == null ? 0 : network.fill(stack, action, null);
    }
}
