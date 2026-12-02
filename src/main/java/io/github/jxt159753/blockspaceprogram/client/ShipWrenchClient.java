package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.UpdateWrench;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchRotation;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.RotationDirection;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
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
import net.neoforged.neoforge.event.TagsUpdatedEvent;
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
    public static void tagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            preview = null;
        }
    }

    public static void blockChanged(ClientLevel level, BlockPos pos) {
        // A selected block may arrive after the crosshair block in a separate server update.
        if (preview != null && preview.key().level() == level && preview.rotationTargets().contains(pos)) {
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
        if (hand == null || hand == InteractionHand.OFF_HAND && game.player.getMainHandItem().getItem() instanceof DyeItem) {
            preview = null;
            return;
        }
        var settings = ShipWrenchSettings.get(game.player.getItemInHand(hand));
        boolean rotating = settings.mode() == Mode.ROTATE;
        if (!settings.mode().usesScope() || !rotating && !(state.getBlock() instanceof ConnectedHullBlock)
                || settings.mode().editsHull() && ShipAssemblerItem.isHullEditLocked(game.level, pos)) {
            preview = null;
            return;
        }
        // NeoForge synchronizes the server configuration when the client joins.
        int limit = settings.scope() == Scope.GROUP ? BlockSpaceProgram.maxHullBlocks() : 0;
        var key = new PreviewKey(game.level, pos, state, settings.mode(), settings.scope(), limit,
                rotating ? settings.direction() : null, rotating ? game.player.getDirection() : null);
        if (preview == null || !preview.key().equals(key)) {
            preview = buildPreview(key, game.player);
        }
        event.setCanceled(true);
        var camera = event.getCamera().getPosition();
        if (preview.ghost() != null) {
            preview.ghost().render(event.getPoseStack(), event.getMultiBufferSource(), camera);
        }
        drawBoxes(event, preview.valid(), 0.22F, 0.86F, 1.0F);
        drawBoxes(event, preview.invalid(), 1.0F, 0.22F, 0.22F);
    }

    private static Preview buildPreview(PreviewKey key, LocalPlayer player) {
        if (key.direction() != null) {
            var plan = ShipWrenchRotation.plan(key.level(), player, key.pos(), key.state(), key.scope(), key.limit(),
                    key.direction().resolve(key.horizontal()));
            if (plan.positions().isEmpty() && plan.error() != null) {
                player.displayClientMessage(plan.error(), true);
            }
            var changes = plan.changes();
            var valid = changes.keySet().stream().map(ShipWrenchClient::box).toList();
            var invalid = plan.positions().stream().filter(pos -> !changes.containsKey(pos)).map(ShipWrenchClient::box).toList();
            var ghost = changes.isEmpty() ? null
                    : PartMeshRenderer.bakeBlockPreview(new RotationBlockView(key.level(), changes), key.pos(), changes);
            return new Preview(key, valid, invalid, plan.positions(), ghost);
        }
        var hull = (ConnectedHullBlock) key.state().getBlock();
        var selection = hull.collect(key.level(), key.pos(), key.state(), key.scope(), key.limit());
        if (selection.error() != null) {
            player.displayClientMessage(selection.error(), true);
        }
        return new Preview(key, selection.blocks().keySet().stream().map(ShipWrenchClient::box).toList(),
                List.of(), Set.of(), null);
    }

    private static AABB box(BlockPos pos) {
        return new AABB(pos).inflate(0.002);
    }

    private static void drawBoxes(RenderHighlightEvent.Block event, List<AABB> boxes, float red, float green, float blue) {
        if (boxes.isEmpty()) {
            return;
        }
        var camera = event.getCamera().getPosition();
        var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (var box : boxes) {
            LevelRenderer.renderLineBox(event.getPoseStack(), lines,
                    box.minX - camera.x, box.minY - camera.y, box.minZ - camera.z,
                    box.maxX - camera.x, box.maxY - camera.y, box.maxZ - camera.z, red, green, blue, 1.0F);
        }
    }

    private record PreviewKey(ClientLevel level, BlockPos pos, BlockState state, Mode mode, Scope scope, int limit,
            @Nullable RotationDirection direction, @Nullable Direction horizontal) {}

    private record Preview(PreviewKey key, List<AABB> valid, List<AABB> invalid, Set<BlockPos> rotationTargets,
            @Nullable PartMeshRenderer.BlockPreview ghost) {}

    /** Connected models see the whole proposed selection while the client world stays unchanged. */
    private record RotationBlockView(ClientLevel level, Map<BlockPos, BlockState> changes) implements BlockAndTintGetter {
        @Override
        public BlockState getBlockState(BlockPos pos) {
            var state = changes.get(pos);
            return state != null ? state : level.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return level.getBlockEntity(pos);
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }

        @Override
        public float getShade(Direction direction, boolean shade) {
            return level.getShade(direction, shade);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return level.getBlockTint(pos, resolver);
        }
    }
}
