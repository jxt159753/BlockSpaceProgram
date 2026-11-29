package io.github.jxt159753.blockspaceprogram.compat.exotic_worlds;

import com.exoticworlds.api.v1.ExoticWorldsClientApi;
import com.exoticworlds.api.v1.ToroidalShape;
import java.util.Optional;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;

final class ExoticWorldsClientCompat {
    private ExoticWorldsClientCompat() {}

    static Optional<ToroidalShape> shapeOf(Level level) {
        return ExoticWorldsClientApi.shapeOf((ClientLevel) level);
    }
}
