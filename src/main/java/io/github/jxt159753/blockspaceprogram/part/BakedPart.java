package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.logging.LogUtils;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** Snapshot of a module in local block coordinates, with its origin at the minimum occupied corner. */
public record BakedPart(
        Geometry geometry,
        BlockPartProperties properties,
        Vec3 centerOfMass,
        InertiaTensor inertia,
        Set<PartType> types,
        float scale,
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
    public static final int MAX_BLOCKS = MAX_SIDE * MAX_SIDE * MAX_SIDE;
    public static final int MAX_EXTENT = Math.max(MAX_SIDE, ProceduralTank.MAX_LENGTH / 4);
    private static final int MAX_RCS_OUTLETS = MAX_BLOCKS * RcsQuadBlock.NOZZLE_COUNT;
    static final List<Float> SCALES = List.of(1.0F, 0.5F, 0.25F);
    private static final Codec<Float> SCALE_CODEC = Codec.floatRange(Float.MIN_VALUE, 1.0F)
            .xmap(BakedPart::migrateScale, scale -> scale);

    private static final Codec<BakedPart> BLOCK_PART_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Geometry.CODEC.fieldOf("blocks").forGetter(BakedPart::geometry),
            BlockPartProperties.CODEC.fieldOf("properties").forGetter(BakedPart::properties),
            Vec3.CODEC.fieldOf("center_of_mass").forGetter(BakedPart::centerOfMass),
            InertiaTensor.CODEC.fieldOf("inertia").forGetter(BakedPart::inertia),
            PartType.CODEC.listOf().xmap(Set::copyOf, types -> types.stream().sorted().toList())
                    .fieldOf("types").forGetter(BakedPart::types),
            SCALE_CODEC.optionalFieldOf("scale", 1.0F).forGetter(BakedPart::scale),
            PartConnector.CODEC.listOf(0, MAX_BLOCKS).optionalFieldOf("connectors", List.of()).forGetter(BakedPart::connectors),
            PartEngine.CODEC.listOf(0, MAX_BLOCKS).optionalFieldOf("engines").forGetter(part -> Optional.of(part.engines())),
            ResourceLocation.CODEC.optionalFieldOf("display_model").forGetter(BakedPart::displayModel),
            ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(BakedPart::name),
            PartParachute.CODEC.listOf(0, MAX_BLOCKS).optionalFieldOf("parachutes", List.of()).forGetter(BakedPart::parachutes),
            PartRcsThruster.CODEC.listOf(0, MAX_RCS_OUTLETS).optionalFieldOf("rcs", List.of()).forGetter(BakedPart::rcs),
            PartLandingLeg.CODEC.listOf(0, MAX_BLOCKS).optionalFieldOf("landing_legs", List.of()).forGetter(BakedPart::landingLegs),
            PartSolarPanel.CODEC.listOf(0, MAX_BLOCKS).optionalFieldOf("solar_panels", List.of()).forGetter(BakedPart::solarPanels)
    ).apply(instance, BakedPart::fromSaved));
    private static final Codec<BakedPart> TANK_PART_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ProceduralTank.CODEC.fieldOf("procedural_tank").forGetter(part -> part.proceduralTank().orElseThrow()),
            BlockPartProperties.CODEC.fieldOf("properties").forGetter(BakedPart::properties)
    ).apply(instance, BakedPart::tank));
    public static final Codec<BakedPart> CODEC = Codec.either(BLOCK_PART_CODEC, TANK_PART_CODEC)
            .xmap(Either::unwrap, part -> part.proceduralTank().isPresent() ? Either.right(part) : Either.left(part));

    private static final StreamCodec<ByteBuf, BlockPartProperties> PROPERTIES_STREAM =
            ByteBufCodecs.fromCodec(BlockPartProperties.CODEC);
    private static final StreamCodec<FriendlyByteBuf, List<PartConnector>> CONNECTOR_STREAM =
            PartConnector.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_BLOCKS));
    private static final StreamCodec<FriendlyByteBuf, List<PartEngine>> ENGINE_STREAM =
            PartEngine.streamCodec(false).apply(ByteBufCodecs.list(MAX_BLOCKS));
    private static final StreamCodec<FriendlyByteBuf, List<PartEngine>> ENGINE_WITH_AREA_STREAM =
            PartEngine.streamCodec(true).apply(ByteBufCodecs.list(MAX_BLOCKS));
    private static final StreamCodec<FriendlyByteBuf, List<PartParachute>> PARACHUTE_STREAM =
            PartParachute.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_BLOCKS));
    private static final StreamCodec<FriendlyByteBuf, List<PartRcsThruster>> RCS_STREAM =
            PartRcsThruster.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_RCS_OUTLETS));
    private static final StreamCodec<FriendlyByteBuf, List<PartLandingLeg>> LANDING_LEG_STREAM =
            PartLandingLeg.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_BLOCKS));
    private static final StreamCodec<FriendlyByteBuf, List<PartSolarPanel>> SOLAR_PANEL_STREAM =
            PartSolarPanel.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_BLOCKS));
    private static final StreamCodec<FriendlyByteBuf, List<PartLandingLeg>> LEGACY_LANDING_LEG_STREAM =
            ByteBufCodecs.<FriendlyByteBuf, PartLandingLeg>list(MAX_BLOCKS).apply(
                    StreamCodec.of((buffer, leg) -> {
                        throw new UnsupportedOperationException("Legacy legs are read only");
                    }, PartLandingLeg::readLegacy));
    // The block count fits in ten bits, leaving room for optional fields.
    private static final int TEMPLATE_FIELDS = 1 << 10;
    private static final int PARACHUTE_FIELDS = 1 << 11;
    private static final int RCS_FIELDS = 1 << 12;
    private static final int ENGINE_AREA_FIELDS = 1 << 13;
    private static final int LANDING_LEG_FIELDS = 1 << 14;
    private static final int LANDING_LEG_GEOMETRY_FIELDS = 1 << 15;
    private static final int PROCEDURAL_TANK_FIELDS = 1 << 16;
    private static final int SOLAR_PANEL_FIELDS = 1 << 17;
    private static final StreamCodec<ByteBuf, Optional<ResourceLocation>> DISPLAY_MODEL_STREAM =
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC);
    private static final StreamCodec<ByteBuf, ProceduralTank> PROCEDURAL_TANK_STREAM =
            ByteBufCodecs.fromCodec(ProceduralTank.CODEC);
    public static final StreamCodec<RegistryFriendlyByteBuf, BakedPart> STREAM_CODEC = StreamCodec.of((buffer, part) -> {
        if (part.proceduralTank().isPresent()) {
            buffer.writeVarInt(PROCEDURAL_TANK_FIELDS);
            PROCEDURAL_TANK_STREAM.encode(buffer, part.proceduralTank().orElseThrow());
            PROPERTIES_STREAM.encode(buffer, part.properties());
            return;
        }
        boolean hasTemplateFields = part.isTemplatePart();
        boolean hasParachutes = !part.parachutes().isEmpty();
        boolean hasRcs = !part.rcs().isEmpty();
        boolean hasExitAreas = part.engines().stream().anyMatch(engine -> engine.exitArea() != PartEngine.DEFAULT_EXIT_AREA);
        boolean hasLandingLegs = !part.landingLegs().isEmpty();
        boolean hasSolarPanels = !part.solarPanels().isEmpty();
        buffer.writeVarInt(part.blocks().size() | (hasTemplateFields ? TEMPLATE_FIELDS : 0)
                | (hasParachutes ? PARACHUTE_FIELDS : 0) | (hasRcs ? RCS_FIELDS : 0)
                | (hasExitAreas ? ENGINE_AREA_FIELDS : 0) | (hasLandingLegs ? LANDING_LEG_GEOMETRY_FIELDS : 0)
                | (hasSolarPanels ? SOLAR_PANEL_FIELDS : 0));
        for (StructureBlock block : part.blocks()) {
            BlockPos pos = block.pos();
            buffer.writeShort(pos.getX() | pos.getY() << 4 | pos.getZ() << 8);
            buffer.writeVarInt(Block.getId(block.state()));
        }
        PROPERTIES_STREAM.encode(buffer, part.properties());
        buffer.writeVec3(part.centerOfMass());
        InertiaTensor inertia = part.inertia();
        buffer.writeDouble(inertia.xx()).writeDouble(inertia.yy()).writeDouble(inertia.zz());
        buffer.writeDouble(inertia.xy()).writeDouble(inertia.xz()).writeDouble(inertia.yz());
        var types = EnumSet.noneOf(PartType.class);
        types.addAll(part.types());
        buffer.writeEnumSet(types, PartType.class);
        buffer.writeFloat(part.scale());
        CONNECTOR_STREAM.encode(buffer, part.connectors());
        (hasExitAreas ? ENGINE_WITH_AREA_STREAM : ENGINE_STREAM).encode(buffer, part.engines());
        if (hasTemplateFields) {
            DISPLAY_MODEL_STREAM.encode(buffer, part.displayModel());
            ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buffer, part.name());
        }
        if (hasParachutes) {
            PARACHUTE_STREAM.encode(buffer, part.parachutes());
        }
        if (hasRcs) {
            RCS_STREAM.encode(buffer, part.rcs());
        }
        if (hasLandingLegs) {
            LANDING_LEG_STREAM.encode(buffer, part.landingLegs());
        }
        if (hasSolarPanels) {
            SOLAR_PANEL_STREAM.encode(buffer, part.solarPanels());
        }
    }, buffer -> {
        int header = buffer.readVarInt();
        if (header == PROCEDURAL_TANK_FIELDS) {
            return tank(PROCEDURAL_TANK_STREAM.decode(buffer), PROPERTIES_STREAM.decode(buffer));
        }
        boolean hasTemplateFields = (header & TEMPLATE_FIELDS) != 0;
        boolean hasParachutes = (header & PARACHUTE_FIELDS) != 0;
        boolean hasRcs = (header & RCS_FIELDS) != 0;
        boolean hasExitAreas = (header & ENGINE_AREA_FIELDS) != 0;
        boolean hasLandingLegs = (header & LANDING_LEG_GEOMETRY_FIELDS) != 0;
        boolean hasLegacyLegs = (header & LANDING_LEG_FIELDS) != 0;
        int size = header & ~(TEMPLATE_FIELDS | PARACHUTE_FIELDS | RCS_FIELDS | ENGINE_AREA_FIELDS
                | LANDING_LEG_FIELDS | LANDING_LEG_GEOMETRY_FIELDS | SOLAR_PANEL_FIELDS);
        if (size < 1 || size > MAX_BLOCKS) {
            throw new DecoderException("Invalid baked geometry size: " + size);
        }
        List<StructureBlock> blocks = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            int pos = buffer.readUnsignedShort();
            blocks.add(new StructureBlock(new BlockPos(pos & 15, pos >> 4 & 15, pos >> 8 & 15),
                    Block.stateById(buffer.readVarInt())));
        }
        return new BakedPart(new Geometry(blocks), PROPERTIES_STREAM.decode(buffer), buffer.readVec3(),
                new InertiaTensor(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                        buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                buffer.readEnumSet(PartType.class), buffer.readFloat(), CONNECTOR_STREAM.decode(buffer),
                (hasExitAreas ? ENGINE_WITH_AREA_STREAM : ENGINE_STREAM).decode(buffer),
                hasTemplateFields ? DISPLAY_MODEL_STREAM.decode(buffer) : Optional.empty(),
                hasTemplateFields ? ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer) : Optional.empty(),
                hasParachutes ? PARACHUTE_STREAM.decode(buffer) : List.of(),
                hasRcs ? RCS_STREAM.decode(buffer) : List.of(),
                hasLandingLegs ? LANDING_LEG_STREAM.decode(buffer)
                        : hasLegacyLegs ? LEGACY_LANDING_LEG_STREAM.decode(buffer) : List.of(),
                (header & SOLAR_PANEL_FIELDS) != 0 ? SOLAR_PANEL_STREAM.decode(buffer) : List.of());
    });

    public BakedPart {
        if (!SCALES.contains(scale)) {
            throw new IllegalArgumentException("Part scale must be 1, 1/2 or 1/4");
        }
        types = Set.copyOf(types);
        // Derive block connector sizes for older items and whenever an item changes scale.
        connectors = proceduralTank.isPresent() ? proceduralTank.get().connectors()
                : connectors.stream().map(connector -> connector.atScale(scale)).toList();
        engines = List.copyOf(engines);
        parachutes = List.copyOf(parachutes);
        rcs = List.copyOf(rcs);
        landingLegs = List.copyOf(landingLegs);
        solarPanels = List.copyOf(solarPanels);
    }

    static BakedPart tank(ProceduralTank tank, BlockPartProperties properties) {
        // Flight computes the tank's mass distribution from the collision cells at its installed pose.
        return new BakedPart(Geometry.EMPTY, properties, tank.centerOfVolume(),
                new InertiaTensor(0, 0, 0, 0, 0, 0), Set.of(PartType.FUEL_TANK), 1, List.of(), List.of(),
                Optional.empty(), Optional.of(tank.name()), List.of(), List.of(), List.of(), List.of(), Optional.of(tank));
    }

    private static BakedPart fromSaved(Geometry geometry, BlockPartProperties properties, Vec3 center,
            InertiaTensor inertia, Set<PartType> types, float scale, List<PartConnector> connectors,
            Optional<List<PartEngine>> engines, Optional<ResourceLocation> displayModel, Optional<Component> name,
            List<PartParachute> parachutes, List<PartRcsThruster> rcs, List<PartLandingLeg> landingLegs,
            List<PartSolarPanel> solarPanels) {
        return new BakedPart(geometry, properties, center, inertia, types, scale, connectors,
                engines.orElseGet(() -> legacyEngines(geometry, properties, types)),
                displayModel, name, parachutes, rcs, landingLegs, solarPanels);
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name, List<PartParachute> parachutes,
            List<PartRcsThruster> rcs, List<PartLandingLeg> landingLegs, List<PartSolarPanel> solarPanels) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, engines, displayModel, name,
                parachutes, rcs, landingLegs, solarPanels, Optional.empty());
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name, List<PartParachute> parachutes,
            List<PartRcsThruster> rcs, List<PartLandingLeg> landingLegs) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, engines, displayModel, name,
                parachutes, rcs, landingLegs, List.of());
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name, List<PartParachute> parachutes,
            List<PartRcsThruster> rcs) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, engines, displayModel, name,
                parachutes, rcs, List.of());
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name, List<PartParachute> parachutes) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, engines, displayModel, name,
                parachutes, List.of());
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors, List<PartEngine> engines,
            Optional<ResourceLocation> displayModel, Optional<Component> name) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, engines, displayModel, name, List.of());
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors, List<PartEngine> engines) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, engines, Optional.empty(), Optional.empty());
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale, List<PartConnector> connectors) {
        this(geometry, properties, centerOfMass, inertia, types, scale, connectors, legacyEngines(geometry, properties, types));
    }

    private static List<PartEngine> legacyEngines(Geometry geometry, BlockPartProperties properties, Set<PartType> types) {
        return types.contains(PartType.ENGINE)
                ? PartEngine.legacy(geometry.blocks(), new EnginePerformance(properties.thrust(), properties.vacuumSpecificImpulse(),
                        properties.seaLevelSpecificImpulse()), properties.electricPower(), geometry.size())
                : List.of();
    }

    public BakedPart(Geometry geometry, BlockPartProperties properties, Vec3 centerOfMass, InertiaTensor inertia,
            Set<PartType> types, float scale) {
        this(geometry, properties, centerOfMass, inertia, types, scale, List.of());
    }

    public List<StructureBlock> blocks() {
        return geometry.blocks();
    }

    public List<Component> fuelTooltips() {
        return properties.fuelCapacity().entrySet().stream().sorted(Map.Entry.comparingByKey()).<Component>map(fuel -> {
            Component name = Component.translatableWithFallback(fuel.getKey().toLanguageKey("fuel"), fuel.getKey().toString());
            return Component.translatable("item.blockspaceprogram.baked_part.fuel", name, fuel.getValue());
        }).toList();
    }

    boolean isTemplatePart() {
        return name.isPresent() || displayModel.isPresent();
    }

    public BakedPart withScale(float newScale) {
        if (proceduralTank.isPresent()) {
            return this;
        }
        return new BakedPart(geometry, properties, centerOfMass, inertia, types, newScale, connectors, engines,
                displayModel, name, parachutes, rcs, landingLegs, solarPanels);
    }

    private static float migrateScale(float scale) {
        if (scale == 1.0F) {
            return 1.0F;
        }
        return scale >= 0.5F ? 0.5F : 0.25F;
    }

    public float nextScale() {
        if (proceduralTank.isPresent()) {
            return scale;
        }
        int current = SCALES.indexOf(scale);
        for (int offset = 1; offset < SCALES.size(); offset++) {
            float candidate = SCALES.get((current + offset) % SCALES.size());
            if (connectors.stream().allMatch(connector -> connector.allowsScale(candidate))) {
                return candidate;
            }
        }
        return scale;
    }

    /** Converts a point in the baked model, such as a connector, to scaled local coordinates. */
    public Vec3 modelToLocal(Vec3 point) {
        return point.scale(scale);
    }

    /** The simplified collider, in the same scaled local frame as model points and connectors. */
    public AABB localBounds() {
        return new AABB(Vec3.ZERO, modelToLocal(modelSize()));
    }

    public Vec3 modelSize() {
        return proceduralTank.map(ProceduralTank::modelSize).orElse(geometry.size());
    }

    public static Optional<BakedPart> bake(Map<BlockPos, BlockState> structure) {
        return bake(structure, PartRcsThruster::lookup);
    }

    static Optional<BakedPart> bake(Map<BlockPos, BlockState> structure, Function<BlockState, PartRcsThruster.Performance> rcsProfiles) {
        BlockPos origin = new BlockPos(
                structure.keySet().stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                structure.keySet().stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                structure.keySet().stream().mapToInt(BlockPos::getZ).min().orElseThrow());
        Geometry geometry = new Geometry(structure.entrySet().stream()
                .map(entry -> new StructureBlock(entry.getKey().subtract(origin), entry.getValue()))
                .toList());
        List<StructureBlock> blocks = geometry.blocks();
        List<PartConnector> connectors = PartConnector.scan(structure, origin);
        List<Float> scales = SCALES;
        for (PartConnector connector : connectors) {
            scales = scales.stream().filter(connector::allowsScale).toList();
            if (scales.isEmpty()) {
                BlockPos marker = BlockPos.containing(connector.center().relative(connector.normal(), -0.5));
                throw new PartConnector.InvalidConnector(origin.offset(marker), "size");
            }
        }
        float scale = scales.getFirst();
        return PartSummary.calculate(blocks, rcsProfiles).map(summary ->
                new BakedPart(geometry, summary.properties(), summary.centerOfMass(), summary.inertia(), summary.types(),
                        scale, connectors, summary.engines(), Optional.empty(), Optional.empty(),
                        summary.parachutes(), summary.rcs(), summary.landingLegs(), summary.solarPanels()));
    }

    public record StructureBlock(BlockPos pos, BlockState state) {
        private static final Codec<BlockPos> LOCAL_POS_CODEC = BlockPos.CODEC.validate(pos ->
                pos.getX() >= 0 && pos.getX() < MAX_SIDE && pos.getY() >= 0 && pos.getY() < MAX_SIDE
                        && pos.getZ() >= 0 && pos.getZ() < MAX_SIDE
                        ? DataResult.success(pos) : DataResult.error(() -> "Block is outside the part's local bounds: " + pos));
        private static final Codec<StructureBlock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                LOCAL_POS_CODEC.fieldOf("pos").forGetter(StructureBlock::pos),
                BlockState.CODEC.fieldOf("state").forGetter(StructureBlock::state)
        ).apply(instance, StructureBlock::new));

        public StructureBlock {
            pos = pos.immutable();
        }
    }

    /** The unscaled model is shared by all instances of the same structure. */
    public static final class Geometry {
        private static final Geometry EMPTY = new Geometry(List.of());
        private static final Codec<List<StructureBlock>> BLOCKS_CODEC = StructureBlock.CODEC.listOf(1, MAX_BLOCKS)
                .validate(blocks -> blocks.stream().map(StructureBlock::pos).distinct().count() == blocks.size()
                        ? DataResult.success(blocks) : DataResult.error(() -> "Duplicate block positions in part"));
        private static final Codec<Geometry> CODEC = Codec.of(
                BLOCKS_CODEC.comap(Geometry::blocks), Decoder.ofTerminal(Geometry::decode));

        private final List<StructureBlock> blocks;
        private final Vec3 size;
        private final int hash;

        private static <T> DataResult<Geometry> decode(DynamicOps<T> ops, T input) {
            var blocks = BLOCKS_CODEC.parse(ops, input);
            if (blocks.isSuccess()) {
                return blocks.map(Geometry::new);
            }
            // A partial block list can't use the saved mass and outlets of the complete part.
            var error = blocks.error().orElseThrow();
            LOGGER.warn("Discarding baked part with invalid geometry: {}", error.message());
            return DataResult.error(error.messageSupplier(), error.lifecycle());
        }

        private Geometry(List<StructureBlock> blocks) {
            this.blocks = blocks.stream().sorted(Comparator.comparing(StructureBlock::pos)).toList();
            int width = 0;
            int height = 0;
            int depth = 0;
            for (StructureBlock block : this.blocks) {
                width = Math.max(width, block.pos().getX() + 1);
                height = Math.max(height, block.pos().getY() + 1);
                depth = Math.max(depth, block.pos().getZ() + 1);
            }
            this.size = new Vec3(width, height, depth);
            this.hash = this.blocks.hashCode();
        }

        static Geometry filledBox(BlockPos size) {
            var blocks = new ArrayList<StructureBlock>(size.getX() * size.getY() * size.getZ());
            BlockState state = Blocks.IRON_BLOCK.defaultBlockState();
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.ZERO, size.offset(-1, -1, -1))) {
                blocks.add(new StructureBlock(pos, state));
            }
            return new Geometry(blocks);
        }

        public List<StructureBlock> blocks() {
            return blocks;
        }

        public Vec3 size() {
            return size;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof Geometry geometry && hash == geometry.hash && blocks.equals(geometry.blocks);
        }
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
