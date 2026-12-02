package io.github.jxt159753.blockspaceprogram.client.mixin;

import io.github.jxt159753.blockspaceprogram.client.RemoteControlClient;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen")
abstract class ProbeOrbitalMapMixin extends Screen {
    @Shadow @Nullable private UUID selectedShip;
    @Unique private Button bspProbeCore$button;
    @Unique @Nullable private UUID bspProbeCore$queried;
    @Unique private int bspProbeCore$refreshes;

    protected ProbeOrbitalMapMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void bspProbeCore$addButton(CallbackInfo ci) {
        if (!RemoteControlClient.connected()) {
            return;
        }
        bspProbeCore$button = addRenderableWidget(Button.builder(Component.translatable("remote.blockspaceprogram.start"),
                button -> RemoteControlClient.start(this, selectedShip))
                .bounds((width - 112) / 2, 4, 112, 18).build());
        bspProbeCore$button.visible = false;
        bspProbeCore$refreshes = 20;
    }

    @Inject(method = "refresh", at = @At("TAIL"))
    private void bspProbeCore$updateButton(CallbackInfo ci) {
        if (bspProbeCore$button == null) {
            return;
        }
        if (!Objects.equals(selectedShip, bspProbeCore$queried) || ++bspProbeCore$refreshes >= 20) {
            bspProbeCore$queried = selectedShip;
            bspProbeCore$refreshes = 0;
            RemoteControlClient.query(this, selectedShip);
        }
        bspProbeCore$button.visible = RemoteControlClient.available(this, selectedShip);
    }
}
