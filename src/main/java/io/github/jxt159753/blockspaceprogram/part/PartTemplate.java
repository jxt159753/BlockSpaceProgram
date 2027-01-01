package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/** Data pack definition of a factory-made part in local block coordinates. */
public record PartTemplate(Component name, BlockPos size, List<PartConnector> connectors, List<PartEngine> engines,
                           BlockPartProperties properties, Optional<ResourceLocation> displayModel, List<PartRcsThruster> rcs,
                           List<PartLandingLeg> landingLegs, List<PartSolarPanel> solarPanels) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DIRECTORY = "part_template";
    static final List<String> BUILT_IN_IDS = List.of(
            "small_engine", "landing_thruster", "sea_level_engine", "medium_engine", "vacuum_engine", "large_engine",
            "ion_engine");
    private static volatile Map<ResourceLocation, Part> templates = Map.of();

    static final Codec<PartTemplate> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(PartTemplate::name),
            BlockPos.CODEC.fieldOf("size").forGetter(PartTemplate::size),
            PartConnector.CODEC.listOf(0, Part.MAX_FEATURES).fieldOf("connectors").forGetter(PartTemplate::connectors),
            PartEngine.CODEC.listOf(0, Part.MAX_FEATURES).fieldOf("engines").forGetter(PartTemplate::engines),
            BlockPartProperties.CODEC.fieldOf("properties").forGetter(PartTemplate::properties),
            ResourceLocation.CODEC.optionalFieldOf("display_model").forGetter(PartTemplate::displayModel),
            PartRcsThruster.CODEC.listOf(0, Part.MAX_FEATURES).optionalFieldOf("rcs", List.of()).forGetter(PartTemplate::rcs),
            PartLandingLeg.CODEC.listOf(0, Part.MAX_FEATURES).optionalFieldOf("landing_legs", List.of())
                    .forGetter(PartTemplate::landingLegs),
            PartSolarPanel.CODEC.listOf(0, Part.MAX_FEATURES).optionalFieldOf("solar_panels", List.of())
                    .forGetter(PartTemplate::solarPanels)
    ).apply(instance, PartTemplate::new));

    public static void register(AddReloadListenerEvent event) {
        var ops = RegistryOps.create(JsonOps.INSTANCE, event.getRegistryAccess());
        event.addListener(new SimpleJsonResourceReloadListener(new Gson(), DIRECTORY) {
            @Override
            protected void apply(Map<ResourceLocation, JsonElement> json, ResourceManager resources, ProfilerFiller profiler) {
                var loaded = new HashMap<ResourceLocation, Part>();
                json.forEach((id, entry) -> CODEC.parse(ops, entry).flatMap(PartTemplate::createPart)
                        .resultOrPartial(error -> LOGGER.error("Invalid part template {}: {}", id, error))
                        .ifPresent(part -> loaded.put(id, part)));
                templates = Map.copyOf(loaded);
            }
        });
    }

    /** Immutable snapshot, replaced at each data pack reload. */
    public static Map<ResourceLocation, Part> current() {
        return templates;
    }

    public static Optional<Part> find(ResourceLocation id) {
        return Optional.ofNullable(templates.get(id));
    }

    public static List<ItemStack> builtInStacks(HolderLookup.Provider registries) {
        return BUILT_IN_IDS.stream()
                .map(id -> builtInStack(id, registries))
                .filter(stack -> !stack.isEmpty())
                .toList();
    }

    public static ItemStack builtInStack(String id, HolderLookup.Provider registries) {
        // Use bundled data so the creative tab works on remote clients.
        String resource = "/data/" + BlockSpaceProgram.MOD_ID + "/" + DIRECTORY + "/" + id + ".json";
        try (var input = PartTemplate.class.getResourceAsStream(resource)) {
            if (input == null) {
                LOGGER.error("Missing built-in part template {}", resource);
                return ItemStack.EMPTY;
            }
            var reader = new InputStreamReader(input, StandardCharsets.UTF_8);
            return CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), JsonParser.parseReader(reader))
                    .flatMap(PartTemplate::createPart)
                    .ifError(error -> LOGGER.error("Invalid built-in part template {}: {}", resource, error.message()))
                    .result()
                    .map(PartTemplate::stack).orElse(ItemStack.EMPTY);
        } catch (IOException | JsonParseException error) {
            LOGGER.error("Could not read built-in part template {}", resource, error);
            return ItemStack.EMPTY;
        }
    }

    static ItemStack stack(Part part) {
        var stack = new ItemStack(BlockSpaceProgram.PART.get());
        stack.set(BlockSpaceProgram.PART_DATA, part);
        return stack;
    }

    DataResult<Part> createPart() {
        if (!Part.validSize(size)) {
            return DataResult.error(() -> "Part template sides must be in [1, " + Part.MAX_SIDE + "]");
        }
        if (displayModel.isPresent() && !displayModel.get().getPath().startsWith("part/")) {
            return DataResult.error(() -> "Part display models must be in models/part/");
        }

        Vec3 max = Vec3.atLowerCornerOf(size);
        for (PartConnector connector : connectors) {
            if (!onFace(connector.modelFace(), connector.normal(), max)
                    || connector.kind().isStack() && connector.width() != connector.height()) {
                return DataResult.error(() -> "Connectors must fit on their face and stack connectors must be square");
            }
        }
        for (PartEngine engine : engines) {
            var outlet = engine.outlet();
            if (!onFace(new AABB(outlet.point(), outlet.point()), outlet.exhaust(), max)) {
                return DataResult.error(() -> "An engine outlet must be on the specified face of the part");
            }
        }
        for (PartRcsThruster thruster : rcs) {
            Vec3 point = thruster.outlet().point();
            if (!(point.x >= 0 && point.x <= max.x && point.y >= 0 && point.y <= max.y && point.z >= 0 && point.z <= max.z)) {
                return DataResult.error(() -> "An RCS outlet must be within the part bounds");
            }
        }
        for (PartLandingLeg leg : landingLegs) {
            Vec3 anchor = leg.anchor();
            if (!(anchor.x >= 0 && anchor.x <= max.x && anchor.y >= 0 && anchor.y <= max.y
                    && anchor.z >= 0 && anchor.z <= max.z)) {
                return DataResult.error(() -> "A landing leg mount must be within the part bounds");
            }
        }
        for (PartSolarPanel panel : solarPanels) {
            Vec3 root = panel.root();
            if (!(root.x >= 0 && root.x <= max.x && root.y >= 0 && root.y <= max.y && root.z >= 0 && root.z <= max.z)) {
                return DataResult.error(() -> "A solar panel root must be within the part bounds");
            }
        }

        var rating = EnginePerformance.combine(engines.stream().map(PartEngine::performance).toList());
        double power = engines.stream().mapToDouble(PartEngine::electricPower).sum();
        double mass = properties.mass();
        double factor = mass / 12;
        double xx = factor * (max.y * max.y + max.z * max.z);
        double yy = factor * (max.x * max.x + max.z * max.z);
        double zz = factor * (max.x * max.x + max.y * max.y);
        if (!PartSummary.finite(rating.thrust(), rating.vacuumSpecificImpulse(), rating.seaLevelSpecificImpulse(), power, xx, yy, zz)) {
            return DataResult.error(() -> "The part template's combined properties exceed the supported range");
        }

        var partProperties = new BlockPartProperties(mass, properties.fuelCapacity(), rating.thrust(),
                rating.vacuumSpecificImpulse(), rating.seaLevelSpecificImpulse(), BlockPartProperties.DEFAULT_DRAG_COEFFICIENT,
                properties.heatResistance(), properties.electricCapacity(), power, properties.impactResistance(),
                properties.wheelTorque(), 0, properties.generatorPower(), properties.wheelPower());
        var inertia = new Part.InertiaTensor(xx, yy, zz, 0, 0, 0);
        return DataResult.success(new Part(size, partProperties, max.scale(0.5), inertia,
                types(), connectors, engines, displayModel, Optional.of(name), List.of(), rcs, landingLegs, solarPanels));
    }

    private Set<PartType> types() {
        var types = EnumSet.noneOf(PartType.class);
        if (!engines.isEmpty()) {
            types.add(PartType.ENGINE);
        }
        if (!landingLegs.isEmpty()) {
            types.add(PartType.LANDING_LEG);
        }
        if (properties.fuelCapacity().values().stream().anyMatch(capacity -> capacity > 0)) {
            types.add(PartType.FUEL_TANK);
        }
        if (connectors.stream().anyMatch(connector -> connector.kind().separable())) {
            types.add(PartType.SEPARATOR);
        }
        return types.isEmpty() ? Set.of(PartType.STRUCTURAL) : types;
    }

    private static boolean onFace(AABB face, Direction normal, Vec3 max) {
        var axis = normal.getAxis();
        double plane = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? max.get(axis) : 0;
        return face.min(axis) == plane && face.max(axis) == plane
                && face.minX >= 0 && face.minY >= 0 && face.minZ >= 0
                && face.maxX <= max.x && face.maxY <= max.y && face.maxZ <= max.z;
    }
}
