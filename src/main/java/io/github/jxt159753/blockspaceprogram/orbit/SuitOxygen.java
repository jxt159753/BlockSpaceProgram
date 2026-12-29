package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import net.minecraft.world.item.ItemStack;

/** Oxygen belongs to the jacket. A missing component denotes a full tank, including on existing suits. */
public record SuitOxygen(int seconds, int capacity) {
    public SuitOxygen {
        seconds = Math.clamp(seconds, 0, capacity);
    }

    public static SuitOxygen read(ItemStack jacket) {
        int capacity = ShipServerConfig.SPEC.isLoaded() ? ShipServerConfig.OXYGEN_CAPACITY_SECONDS.get()
                : ShipServerConfig.DEFAULT_OXYGEN_SECONDS;
        return new SuitOxygen(jacket.getOrDefault(BlockSpaceProgram.SPACESUIT_OXYGEN, capacity), capacity);
    }

    void save(ItemStack jacket) {
        if (seconds == capacity) jacket.remove(BlockSpaceProgram.SPACESUIT_OXYGEN);
        else jacket.set(BlockSpaceProgram.SPACESUIT_OXYGEN, seconds);
    }

    SuitOxygen consumeSecond() {
        return new SuitOxygen(seconds - 1, capacity);
    }

    SuitOxygen refill(int amount) {
        return new SuitOxygen(seconds + amount, capacity);
    }

    public boolean low() {
        return seconds <= capacity / 5;
    }
}
