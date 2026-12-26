package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class PlacedPartEntity extends Entity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final EntityDataAccessor<ItemStack> PART_STACK =
            SynchedEntityData.defineId(PlacedPartEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Byte> ROTATION =
            SynchedEntityData.defineId(PlacedPartEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<CompoundTag> GROUP =
            SynchedEntityData.defineId(PlacedPartEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private int placementRevision;
    private @Nullable WorldAssembly.Group syncedGraph;

    public PlacedPartEntity(EntityType<? extends PlacedPartEntity> type, Level level) {
        super(type, level);
        blocksBuilding = true;
    }

    public static PlacedPartEntity create(Level level, ItemStack stack, Vec3 origin, OctahedralGroup rotation) {
        var entity = new PlacedPartEntity(BlockSpaceProgram.PLACED_PART.get(), level);
        entity.setPartStack(stack);
        entity.entityData.set(ROTATION, (byte) rotation.ordinal());
        entity.setPos(origin);
        return entity;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PART_STACK, ItemStack.EMPTY);
        builder.define(ROTATION, (byte) OctahedralGroup.IDENTITY.ordinal());
        builder.define(GROUP, new CompoundTag());
    }

    @Nullable
    public Part part() {
        return entityData.get(PART_STACK).get(BlockSpaceProgram.PART_DATA);
    }

    void setPartStack(ItemStack stack) {
        entityData.set(PART_STACK, stack.is(BlockSpaceProgram.PART.get()) ? stack.copyWithCount(1) : ItemStack.EMPTY);
    }

    public OctahedralGroup rotation() {
        return PartPose.rotationById(entityData.get(ROTATION));
    }

    public boolean isCommandNode() {
        var part = part();
        return part != null && PartType.hasCommandNode(part.types());
    }

    public void setGroupInfo(int size, int[] markers) {
        setGroupInfo(size, markers, null);
    }

    void setGroupInfo(int size, int[] markers, @Nullable WorldAssembly.Group group) {
        var tag = new CompoundTag();
        tag.putInt("Size", size);
        tag.putIntArray("Markers", markers);
        if (size > 1 && group != null) {
            // Older peers read only Size and Markers. Send the bounded graph once, without the part stacks.
            var leader = group.members().getFirst().id();
            if (getUUID().equals(leader)) {
                tag.put("Graph", WorldAssembly.Group.CODEC.encodeStart(NbtOps.INSTANCE, group).getOrThrow());
            } else {
                tag.putUUID("Leader", leader);
            }
        }
        entityData.set(GROUP, tag);
    }

    public int groupSize() {
        return Math.max(1, entityData.get(GROUP).getInt("Size"));
    }

    public int placementRevision() {
        return placementRevision;
    }

    UUID groupLeader() {
        var tag = entityData.get(GROUP);
        return tag.hasUUID("Leader") ? tag.getUUID("Leader") : getUUID();
    }

    @Nullable WorldAssembly.Group syncedGroup(Function<UUID, PlacedPartEntity> lookup) {
        if (groupSize() == 1) {
            return new WorldAssembly.Group(List.of(WorldAssembly.Member.placed(this)), List.of(), 1);
        }
        var leader = lookup.apply(groupLeader());
        var group = leader == null ? null : leader.syncedGraph;
        return group != null && group.members().size() == groupSize() && group.indexOf(getUUID()) >= 0 ? group : null;
    }

    static @Nullable WorldAssembly.Group readGraph(CompoundTag tag, UUID leader) {
        if (!tag.contains("Graph", Tag.TAG_COMPOUND)) {
            return null;
        }
        var graph = tag.getCompound("Graph");
        int size = tag.getInt("Size");
        var links = graph.getList("links", Tag.TAG_COMPOUND);
        if (size < 2 || size > ShipDesign.MAX_PARTS || graph.getList("members", Tag.TAG_COMPOUND).size() != size
                || links.size() != size - 1 || links.stream().anyMatch(entry -> ((CompoundTag) entry).contains("cut_faces"))) {
            LOGGER.warn("Invalid placed part graph for {}", leader);
            return null;
        }
        var decoded = WorldAssembly.Group.CODEC.parse(NbtOps.INSTANCE, graph);
        decoded.error().ifPresent(error -> LOGGER.warn("Invalid placed part graph for {}: {}", leader, error.message()));
        return decoded.result().filter(group -> group.members().getFirst().id().equals(leader)).orElse(null);
    }

    public boolean isMarkerOccupied(int marker) {
        for (int used : entityData.get(GROUP).getIntArray("Markers")) {
            if (used == marker) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected AABB makeBoundingBox() {
        Part part = part();
        return part == null ? super.makeBoundingBox() : PartPose.rotateBounds(rotation(), part.localBounds()).move(position());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PART_STACK.equals(key) || ROTATION.equals(key) || GROUP.equals(key)) {
            placementRevision++;
        }
        if (GROUP.equals(key) && level().isClientSide) {
            syncedGraph = readGraph(entityData.get(GROUP), getUUID());
        }
        if (PART_STACK.equals(key) || ROTATION.equals(key)) {
            reapplyPosition();
        }
    }

    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        return getBoundingBox().getCenter();
    }

    @Override
    public boolean isPickable() {
        return isAlive() && part() != null;
    }

    @Override
    public boolean canBeCollidedWith() {
        return isPickable();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!WorldAssembly.canUse(player, this)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            if (player instanceof ServerPlayer serverPlayer) {
                switch (ShipWrenchSettings.get(stack).mode()) {
                    case VIEW -> WorldAssembly.open(serverPlayer, this, true);
                    case ASSEMBLE -> {
                        var error = WorldAssembly.assemble(serverPlayer, this);
                        if (error != null) {
                            player.displayClientMessage(error, true);
                            return InteractionResult.FAIL;
                        }
                    }
                    default -> {}
                }
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND) {
            stack = player.getOffhandItem();
        }
        if (stack.is(BlockSpaceProgram.PART.get()) || stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (!player.isSecondaryUseActive() && isCommandNode()) {
                WorldAssembly.open(serverPlayer, this);
            } else {
                player.getInventory().placeItemBackInInventory(getPickResult());
                discard();
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level() instanceof ServerLevel server) {
            WorldAssembly.onPartAdded(server, this);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        boolean removed = isRemoved();
        super.remove(reason);
        if (!removed && (reason.shouldDestroy() || reason == RemovalReason.CHANGED_DIMENSION)
                && level() instanceof ServerLevel server) {
            WorldAssembly.onPartRemoved(server, this);
        }
    }

    @Override
    public ItemStack getPickResult() {
        return entityData.get(PART_STACK).copy();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && part() == null) {
            discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        var savedPart = tag.getCompound("Part");
        setPartStack(ItemStack.parseOptional(registryAccess(), savedPart));
        if (part() == null && !savedPart.isEmpty()) {
            LOGGER.warn("Discarding placed part {} with invalid saved data", getUUID());
        }
        entityData.set(ROTATION, tag.getByte("Rotation"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Part", entityData.get(PART_STACK).saveOptional(registryAccess()));
        tag.putByte("Rotation", entityData.get(ROTATION));
    }
}
