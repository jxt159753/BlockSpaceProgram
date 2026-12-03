package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

@Mod(BlockSpaceProgram.MOD_ID)
public final class HighAltitudeChunkConfig {
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue DEFER_CHUNKS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("flight");
        DEFER_CHUNKS = builder.comment("Let Sable load ground chunks asynchronously when its predicted bounds stay above build height.")
                .define("defer_high_altitude_chunks", true);
        builder.pop();
        SPEC = builder.build();
    }

    public HighAltitudeChunkConfig(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "blockspaceprogram-high-altitude-chunks.toml");
    }

    public static boolean defersChunks() {
        return SPEC.isLoaded() && DEFER_CHUNKS.get() && ModList.get().isLoaded("sable");
    }
}
