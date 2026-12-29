package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public final class PartFixtures {
    private PartFixtures() {}

    public static Part template(String id) throws IOException {
        var resource = "/data/blockspaceprogram/part_template/" + id + ".json";
        try (var in = PartTemplate.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Missing part template " + resource);
            }
            var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return PartTemplate.CODEC.parse(JsonOps.INSTANCE, json).flatMap(PartTemplate::createPart).getOrThrow();
        }
    }

    public static Part box(BlockPos size) {
        var properties = BlockPartProperties.DEFAULT;
        var center = Vec3.atLowerCornerOf(size).scale(0.5);
        var inertia = new Part.InertiaTensor(1.0 / 6, 1.0 / 6, 1.0 / 6, 0, 0, 0);
        return new Part(size, properties, center, inertia, Set.of(PartType.STRUCTURAL), List.of(), List.of(),
                Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
    }
}
