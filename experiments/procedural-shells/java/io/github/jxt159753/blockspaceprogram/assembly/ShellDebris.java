package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3dc;

/** A non-colliding fairing half with a finite lifetime and server-side ballistic motion. */
public final class ShellDebris extends Entity {
    private static final EntityDataAccessor<CompoundTag> DATA =
            SynchedEntityData.defineId(ShellDebris.class, EntityDataSerializers.COMPOUND_TAG);
    private ProceduralPart cachedShape;
    private Vec3 cachedCenter;

    public ShellDebris(EntityType<? extends ShellDebris> type, Level level) {
        super(type, level);
    }

    static ShellDebris create(Level level, ProceduralPart shape, Vec3 center, Quaterniondc rotation,
            Vec3 velocity, Vector3dc spin) {
        var entity = new ShellDebris(BlockSpaceProgram.SHELL_DEBRIS.get(), level);
        var data = new CompoundTag();
        data.put("shape", ProceduralPart.CODEC.encodeStart(NbtOps.INSTANCE, shape).getOrThrow());
        data.putFloat("qx", (float) rotation.x());
        data.putFloat("qy", (float) rotation.y());
        data.putFloat("qz", (float) rotation.z());
        data.putFloat("qw", (float) rotation.w());
        data.putFloat("sx", (float) spin.x());
        data.putFloat("sy", (float) spin.y());
        data.putFloat("sz", (float) spin.z());
        data.putLong("born", level.getGameTime());
        entity.entityData.set(DATA, data);
        entity.setPos(center);
        entity.setDeltaMovement(velocity.scale(0.05));
        return entity;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA.equals(key)) {
            cachedShape = null;
            cachedCenter = null;
        }
    }

    public ProceduralPart shape() {
        if (cachedShape == null) {
            var tag = entityData.get(DATA).get("shape");
            if (tag != null) {
                cachedShape = ProceduralPart.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
            }
        }
        return cachedShape;
    }

    public Vec3 centerInModel() {
        if (cachedCenter == null) {
            cachedCenter = shape().sampleCenter();
        }
        return cachedCenter;
    }

    public Quaternionf rotation(float partialTick) {
        var data = entityData.get(DATA);
        double seconds = (level().getGameTime() - data.getLong("born") + partialTick) / 20.0;
        var spin = new Vec3(data.getFloat("sx"), data.getFloat("sy"), data.getFloat("sz"));
        var rotation = new Quaterniond(data.getFloat("qx"), data.getFloat("qy"), data.getFloat("qz"), data.getFloat("qw"));
        double speed = spin.length();
        if (speed > 0) {
            rotation.premul(new Quaterniond().rotationAxis(speed * seconds, spin.x / speed, spin.y / speed, spin.z / speed));
        }
        return new Quaternionf(rotation);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        var shape = shape();
        return shape == null ? super.getBoundingBoxForCulling()
                : new AABB(position(), position()).inflate(shape.profile().height() + shape.profile().radius());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        var motion = getDeltaMovement().add(0, -9.81 / 400, 0);
        var next = position().add(motion);
        if (tickCount >= 600 || next.y < level().getMinBuildHeight()
                || tickCount > 2 && level().clip(new ClipContext(position(), next, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) {
            discard();
            return;
        }
        setDeltaMovement(motion);
        setPos(next);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}