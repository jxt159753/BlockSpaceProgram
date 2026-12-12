package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One synchronized sample, using world coordinates in the ship's own dimension. */
public record LandingReport(Vec3 impact, double seconds, boolean estimated, @Nullable Vec3 target, long gameTime) {
    static @Nullable LandingReport sample(ServerLevel level, PlanetFlightProperties.Profile profile,
            Vec3 position, Vec3 velocity, double areaPerMass) {
        var planet = profile.flight();
        var wrapping = WorldWrapping.in(level);
        var handoff = profile.handoff().orElse(null);
        double ceiling = handoff == null ? Double.POSITIVE_INFINITY : planet.seaLevel() + handoff.ascent();
        var environment = new LandingPrediction.Environment(planet.seaLevel(), level.getMaxBuildHeight(), ceiling,
                planet::gravityAt, y -> planet.seaLevelDensity() * planet.relativeDensityAt(y),
                (x, z) -> ground(level, wrapping, x, z));
        var result = LandingPrediction.predict(environment, position.x, position.y, position.z,
                velocity.x, velocity.y, velocity.z, areaPerMass);
        if (result == null) return null;
        var impact = wrapping.fold(new Vec3(result.x(), result.y(), result.z()));
        var target = LandingSites.get(level).nearest(impact, ShipServerConfig.TARGET_RADIUS.get(), wrapping);
        return new LandingReport(impact, result.seconds(), result.estimated(), target, level.getGameTime());
    }

    static double ground(ServerLevel level, WorldWrapping.XAxis wrapping, double x, double z) {
        var pos = wrapping.fold(BlockPos.containing(x, 0, z));
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Double.NaN
                : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX() & 15, pos.getZ() & 15) + 1;
    }

    public double remaining(long now) {
        return Math.max(0, seconds - Math.max(0, now - gameTime) / 20.0);
    }

    CompoundTag encode() {
        var data = new CompoundTag();
        data.putDouble("x", impact.x);
        data.putDouble("y", impact.y);
        data.putDouble("z", impact.z);
        data.putDouble("seconds", seconds);
        data.putBoolean("estimated", estimated);
        data.putLong("time", gameTime);
        if (target != null) {
            data.putDouble("tx", target.x);
            data.putDouble("ty", target.y);
            data.putDouble("tz", target.z);
        }
        return data;
    }

    static @Nullable LandingReport decode(CompoundTag data) {
        if (data.isEmpty()) return null;
        var impact = new Vec3(data.getDouble("x"), data.getDouble("y"), data.getDouble("z"));
        var target = data.contains("tx") ? new Vec3(data.getDouble("tx"), data.getDouble("ty"), data.getDouble("tz")) : null;
        return new LandingReport(impact, data.getDouble("seconds"), data.getBoolean("estimated"), target, data.getLong("time"));
    }
}
