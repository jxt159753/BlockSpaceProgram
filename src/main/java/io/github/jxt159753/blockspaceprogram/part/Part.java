package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** A template part's saved properties and dimensions, with its origin at the minimum corner. */
public record Part(
        BlockPos size,
        BlockPartProperties properties,
        Vec3 centerOfMass,
        InertiaTensor inertia,
        Set<PartType> types,
        List<PartConnector> connectors,
        List<PartEngine> engines,
        Optional<ResourceLocation> displayModel,
        Optional<Component> name,
        List<PartParachute> parachutes,
        List<PartRcsThruster> rcs,
        List<PartLandingLeg> landingLegs,
        List<PartSolarPanel> solarPanels,
        Optional<ProceduralTank> proceduralTank) {

    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int MAX_SIDE = 9;
    static final int MAX_FEATURES = MAX_SIDE * MAX_SIDE * MAX_SIDE;
    public static final int MAX_EXTENT = Math.max(MAX_SIDE, ProceduralTank.MAX_LENGTH / 4);
    private static final Codec<BlockPos> SIZE_CODEC = BlockPos.CODEC.validate(size -> validSize(size)
            ? DataResult.success(size) : DataResult.error(() -> "Part dimensions must be in [1, " + MAX_SIDE + "]: " + size));

    private static final Codec<Part> TEMPLATE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            SIZE_CODEC.fieldOf("size").forGetter(Part::size),
            BlockPartProperties.CODEC.fieldOf("properties").forGetter(Part::properties),
            Vec3.CODEC.fieldOf("center_of_mass").forGetter(Part::centerOfMass),
            InertiaTensor.CODEC.fieldOf("inertia").forGetter(Part::inertia),
            PartType.CODEC.listOf().xmap(Set::copyOf, types -> types.stream().sorted().toList())
                    .fieldOf("types").forGetter(Part::types),
            PartConnector.CODEC.listOf(0, MAX_FEATURES).optionalFieldOf("connectors", List.of()).forGetter(Part::connectors),
            PartEngine.CODEC.listOf(0, MAX_FEATURES).optionalFieldOf("engines", List.of()).forGetter(Part::engines),
            ResourceLocation.CODEC.optionalFieldOf("display_model").forGetter(Part::displayModel),
            ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(Part::name),
            PartParachute.CODEC.listOf(0, MAX_FEATURES).optionalFieldOf("parachutes", List.of()).forGetter(Part::parachutes),
            PartRcsThruster.CODEC.listOf(0, MAX_FEATURES).optionalFieldOf("rcs", List.of()).forGetter(Part::rcs),
            PartLandingLeg.CODEC.listOf(0, MAX_FEATURES).optionalFieldOf("landing_legs", List.of()).forGetter(Part::landingLegs),
            PartSolarPanel.CODEC.listOf(0, MAX_FEATURES).optionalFieldOf("solar_panels", List.of()).forGetter(Part::solarPanels)
    ).apply(instance, Part::new));
    private static final Codec<Part> TANK_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ProceduralTank.CODEC.fieldOf("procedural_tank").forGetter(part -> part.proceduralTank().orElseThrow()),
            BlockPartProperties.CODEC.fieldOf("properties").forGetter(Part::properties)
    ).apply(instance, Part::tank));
    private static final Codec<Part> STORAGE = Codec.either(TEMPLATE_CODEC, TANK_CODEC)
            .xmap(Either::unwrap, part -> part.proceduralTank().isPresent() ? Either.right(part) : Either.left(part));
    public static final Codec<Part> CODEC = Codec.of(STORAGE, Decoder.ofTerminal(Part::decode));

    private static <T> DataResult<Part> decode(DynamicOps<T> ops, T input) {
        if (ops.get(input, "blocks").isSuccess() || ops.get(input, "scale").isSuccess()) {
            LOGGER.warn("Discarding legacy part data with block geometry or scale");
            return DataResult.error(() -> "Legacy part data is unsupported");
        }
        return STORAGE.parse(ops, input);
    }

    private static final StreamCodec<ByteBuf, BlockPartProperties> PROPERTIES_STREAM =
            ByteBufCodecs.fromCodec(BlockPartProperties.CODEC);
    private static final StreamCodec<ByteBuf, ProceduralTank> PROCEDURAL_TANK_STREAM =
            ByteBufCodecs.fromCodec(ProceduralTank.CODEC);
    private static final StreamCodec<FriendlyByteBuf, List<PartConnector>> CONNECTOR_STREAM =
            PartConnector.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FEATURES));
    private static final StreamCodec<FriendlyByteBuf, List<PartEngine>> ENGINE_STREAM =
            PartEngine.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FEATURES));
    private static final StreamCodec<ByteBuf, Optional<ResourceLocation>> DISPLAY_MODEL_STREAM =
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC);
    private static final StreamCodec<FriendlyByteBuf, List<PartParachute>> PARACHUTE_STREAM =
            PartParachute.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FEATURES));
    private static final StreamCodec<FriendlyByteBuf, List<PartRcsThruster>> RCS_STREAM =
            PartRcsThruster.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FEATURES));
    private static final StreamCodec<FriendlyByteBuf, List<PartLandingLeg>> LANDING_LEG_STREAM =
            PartLandingLeg.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FEATURES));
    private static final StreamCodec<FriendlyByteBuf, List<PartSolarPanel>> SOLAR_PANEL_STREAM =
            PartSolarPanel.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FEATURES));

    public static final StreamCodec<RegistryFriendlyByteBuf, Part> STREAM_CODEC = StreamCodec.of((buffer, part) -> {
        buffer.writeBoolean(part.proceduralTank().isPresent());
        if (part.proceduralTank().isPresent()) {
            PROCEDURAL_TANK_STREAM.encode(buffer, part.proceduralTank().orElseThrow());
            PROPERTIES_STREAM.encode(buffer, part.properties());
            return;
        }
        buffer.writeByte(part.size().getX()).writeByte(part.size().getY()).writeByte(part.size().getZ());
        PROPERTIES_STREAM.encode(buffer, part.properties());
        buffer.writeVec3(part.centerOfMass());
        InertiaTensor inertia = part.inertia();
        buffer.writeDouble(inertia.xx()).writeDouble(inertia.yy()).writeDouble(inertia.zz());
        buffer.writeDouble(inertia.xy()).writeDouble(inertia.xz()).writeDouble(inertia.yz());
        var types = EnumSet.noneOf(PartType.class);
        types.addAll(part.types());
        buffer.writeEnumSet(types, PartType.class);
        CONNECTOR_STREAM.encode(buffer, part.connectors());
        ENGINE_STREAM.encode(buffer, part.engines());
        DISPLAY_MODEL_STREAM.encode(buffer, part.displayModel());
        ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buffer, part.name());
        PARACHUTE_STREAM.encode(buffer, part.parachutes());
        RCS_STREAM.encode(buffer, part.rcs());
        LANDING_LEG_STREAM.encode(buffer, part.landingLegs());
        SOLAR_PANEL_STREAM.encode(buffer, part.solarPanels());
    }, buffer -> {
        if (buffer.readBoolean()) {
            return tank(PROCEDURAL_TANK_STREAM.decode(buffer), PROPERTIES_STREAM.decode(buffer));
        }
        var size = new BlockPos(buffer.readUnsignedByte(), buffer.readUnsignedByte(), buffer.readUnsignedByte());
        if (!validSize(size)) {
            throw new DecoderException("Invalid part dimensions: " + size);
        }
        return new Part(size, PROPERTIES_STREAM.decode(buffer), buffer.readVec3(),
                new InertiaTensor(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                        buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                buffer.readEnumSet(PartType.class), CONNECTOR_STREAM.decode(buffer), ENGINE_STREAM.decode(buffer),
                DISPLAY_MODEL_STREAM.decode(buffer), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer),
                PARACHUTE_STREAM.decode(buffer), RCS_STREAM.decode(buffer), LANDING_LEG_STREAM.decode(buffer),
                SOLAR_PANEL_STREAM.decode(buffer));
    });

    public Part {
        size = size.immutable();
        if (proceduralTank.isEmpty() && !validSize(size)) {
            throw new IllegalArgumentException("Invalid part dimensions: " + size);
        }
        types = Set.copyOf(types);
        connectors = proceduralTank.isPresent() ? proceduralTank.get().connectors() : List.copyOf(connectors);
        engines = List.copyOf(engines);
        parachutes = List.copyOf(parachutes);
        rcs = List.copyOf(rcs);
        landingLegs = List.copyOf(landingLegs);
        solarPanels = List.copyOf(solarPanels);
    }

    public Part(BlockPos size, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name, List<PartParachute> parachutes,
            List<PartRcsThruster> rcs, List<PartLandingLeg> landingLegs, List<PartSolarPanel> solarPanels) {
        this(size, properties, centerOfMass, inertia, types, connectors, engines, displayModel, name,
                parachutes, rcs, landingLegs, solarPanels, Optional.empty());
    }

    public Part(BlockPos size, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name, List<PartParachute> parachutes,
            List<PartRcsThruster> rcs, List<PartLandingLeg> landingLegs) {
        this(size, properties, centerOfMass, inertia, types, connectors, engines, displayModel, name,
                parachutes, rcs, landingLegs, List.of());
    }

    static Part tank(ProceduralTank tank, BlockPartProperties properties) {
        // Flight computes the tank's mass distribution from the collision cells at its installed pose.
        return new Part(BlockPos.ZERO, properties, tank.centerOfVolume(),
                new InertiaTensor(0, 0, 0, 0, 0, 0), Set.of(PartType.FUEL_TANK), List.of(), List.of(),
                Optional.empty(), Optional.of(tank.name()), List.of(), List.of(), List.of(), List.of(), Optional.of(tank));
    }

    static boolean validSize(BlockPos size) {
        return validSide(size.getX()) && validSide(size.getY()) && validSide(size.getZ());
    }

    private static boolean validSide(int side) {
        return side >= 1 && side <= MAX_SIDE;
    }

    public List<Component> fuelTooltips() {
        return properties.fuelCapacity().entrySet().stream().sorted(Map.Entry.comparingByKey()).<Component>map(fuel -> {
            Component name = Component.translatableWithFallback(fuel.getKey().toLanguageKey("fuel"), fuel.getKey().toString());
            return Component.translatable("item.blockspaceprogram.part.fuel", name, fuel.getValue());
        }).toList();
    }

    public AABB localBounds() {
        return new AABB(Vec3.ZERO, modelSize());
    }

    public Vec3 modelSize() {
        return proceduralTank.map(ProceduralTank::modelSize).orElseGet(() -> Vec3.atLowerCornerOf(size));
    }

    /** Symmetric inertia tensor about the center of mass, in kg·block². */
    public record InertiaTensor(double xx, double yy, double zz, double xy, double xz, double yz) {
        static final Codec<InertiaTensor> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.fieldOf("xx").forGetter(InertiaTensor::xx),
                Codec.DOUBLE.fieldOf("yy").forGetter(InertiaTensor::yy),
                Codec.DOUBLE.fieldOf("zz").forGetter(InertiaTensor::zz),
                Codec.DOUBLE.fieldOf("xy").forGetter(InertiaTensor::xy),
                Codec.DOUBLE.fieldOf("xz").forGetter(InertiaTensor::xz),
                Codec.DOUBLE.fieldOf("yz").forGetter(InertiaTensor::yz)
        ).apply(instance, InertiaTensor::new));
    }
}
