package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.UpdateWrench;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipWrenchClient {
    static final KeyMapping WHEEL = new KeyMapping(ShipAssemblerItem.WHEEL_KEY, KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.blockspaceprogram");
    private static Preview preview;
    private static boolean dismantlePressed;

    private ShipWrenchClient() {}

    @SubscribeEvent
    public static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(WHEEL);
    }

    @SubscribeEvent
    public static void keyInput(InputEvent.Key event) {
        var game = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_RELEASE && game.options.keyUse.matches(event.getKey(), event.getScanCode())) {
            dismantlePressed = false;
        }
        if (event.getAction() == GLFW.GLFW_PRESS && WHEEL.matches(event.getKey(), event.getScanCode())) {
            openWheel(game);
        }
    }

    @SubscribeEvent
    public static void mouseInput(InputEvent.MouseButton.Post event) {
        var game = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_RELEASE && game.options.keyUse.matchesMouse(event.getButton())) {
            dismantlePressed = false;
        }
        if (event.getAction() == GLFW.GLFW_PRESS && WHEEL.matchesMouse(event.getButton())) {
            openWheel(game);
        }
    }

    private static void openWheel(Minecraft game) {
        if (game.screen != null || !canUseWrench(game)) {
            return;
        }
        var hand = heldHand(game.player);
        if (hand != null) {
            game.setScreen(new ShipWrenchWheel(hand, game.player.getItemInHand(hand)));
        }
    }

    static void confirm(Minecraft game, InteractionHand hand, ItemStack stack, ShipWrenchSettings settings) {
        if (canUseWrench(game) && ItemStack.matches(game.player.getItemInHand(hand), stack)
                && !settings.equals(ShipWrenchSettings.get(stack))) {
            PacketDistributor.sendToServer(new UpdateWrench(hand, settings));
        }
    }

    private static boolean canUseWrench(Minecraft game) {
        return game.player != null && game.player.isAlive() && !game.player.isSpectator()
                && game.getOverlay() == null && !FlightKeyContext.piloting(game) && game.getConnection() != null
                && NetworkRegistry.hasChannel(game.getConnection(), UpdateWrench.TYPE.id());
    }

    @Nullable
    private static InteractionHand heldHand(Player player) {
        if (player.getMainHandItem().is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            return InteractionHand.MAIN_HAND;
        }
        return player.getOffhandItem().is(BlockSpaceProgram.SHIP_ASSEMBLER.get()) ? InteractionHand.OFF_HAND : null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (game.screen instanceof ShipWrenchWheel wheel && (!game.isWindowActive() || !canUseWrench(game))) {
            wheel.onClose();
        }
        if (!game.options.keyUse.isDown()) {
            dismantlePressed = false;
        }
        if (game.hitResult == null || game.hitResult.getType() != HitResult.Type.BLOCK
                || game.player == null || heldHand(game.player) == null) {
            preview = null;
        }
    }

    @SubscribeEvent
    public static void singleDismantleClick(InputEvent.InteractionKeyMappingTriggered event) {
        var game = Minecraft.getInstance();
        if (!event.isUseItem() || game.player == null || game.level == null) {
            return;
        }
        if (dismantlePressed) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        var stack = game.player.getItemInHand(event.getHand());
        if (stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get()) && ShipWrenchSettings.get(stack).mode() == Mode.DISASSEMBLE
                && (game.hitResult instanceof EntityHitResult entity && entity.getEntity() instanceof AssembledShipEntity
                        || game.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
                            && ShipAssemblerItem.isHullEditLocked(game.level, block.getBlockPos()))) {
            // Vanilla repeats use while the button stays down. Dismantling needs two separate presses.
            dismantlePressed = event.getKeyMapping().isDown();
        }
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block event) {
        var game = Minecraft.getInstance();
        if (game.screen != null || game.level == null || !canUseWrench(game)) {
            return;
        }
        var hand = heldHand(game.player);
        var pos = event.getTarget().getBlockPos();
        var state = game.level.getBlockState(pos);
        if (hand == null || !(state.getBlock() instanceof ConnectedHullBlock hull)
                || hand == InteractionHand.OFF_HAND && game.player.getMainHandItem().getItem() instanceof DyeItem) {
            preview = null;
            return;
        }
        var settings = ShipWrenchSettings.get(game.player.getItemInHand(hand));
        if (!settings.mode().usesScope() || settings.mode().editsHull() && ShipAssemblerItem.isHullEditLocked(game.level, pos)) {
            preview = null;
            return;
        }
        // NeoForge synchronizes the server configuration when the client joins.
        int limit = settings.scope() == Scope.GROUP ? BlockSpaceProgram.maxHullBlocks() : 0;
        var key = new PreviewKey(game.level, pos, hull, settings.mode(), settings.scope(), limit);
        if (preview == null || !preview.key().equals(key)) {
            var selection = hull.collect(game.level, pos, state, settings.scope(), limit);
            if (selection.error() != null) {
                game.player.displayClientMessage(selection.error(), true);
            }
            preview = new Preview(key, selection.blocks().keySet().stream().map(AABB::new).map(box -> box.inflate(0.002)).toList());
        }
        event.setCanceled(true);
        if (preview.boxes().isEmpty()) {
            return;
        }
        var camera = event.getCamera().getPosition();
        var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (var box : preview.boxes()) {
            LevelRenderer.renderLineBox(event.getPoseStack(), lines,
                    box.minX - camera.x, box.minY - camera.y, box.minZ - camera.z,
                    box.maxX - camera.x, box.maxY - camera.y, box.maxZ - camera.z, 0.22F, 0.86F, 1.0F, 1.0F);
        }
    }

    private record PreviewKey(ClientLevel level, BlockPos pos, Block block, Mode mode, Scope scope, int limit) {}

    private record Preview(PreviewKey key, List<AABB> boxes) {}
}
