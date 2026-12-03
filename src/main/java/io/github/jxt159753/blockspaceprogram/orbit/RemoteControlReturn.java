package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The return point is independent of the ship and survives crashes and dimension changes. */
record RemoteControlReturn(ResourceKey<Level> dimension, Vec3 position, float yaw, float pitch,
                           Optional<OrbitalRegion.ReturnOrbit> orbit) {
    private static final Codec<Vec3> POSITION = Vec3.CODEC.validate(position ->
            Double.isFinite(position.lengthSqr()) && Level.isInSpawnableBounds(BlockPos.containing(position))
                    ? DataResult.success(position) : DataResult.error(() -> "Invalid return coordinates"));
    private static final Codec<Float> ANGLE = Codec.FLOAT.validate(angle -> Float.isFinite(angle)
            ? DataResult.success(angle) : DataResult.error(() -> "Invalid return angle"));

    static final Codec<RemoteControlReturn> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(RemoteControlReturn::dimension),
            POSITION.fieldOf("position").forGetter(RemoteControlReturn::position),
            ANGLE.fieldOf("yaw").forGetter(RemoteControlReturn::yaw),
            ANGLE.fieldOf("pitch").forGetter(RemoteControlReturn::pitch),
            OrbitalRegion.ReturnOrbit.CODEC.optionalFieldOf("orbit").forGetter(RemoteControlReturn::orbit)
    ).apply(instance, RemoteControlReturn::new));
}
