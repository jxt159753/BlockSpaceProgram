package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

public final class LaunchPadBlock extends LandingTargetBlock implements EntityBlock {
    public LaunchPadBlock(Properties properties) {
        super(properties, true);
    }

    @Override
    public Inlet newBlockEntity(BlockPos pos, BlockState state) {
        return new Inlet(pos, state);
    }

    // Create 6.0.10 checks for a block entity before asking NeoForge for the fluid capability.
    // No tank, ticker or saved fluid: all intake goes to the connected pad's shared budget.
    public static final class Inlet extends BlockEntity implements IFluidHandler {
        public Inlet(BlockPos pos, BlockState state) {
            super(BlockSpaceProgram.LAUNCH_PAD_ENTITY.get(), pos, state);
        }

        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int tank) { return FluidStack.EMPTY; }
        @Override public int getTankCapacity(int tank) { return Integer.MAX_VALUE; }
        @Override public boolean isFluidValid(int tank, FluidStack fluid) {
            return !fluid.isEmpty() && RocketFuel.lookup(fluid.getFluid()) != null;
        }
        @Override public FluidStack drain(FluidStack stack, FluidAction action) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            return level instanceof ServerLevel server && !isRemoved() && isFluidValid(0, stack)
                    ? PadFueling.push(server, worldPosition, stack, action) : 0;
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(BlockSpaceProgram.SHIP_BLUEPRINT.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel server && player instanceof ServerPlayer serverPlayer) {
            if (!player.getAbilities().mayBuild || !level.mayInteract(player, pos)) {
                return ItemInteractionResult.FAIL;
            }
            return launch(server, pos, serverPlayer, hand, stack) ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
        }
        return ItemInteractionResult.SUCCESS;
    }

    private static boolean launch(ServerLevel level, BlockPos pad, ServerPlayer player, InteractionHand hand, ItemStack blueprint) {
        ShipDesign design = blueprint.get(BlockSpaceProgram.SHIP_DESIGN);
        boolean hasSable = ModList.get().isLoaded("sable");
        if (design != null && hasSable) {
            var stacked = PadStacking.open(player, pad, hand, design);
            if (stacked != null) return stacked;
        }
        if (design != null && !design.hasCommandNode()) {
            return reject(player, "command_required");
        }
        if (design == null || !design.isValid()) {
            return reject(player, "blueprint");
        }
        boolean hasHull = design.hasHull();
        var rejection = ShipFacilityLimits.checkLaunch(player, design);
        if (rejection != null) {
            return reject(player, rejection);
        }
        LaunchPayment payment = player.hasInfiniteMaterials() ? null : LaunchPayment.plan(level, pad, player, design);
        if (payment != null && payment.shortage() != null) {
            return reject(player, payment.shortage());
        }

        AABB bounds = design.bounds();
        Vec3 center = design.nodes().stream().filter(ShipDesign.Node::isCommandNode).findFirst().orElseThrow().bounds().getCenter();
        Vec3 offset = new Vec3(0.5 - center.x, 1 - bounds.minY, 0.5 - center.z);
        // A hull's blocks must line up with whole world cells. Round up to keep the lowest part above the pad.
        offset = hasHull ? new Vec3(Math.round(offset.x), Math.ceil(offset.y), Math.round(offset.z))
                : PartPose.fromQuarters(PartPose.snap(offset));
        Vec3 origin = Vec3.atLowerCornerOf(pad).add(offset);
        if (!clear(level, design, origin, hasSable, null)) {
            return reject(player, "blocked");
        }
        AssembledShipEntity ship = AssembledShipEntity.spawn(level, blueprint, origin, OctahedralGroup.IDENTITY, player.getUUID());
        if (ship == null) {
            return reject(player, "spawn");
        }
        ship.rememberLaunchPad(pad);
        // Entity-join listeners run inline and may change inventory before the spawn returns.
        if (payment != null && !payment.commit(player)) {
            ship.discard();
            return reject(player, "payment_changed");
        }
        player.displayClientMessage(Component.translatable("launch.blockspaceprogram.success"), true);
        return true;
    }

    static boolean clear(ServerLevel level, ShipDesign design, Vec3 origin, boolean hasSable,
            @Nullable AssembledShipEntity replaced) {
        boolean hasHull = design.hasHull();
        if (!hasHull && !isLoadedAndInBounds(level, design.bounds().move(origin))) {
            return false;
        }
        for (ShipDesign.Node node : design.nodes()) {
            if (node.hull() != null) {
                BlockPos hullOrigin = BlockPos.containing(origin).offset(node.hullOrigin());
                if (!node.hull().positionsMatch(pos -> isHullCellFree(level, hullOrigin.offset(pos), hasSable, replaced))) {
                    return false;
                }
                continue;
            }
            if (node.shell() != null) {
                if (MarkerShellAssembly.hasCells(node)) {
                    var base = BlockPos.containing(origin);
                    if (MarkerShellAssembly.cells(node).stream()
                            .anyMatch(cell -> !isHullCellFree(level, base.offset(cell), hasSable, replaced))) {
                        return false;
                    }
                }
                continue;
            }
            AABB box = node.bounds().move(origin);
            if ((hasHull && !isLoadedAndInBounds(level, box)) || !level.noCollision(box)
                    || !level.isUnobstructed(null, Shapes.create(box))
                    || (hasSable && SableShipFlight.obstructs(level, box, replaced))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isLoadedAndInBounds(ServerLevel level, AABB bounds) {
        BlockPos min = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.containing(bounds.maxX - 0.125, bounds.maxY - 0.125, bounds.maxZ - 0.125);
        return bounds.minY >= level.getMinBuildHeight() && bounds.maxY <= level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(bounds) && level.hasChunksAt(min, max);
    }

    private static boolean isHullCellFree(ServerLevel level, BlockPos pos, boolean hasSable,
            @Nullable AssembledShipEntity replaced) {
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos) || !level.isEmptyBlock(pos)
                && (replaced == null || !level.getBlockState(pos).canBeReplaced())) {
            return false;
        }
        AABB cell = new AABB(pos);
        return level.getWorldBorder().isWithinBounds(cell) && level.getEntities(replaced, cell).isEmpty()
                && (!hasSable || !SableShipFlight.obstructs(level, cell, replaced));
    }

    private static boolean reject(ServerPlayer player, String reason) {
        return reject(player, Component.translatable("launch.blockspaceprogram." + reason));
    }

    private static boolean reject(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
        return false;
    }
}
