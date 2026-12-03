package io.github.jxt159753.blockspaceprogram.assembly.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.assembly.DepartureChunkUnloads;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkMap.class)
abstract class ChunkMapMixin implements DepartureChunkUnloads {
    @Unique private static final long DEPARTURE_BUDGET_NANOS = TimeUnit.MILLISECONDS.toNanos(4);
    // Player tickets are released asynchronously. A temporarily empty queue can still receive departure work.
    @Unique private static final int EMPTY_TICK_GRACE = 20;

    @Shadow @Final private ServerLevel level;
    @Shadow @Final private LongSet toDrop;
    @Shadow @Final private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;
    @Shadow @Final private Queue<Runnable> unloadQueue;

    @Unique private int bsp$departureTicks;
    @Unique private boolean bsp$budgetingUnloads;
    @Unique private long bsp$unloadDeadline;

    @Override
    public void bsp$budgetDepartureUnloads() {
        bsp$departureTicks = EMPTY_TICK_GRACE;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;processUnloads(Ljava/util/function/BooleanSupplier;)V"))
    private void bsp$budgetTickUnloads(ChunkMap map, BooleanSupplier hasTime, Operation<Void> original) {
        var server = level.getServer();
        // Shutdown also ticks the chunk map while it drains pending work.
        if (bsp$departureTicks == 0 || server.isStopped() || server.isPublished()) {
            bsp$departureTicks = 0;
            original.call(map, hasTime);
            return;
        }

        bsp$unloadDeadline = System.nanoTime() + DEPARTURE_BUDGET_NANOS;
        bsp$budgetingUnloads = true;
        try {
            original.call(map, hasTime);
        } finally {
            bsp$budgetingUnloads = false;
        }
        bsp$departureTicks = toDrop.isEmpty() && pendingUnloads.isEmpty() && unloadQueue.isEmpty()
                ? bsp$departureTicks - 1 : EMPTY_TICK_GRACE;
    }

    @WrapOperation(method = "processUnloads", at = {
            @At(value = "INVOKE", target = "Ljava/util/function/BooleanSupplier;getAsBoolean()Z", ordinal = 0),
            @At(value = "INVOKE", target = "Ljava/util/function/BooleanSupplier;getAsBoolean()Z", ordinal = 1)
    }, require = 2)
    private boolean bsp$allowBudgetedUnloads(BooleanSupplier hasTime, Operation<Boolean> original) {
        // The two unload loops use their own budget even when the server has no spare tick time.
        return bsp$budgetingUnloads || original.call(hasTime);
    }

    @WrapOperation(method = "processUnloads", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/LongIterator;hasNext()Z"))
    private boolean bsp$hasBudgetForDrop(LongIterator iterator, Operation<Boolean> original) {
        // Check the deadline at the loop boundary so the vanilla minimum and backlog rules cannot bypass it.
        return bsp$mayContinueUnloading() && original.call(iterator);
    }

    @WrapOperation(method = "processUnloads", at = @At(value = "INVOKE",
            target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object bsp$pollBudgetedUnload(Queue<Runnable> queue, Operation<Object> original) {
        return bsp$mayContinueUnloading() ? original.call(queue) : null;
    }

    @Unique
    private boolean bsp$mayContinueUnloading() {
        return !bsp$budgetingUnloads || System.nanoTime() - bsp$unloadDeadline < 0;
    }
}
