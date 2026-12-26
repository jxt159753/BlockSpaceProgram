package io.github.jxt159753.blockspaceprogram.assembly;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LevelExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundFreezePlayerPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.HiddenHullRecovery;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3d;

public final class SableHullInteractions {
    private record Arrival(UUID plot, Vec3 destination, Vec3 anchor) {
        boolean follow(ServerPlayer player) {
            var container = SubLevelContainer.getContainer(player.serverLevel());
            if (player.isPassenger() || !player.isAlive() || container == null
                    || !(container.getSubLevel(plot) instanceof ServerSubLevel hull) || hull.isRemoved()) {
                return false;
            }
            ((EntityMovementExtension) player).sable$setTrackingSubLevel(hull);
            player.setPos(hull.logicalPose().transformPosition(anchor));
            player.connection.resetPosition();
            return true;
        }
    }

    private static final Map<ServerPlayer, Arrival> ARRIVALS = new WeakHashMap<>();

    private SableHullInteractions() {}

    static boolean inSubLevel(Level level, BlockPos pos) {
        return Sable.HELPER.getContaining(level, pos) != null;
    }

    static void awaitPlot(ServerPlayer player, ServerSubLevel hull, Vec3 position) {
        // Sable releases the client at this anchor once the destination plot can collide.
        var anchor = hull.logicalPose().transformPositionInverse(new Vector3d(position.x, position.y, position.z));
        var id = hull.getUniqueId();
        if (player.isChangingDimension()) {
            // The server already has the new plot. Only the client needs to wait for it.
            ARRIVALS.put(player, new Arrival(id, position, new Vec3(anchor.x, anchor.y, anchor.z)));
            ((EntityMovementExtension) player).sable$setTrackingSubLevel(hull);
        } else {
            ((PlayerFreezeExtension) player).sable$freezeTo(id, anchor);
        }
        player.connection.send(new ClientboundCustomPayloadPacket(new ClientboundFreezePlayerPacket(id, anchor)));
    }

    public static ServerboundMovePlayerPacket resolveArrival(ServerPlayer player, ServerboundMovePlayerPacket packet) {
        if (player.isChangingDimension() || !packet.hasPosition() || ARRIVALS.isEmpty()) {
            return packet;
        }
        // Vanilla echoes the teleport's world coordinates immediately after accepting it.
        // Consume only the first position and leave actual movement unchanged.
        var arrival = ARRIVALS.remove(player);
        if (arrival == null || !(packet instanceof ServerboundMovePlayerPacket.PosRot)
                || !arrival.destination().equals(new Vec3(packet.getX(0), packet.getY(0), packet.getZ(0)))
                || !arrival.follow(player)) {
            return packet;
        }
        return new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(),
                packet.getYRot(0), packet.getXRot(0), packet.isOnGround());
    }

    static void register() {
        HiddenHullRecovery.setSubLevelLookup(SableHullInteractions::inSubLevel);
        HullPlotGuard.watch(SableShipFlight::hasHullAt);
        NeoForge.EVENT_BUS.addListener((PistonEvent.Pre event) -> {
            if (event.getLevel() instanceof ServerLevel level && SableShipFlight.hasHullAt(level, event.getPos())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                event.getAffectedBlocks().removeIf(pos -> SableShipFlight.hasHullAt(level, pos));
            }
        });
        NeoForge.EVENT_BUS.addListener(SableHullInteractions::onBreak);
        NeoForge.EVENT_BUS.addListener(SableHullInteractions::onPlace);
        NeoForge.EVENT_BUS.addListener(SableHullInteractions::onUse);
        NeoForge.EVENT_BUS.addListener(SableHullInteractions::onPlayerTick);
    }

    private static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var level = player.serverLevel();
            var pos = event.getPos();
            var stack = event.getItemStack();
            var mode = stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get()) ? ShipWrenchSettings.get(stack).mode() : null;
            if (mode != Mode.REFUEL && SableShipFlight.releaseWrenchCarry(player, event.getHand())) {
                event.setCancellationResult(InteractionResult.CONSUME);
                event.setCanceled(true);
                return;
            }
            boolean emptyHands = player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
            boolean appearanceEdit = stack.getItem() instanceof DyeItem || mode != null && mode.editsHull();
            var state = level.getBlockState(pos);
            boolean lockedHull = (mode == Mode.ROTATE || state.getBlock() instanceof ConnectedHullBlock
                    && (appearanceEdit || emptyHands && !DockingInterfaceBlock.isHatch(state)))
                    && inSubLevel(level, pos);
            if (lockedHull && appearanceEdit) {
                notifyPlayer(player);
                event.setCancellationResult(InteractionResult.CONSUME);
                event.setCanceled(true);
                return;
            }
            InteractionResult result = SableShipFlight.interactWithHull(player, event.getHand(), event.getHitVec());
            if (result != InteractionResult.PASS) {
                event.setCancellationResult(result);
                event.setCanceled(true);
            } else if (lockedHull) {
                event.setUseBlock(TriState.FALSE);
            }
        }
    }

    static boolean canStand(ServerPlayer player, Vec3 position) {
        var level = player.serverLevel();
        var bounds = player.getDimensions(Pose.STANDING).makeBoundingBox(position);
        if (!level.getWorldBorder().isWithinBounds(bounds) || !level.noCollision(player, bounds)) {
            return false;
        }
        // Outside build height there is no terrain. Within it, collision queries can skip unloaded chunks.
        if (bounds.minY < level.getMaxBuildHeight() && bounds.maxY > level.getMinBuildHeight()
                && !level.hasChunksAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                        BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
            return false;
        }
        var vectors = ((LevelExtension) level).sable$getJOMLSink();
        var playerBox = new OrientedBoundingBox3d(vectors);
        var blockBox = new OrientedBoundingBox3d(vectors);
        var center = bounds.getCenter();
        playerBox.getPosition().set(center.x, center.y, center.z);
        playerBox.getDimensions().set(bounds.getXsize(), bounds.getYsize(), bounds.getZsize());
        for (var subLevel : Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(bounds))) {
            var pose = subLevel.logicalPose();
            var plotBounds = new BoundingBox3d(bounds).transformInverse(pose).toMojang();
            blockBox.setOrientation(pose.orientation());
            for (var shape : level.getBlockCollisions(player, plotBounds)) {
                for (var box : shape.toAabbs()) {
                    var blockCenter = pose.transformPosition(box.getCenter());
                    blockBox.getPosition().set(blockCenter.x, blockCenter.y, blockCenter.z);
                    blockBox.getDimensions().set(box.getXsize(), box.getYsize(), box.getZsize()).mul(pose.scale());
                    if (OrientedBoundingBox3d.satToleranced(playerBox, blockBox, 1.0e-7) != null) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getPlayer() instanceof ServerPlayer player
                && SableShipFlight.hasHullAt(level, event.getPos())) {
            event.setCanceled(true);
            if (!SableOrbitalEdits.mined(player, event.getPos())) notifyPlayer(player);
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        boolean inHull = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot -> SableShipFlight.hasHullAt(level, snapshot.getPos()))
                : SableShipFlight.hasHullAt(level, event.getPos());
        if (inHull) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer player) notifyPlayer(player);
        }
    }

    private static void notifyPlayer(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("flight.blockspaceprogram.hull_edit_locked"), true);
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.isChangingDimension()) {
            var arrival = ARRIVALS.get(player);
            if (arrival != null && !arrival.follow(player)) {
                ARRIVALS.remove(player);
            }
        }
        if (player.fallDistance > 0
                && !player.isPassenger() && Sable.HELPER.getTrackingSubLevel(player) instanceof ServerSubLevel hull
                && SableShipFlight.hasHullAt(player.serverLevel(), hull.getPlot().getCenterBlock())) {
            // Sable tracks this player's supporting surface. Its world descent is not a player fall.
            player.resetFallDistance();
        }
    }
}
