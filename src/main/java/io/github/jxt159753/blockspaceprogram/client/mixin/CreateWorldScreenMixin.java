package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Pair;
import io.github.jxt159753.blockspaceprogram.client.StarSystemPack;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.WorldDataConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreateWorldScreen.class)
abstract class CreateWorldScreenMixin implements StarSystemPack.Host {
    @Unique private final StarSystemPack bsp$system = new StarSystemPack();

    @Shadow protected abstract Pair<Path, PackRepository> getDataPackSelectionSettings(WorldDataConfiguration config);
    @Shadow protected abstract void applyNewPackConfig(PackRepository packs, WorldDataConfiguration config,
                                                      Consumer<WorldDataConfiguration> onFailure);

    @Override
    public void bsp$openStarSystem() {
        var parent = (CreateWorldScreen) (Object) this;
        var selection = getDataPackSelectionSettings(parent.getUiState().getSettings().dataConfiguration());
        if (selection != null) {
            bsp$system.open(parent, selection.getFirst(), selection.getSecond(),
                    (config, failure) -> applyNewPackConfig(selection.getSecond(), config, failure));
        }
    }

    @Mixin(targets = "net.minecraft.client.gui.screens.worldselection.CreateWorldScreen$MoreTab")
    abstract static class MoreTab {
        @Inject(method = "<init>", at = @At("RETURN"))
        private void bsp$addStarSystem(CreateWorldScreen parent, CallbackInfo ci, @Local GridLayout.RowHelper rows) {
            rows.addChild(Button.builder(Component.translatable("world.blockspaceprogram.open"),
                    button -> ((StarSystemPack.Host) parent).bsp$openStarSystem()).width(210).build());
        }
    }
}
