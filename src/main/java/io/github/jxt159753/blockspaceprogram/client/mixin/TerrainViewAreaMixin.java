package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.blockspaceprogram.client.TerrainBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
abstract class TerrainViewAreaMixin {
    @Shadow @Final protected Level level;

    @WrapMethod(method = "createSections")
    private void bsp$createSections(SectionRenderDispatcher dispatcher, Operation<Void> original) {
        if (ModList.get().isLoaded("sodium")) {
            original.call(dispatcher);
        } else {
            TerrainBuffers.createSections(() -> original.call(dispatcher));
        }
    }

    @WrapMethod(method = "releaseAllBuffers")
    private void bsp$releaseSections(Operation<Void> original) {
        // Minecraft publishes the new level before asking the renderer to release this view area.
        ClientLevel current = Minecraft.getInstance().level;
        if (current != null && !level.dimension().equals(current.dimension()) && !ModList.get().isLoaded("sodium")) {
            TerrainBuffers.releaseSections(original::call);
        } else {
            original.call();
        }
    }
}
