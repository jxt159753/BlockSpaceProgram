package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.UpdateWrench;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Problem;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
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
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipWrenchClient {
    static final KeyMapping WHEEL = new KeyMapping(ShipAssemblerItem.WHEEL_KEY, KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.blockspaceprogram");
    private static final int SELECTION_COLOR = 0xFF38DBFF;
    private static final int SMOOTH_COLOR = 0xFF69EF8B;
    private static final int INVALID_COLOR = 0xFFFF4040;
    private static final Direction[] SIDES = Direction.values();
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

    public static void blockChanged(ClientLevel level, BlockPos pos) {
        if (preview == null || preview.key().level() != level || preview.key().mode() != Mode.SHAPE) {
            return;
        }
        var cells = preview.cells();
        if (cells.contains(pos)) {
            preview = null;
            return;
        }
        for (var side : SIDES) {
            if (cells.contains(pos.relative(side))) {
                preview = null;
                return;
            }
        }
    }

    @SubscribeEvent
    public static void chunkLoaded(ChunkEvent.Load event) {
        if (preview != null && preview.incomplete() && preview.key().level() == event.getLevel()) {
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
        int limit = settings.scope() == Scope.GROUP || settings.mode() == Mode.SHAPE ? BlockSpaceProgram.maxHullBlocks() : 0;
        var key = new PreviewKey(game.level, pos, state, settings.mode(), settings.scope(), limit);
        if (preview == null || !preview.key().equals(key)) {
            preview = preview(key, hull, game.player);
        }
        event.setCanceled(true);
        if (preview.boxes().isEmpty()) {
            return;
        }
        var camera = event.getCamera().getPosition();
        var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (var outline : preview.boxes()) {
            var box = outline.box();
            int color = outline.color();
            LevelRenderer.renderLineBox(event.getPoseStack(), lines,
                    box.minX - camera.x, box.minY - camera.y, box.minZ - camera.z,
                    box.maxX - camera.x, box.maxY - camera.y, box.maxZ - camera.z,
                    FastColor.ARGB32.red(color) / 255F, FastColor.ARGB32.green(color) / 255F,
                    FastColor.ARGB32.blue(color) / 255F, 1.0F);
        }
    }

    private static Preview preview(PreviewKey key, ConnectedHullBlock hull, Player player) {
        var selection = hull.collect(key.level(), key.pos(), key.state(), key.scope(), key.limit());
        if (selection.error() != null) {
            if (key.mode() == Mode.SHAPE && FuelTankBlock.isSmooth(key.state()) && !FuelTankBlock.isVertical(key.state())
                    && key.scope() == Scope.LAYER) {
                player.displayClientMessage(smoothTankHint(Problem.HORIZONTAL), true);
                return new Preview(key, List.of(new Outline(key.pos(), INVALID_COLOR)), Set.of(key.pos()), false);
            }
            player.displayClientMessage(selection.error(), true);
            return new Preview(key, List.of(), Set.of(key.pos()), key.mode() == Mode.SHAPE);
        }
        var blocks = selection.blocks();
        if (key.mode() != Mode.SHAPE || blocks.values().stream().noneMatch(FuelTankBlock::isSmooth)) {
            return new Preview(key, blocks.keySet().stream().map(pos -> new Outline(pos, SELECTION_COLOR)).toList(),
                    blocks.keySet(), false);
        }
        var inspection = SmoothTankHulls.inspect(key.level(), key.pos());
        var problem = inspection.problems().get(key.pos());
        if (problem != null) {
            player.displayClientMessage(smoothTankHint(problem), true);
        } else if (inspection.error() != null) {
            player.displayClientMessage(inspection.error(), true);
        }
        var boxes = blocks.entrySet().stream().map(entry -> {
            int color = SELECTION_COLOR;
            if (inspection.error() == null && FuelTankBlock.isSmooth(entry.getValue())) {
                color = inspection.problems().containsKey(entry.getKey()) ? INVALID_COLOR : SMOOTH_COLOR;
            }
            return new Outline(entry.getKey(), color);
        }).toList();
        return new Preview(key, boxes, inspection.cells(), inspection.error() != null);
    }

    private static Component smoothTankHint(Problem problem) {
        return Component.translatable(switch (problem) {
            case HORIZONTAL -> "wrench.blockspaceprogram.smooth_horizontal";
            case NOT_SQUARE -> "wrench.blockspaceprogram.smooth_not_square";
            case OFF_AXIS_ABOVE -> "wrench.blockspaceprogram.smooth_off_axis_above";
            case OFF_AXIS_BELOW -> "wrench.blockspaceprogram.smooth_off_axis_below";
        });
    }

    private record PreviewKey(ClientLevel level, BlockPos pos, BlockState state, Mode mode, Scope scope, int limit) {}

    private record Outline(AABB box, int color) {
        Outline(BlockPos pos, int color) {
            this(new AABB(pos).inflate(0.002), color);
        }
    }

    private record Preview(PreviewKey key, List<Outline> boxes, Set<BlockPos> cells, boolean incomplete) {}
}
