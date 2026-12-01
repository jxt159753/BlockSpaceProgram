package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3dc;

/** A temporary fairing half following a ballistic path. */
public final class ShellDebris extends Entity {
    private static final int LIFETIME = 600;
    private static final double TICKS_PER_SECOND = 20;
    private static final EntityDataAccessor<CompoundTag> DATA =
            SynchedEntityData.defineId(ShellDebris.class, EntityDataSerializers.COMPOUND_TAG);
    private RevolvedShell shell;
    private Point modelCenter;

    public ShellDebris(EntityType<? extends ShellDebris> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static ShellDebris create(Level level, RevolvedShell shell, Vec3 center, Quaterniondc rotation, Vec3 velocity,
            Vector3dc spin) {
        var debris = new ShellDebris(BlockSpaceProgram.SHELL_DEBRIS.get(), level);
        var data = new CompoundTag();
        data.put("shell", RevolvedShell.CODEC.encodeStart(NbtOps.INSTANCE, shell).getOrThrow());
        data.putFloat("qx", (float) rotation.x());
        data.putFloat("qy", (float) rotation.y());
        data.putFloat("qz", (float) rotation.z());
        data.putFloat("qw", (float) rotation.w());
        data.putFloat("sx", (float) spin.x());
        data.putFloat("sy", (float) spin.y());
        data.putFloat("sz", (float) spin.z());
        data.putLong("born", level.getGameTime());
        debris.entityData.set(DATA, data);
        debris.setPos(WorldWrapping.in(level).fold(center));
        debris.setDeltaMovement(velocity.scale(1 / TICKS_PER_SECOND));
        return debris;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA.equals(key)) {
            var tag = entityData.get(DATA).get("shell");
            shell = tag == null ? null : RevolvedShell.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
            modelCenter = shell == null ? null : shell.sampleCenter();
        }
    }

    @Nullable
    public RevolvedShell shell() {
        return shell;
    }

    public Point modelCenter() {
        return modelCenter;
    }

    public Quaternionf rotation(float partialTick) {
        var data = entityData.get(DATA);
        double age = (level().getGameTime() - data.getLong("born") + partialTick) / TICKS_PER_SECOND;
        var rotation = new Quaterniond(data.getFloat("qx"), data.getFloat("qy"), data.getFloat("qz"), data.getFloat("qw"));
        var spin = new Vec3(data.getFloat("sx"), data.getFloat("sy"), data.getFloat("sz"));
        double speed = spin.length();
        if (speed > 0) {
            rotation.premul(new Quaterniond().rotationAxis(speed * age, spin.x / speed, spin.y / speed, spin.z / speed));
        }
        return new Quaternionf(rotation);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        var velocity = getDeltaMovement().add(0, -9.81 / (TICKS_PER_SECOND * TICKS_PER_SECOND), 0);
        var next = position().add(velocity);
        if (level().getGameTime() - entityData.get(DATA).getLong("born") >= LIFETIME
                || next.y < level().getMinBuildHeight()
                || reachesGround(next)) {
            discard();
            return;
        }
        setDeltaMovement(velocity);
        setPos(WorldWrapping.in(level()).fold(next));
    }

    private boolean reachesGround(Vec3 next) {
        var ray = new ClipContext(position(), next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this);
        if (ModList.get().isLoaded("sable")) {
            SableShipFlight.skipShipPlots(ray);
        }
        return level().clip(ray).getType() != HitResult.Type.MISS;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
