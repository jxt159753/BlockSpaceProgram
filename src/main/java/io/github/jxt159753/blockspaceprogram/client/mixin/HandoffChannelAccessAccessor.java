package io.github.jxt159753.blockspaceprogram.client.mixin;

import java.util.Set;
import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChannelAccess.class)
public interface HandoffChannelAccessAccessor {
    @Accessor("channels")
    Set<ChannelAccess.ChannelHandle> bsp$channels();
}
