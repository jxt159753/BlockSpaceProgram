package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Exercises the actual server handlers in a disposable world. */
final class ProbeTrialInteractions {
    private ProbeTrialInteractions() {}

    static String check(ServerPlayer player) {
        if (!RemoteControlSession.locked(player) && !player.isSpectator()) {
            return "protection fixture needs a remote pilot or vanilla spectator";
        }
        var level = player.serverLevel();
        var support = player.blockPosition().offset(2, 0, 0);
        var upper = support.above();
        if (level.isOutsideBuildHeight(upper)) {
            return "protection fixture needs a player inside the build height";
        }

        var oldSupport = level.getBlockState(support);
        var oldUpper = level.getBlockState(upper);
        var inventory = player.getInventory();
        var items = IntStream.range(0, inventory.getContainerSize()).mapToObj(slot -> inventory.getItem(slot).copy()).toList();
        var cart = EntityType.MINECART.create(level);
        var zombie = EntityType.ZOMBIE.create(level);
        var diamond = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIAMOND));
        var vehicle = player.getVehicle();
        try {
            level.setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(upper, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 16));
            var hit = new BlockHitResult(Vec3.atCenterOf(support).add(0, 0.5, 0), Direction.UP, support, false);
            player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 1));
            boolean place = level.getBlockState(upper).isAir();
            level.setBlock(upper, Blocks.SLIME_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, upper, Direction.UP, 2));
            boolean destroy = level.getBlockState(upper).is(Blocks.SLIME_BLOCK);

            diamond.playerTouch(player);
            boolean pickup = !diamond.isRemoved();
            var menu = new SimpleMenuProvider((id, menuInventory, ignored) -> ChestMenu.threeRows(id, menuInventory, new SimpleContainer(27)),
                    Component.literal("Probe fixture"));
            boolean container = player.openMenu(menu).isEmpty();
            if (!container) {
                player.closeContainer();
            }

            cart.setPos(Vec3.atCenterOf(upper));
            level.addFreshEntity(cart);
            player.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(cart, false, InteractionHand.MAIN_HAND));
            boolean entity = player.getVehicle() == vehicle;
            zombie.setTarget(player);
            return "protect place_blocked=" + place + " break_blocked=" + destroy + " pickup_blocked=" + pickup
                    + " menu_blocked=" + container + " entity_blocked=" + entity
                    + " direct_mob_target_blocked=" + (zombie.getTarget() == null) + deployer(player);
        } finally {
            cart.discard();
            zombie.discard();
            diamond.discard();
            for (int slot = 0; slot < items.size(); slot++) {
                inventory.setItem(slot, items.get(slot));
            }
            level.setBlock(upper, oldUpper, Block.UPDATE_ALL);
            level.setBlock(support, oldSupport, Block.UPDATE_ALL);
        }
    }

    private static String deployer(ServerPlayer target) {
        if (!ModList.get().isLoaded("create")) {
            return " create=absent";
        }
        try {
            // Use Create's actor without linking an optional mod from the experiment.
            var type = Class.forName("com.simibubi.create.content.kinetics.deployer.DeployerFakePlayer");
            var actor = (ServerPlayer) type.getConstructor(ServerLevel.class, UUID.class)
                    .newInstance(target.serverLevel(), target.getUUID());
            actor.setPos(target.position());
            actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            float before = target.getHealth();
            actor.attack(target);
            var interact = new PlayerInteractEvent.EntityInteract(actor, InteractionHand.MAIN_HAND, target);
            return " create_attack_blocked=" + (target.getHealth() == before)
                    + " create_interact_blocked=" + NeoForge.EVENT_BUS.post(interact).isCanceled();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not create the Create deployer actor", error);
        }
    }
}
