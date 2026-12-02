package io.github.jxt159753.blockspaceprogram.client.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LevelRenderer.class)
public interface LevelRendererDirtySectionAccessor {
    @Invoker("setSectionDirty")
    void bsp$setSectionDirty(int x, int y, int z, boolean important);
}
