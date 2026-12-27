package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.UpdateWrench;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.WrenchCarryState;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.WrenchCarryTarget;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchExtrusion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchRotation;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.RotationDirection;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Problem;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.FastColor;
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
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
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
    private static @Nullable Component fairingError;
    private static boolean singleUsePressed;
    @Nullable private static Carry carry;

    private ShipWrenchClient() {}

    @SubscribeEvent
    public static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(WHEEL);
    }

    @SubscribeEvent
    public static void keyInput(InputEvent.Key event) {
        var game = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_RELEASE && game.options.keyUse.matches(event.getKey(), event.getScanCode())) {
            singleUsePressed = false;
        }
        if (event.getAction() == GLFW.GLFW_PRESS && WHEEL.matches(event.getKey(), event.getScanCode())) {
            openWheel(game);
        }
    }

    @SubscribeEvent
    public static void mouseInput(InputEvent.MouseButton.Post event) {
        var game = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_RELEASE && game.options.keyUse.matchesMouse(event.getButton())) {
            singleUsePressed = false;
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
            singleUsePressed = false;
        }
        if (carry != null) {
            if (!carry.isCurrent(game)) {
                carry = null;
            } else {
                PacketDistributor.sendToServer(new WrenchCarryTarget(carry.state.id(), carry.distance, carry.yawOffset));
            }
        }
        if (game.hitResult == null || game.hitResult.getType() != HitResult.Type.BLOCK
                || game.player == null || heldHand(game.player) == null) {
            preview = null;
        }
        var error = game.screen == null && game.level != null && game.player != null && heldHand(game.player) != null
                && game.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? WorldHullShells.fairingError(game.level, hit.getBlockPos()) : null;
        if (error != null && (!error.equals(fairingError) || game.player.tickCount % 40 == 0)) {
            game.player.displayClientMessage(error, true);
        }
        fairingError = error;
    }

    public static void receiveCarry(WrenchCarryState state) {
        if (state.distance() > 0 && Minecraft.getInstance().level != null) {
            carry = new Carry(state, Minecraft.getInstance().level);
        } else if (carry != null && carry.state.id().equals(state.id())) {
            carry = null;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        carry = null;
        singleUsePressed = false;
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        var game = Minecraft.getInstance();
        if (game.screen == null && carry != null && carry.isCurrent(game) && event.getScrollDeltaY() != 0) {
            carry.scroll(event.getScrollDeltaY(), game.options.keyShift.isDown());
            event.setCanceled(true);
        }
    }

    public static void blockChanged(ClientLevel level, BlockPos pos) {
        if (preview == null || preview.key().level() != level) {
            return;
        }
        // A selected block may arrive after the crosshair block in a separate server update.
        if (preview.cells().contains(pos)) {
            preview = null;
            return;
        }
        if (preview.key().mode() == Mode.EXTRUDE) {
            // A rejected search can become valid when the layer changes. Connected models read up to two cells away.
            if (preview.cells().isEmpty()) {
                preview = null;
                return;
            }
            for (var nearby : BlockPos.betweenClosed(pos.offset(-2, -2, -2), pos.offset(2, 2, 2))) {
                if (preview.cells().contains(nearby)) {
                    preview = null;
                    break;
                }
            }
            return;
        }
        if (preview.key().mode() != Mode.SHAPE && preview.key().mode() != Mode.FUNCTION) {
            return;
        }
        for (var side : SIDES) {
            if (preview.cells().contains(pos.relative(side))) {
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
    public static void chunkUnloaded(ChunkEvent.Unload event) {
        if (preview != null && preview.key().mode() == Mode.EXTRUDE && preview.key().level() == event.getLevel()) {
            preview = null;
        }
    }

    @SubscribeEvent
    public static void tagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            preview = null;
        }
    }

    @SubscribeEvent
    public static void singleWrenchClick(InputEvent.InteractionKeyMappingTriggered event) {
        var game = Minecraft.getInstance();
        if (!event.isUseItem() || game.player == null || game.level == null) {
            return;
        }
        if (singleUsePressed) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        if (carry != null && carry.isCurrent(game)) {
            PacketDistributor.sendToServer(new WrenchCarryTarget(carry.state.id(), 0, carry.yawOffset));
            singleUsePressed = event.getKeyMapping().isDown();
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        var stack = game.player.getItemInHand(event.getHand());
        if (stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            var mode = ShipWrenchSettings.get(stack).mode();
            boolean target = game.hitResult instanceof EntityHitResult entity && entity.getEntity() instanceof AssembledShipEntity
                    || game.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
                    && ShipAssemblerItem.isHullEditLocked(game.level, block.getBlockPos());
            if (mode == Mode.CARRY || (mode == Mode.DISASSEMBLE || mode == Mode.DELETE || mode == Mode.REFUEL) && target) {
                // Vanilla repeats use while the button stays down. Require separate presses.
                singleUsePressed = event.getKeyMapping().isDown();
            }
        }
    }

    private static final class Carry {
        final WrenchCarryState state;
        final ClientLevel level;
        float distance;
        float yawOffset;
        private boolean rotating;
        private double scrollRemainder;

        Carry(WrenchCarryState state, ClientLevel level) {
            this.state = state;
            this.level = level;
            distance = state.distance();
        }

        boolean isCurrent(Minecraft game) {
            if (game.level != level || game.player == null || !game.player.isAlive() || game.getConnection() == null
                    || !AssemblyNetworking.supportsCarry(game.getConnection())) {
                return false;
            }
            var stack = game.player.getItemInHand(state.hand());
            return stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get()) && ShipWrenchSettings.get(stack).mode() == Mode.CARRY;
        }

        void scroll(double amount, boolean rotate) {
            if (rotating != rotate) {
                scrollRemainder = 0;
                rotating = rotate;
            }
            scrollRemainder += amount;
            int steps = (int) scrollRemainder;
            scrollRemainder -= steps;
            if (rotate) {
                yawOffset = Mth.wrapDegrees(yawOffset + 15.0F * steps);
            } else {
                distance = Mth.clamp(distance + steps, 2, 32);
            }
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
        if (NoseConeBlock.isVisibleNose(state) && (settings.mode() == Mode.SHAPE || settings.mode() == Mode.VIEW)) {
            preview = null;
            var cells = WorldHullShells.noseCells(game.level, pos);
            if (!cells.isEmpty()) {
                event.setCanceled(true);
                var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
                for (var cell : cells) {
                    drawOutline(event, lines, new AABB(cell).inflate(0.002), SELECTION_COLOR);
                }
            }
            return;
        }
        boolean rotating = settings.mode() == Mode.ROTATE;
        boolean extruding = settings.mode() == Mode.EXTRUDE;
        var face = event.getTarget().getDirection();
        boolean previewable = extruding ? face.getAxis().isVertical() && state.is(ShipWrenchExtrusion.EXTRUDABLE)
                : settings.mode() == Mode.FUNCTION ? state.getBlock() instanceof DockingInterfaceBlock
                : settings.mode().usesScope() && (rotating || state.getBlock() instanceof ConnectedHullBlock);
        if (!previewable || (extruding || settings.mode().editsHull()) && ShipAssemblerItem.isHullEditLocked(game.level, pos)) {
            preview = null;
            return;
        }
        // NeoForge synchronizes the server configuration when the client joins.
        int limit = extruding || settings.scope() == Scope.GROUP || state.getBlock() instanceof DockingInterfaceBlock
                || settings.mode() == Mode.SHAPE
                ? BlockSpaceProgram.maxHullBlocks() : 0;
        var key = new PreviewKey(game.level, pos, state, settings.mode(), extruding ? Scope.LAYER : settings.scope(), limit,
                rotating ? settings.direction() : null, rotating ? game.player.getDirection() : null, extruding ? face : null);
        if (preview == null || !preview.key().equals(key)) {
            preview = buildPreview(key, game.player);
        }
        event.setCanceled(true);
        if (preview.ghost() != null) {
            preview.ghost().render(event.getPoseStack(), event.getMultiBufferSource(), event.getCamera().getPosition());
        }
        if (preview.boxes().isEmpty()) {
            return;
        }
        var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (var outline : preview.boxes()) {
            drawOutline(event, lines, outline.box(), outline.color());
        }
    }

    private static void drawOutline(RenderHighlightEvent.Block event, VertexConsumer lines, AABB box, int color) {
        var camera = event.getCamera().getPosition();
        LevelRenderer.renderLineBox(event.getPoseStack(), lines,
                box.minX - camera.x, box.minY - camera.y, box.minZ - camera.z,
                box.maxX - camera.x, box.maxY - camera.y, box.maxZ - camera.z,
                FastColor.ARGB32.red(color) / 255F, FastColor.ARGB32.green(color) / 255F,
                FastColor.ARGB32.blue(color) / 255F, 1.0F);
    }

    private static Preview buildPreview(PreviewKey key, LocalPlayer player) {
        if (key.face() != null) {
            return buildExtrusionPreview(key, player);
        }
        if (key.direction() != null) {
            var plan = ShipWrenchRotation.plan(key.level(), player, key.pos(), key.state(), key.scope(), key.limit(),
                    key.direction().resolve(key.horizontal()));
            if (plan.positions().isEmpty() && plan.error() != null) {
                player.displayClientMessage(plan.error(), true);
            }
            var changes = plan.changes();
            var boxes = plan.positions().stream()
                    .map(pos -> new Outline(pos, changes.containsKey(pos) ? SELECTION_COLOR : INVALID_COLOR)).toList();
            var ghost = changes.isEmpty() ? null
                    : PartMeshRenderer.bakeBlockPreview(new ProposedBlockView(key.level(), changes), key.pos(), changes);
            return new Preview(key, boxes, plan.positions(), false, ghost);
        }
        var hull = (ConnectedHullBlock) key.state().getBlock();
        return buildHullPreview(key, hull, player);
    }

    private static Preview buildExtrusionPreview(PreviewKey key, LocalPlayer player) {
        var face = key.face();
        var plan = ShipWrenchExtrusion.plan(key.level(), key.pos(), key.state(), face, key.limit());
        if (plan.error() != null) {
            player.displayClientMessage(plan.error(), true);
            return new Preview(key, List.of(), Set.of(), true, null);
        }
        var cells = new HashSet<>(plan.blocks().keySet());
        for (var target : plan.blocks().keySet()) {
            cells.add(target.relative(face.getOpposite()));
        }
        var boxes = plan.blocked().stream().map(pos -> new Outline(pos, INVALID_COLOR)).toList();
        var visible = new LinkedHashMap<>(plan.blocks());
        plan.blocked().forEach(visible::remove);
        var ghost = visible.isEmpty() ? null
                : PartMeshRenderer.bakeBlockPreview(new ProposedBlockView(key.level(), visible), key.pos(), visible);
        return new Preview(key, boxes, cells, false, ghost);
    }

    private static Preview buildHullPreview(PreviewKey key, ConnectedHullBlock hull, Player player) {
        var selection = hull.collect(key.level(), key.pos(), key.state(), key.scope(), key.limit());
        if (selection.error() != null) {
            if (key.mode() == Mode.SHAPE && FuelTankBlock.isSmooth(key.state()) && !FuelTankBlock.isVertical(key.state())
                    && key.scope() == Scope.LAYER) {
                player.displayClientMessage(smoothTankHint(Problem.HORIZONTAL), true);
                return new Preview(key, List.of(new Outline(key.pos(), INVALID_COLOR)), Set.of(key.pos()), false, null);
            }
            player.displayClientMessage(selection.error(), true);
            return new Preview(key, List.of(), Set.of(key.pos()), key.mode() == Mode.SHAPE, null);
        }
        var blocks = selection.blocks();
        if (key.mode() == Mode.FUNCTION) {
            var changes = DockingInterfaceBlock.switchFunction(blocks, key.pos());
            var boxes = changes.keySet().stream().map(pos -> new Outline(pos, SELECTION_COLOR)).toList();
            return new Preview(key, boxes, blocks.keySet(), false, null);
        }
        if (key.mode() != Mode.SHAPE || blocks.values().stream().noneMatch(FuelTankBlock::isSmooth)) {
            return new Preview(key, blocks.keySet().stream().map(pos -> new Outline(pos, SELECTION_COLOR)).toList(),
                    key.mode() == Mode.SHAPE ? blocks.keySet() : Set.of(), false, null);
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
        return new Preview(key, boxes, inspection.cells(), inspection.error() != null, null);
    }

    private static Component smoothTankHint(Problem problem) {
        return Component.translatable(switch (problem) {
            case HORIZONTAL -> "wrench.blockspaceprogram.smooth_horizontal";
            case NOT_SQUARE -> "wrench.blockspaceprogram.smooth_not_square";
            case OFF_AXIS_ABOVE -> "wrench.blockspaceprogram.smooth_off_axis_above";
            case OFF_AXIS_BELOW -> "wrench.blockspaceprogram.smooth_off_axis_below";
        });
    }

    private record PreviewKey(ClientLevel level, BlockPos pos, BlockState state, Mode mode, Scope scope, int limit,
            @Nullable RotationDirection direction, @Nullable Direction horizontal, @Nullable Direction face) {}

    private record Outline(AABB box, int color) {
        Outline(BlockPos pos, int color) {
            this(new AABB(pos).inflate(0.002), color);
        }
    }

    private record Preview(PreviewKey key, List<Outline> boxes, Set<BlockPos> cells, boolean incomplete,
            @Nullable PartMeshRenderer.BlockPreview ghost) {}

    /** Connected models see the whole proposed selection while the client world stays unchanged. */
    record ProposedBlockView(ClientLevel level, Map<BlockPos, BlockState> changes,
            Map<BlockPos, DockingInterfaceBlock.Piece> pieces) implements BlockAndTintGetter {
        ProposedBlockView(ClientLevel level, Map<BlockPos, BlockState> changes) {
            this(level, changes, DockingInterfaceBlock.profiles(changes));
        }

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
