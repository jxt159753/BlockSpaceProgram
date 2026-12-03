package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.client.RemoteControlClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Options;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class RemotePilotKeysMixin {
    @Shadow @Final public Options options;

    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"))
    private boolean blockInventoryKeys(KeyMapping key, Operation<Boolean> consume) {
        boolean clicked = consume.call(key);
        if (!clicked || !RemoteControlClient.active()) {
            return clicked;
        }
        if (inventoryKey(key)) {
            while (consume.call(key)) {
                // Empty the queue so clicks made during the session do not apply after leaving the seat.
            }
            return false;
        }
        return true;
    }

    @Unique
    private boolean inventoryKey(KeyMapping key) {
        if (key == options.keyInventory || key == options.keyDrop || key == options.keySwapOffhand || key == options.keyPickItem) {
            return true;
        }
        for (var slot : options.keyHotbarSlots) {
            if (slot == key) {
                return true;
            }
        }
        return false;
    }

    @Mixin(MouseHandler.class)
    static abstract class HotbarScroll {
        @WrapOperation(method = "onScroll", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/entity/player/Inventory;swapPaint(D)V"))
        private void blockHotbarScroll(Inventory inventory, double scroll, Operation<Void> original) {
            if (!RemoteControlClient.active()) {
                original.call(inventory, scroll);
            }
        }
    }
}
