package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties.Color;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Radius in metres, gravitational parameter in m³/s², and an orbit around the parent if present. */
public record CelestialBody(ResourceLocation id, @Nullable ResourceLocation dimension, double radius, double gravitationalParameter,
                            Rotation rotation, int worldWidth, @Nullable Orbit orbit, @Nullable Star star) {
    static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE);
    static final Codec<Integer> WORLD_WIDTH = Codec.DOUBLE.comapFlatMap(
            width -> width >= 1 && width <= Integer.MAX_VALUE && width == Math.rint(width)
                    ? DataResult.success(width.intValue())
                    : DataResult.error(() -> "Expected a positive integer world width in blocks"),
            Integer::doubleValue);
    static final Codec<CelestialBody> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("id").forGetter(CelestialBody::id),
            ResourceLocation.CODEC.optionalFieldOf("dimension").forGetter(body -> Optional.ofNullable(body.dimension())),
            POSITIVE.fieldOf("radius").forGetter(CelestialBody::radius),
            POSITIVE.fieldOf("gravitational_parameter").forGetter(CelestialBody::gravitationalParameter),
            // Rotation can initialize first and uses POSITIVE from this class.
            Codec.lazyInitialized(() -> Rotation.CODEC).fieldOf("rotation").forGetter(CelestialBody::rotation),
            WORLD_WIDTH.fieldOf("world_width").forGetter(CelestialBody::worldWidth),
            Orbit.CODEC.optionalFieldOf("orbit").forGetter(body -> Optional.ofNullable(body.orbit())),
            Star.CODEC.optionalFieldOf("star").forGetter(body -> Optional.ofNullable(body.star()))
    ).apply(instance, (id, dimension, radius, mu, rotation, width, orbit, star) ->
            new CelestialBody(id, dimension.orElse(null), radius, mu, rotation, width, orbit.orElse(null), star.orElse(null))));

    public CelestialBody {
        if ((dimension == null) != (star != null)) {
            throw new IllegalArgumentException("Only stars have no dimension: " + id);
        }
        if (!(radius > 0) || !Double.isFinite(radius)
                || !(gravitationalParameter > 0) || !Double.isFinite(gravitationalParameter)) {
            throw new IllegalArgumentException("Invalid celestial body radius or gravitational parameter: " + id);
        }
        if (worldWidth <= 0 || (orbit == null && rotation.tidallyLocked())) {
            throw new IllegalArgumentException("Expected a positive world width and a parent for tidal locking: " + id);
        }
    }

    @Nullable
    PlanetFlightProperties.Profile flightProfile() {
        return dimension == null ? null : PlanetFlightProperties.profile(dimension);
    }

    public record Star(Color color, float brightness) {
        static final Codec<Star> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Color.CODEC.fieldOf("color").forGetter(Star::color),
                Codec.floatRange(0, Float.MAX_VALUE).fieldOf("brightness").forGetter(Star::brightness)
        ).apply(instance, Star::new));
    }

    public record Rotation(double periodSeconds) {
        static final Codec<Rotation> CODEC = Codec.mapPair(POSITIVE.optionalFieldOf("period_seconds"),
                Codec.BOOL.optionalFieldOf("tidally_locked")).codec().flatXmap(fields -> {
                    if (fields.getFirst().isPresent() && fields.getSecond().isEmpty()) {
                        double period = fields.getFirst().get();
                        if (Double.isFinite(2 * Math.PI / period)) {
                            return DataResult.success(new Rotation(period));
                        }
                    } else if (fields.getFirst().isEmpty() && fields.getSecond().orElse(false)) {
                        return DataResult.success(new Rotation(0));
                    }
                    return DataResult.error(() -> "Expected one finite positive rotation period or tidally_locked: true");
                }, rotation -> DataResult.success(rotation.tidallyLocked()
                        ? Pair.of(Optional.empty(), Optional.of(true))
                        : Pair.of(Optional.of(rotation.periodSeconds()), Optional.empty())));

        public boolean tidallyLocked() {
            return periodSeconds == 0;
        }
    }
}
