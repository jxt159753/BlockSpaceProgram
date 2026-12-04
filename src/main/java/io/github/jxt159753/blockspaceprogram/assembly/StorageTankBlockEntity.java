package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankLayout.Tank;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

public final class StorageTankBlockEntity extends BlockEntity implements IFluidHandler {
    public static final ModelProperty<Integer> CONNECTED_FACES = new ModelProperty<>();

    private final Cell cell;
    private Tank layout;
    private boolean needsLayout = true;
    private final FluidTank contents = new FluidTank(0, stack -> !stack.isEmpty() && RocketFuel.lookup(stack.getFluid()) != null);

    public StorageTankBlockEntity(BlockPos pos, BlockState state) {
        super(BlockSpaceProgram.STORAGE_TANK_ENTITY.get(), pos, state);
        cell = new Cell(pos.getX(), pos.getY(), pos.getZ());
        layout = new Tank(cell, 1, 1);
    }

    boolean needsLayout() {
        return needsLayout || layout.height() > ShipServerConfig.STORAGE_TANK_MAX_HEIGHT.get();
    }

    private void requestLayout(ServerLevel server) {
        needsLayout = true;
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    static void rebuild(ServerLevel level, BlockPos changed, @Nullable StorageTankBlockEntity removed) {
        var members = collect(level, changed, removed != null);
        var wet = new HashMap<Cell, FluidStack>();
        for (var member : members.values()) {
            if (member.isController()) {
                member.captureFluid(members, wet);
            }
        }
        if (removed != null && removed.isController()) {
            removed.captureFluid(members, wet);
        }

        var layouts = StorageTankLayout.partition(members.keySet(), ShipServerConfig.STORAGE_TANK_MAX_HEIGHT.get(),
                wet, FluidStack::isSameFluidSameComponents);
        var modified = new ArrayList<StorageTankBlockEntity>();
        for (var layout : layouts) {
            var retained = new ArrayList<FluidStack>();
            layout.forEach(cell -> {
                var stack = wet.get(cell);
                if (stack != null) {
                    retained.add(stack);
                }
            });
            FluidStack fluid = retained.isEmpty() ? FluidStack.EMPTY : retained.getFirst().copyWithAmount(
                    retained.stream().mapToInt(FluidStack::getAmount).sum());
            layout.forEach(cell -> {
                var member = members.get(cell);
                if (member.assign(layout, layout.origin().equals(cell) ? fluid : FluidStack.EMPTY)) {
                    modified.add(member);
                }
            });
        }
        // Capability listeners should observe the complete new layout, including its controller.
        modified.forEach(member -> {
            member.sync();
            member.invalidateCapabilities();
        });
    }

    private static Map<Cell, StorageTankBlockEntity> collect(ServerLevel level, BlockPos changed, boolean removed) {
        var members = new HashMap<Cell, StorageTankBlockEntity>();
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        if (removed) {
            seen.add(changed);
            for (Direction direction : Direction.values()) {
                queue.add(changed.relative(direction));
            }
        } else {
            queue.add(changed);
        }
        while (!queue.isEmpty()) {
            var pos = queue.remove();
            if (seen.add(pos) && level.isInWorldBounds(pos)
                    && level.getBlockEntity(pos) instanceof StorageTankBlockEntity member) {
                members.put(member.cell, member);
                for (Direction direction : Direction.values()) {
                    queue.add(pos.relative(direction));
                }
            }
        }
        return members;
    }

    private void captureFluid(Map<Cell, StorageTankBlockEntity> members, Map<Cell, FluidStack> wet) {
        var fluid = contents.getFluid();
        if (fluid.isEmpty()) {
            return;
        }
        int capacityPerBlock = effectiveCapacityPerBlock();
        layout.forEach(cell -> {
            int amount = layout.amountAt(cell, fluid.getAmount(), capacityPerBlock);
            if (amount > 0 && members.containsKey(cell)) {
                wet.put(cell, fluid.copyWithAmount(amount));
            }
        });
    }

    private boolean assign(Tank next, FluidStack fluid) {
        boolean changed = needsLayout || !layout.equals(next) || !FluidStack.matches(contents.getFluid(), fluid);
        layout = next;
        contents.setFluid(fluid);
        needsLayout = false;
        return changed;
    }

    private int effectiveCapacityPerBlock() {
        // If the server lowered the configured capacity, keep saved fuel drainable and account for all of it on a split.
        return Math.max(ShipServerConfig.STORAGE_TANK_CAPACITY.get(), Math.ceilDiv(contents.getFluidAmount(), layout.blocks()));
    }

    private boolean isController() {
        return layout.origin().equals(cell);
    }

    @Nullable
    private StorageTankBlockEntity controller() {
        if (level == null || isRemoved()) {
            return null;
        }
        if (isController()) {
            return this;
        }
        Cell origin = layout.origin();
        var pos = new BlockPos(origin.x(), origin.y(), origin.z());
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof StorageTankBlockEntity controller
                && !controller.isRemoved() && controller.layout.equals(layout) ? controller : null;
    }

    @Nullable
    public IFluidHandler fluidHandler() {
        // Different pipe connections to one tank must see the same inventory during simulated transfers.
        return controller();
    }

    private void sync() {
        setChanged();
        if (level instanceof ServerLevel server) {
            var state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            if (needsLayout()) {
                requestLayout(server);
            }
            invalidateMemberCapabilities();
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        invalidateMemberCapabilities();
    }

    private void invalidateMemberCapabilities() {
        if (isController() && layout.width() > 1 && level instanceof ServerLevel server) {
            // A member can remain loaded across the chunk boundary while its controller unloads or returns.
            layout.forEach(cell -> server.invalidateCapabilities(new BlockPos(cell.x(), cell.y(), cell.z())));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int[] offset = tag.getIntArray("ControllerOffset");
        Cell origin = offset.length == 3 ? cell.offset(offset[0], offset[1], offset[2]) : cell;
        var next = new Tank(origin, Math.clamp(tag.getInt("Width"), 1, StorageTankLayout.MAX_WIDTH),
                Math.clamp(tag.getInt("Height"), 1, StorageTankLayout.MAX_HEIGHT));
        boolean changed = !layout.equals(next);
        layout = next.contains(cell) ? next : new Tank(cell, 1, 1);
        needsLayout = tag.getBoolean("NeedsLayout");
        if (isController()) {
            contents.readFromNBT(registries, tag);
        } else {
            contents.setFluid(FluidStack.EMPTY);
        }
        if (changed && level != null && level.isClientSide) {
            requestModelDataUpdate();
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Width", layout.width());
        tag.putInt("Height", layout.height());
        if (isController()) {
            contents.writeToNBT(registries, tag);
        } else {
            Cell origin = layout.origin();
            tag.putIntArray("ControllerOffset", new int[]{origin.x() - cell.x(), origin.y() - cell.y(), origin.z() - cell.z()});
        }
        if (needsLayout) {
            tag.putBoolean("NeedsLayout", true);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public int connectedFaces() {
        int faces = 0;
        for (Direction direction : Direction.values()) {
            var neighbor = cell.offset(direction.getStepX(), direction.getStepY(), direction.getStepZ());
            if (layout.contains(neighbor)) {
                faces |= 1 << direction.ordinal();
            }
        }
        return faces;
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder().with(CONNECTED_FACES, connectedFaces()).build();
    }

    public double liquidHeightAboveBlockBase() {
        var controller = controller();
        if (controller == null) {
            return 0;
        }
        double height = controller.contents.getFluidAmount() / (double) (layout.area() * controller.effectiveCapacityPerBlock());
        return height - (cell.y() - layout.origin().y());
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        var controller = controller();
        return tank == 0 && controller != null ? controller.contents.getFluid() : FluidStack.EMPTY;
    }

    @Override
    public int getTankCapacity(int tank) {
        var controller = controller();
        return tank == 0 && controller != null ? controller.capacity() : 0;
    }

    private int capacity() {
        return ShipServerConfig.STORAGE_TANK_CAPACITY.get() * layout.blocks();
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return tank == 0 && contents.isFluidValid(stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        var controller = controller();
        if (controller == null || !(level instanceof ServerLevel)) {
            return 0;
        }
        int capacity = controller.capacity();
        if (controller.contents.getFluidAmount() >= capacity) {
            return 0;
        }
        int filled = controller.contents.setCapacity(capacity).fill(resource, action);
        if (filled > 0 && action.execute()) {
            controller.sync();
        }
        return filled;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource.isEmpty() || !FluidStack.isSameFluidSameComponents(resource, getFluidInTank(0))) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        var controller = controller();
        if (controller == null || maxDrain <= 0 || !(level instanceof ServerLevel server)) {
            return FluidStack.EMPTY;
        }
        var drained = controller.contents.drain(maxDrain, action);
        if (action.execute() && !drained.isEmpty()) {
            if (controller.contents.isEmpty()) {
                // An empty tank can join neighbors that previously contained a different fluid.
                controller.requestLayout(server);
            }
            controller.sync();
        }
        return drained;
    }
}
