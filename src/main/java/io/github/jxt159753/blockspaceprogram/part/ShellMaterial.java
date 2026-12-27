package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/** Material definitions used when creating a new shell. */
public record ShellMaterial(double surfaceDensity, double volumeDensity, double heatResistance,
                            double dragCoefficient, double fuelDensity, double impactResistance) {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final Codec<Double> NONNEGATIVE = Codec.DOUBLE.validate(value -> Double.isFinite(value) && value >= 0
            ? DataResult.success(value) : DataResult.error(() -> "Expected a finite non-negative value"));
    private static volatile Map<Kind, ShellMaterial> materials = Map.of();

    public enum Kind implements StringRepresentable {
        INTERSTAGE("interstage", 10, 0, 0),
        FAIRING("fairing", 10, 0, 0),
        TANK("tank", new ShellMaterial(4, 2, 0, 1, 50, BlockPartProperties.DEFAULT_IMPACT_RESISTANCE)),
        NOSE_CONE("nose_cone", 5, 0, 0),
        HEAT_SHIELD("heat_shield", new ShellMaterial(15, 0, 1600, 1, 0, 10));

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String id;
        private final ShellMaterial defaults;

        Kind(String id, double surfaceDensity, double volumeDensity, double fuelDensity) {
            this(id, new ShellMaterial(surfaceDensity, volumeDensity, 0, 1, fuelDensity, Double.POSITIVE_INFINITY));
        }

        Kind(String id, ShellMaterial defaults) {
            this.id = id;
            this.defaults = defaults;
        }

        ShellMaterial defaults() {
            return defaults;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public static ShellMaterial get(Kind kind) {
        return materials.getOrDefault(kind, kind.defaults());
    }

    public static void register(AddReloadListenerEvent event) {
        event.addListener(new SimpleJsonResourceReloadListener(new Gson(), "shell_material") {
            @Override
            protected void apply(Map<ResourceLocation, JsonElement> json, ResourceManager resources, ProfilerFiller profiler) {
                var loaded = new EnumMap<Kind, ShellMaterial>(Kind.class);
                for (var kind : Kind.values()) {
                    var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, kind.getSerializedName());
                    var entry = json.get(id);
                    if (entry != null) {
                        codec(kind.defaults()).parse(JsonOps.INSTANCE, entry)
                                .resultOrPartial(error -> LOGGER.warn("Invalid shell material {}: {}", id, error))
                                .ifPresent(material -> loaded.put(kind, material));
                    }
                }
                materials = Map.copyOf(loaded);
            }
        });
    }

    static Codec<ShellMaterial> codec(ShellMaterial defaults) {
        return RecordCodecBuilder.create(instance -> instance.group(
                NONNEGATIVE.optionalFieldOf("surface_density", defaults.surfaceDensity()).forGetter(ShellMaterial::surfaceDensity),
                NONNEGATIVE.optionalFieldOf("volume_density", defaults.volumeDensity()).forGetter(ShellMaterial::volumeDensity),
                NONNEGATIVE.optionalFieldOf("heat_resistance", defaults.heatResistance()).forGetter(ShellMaterial::heatResistance),
                NONNEGATIVE.optionalFieldOf("drag_coefficient", defaults.dragCoefficient()).forGetter(ShellMaterial::dragCoefficient),
                NONNEGATIVE.optionalFieldOf("fuel_density", defaults.fuelDensity()).forGetter(ShellMaterial::fuelDensity),
                NONNEGATIVE.optionalFieldOf("impact_resistance", defaults.impactResistance())
                        .forGetter(ShellMaterial::impactResistance)
        ).apply(instance, ShellMaterial::new));
    }

    double mass(Kind kind, RevolvedProfile profile) {
        if (kind == Kind.FAIRING) {
            return profile.area(false) * 0.5 * surfaceDensity;
        }
        boolean tank = kind == Kind.TANK;
        return profile.area(tank) * surfaceDensity + (tank ? profile.volume() * volumeDensity : 0);
    }
}
