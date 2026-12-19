package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.Sable;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking.Intent;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking.Pending;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditRules.Failure;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import io.github.jxt159753.blockspaceprogram.part.SlideRailBlock;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Server thread only. Neither the plot nor the inventory is mutated while requests are pending. */
final class SableOrbitalEdits {
    private static final Map<Key, Batch> WAITING = new LinkedHashMap<>();
    private static final Map<Slot, Integer> RESERVED = new HashMap<>();
    private static final Map<ServerPlayer, Intent> MINING = new WeakHashMap<>();
    private static final String PREFIX = "flight.blockspaceprogram.edit_";
    private static int pending;

    private SableOrbitalEdits() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer().getTickCount()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                MINING.remove(player);
                for (var batch : List.copyOf(WAITING.values())) {
                    if (batch.queue.values().stream().anyMatch(change -> change.slot.player == player)) {
                        finish(batch, Failure.CHANGED);
                    }
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> {
            MINING.clear();
            for (var batch : List.copyOf(WAITING.values())) finish(batch, Failure.CHANGED);
        });
    }

    static void cancel(AssembledShipEntity ship) {
        MINING.values().removeIf(intent -> intent.ship().equals(ship.getUUID()));
        for (var batch : List.copyOf(WAITING.values())) {
            if (batch.key.ship == ship) finish(batch, Failure.CHANGED);
        }
    }

    private record Key(AssembledShipEntity ship, int node) {}

    private record Slot(ServerPlayer player, int index) {
        ItemStack stack() {
            return player.getInventory().getItem(index);
        }
    }

    private record Change(Slot slot, ItemStack expected, boolean creative, BlockPos hit, BlockPos absolute,
                          BlockState before, BlockState after) {
        boolean removes() {
            return after.isAir();
        }

        boolean valid() {
            var player = slot.player;
            var held = slot.stack();
            if (creative != player.isCreative() || !ItemStack.isSameItemSameComponents(expected, held)) return false;
            if (removes() && player.getInventory().selected != slot.index) return false;
            return creative || held.getCount() >= RESERVED.getOrDefault(slot, 0);
        }

        void pay() {
            if (creative || removes()) return;
            slot.stack().shrink(1);
            slot.player.getInventory().setChanged();
        }

        void harvest(ShipCollisionBody body, boolean drops) {
            if (creative || !removes()) return;
            var player = slot.player;
            var level = player.serverLevel();
            var tool = slot.stack();
            var copy = tool.copy();
            var world = BlockPos.containing(body.subLevel().logicalPose().transformPosition(Vec3.atCenterOf(absolute)));
            tool.mineBlock(level, before, absolute, player);
            if (drops) before.getBlock().playerDestroy(level, player, world, before, null, copy);
            if (tool.isEmpty() && !copy.isEmpty()) EventHooks.onPlayerDestroyItem(player, copy, InteractionHand.MAIN_HAND);
        }
    }

    private static final class Batch {
        final Key key;
        final ShipDesign.Node original;
        final SableShipFlight flight;
        final ShipCollisionBody body;
        final long version;
        final int opened;
        final Map<BlockPos, Change> queue = new LinkedHashMap<>();
        int size;
        double capacity;
        double electric;

        Batch(Key key, SableShipFlight flight, ShipCollisionBody body, int tick) {
            this.key = key;
            this.original = key.ship.design().nodes().get(key.node);
            this.flight = flight;
            this.body = body;
            this.version = key.ship.editVersion(key.node);
            this.opened = tick;
            this.size = original.hull().size();
            this.capacity = StagePerformance.fuelCapacity(original);
            this.electric = StagePerformance.electricCapacity(original);
        }

        void add(BlockPos local, Change change) {
            queue.put(local, change);
            pending++;
            if (!change.creative && !change.removes()) RESERVED.merge(change.slot, 1, Integer::sum);
            int sign = change.removes() ? -1 : 1;
            size += sign;
            var state = change.removes() ? change.before : change.after;
            var properties = BlockPartProperties.get(state);
            capacity += sign * properties.fuelCapacity().values().stream().mapToDouble(Double::doubleValue).sum();
            electric += sign * properties.electricCapacity();
            var player = change.slot.player;
            if (!change.removes()) OrbitalEditNetworking.pending(player, new Pending(key.ship.getUUID(), change.absolute, true));
            double before = StagePerformance.fuelCapacity(original);
            double oldElectric = StagePerformance.electricCapacity(original);
            Component message;
            if (Math.abs(capacity - before) > 1.0e-6) {
                double loss = Math.max(0, flight.editState().nodeFuel(key.node) - capacity);
                message = Component.translatable(PREFIX + "capacity", queue.size(), decimal(before), decimal(capacity), decimal(loss));
            } else if (Math.abs(electric - oldElectric) > 1.0e-6) {
                double loss = Math.max(0, flight.editState().nodeElectric(key.node) - electric);
                message = Component.translatable(PREFIX + "electric", queue.size(), decimal(oldElectric), decimal(electric), decimal(loss));
            } else {
                message = Component.translatable(PREFIX + "pending", queue.size());
            }
            player.displayClientMessage(message, true);
        }
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.2f", Math.max(0, value));
    }

    static void accept(ServerPlayer player, Intent intent) {
        if (intent.remove()) {
            // The intent alone cannot bypass the vanilla mining time or a cancelled break event.
            if (intent.hand() == InteractionHand.MAIN_HAND) MINING.put(player, intent);
        } else {
            submit(player, intent);
        }
    }

    static boolean mined(ServerPlayer player, BlockPos pos) {
        var intent = MINING.remove(player);
        if (intent == null || !intent.hit().equals(pos)) return false;
        submit(player, intent);
        return true;
    }

    private static void submit(ServerPlayer player, Intent intent) {
        try {
            var failure = enqueue(player, intent);
            if (failure != Failure.NONE) notify(player, failure);
        } catch (RuntimeException error) {
            LogUtils.getLogger().warn("Invalid orbital edit for {}", intent.ship(), error);
            notify(player, Failure.BLOCK);
        }
    }

    private static void notify(ServerPlayer player, Failure failure) {
        player.displayClientMessage(Component.translatable(PREFIX + failure.name().toLowerCase(Locale.ROOT)), true);
    }

    private static boolean permitted(AssembledShipEntity ship, ServerPlayer player) {
        var owner = ship.owner();
        return player.level() == ship.level() && player.isAlive() && !player.isSpectator() && !(player instanceof FakePlayer)
                && OrbitalEditRules.permitted(owner != null && (player.getUUID().equals(owner)
                        || BlockSpaceProgram.facilities().sharesOwner(player, owner)), player.hasPermissions(2), player.mayBuild());
    }

    private static Failure block(BlockState state, ServerPlayer player, BlockPos pos) {
        var block = state.getBlock();
        boolean changesSegments = HullAssembly.cutNormal(state) != null || block instanceof JointBlock
                || block instanceof SlideRailBlock || block instanceof DockingInterfaceBlock
                || block instanceof PartConnectorBlock marker && marker.kind().dockable()
                || ShellMarkerBlock.isMarker(state) || EnvelopeFairings.isBase(state);
        boolean singleCell = !(block instanceof BedBlock || block instanceof DoorBlock || block instanceof DoublePlantBlock);
        // A stateless renderer may be allowed on a captured hull. Live edits never add or remove block entities.
        boolean capturable = !state.hasBlockEntity() && !(block instanceof GameMasterBlock)
                && !HullAssembly.isBoundary(state) && HullBlock.canCapture(player.serverLevel(), pos, state);
        return OrbitalEditRules.material(changesSegments, singleCell, capturable);
    }

    private static Failure enqueue(ServerPlayer player, Intent intent) {
        var level = player.serverLevel();
        if (!(level.getEntity(intent.ship()) instanceof AssembledShipEntity ship)
                || ship.activeFlight() == null || ship.design() == null) return Failure.UNAVAILABLE;
        var flight = ship.activeFlight();
        if (!permitted(ship, player)) return Failure.OWNER;
        var failure = flight.editFailure();
        if (failure != Failure.NONE) return failure;
        var held = player.getItemInHand(intent.hand());
        if (Item.getId(held.getItem()) != intent.item() || !held.isItemEnabled(level.enabledFeatures())
                || !intent.remove() && !(held.getItem() instanceof BlockItem)) {
            return Failure.CHANGED;
        }

        var from = Sable.HELPER.projectOutOfSubLevel(level, player.getEyePosition());
        var to = from.add(player.getLookAngle().scale(player.blockInteractionRange()));
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(intent.hit()) || hit.getDirection() != intent.face()
                || !flight.canReachHull(player, intent.hit())) return Failure.CHANGED;
        var body = flight.editBody(intent.hit());
        if (body == null) return Failure.BLOCK;
        var design = ship.design();
        int node = OrbitalEditNetworking.nodeAt(design, intent.hit().subtract(body.plotOrigin()));
        if (node < 0 || flight.editState().isDamaged(node)) return Failure.BLOCK;
        if (ship.editVersion(node) != intent.version()) {
            OrbitalEditNetworking.snapshot(player, ship, node);
            return Failure.CHANGED;
        }

        var absolute = intent.remove() ? intent.hit() : intent.hit().relative(hit.getDirection());
        var local = absolute.subtract(body.plotOrigin()).subtract(design.nodes().get(node).hullOrigin());
        if (!OrbitalEditNetworking.cell(local).inRange() || level.isOutsideBuildHeight(absolute)
                || Sable.HELPER.getContaining(level, absolute) != body.subLevel()) return Failure.BLOCK;
        var before = level.getBlockState(absolute);
        BlockState after;
        if (intent.remove()) {
            failure = block(before, player, absolute);
            after = Blocks.AIR.defaultBlockState();
        } else {
            if (!before.isAir()) return Failure.BLOCK;
            var context = new BlockPlaceContext(player, intent.hand(), held, hit);
            var item = (BlockItem) held.getItem();
            if (!context.getClickedPos().equals(absolute)) return Failure.BLOCK;
            after = item.getBlock().getStateForPlacement(context);
            if (after == null || after.getBlock().asItem() != held.getItem() || !after.canSurvive(level, absolute)
                    || !level.isUnobstructed(after, absolute, CollisionContext.of(player))) return Failure.BLOCK;
            failure = block(after, player, absolute);
        }
        if (failure != Failure.NONE) return failure;

        int tick = level.getServer().getTickCount();
        var key = new Key(ship, node);
        var batch = WAITING.get(key);
        if (batch == null) batch = new Batch(key, flight, body, tick);
        if (pending >= OrbitalEditRules.MAX_PENDING || batch.queue.size() >= OrbitalEditRules.MAX_CHANGES
                || tick - batch.opened >= OrbitalEditRules.BATCH_TICKS || batch.queue.containsKey(local)) return Failure.BUSY;
        var inventory = player.getInventory();
        var slot = new Slot(player, intent.hand() == InteractionHand.MAIN_HAND ? inventory.selected : Inventory.SLOT_OFFHAND);
        var change = new Change(slot, held.copy(), player.isCreative(), intent.hit(), absolute, before, after);
        if (!change.removes() && !OrbitalEditRules.canReserve(held.getCount(), RESERVED.getOrDefault(slot, 0),
                change.creative)) return Failure.BUSY;
        if (!change.removes()) {
            failure = placement(batch, design, local);
            if (failure != Failure.NONE) return failure;
        }
        WAITING.put(key, batch);
        batch.add(local, change);
        return Failure.NONE;
    }

    private static Failure placement(Batch batch, ShipDesign design, BlockPos local) {
        var cell = OrbitalEditNetworking.cell(batch.original.hullOrigin().offset(local));
        boolean blocked = ShipDocking.openPorts(design, new BitSet(), Set.of()).stream().anyMatch(port ->
                cell.blocksPort(port.center().x, port.center().y, port.center().z, port.normal().getStepX(),
                        port.normal().getStepY(), port.normal().getStepZ(), port.size() / 4.0));
        int sizeBefore = batch.size - (batch.queue.containsKey(local) ? 1 : 0);
        return OrbitalEditRules.placement(cell, batch.key.node, sizeBefore, ShipServerConfig.MAX_HULL_BLOCKS.get(), at -> {
            var pos = new BlockPos(at.x(), at.y(), at.z());
            if (batch.flight.editState().cells().containsKey(pos)) return -2;
            return OrbitalEditNetworking.nodeAt(design, pos);
        }, blocked);
    }

    private static void tick(int tick) {
        OrbitalEditNetworking.sendSnapshots();
        if (WAITING.isEmpty()) return;
        long started = System.nanoTime();
        int processed = 0;
        for (var batch : List.copyOf(WAITING.values())) {
            if (WAITING.get(batch.key) != batch) continue;
            int age = tick - batch.opened;
            if (age >= OrbitalEditRules.TIMEOUT_TICKS) {
                finish(batch, Failure.TIMEOUT);
                continue;
            }
            if (age + 1 < OrbitalEditRules.BATCH_TICKS) break;
            boolean large = batch.original.hull().size() >= 8192;
            if (!OrbitalEditRules.canProcess(System.nanoTime() - started, ShipServerConfig.ORBITAL_EDIT_BUDGET.get(),
                    processed, large)) break;
            Failure result = Failure.CHANGED;
            try {
                result = commit(batch);
            } catch (RuntimeException error) {
                LogUtils.getLogger().warn("Could not commit orbital edit for {} node {}", batch.key.ship.getUUID(), batch.key.node, error);
            } finally {
                finish(batch, result);
            }
            processed++;
            if (large) break;
        }
    }

    private static Failure commit(Batch batch) {
        var ship = batch.key.ship;
        int node = batch.key.node;
        var flight = batch.flight;
        var design = ship.design();
        if (ship.activeFlight() != flight || design == null || !design.equals(flight.editState().layout())
                || node >= design.nodes().size()
                || design.nodes().get(node) != batch.original || ship.editVersion(node) != batch.version
                || flight.editState().isDamaged(node)) return Failure.CHANGED;
        var failure = flight.editFailure();
        if (failure != Failure.NONE) return failure;
        if (batch.size > ShipServerConfig.MAX_HULL_BLOCKS.get()) return Failure.LIMIT;
        var changes = new LinkedHashMap<BlockPos, BlockState>();
        var uses = new HashMap<Slot, Integer>();
        var drops = new HashSet<BlockPos>();
        for (var entry : batch.queue.entrySet()) {
            var change = entry.getValue();
            var player = change.slot.player;
            if (!permitted(ship, player)) return Failure.OWNER;
            if (!change.valid() || !flight.canReachHull(player, change.hit) || flight.editBody(change.hit) != batch.body
                    || player.level().getBlockState(change.absolute) != change.before) return Failure.CHANGED;
            failure = block(change.removes() ? change.before : change.after, player, change.absolute);
            if (failure != Failure.NONE) return failure;
            if (!change.removes()) {
                failure = placement(batch, design, entry.getKey());
                if (failure != Failure.NONE) return failure;
                if (!change.after.canSurvive(player.level(), change.absolute)
                        || !player.level().isUnobstructed(change.after, change.absolute, CollisionContext.of(player))) {
                    return Failure.BLOCK;
                }
            } else if (!change.creative) {
                if (change.expected.isDamageableItem() && uses.merge(change.slot, 1, Integer::sum)
                        > change.expected.getMaxDamage() - change.expected.getDamageValue()) return Failure.CHANGED;
                // Tool checks may inspect the block in the level. At loot time the plot already contains air.
                if (change.before.canHarvestBlock(player.level(), change.absolute, player)) drops.add(change.absolute);
            }
            changes.put(entry.getKey(), change.after);
        }

        long start = System.nanoTime();
        var layout = AssemblyHullEditor.editFlightNode(design, node, changes);
        LogUtils.getLogger().debug("Orbital edit node {} ({} blocks, {} changes): recognition {} us", node, batch.size,
                changes.size(), (System.nanoTime() - start) / 1000);
        if (layout == null) return Failure.SEGMENT;
        if (layout.flightLayoutBytes(ship.registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) return Failure.LIMIT;
        for (var passenger : ship.getPassengers()) {
            var seat = ship.assignedSeat(passenger);
            if (!seat.existsIn(layout) || !Objects.equals(seat.hullBlock(design), seat.hullBlock(layout))) return Failure.SEGMENT;
        }
        var state = flight.editState();
        long prepare = System.nanoTime();
        var updated = state.withGraph(layout, state.stage(), ship.dockingState(), node);
        long projected = System.nanoTime();
        var delta = OrbitalEditNetworking.prepare(ship, updated, node, changes);
        flight.applyHullEdit(updated, node, batch.version + 1);
        batch.queue.values().forEach(Change::pay);
        for (var change : batch.queue.values()) {
            try {
                change.harvest(batch.body, drops.contains(change.absolute));
            } catch (RuntimeException error) {
                LogUtils.getLogger().warn("Could not run ship block loot hook for {}", change.before, error);
            }
        }
        OrbitalEditNetworking.broadcast(ship, delta);
        LogUtils.getLogger().debug("Orbital edit node {}: flight state and projections {} us, total commit {} us", node,
                (projected - prepare) / 1000, (System.nanoTime() - start) / 1000);
        return Failure.NONE;
    }

    private static void finish(Batch batch, Failure reason) {
        if (!WAITING.remove(batch.key, batch)) return;
        pending -= batch.queue.size();
        for (var change : batch.queue.values()) {
            if (!change.removes() && !change.creative) {
                RESERVED.computeIfPresent(change.slot, (slot, count) -> count == 1 ? null : count - 1);
            }
            var player = change.slot.player;
            if (player.hasDisconnected()) continue;
            if (!change.removes()) OrbitalEditNetworking.pending(player, new Pending(batch.key.ship.getUUID(), change.absolute, false));
        }
        batch.queue.values().stream().map(change -> change.slot.player).distinct().filter(player -> !player.hasDisconnected())
                .forEach(player -> {
                    if (reason != Failure.NONE) notify(player, reason);
                    else player.displayClientMessage(Component.translatable(PREFIX + "applied", batch.queue.size()), true);
                });
    }
}
