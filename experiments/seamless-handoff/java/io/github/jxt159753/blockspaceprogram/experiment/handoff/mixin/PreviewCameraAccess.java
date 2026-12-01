package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Camera.class)
public interface PreviewCameraAccess {
    @Invoker("setPosition")
    void bsp$setPosition(Vec3 position);
}
