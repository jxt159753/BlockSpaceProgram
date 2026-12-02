package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import io.github.jxt159753.blockspaceprogram.experiment.batch.ShipBuildTrace;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class BatchBuildCommands {
    private static final BlockPos PAD = new BlockPos(10, 158, 0);
    private static UUID selectedShip;

    private BatchBuildCommands() {}

    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("batch342").requires(source -> source.hasPermission(2));
        for (String scene : List.of("launch", "dock")) {
            var command = Commands.literal(scene);
            for (String size : List.of("small", "large")) {
                command.then(Commands.literal(size).executes(context -> {
                    var source = context.getSource();
                    boolean large = "large".equals(size);
                    var ship = "launch".equals(scene) ? launch(player(source), large) : dock(player(source), large);
                    selectedShip = ship.getUUID();
                    return report(source, describe(ship));
                }));
            }
            root.then(command);
        }
        root.then(Commands.literal("state").executes(context -> report(context.getSource(), describe(ship(context.getSource())))));
        root.then(Commands.literal("stage").executes(context -> {
            var source = context.getSource();
            var ship = ship(source);
            return report(source, "stage=" + ship.activeStage() + " requested=" + ship.activeFlight().requestStage());
        }));
        root.then(Commands.literal("wall").executes(context -> report(context.getSource(), wall(ship(context.getSource())))));
        root.then(Commands.literal("omit").executes(context -> report(context.getSource(), omitChunk(ship(context.getSource())))));
        root.then(Commands.literal("fault").executes(context -> report(context.getSource(), fault(context.getSource().getLevel()))));
        event.getDispatcher().register(root);
    }

    private static ServerPlayer player(CommandSourceStack source) {
        var sender = source.getPlayer();
        return sender != null ? sender : source.getServer().getPlayerList().getPlayers().getFirst();
    }

    private static int report(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), true);
        return 1;
    }

    private static AssembledShipEntity ship(CommandSourceStack source) {
        var level = player(source).serverLevel();
        if (selectedShip != null && level.getEntity(selectedShip) instanceof AssembledShipEntity selected) {
            return selected;
        }
        for (var entity : level.getAllEntities()) {
            if (entity instanceof AssembledShipEntity ship && ship.activeFlight() != null) {
                return ship;
            }
        }
        throw new IllegalStateException("No active fixture ship");
    }

    private static ShipCollisionBody body(AssembledShipEntity ship) {
        var container = SubLevelContainer.getContainer((ServerLevel) ship.level());
        var subLevel = (ServerSubLevel) container.getSubLevel(ship.activeFlight().bodyId());
        return new ShipCollisionBody(container, subLevel, ship.blockPosition());
    }

    private static String describe(AssembledShipEntity ship) {
        var body = body(ship);
        var bounds = body.subLevel().boundingBox();
        return "ship=" + ship.getUUID() + " body=" + body.subLevel().getUniqueId() + " nodes="
                + ship.design().nodes().size() + " hull=" + ship.design().hullBlockCount() + " stage=" + ship.activeStage()
                + " tracking=" + body.subLevel().getTrackingPlayers().size() + " " + ShipBuildTrace.mass(body)
                + " " + ShipBuildTrace.contents(body.subLevel().getPlot())
                + " bounds=" + bounds.minX() + "," + bounds.minY() + "," + bounds.minZ() + ","
                + bounds.maxX() + "," + bounds.maxY() + "," + bounds.maxZ()
                + " speed=" + ship.activeFlight().motion().velocity().length();
    }

    private static AssembledShipEntity launch(ServerPlayer player, boolean large) {
        var level = player.serverLevel();
        var design = HandoffTestShip.design(level, large);
        if (!large) {
            var links = new ArrayList<>(design.links());
            var nodes = new ArrayList<>(design.nodes());
            var link = links.getLast();
            var endpoint = link.second();
            var engine = nodes.get(endpoint.node());
            var separator = new PartConnector(PartConnector.Kind.SEPARATION, endpoint.anchor(), endpoint.normal(), 1, 1);
            int marker = engine.part().connectors().size();
            nodes.set(endpoint.node(), new ShipDesign.Node(withConnector(engine.part(), separator),
                    engine.pose(), engine.engineStage()));
            var release = new ShipDesign.Endpoint(endpoint.node(), marker, endpoint.normal(), endpoint.anchor());
            links.set(links.size() - 1, new ShipDesign.Link(link.first(), release, true, true, 1));
            design = new ShipDesign(nodes, links, 2);
        }
        if (!design.isValid()) {
            throw new IllegalStateException("Invalid launch fixture");
        }
        var materials = materials(design);
        var containers = new ArrayList<BlockPos>();
        for (Direction direction : Direction.values()) {
            if (direction != Direction.UP) {
                containers.add(PAD.relative(direction));
            }
        }
        for (int slot = 0; slot < 36; slot++) {
            player.getInventory().setItem(slot, materials.isEmpty() ? ItemStack.EMPTY : materials.removeLast());
        }
        for (var pos : containers) {
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            var chest = (ChestBlockEntity) level.getBlockEntity(pos);
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, materials.isEmpty() ? ItemStack.EMPTY : materials.removeLast());
            }
        }
        if (!materials.isEmpty()) {
            throw new IllegalStateException("Not enough fixture inventory");
        }
        var pad = BlockSpaceProgram.LAUNCH_PAD.get();
        level.setBlockAndUpdate(PAD, pad.defaultBlockState());
        var before = new ArrayList<UUID>();
        for (var entity : level.getAllEntities()) {
            if (entity instanceof AssembledShipEntity) {
                before.add(entity.getUUID());
            }
        }
        var hit = new BlockHitResult(Vec3.atCenterOf(PAD), Direction.UP, PAD, false);
        var result = pad.useItemOn(blueprint(design), pad.defaultBlockState(), level, PAD,
                player, InteractionHand.MAIN_HAND, hit);
        if (result != ItemInteractionResult.CONSUME) {
            throw new IllegalStateException("Launch pad rejected " + design.nodes().size() + " nodes");
        }
        level.removeBlock(PAD, false);
        for (var entity : level.getAllEntities()) {
            if (entity instanceof AssembledShipEntity ship && !before.contains(ship.getUUID())) {
                return ship;
            }
        }
        throw new IllegalStateException("Launch did not spawn a ship");
    }

    private static List<ItemStack> materials(ShipDesign design) {
        var inventory = new ArrayList<ItemStack>();
        var hull = new LinkedHashMap<Item, Integer>();
        for (var node : design.nodes()) {
            if (node.part() != null) {
                var stack = new ItemStack(BlockSpaceProgram.BAKED_PART.get());
                stack.set(BlockSpaceProgram.PART_DATA, node.part());
                inventory.add(stack);
            } else {
                node.hull().forEach((pos, block) -> hull.merge(block.state().getBlock().asItem(), 1, Integer::sum));
            }
        }
        hull.forEach((item, count) -> {
            int max = new ItemStack(item).getMaxStackSize();
            for (int remaining = count; remaining > 0; remaining -= max) {
                inventory.add(new ItemStack(item, Math.min(remaining, max)));
            }
        });
        return inventory;
    }

    private static AssembledShipEntity dock(ServerPlayer player, boolean large) {
        var level = player.serverLevel();
        var sample = HandoffTestShip.design(level, large);
        var nodes = new ArrayList<>(sample.nodes());
        int podIndex = 0;
        while (!nodes.get(podIndex).isCommandPod()) {
            podIndex++;
        }
        var pod = nodes.get(podIndex);
        nodes.set(podIndex, new ShipDesign.Node(port(pod.part(), Direction.UP, 1), pod.pose(), -1));
        var primary = new ShipDesign(nodes, sample.links(), sample.stageCount());
        var tugPod = new ShipDesign.Node(port(pod.part(), Direction.DOWN, 0), PartPose.ROOT, -1);
        var tug = new ShipDesign(List.of(tugPod), List.of(), 1);
        Vec3 start = new Vec3(10, 200, 0);
        Vec3 offset = pod.pose().position().add(0, 1.125, 0);
        var ship = AssembledShipEntity.spawn(level, blueprint(primary), start, OctahedralGroup.IDENTITY, player.getUUID());
        var incoming = AssembledShipEntity.spawn(level, blueprint(tug), start.add(offset), OctahedralGroup.IDENTITY,
                player.getUUID());
        if (ship == null || incoming == null) {
            throw new IllegalStateException("Could not spawn docking fixtures");
        }
        return ship;
    }

    private static BakedPart port(BakedPart part, Direction direction, double y) {
        return withConnector(part, new PartConnector(PartConnector.Kind.DOCKING, new Vec3(0.5, y, 0.5), direction, 1, 1));
    }

    private static BakedPart withConnector(BakedPart part, PartConnector connector) {
        var connectors = new ArrayList<>(part.connectors());
        connectors.add(connector);
        return new BakedPart(part.geometry(), part.properties(), part.centerOfMass(), part.inertia(), part.types(),
                part.scale(), connectors, part.engines(), part.displayModel(), part.name(), part.parachutes(), part.rcs(),
                part.landingLegs(), part.proceduralTank());
    }

    private static ItemStack blueprint(ShipDesign layout) {
        var result = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        result.set(BlockSpaceProgram.SHIP_DESIGN, layout);
        return result;
    }

    private static String wall(AssembledShipEntity ship) {
        var level = (ServerLevel) ship.level();
        var bounds = body(ship).subLevel().boundingBox();
        int x = (int) Math.ceil(bounds.maxX()) + 2;
        for (var pos : BlockPos.betweenClosed(x, 153, (int) Math.floor(bounds.minZ()) - 2,
                x, (int) Math.ceil(bounds.maxY()) + 8, (int) Math.ceil(bounds.maxZ()) + 2)) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var flight = ship.activeFlight();
        var motion = flight.motion();
        flight.setMotion(new SableShipFlight.Motion(motion.center().add(0, 5, 0), new Vec3(8, 0, 0),
                motion.orientation(), Vec3.ZERO));
        return "wall_x=" + x + " before " + describe(ship);
    }

    private static String omitChunk(AssembledShipEntity ship) {
        var body = body(ship);
        var plot = body.subLevel().getPlot();
        var chunks = plot.getLoadedChunks();
        var chunk = chunks.stream().filter(holder -> !holder.getPos().equals(plot.getCenterChunk()))
                .findFirst().orElseThrow();
        chunks.remove(chunk);
        return "omit_chunk=" + chunk.getPos() + " " + describe(ship);
    }

    private static String fault(ServerLevel level) {
        if (!ShipBuildTrace.BATCH) {
            throw new IllegalStateException("Fault test requires batch mode");
        }
        var hull = Map.of(BlockPos.ZERO, new SolidBlock(Blocks.WHITE_CONCRETE.defaultBlockState(), 2),
                new BlockPos(17, 0, 0), new SolidBlock(Blocks.CHEST.defaultBlockState(), 3),
                new BlockPos(18, 0, 0), new SolidBlock(Blocks.GLOWSTONE.defaultBlockState(), 4));
        var world = new Vector3d(10, 220, 0);
        var rotation = new Quaterniond();
        ShipBuildTrace.failNextSection();
        try {
            ShipCollisionBody.spawn(level, "Batch failure fixture", Map.of(), hull, List.of(), world, rotation);
            throw new IllegalStateException("Fault was not triggered");
        } catch (IllegalStateException error) {
            var failed = ShipBuildTrace.takeFailedBody();
            if (failed == null) {
                throw error;
            }
            var center = failed.subLevel().getPlot().getCenterChunk();
            var container = failed.container();
            if (container.getSubLevel(failed.subLevel().getUniqueId()) != null
                    || container.getPlot(center.x, center.z) != null) {
                throw new IllegalStateException("Failed build retained a plot", error);
            }
            var retry = ShipCollisionBody.spawn(level, "Batch retry fixture", Map.of(), hull, List.of(), world, rotation);
            try {
                var pos = retry.plotOrigin().offset(17, 0, 0);
                var plot = retry.subLevel().getPlot();
                var chunk = plot.getChunk(plot.toLocal(new net.minecraft.world.level.ChunkPos(pos)));
                if (!(chunk.getBlockEntity(pos) instanceof ChestBlockEntity)) {
                    throw new IllegalStateException("Retry did not create the chest entity");
                }
                return "fault_cleared=true block_entity=true same_slot=" + plot.getCenterChunk().equals(center)
                        + " " + ShipBuildTrace.mass(retry);
            } finally {
                retry.remove();
            }
        }
    }
}