package io.github.jxt159753.blockspaceprogram.part;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public final class PartFixtures {
    private PartFixtures() {}

    public static Part box(BlockPos size) {
        var properties = BlockPartProperties.DEFAULT;
        var center = Vec3.atLowerCornerOf(size).scale(0.5);
        var inertia = new Part.InertiaTensor(1.0 / 6, 1.0 / 6, 1.0 / 6, 0, 0, 0);
        return new Part(size, properties, center, inertia, Set.of(PartType.STRUCTURAL), List.of(), List.of(),
                Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
    }
}
