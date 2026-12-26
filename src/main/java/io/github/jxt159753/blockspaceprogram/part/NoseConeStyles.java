package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class NoseConeStyles {
    private static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_NORMAL, Double.MAX_VALUE);
    private static volatile Map<Style, Values> server = Map.of();
    private static volatile Settings client = defaults();
    private static volatile ShellMaterial clientFairing = ShellMaterial.Kind.FAIRING.defaults();

    private NoseConeStyles() {}

    public static void register(AddReloadListenerEvent event) {
        event.addListener(new SimpleJsonResourceReloadListener(new Gson(), "nose_cone_style") {
            @Override
            protected void apply(Map<ResourceLocation, JsonElement> json, ResourceManager resources, ProfilerFiller profiler) {
                var loaded = new EnumMap<Style, Values>(Style.class);
                for (var style : Style.values()) {
                    var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, style.getSerializedName());
                    var entry = json.get(id);
                    if (entry != null) {
                        codec(Values.defaults(style)).parse(JsonOps.INSTANCE, entry)
                                .resultOrPartial(error -> LogUtils.getLogger().warn("Invalid nose cone style {}: {}", id, error))
                                .ifPresent(values -> loaded.put(style, values));
                    }
                }
                server = Map.copyOf(loaded);
            }
        });
    }

    public static Settings server() {
        var material = ShellMaterial.get(ShellMaterial.Kind.NOSE_CONE);
        return new Settings(server, material.surfaceDensity(), material.heatResistance());
    }

    public static Settings client() {
        return client;
    }

    static void setClient(Settings settings) {
        client = settings;
    }

    /** Fairings use the same style table as nose cones but have a separate material. */
    public static ShellMaterial clientFairing() {
        return clientFairing;
    }

    static void setClientFairing(double density, double heatResistance) {
        if (!Double.isFinite(density) || density < 0 || !Double.isFinite(heatResistance) || heatResistance < 0) {
            LogUtils.getLogger().warn("Invalid fairing material received from the server");
            return;
        }
        var defaults = ShellMaterial.Kind.FAIRING.defaults();
        clientFairing = new ShellMaterial(density, defaults.volumeDensity(), heatResistance,
                defaults.dragCoefficient(), defaults.fuelDensity(), defaults.impactResistance());
    }

    public static void resetClient() {
        client = defaults();
        clientFairing = ShellMaterial.Kind.FAIRING.defaults();
    }

    private static Settings defaults() {
        var material = ShellMaterial.Kind.NOSE_CONE.defaults();
        return new Settings(Map.of(), material.surfaceDensity(), material.heatResistance());
    }

    private static Codec<Values> codec(Values defaults) {
        return RecordCodecBuilder.create(instance -> instance.group(
                POSITIVE.optionalFieldOf("length_ratio", defaults.lengthRatio()).forGetter(Values::lengthRatio),
                ShellMaterial.NONNEGATIVE.optionalFieldOf("drag_coefficient", defaults.dragCoefficient())
                        .forGetter(Values::dragCoefficient)
        ).apply(instance, Values::new));
    }

    public record Settings(Map<Style, Values> styles, double surfaceDensity, double heatResistance) {
        public Settings {
            styles = Map.copyOf(styles);
        }

        public Values values(Style style) {
            return styles.getOrDefault(style, Values.defaults(style));
        }
    }

    public record Values(double lengthRatio, double dragCoefficient) {
        private static Values defaults(Style style) {
            return new Values(style.silhouette().lengthRatio(), style.silhouette().dragCoefficient());
        }
    }
}
