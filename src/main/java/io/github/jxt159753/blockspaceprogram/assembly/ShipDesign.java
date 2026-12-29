package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.PartBox;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartGridFin;
import io.github.jxt159753.blockspaceprogram.part.PartLandingLeg;
import io.github.jxt159753.blockspaceprogram.part.PartSolarPanel;
import io.github.jxt159753.blockspaceprogram.part.PartParachute;
import io.github.jxt159753.blockspaceprogram.part.PartRcsThruster;
import io.github.jxt159753.blockspaceprogram.part.PartSummary;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.jetbrains.annotations.Nullable;

/** A ship layout, including blueprints and detached flight segments. */
public record ShipDesign(List<Node> nodes, List<Link> links, int stageCount, @Nullable SourceNodes sourceNodes) {
    // Keep the original blueprint part limit. Hull nodes have their own limit.
    public static final int MAX_PARTS = 36;
    public static final int MAX_HULL_NODES = 27;
    public static final int BENCHMARK_MAX_PARTS = 50;
    public static final int MAX_STAGES = MAX_PARTS * 2;
    static final int MAX_LINKS = MAX_PARTS * (MAX_PARTS - 1) / 2;
    static final int MAX_ASSEMBLY_NODES = MAX_PARTS + MAX_HULL_NODES;
    static final int MAX_ASSEMBLY_NODE_LINKS = MAX_ASSEMBLY_NODES * (MAX_ASSEMBLY_NODES - 1) / 2;
    public static final int MAX_MERGED_PARTS = 288;
    static final int MAX_MERGED_HULL_NODES = 108;
    static final int MAX_MERGED_STAGES = 576;
    static final int MAX_MERGED_NODES = MAX_MERGED_PARTS + MAX_MERGED_HULL_NODES;
    static final int MAX_NODE_WORDS = Math.ceilDiv(MAX_MERGED_NODES, Long.SIZE);
    private static final int MAX_MERGED_PART_LINKS = MAX_MERGED_PARTS * (MAX_MERGED_PARTS - 1) / 2;
    private static final int MAX_MERGED_NODE_LINKS = MAX_MERGED_NODES * (MAX_MERGED_NODES - 1) / 2;
    public static final int MAX_FLIGHT_LAYOUT_BYTES = 3 * 1024 * 1024;
    static final Codec<Integer> STAGE = Codec.intRange(-1, MAX_STAGES - 1);
    public static final ShipDesign EMPTY = new ShipDesign(List.of(), List.of(), 1);

    static final class StageCodecs {
        static final Codec<Integer> FLIGHT = Codec.intRange(-1, MAX_MERGED_STAGES - 1);
    }

    private static final Codec<ShipDesign> FLIGHT_STORAGE = RecordCodecBuilder.<ShipDesign>create(instance -> instance.group(
            Node.CODEC.listOf(1, MAX_MERGED_NODES).fieldOf("nodes").forGetter(ShipDesign::nodes),
            Link.FLIGHT_CODEC.listOf(0, MAX_MERGED_NODE_LINKS).fieldOf("links").forGetter(ShipDesign::links),
            Codec.intRange(1, MAX_MERGED_STAGES).fieldOf("stages").forGetter(ShipDesign::stageCount)
    ).apply(instance, ShipDesign::new)).flatXmap(ShipDesign::decodeLayout, ShipDesign::validateLayout);

    public static final Codec<ShipDesign> FLIGHT_CODEC =
            Codec.of(FLIGHT_STORAGE, Decoder.ofTerminal(ShipDesign::decodeCompleteLayout));

    private static <T> DataResult<ShipDesign> decodeCompleteLayout(DynamicOps<T> ops, T input) {
        var decoded = FLIGHT_STORAGE.parse(ops, input);
        // The remaining nodes in a partial list would invalidate saved link and flight-state indices.
        return decoded.isSuccess() ? decoded : DataResult.error(decoded.error().orElseThrow().messageSupplier());
    }

    public static final Codec<ShipDesign> CODEC = FLIGHT_CODEC.validate(design ->
            design.withinAssemblyLimits() && design.hasBlueprintOrigin() ? DataResult.success(design)
                    : DataResult.error(() -> "Invalid ship blueprint"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ShipDesign> STREAM_CODEC = streamCodec(MAX_PARTS, MAX_LINKS, MAX_STAGES);
    public static final StreamCodec<RegistryFriendlyByteBuf, ShipDesign> BENCHMARK_STREAM_CODEC =
            streamCodec(BENCHMARK_MAX_PARTS, BENCHMARK_MAX_PARTS - 1, MAX_STAGES);
    private static final int HULL_STREAM_MARKER = -1;
    // NBT charges heap overhead as well as wire bytes. Even one END byte can represent an empty compound in a list.
    private static final long LAYOUT_NBT_QUOTA = 64L * MAX_FLIGHT_LAYOUT_BYTES;
    public static final StreamCodec<RegistryFriendlyByteBuf, ShipDesign> BLUEPRINT_STREAM_CODEC = layoutStreamCodec(
            STREAM_CODEC, ByteBufCodecs.fromCodecWithRegistries(CODEC, () -> NbtAccounter.create(LAYOUT_NBT_QUOTA)));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShipDesign> FLIGHT_STREAM_CODEC = layoutStreamCodec(
            streamCodec(MAX_MERGED_PARTS, MAX_MERGED_PART_LINKS, MAX_MERGED_STAGES),
            ByteBufCodecs.fromCodecWithRegistries(FLIGHT_CODEC, () -> NbtAccounter.create(LAYOUT_NBT_QUOTA)));

    private static StreamCodec<RegistryFriendlyByteBuf, ShipDesign> layoutStreamCodec(
            StreamCodec<RegistryFriendlyByteBuf, ShipDesign> parts, StreamCodec<RegistryFriendlyByteBuf, ShipDesign> hull) {
        return StreamCodec.of((buffer, design) -> {
            if (design.hasHull() || design.nodes().stream().anyMatch(node -> node.recovery().enabled())) {
                buffer.writeVarInt(HULL_STREAM_MARKER);
                hull.encode(buffer, design);
            } else {
                parts.encode(buffer, design);
            }
        }, buffer -> {
            int start = buffer.readerIndex();
            if (buffer.readVarInt() == HULL_STREAM_MARKER) {
                return hull.decode(buffer);
            }
            buffer.readerIndex(start);
            return parts.decode(buffer);
        });
    }

    private static StreamCodec<RegistryFriendlyByteBuf, ShipDesign> streamCodec(int parts, int links, int stages) {
        StreamCodec<RegistryFriendlyByteBuf, ShipDesign> codec = StreamCodec.composite(
                Node.STREAM_CODEC.apply(ByteBufCodecs.list(parts)), ShipDesign::nodes,
                Link.STREAM_CODEC.apply(ByteBufCodecs.list(links)), ShipDesign::links,
                ByteBufCodecs.VAR_INT, ShipDesign::stageCount, ShipDesign::new);
        return StreamCodec.of(codec::encode, buffer -> {
            var design = codec.decode(buffer);
            if (design.stageCount < 1 || design.stageCount > stages || design.links.stream().anyMatch(link ->
                    !design.hasNode(link.first().node()) || !design.hasNode(link.second().node()))) {
                throw new DecoderException("Ship layout stage count or link endpoints out of range");
            }
            return design;
        });
    }

    public ShipDesign {
        nodes = List.copyOf(nodes);
        links = List.copyOf(links);
    }

    public ShipDesign(List<Node> nodes, List<Link> links, int stageCount) {
        this(nodes, links, stageCount, null);
    }

    private static DataResult<ShipDesign> decodeLayout(ShipDesign saved) {
        ShipDesign layout = saved;
        if (saved.nodes.contains(Node.INVALID_SHELL)
                && saved.links.stream().allMatch(link -> saved.hasNode(link.first().node()) && saved.hasNode(link.second().node()))) {
            var retained = new ArrayList<Integer>();
            var nodes = new ArrayList<Node>();
            for (int i = 0; i < saved.nodes.size(); i++) {
                if (saved.nodes.get(i) != Node.INVALID_SHELL) {
                    retained.add(i);
                    nodes.add(saved.nodes.get(i));
                }
            }
            var links = remapLinks(saved.links, indices(saved.nodes.size(), retained), Set.of());
            layout = new ShipDesign(nodes, links, saved.stageCount,
                    new SourceNodes(saved.nodes.size(), List.copyOf(retained)));
        }
        return validateLayout(layout);
    }

    private static DataResult<ShipDesign> validateLayout(ShipDesign layout) {
        return layout.isValidLayout() ? DataResult.success(layout) : DataResult.error(() -> "Invalid ship layout");
    }

    /** Only present when decoding removed a corrupt shell. Saved flight state still uses the original order. */
    public record SourceNodes(int count, List<Integer> retained) {
        int[] indices() {
            return ShipDesign.indices(count, retained);
        }

        int index(int source) {
            return retained.indexOf(source);
        }

        BitSet remap(BitSet bits) {
            return ShipNodeBits.remap(bits, indices());
        }
    }

    int flightLayoutBytes(RegistryAccess registries) {
        // Each hull cell stores a long position and an int palette index.
        int capacity = (int) Math.min(MAX_FLIGHT_LAYOUT_BYTES, 1024L + 12L * hullBlockCount());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(capacity), registries, ConnectionType.NEOFORGE);
        try {
            FLIGHT_STREAM_CODEC.encode(buffer, this);
            return buffer.readableBytes();
        } finally {
            buffer.release();
        }
    }

    ShipDesign replaceHull(int index, Node replacement) {
        var changed = new ArrayList<>(nodes);
        changed.set(index, replacement);
        return RecoveryPlan.fit(new ShipDesign(changed, links, stageCount));
    }

    public double fullMass() {
        return nodes.stream()
                .mapToDouble(node -> node.dryMass() + StagePerformance.fuelCapacity(node))
                .sum();
    }

    public double dryMass() {
        return nodes.stream().mapToDouble(Node::dryMass).sum();
    }

    public double fuelCapacity() {
        return nodes.stream().mapToDouble(StagePerformance::fuelCapacity).sum();
    }

    public double fuelCapacity(BitSet damaged) {
        double capacity = 0;
        for (int node = damaged.nextClearBit(0); node < nodes.size(); node = damaged.nextClearBit(node + 1)) {
            capacity += StagePerformance.fuelCapacity(nodes.get(node));
        }
        return capacity;
    }

    public double electricCapacity() {
        return nodes.stream().mapToDouble(StagePerformance::electricCapacity).sum();
    }

    public double electricCapacity(BitSet damaged) {
        double capacity = 0;
        for (int node = damaged.nextClearBit(0); node < nodes.size(); node = damaged.nextClearBit(node + 1)) {
            capacity += StagePerformance.electricCapacity(nodes.get(node));
        }
        return capacity;
    }

    public boolean hasHull() {
        return nodes.stream().anyMatch(node -> node.hull() != null);
    }

    public int partCount() {
        return (int) nodes.stream().filter(node -> node.part() != null).count();
    }

    public int hullNodeCount() {
        return (int) nodes.stream().filter(node -> node.hull() != null).count();
    }

    public int hullBlockCount() {
        return nodes.stream().filter(node -> node.hull() != null).mapToInt(node -> node.hull().size()).sum();
    }

    public boolean hasWorkingProbeCore(BitSet damage) {
        return firstWorkingProbeCore(damage) >= 0;
    }

    int firstWorkingProbeCore(BitSet damage) {
        for (int index = damage.nextClearBit(0); index < nodes.size(); index = damage.nextClearBit(index + 1)) {
            if (nodes.get(index).probeCore() != null) {
                return index;
            }
        }
        return -1;
    }

    public record Node(@Nullable Part part, PartPose pose, int engineStage, int parachuteStage, @Nullable HullRegion hull,
                       @Nullable RevolvedShell shell, RecoveryPlan recovery) {
        private static final Node INVALID_SHELL = new Node(null, PartPose.ROOT, -1, -1, null, null);
        private static final Codec<Node> STORAGE = RecordCodecBuilder.<Node>create(instance -> instance.group(
                Part.CODEC.optionalFieldOf("part").forGetter(node -> Optional.ofNullable(node.part())),
                PartPose.CODEC.fieldOf("pose").forGetter(Node::pose),
                StageCodecs.FLIGHT.optionalFieldOf("engine_stage", -1).forGetter(Node::engineStage),
                StageCodecs.FLIGHT.optionalFieldOf("parachute_stage", -1).forGetter(Node::parachuteStage),
                HullRegion.CODEC.optionalFieldOf("hull").forGetter(node -> Optional.ofNullable(node.hull())),
                RevolvedShell.CODEC.optionalFieldOf("shell").forGetter(node -> Optional.ofNullable(node.shell())),
                RecoveryPlan.CODEC.optionalFieldOf("recovery", RecoveryPlan.NONE).forGetter(Node::recovery)
        ).apply(instance, (part, pose, engine, parachute, hull, shell, recovery) ->
                new Node(part.orElse(null), pose, engine, parachute, hull.orElse(null), shell.orElse(null), recovery)))
                .validate(node -> node.hasGeometry() ? DataResult.success(node)
                        : DataResult.error(() -> "A ship node needs one geometry type"));
        static final Codec<Node> CODEC = new Codec<>() {
            @Override
            public <T> DataResult<Pair<Node, T>> decode(DynamicOps<T> ops, T input) {
                var decoded = STORAGE.decode(ops, input);
                if (decoded.error().isPresent() && ops.get(input, "shell").result().isPresent()
                        && ops.get(input, "part").result().isEmpty() && ops.get(input, "hull").result().isEmpty()) {
                    LogUtils.getLogger().warn("Discarding invalid ship shell: {}", decoded.error().orElseThrow().message());
                    return DataResult.success(Pair.of(INVALID_SHELL, ops.empty()));
                }
                return decoded;
            }

            @Override
            public <T> DataResult<T> encode(Node node, DynamicOps<T> ops, T prefix) {
                return STORAGE.encode(node, ops, prefix);
            }
        };
        private static final StreamCodec<RegistryFriendlyByteBuf, Node> STREAM_CODEC = StreamCodec.of((buffer, node) -> {
            Part.STREAM_CODEC.encode(buffer, node.part());
            PartPose.STREAM_CODEC.encode(buffer, node.pose());
            buffer.writeVarInt(node.engineStage());
            if (!node.part().parachutes().isEmpty()) {
                buffer.writeVarInt(node.parachuteStage());
            }
        }, buffer -> {
            var part = Part.STREAM_CODEC.decode(buffer);
            var pose = PartPose.STREAM_CODEC.decode(buffer);
            int engine = buffer.readVarInt();
            int parachute = part.parachutes().isEmpty() ? -1 : buffer.readVarInt();
            return new Node(part, pose, engine, parachute);
        });

        public Node(Part part, PartPose pose, int engineStage) {
            this(part, pose, engineStage, -1);
        }

        public Node(Part part, PartPose pose, int engineStage, int parachuteStage) {
            this(part, pose, engineStage, parachuteStage, null);
        }

        public Node(@Nullable Part part, PartPose pose, int engineStage, int parachuteStage, @Nullable HullRegion hull) {
            this(part, pose, engineStage, parachuteStage, hull, null);
        }

        public Node(@Nullable Part part, PartPose pose, int engineStage, int parachuteStage, @Nullable HullRegion hull,
                @Nullable RevolvedShell shell) {
            this(part, pose, engineStage, parachuteStage, hull, shell, RecoveryPlan.NONE);
        }

        Node withRecovery(RecoveryPlan plan) {
            return new Node(part, pose, engineStage, parachuteStage, hull, shell, plan);
        }

        static Node hull(HullRegion hull, BlockPos origin) {
            return new Node(null, new PartPose(origin.multiply(4), PartPose.ROOT.rotation()), -1, -1, hull);
        }

        static Node shell(RevolvedShell shell, Vec3 axis) {
            return new Node(null, new PartPose(PartPose.snap(axis), PartPose.ROOT.rotation()), -1, -1, null, shell);
        }

        static Node placed(Part part, PartPose pose) {
            return new Node(part, pose, part.types().contains(PartType.ENGINE) ? 0 : -1,
                    part.types().contains(PartType.PARACHUTE) ? 0 : -1);
        }

        Node reframe(PartPose pose, IntUnaryOperator stageMap) {
            return new Node(part, pose, engineStage < 0 ? -1 : stageMap.applyAsInt(engineStage),
                    parachuteStage < 0 ? -1 : stageMap.applyAsInt(parachuteStage), hull, shell, recovery);
        }

        Node withStages(int engine, int parachute) {
            return new Node(part, pose, engine, parachute, hull, shell, recovery);
        }

        Node withHull(HullRegion replacement) {
            var types = replacement.summary().types();
            return new Node(null, pose, types.contains(PartType.ENGINE) ? Math.max(0, engineStage) : -1,
                    types.contains(PartType.PARACHUTE) ? Math.max(0, parachuteStage) : -1, replacement, null,
                    PartType.hasCommandNode(types) ? recovery : RecoveryPlan.NONE);
        }

        private boolean hasGeometry() {
            return (part != null ? 1 : 0) + (hull != null ? 1 : 0) + (shell != null ? 1 : 0) == 1;
        }

        public boolean isCommandNode() {
            var summary = hull == null ? null : hull.summary();
            return part != null ? PartType.hasCommandNode(part.types())
                    : summary != null && PartType.hasCommandNode(summary.types());
        }

        @Nullable BlockPos commandCell() {
            if (hull == null || !isCommandNode()) return null;
            var seats = hull.commandSeats();
            var block = seats.isEmpty() ? hull.probeCore() : seats.getFirst();
            return block == null ? null : hullOrigin().offset(block.pos());
        }

        @Nullable HullBlock probeCore() {
            return hull == null || !hasType(PartType.PROBE_CORE) ? null : hull.probeCore();
        }

        double controlPower() {
            var properties = properties();
            return properties == null ? 0 : properties.controlPower();
        }

        boolean hasType(PartType type) {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.types().contains(type) : summary != null && summary.types().contains(type);
        }

        @Nullable
        BlockPartProperties properties() {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.properties() : summary == null ? null : summary.properties();
        }

        public double wheelTorque(double seatWheelTorque) {
            var properties = properties();
            return (properties == null ? 0 : properties.wheelTorque()) + (ShipSeat.count(this) > 0 ? seatWheelTorque : 0);
        }

        public double generatorPower() {
            var properties = properties();
            return properties == null ? 0 : properties.generatorPower();
        }

        public double wheelPower(double seatWheelPower) {
            var properties = properties();
            return (properties == null ? 0 : properties.wheelPower()) + (ShipSeat.count(this) > 0 ? seatWheelPower : 0);
        }

        public List<PartEngine> engines() {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.engines() : summary == null ? List.of() : summary.engines();
        }

        public Vec3 thrustDirection(PartEngine engine) {
            Direction direction = pose.rotation().rotate(engine.outlet().exhaust().getOpposite());
            return Vec3.atLowerCornerOf(direction.getNormal());
        }

        public List<PartRcsThruster> rcs() {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.rcs() : summary == null ? List.of() : summary.rcs();
        }

        public List<PartParachute> parachutes() {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.parachutes() : summary == null ? List.of() : summary.parachutes();
        }

        public List<PartGridFin> gridFins() {
            var summary = hull == null ? null : hull.summary();
            return summary == null ? List.of() : summary.gridFins();
        }

        public List<PartLandingLeg> landingLegs() {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.landingLegs() : summary == null ? List.of() : summary.landingLegs();
        }

        public List<PartSolarPanel> solarPanels() {
            PartSummary summary = hull == null ? null : hull.summary();
            return part != null ? part.solarPanels() : summary == null ? List.of() : summary.solarPanels();
        }

        double dryMass() {
            if (shell != null) {
                return shell.mass();
            }
            return part != null ? part.properties().mass() : hull.mass();
        }

        public AABB bounds() {
            if (shell != null) {
                var profile = shell.profile();
                double radius = profile.radius();
                return transform(new AABB(-radius, profile.rings().getFirst().y(), shell.kind() == Kind.FAIRING ? 0 : -radius,
                        radius, profile.rings().getLast().y(), radius));
            }
            return part != null ? pose.bounds(part) : hull.bounds().move(pose.position());
        }

        public Vec3 point(Vec3 modelPoint) {
            return pose.point(modelPoint);
        }

        BlockPos hullOrigin() {
            return BlockPos.containing(pose.position());
        }

        public AABB transform(AABB modelBounds) {
            return new AABB(point(new Vec3(modelBounds.minX, modelBounds.minY, modelBounds.minZ)),
                    point(new Vec3(modelBounds.maxX, modelBounds.maxY, modelBounds.maxZ)));
        }
    }

    /** Marker -1 denotes a collider or hull face. Anchors are in node-local coordinates. */
    public record Endpoint(int node, int marker, Direction normal, Vec3 anchor) {
        private static final Codec<Endpoint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, MAX_MERGED_NODES - 1).fieldOf("node").forGetter(Endpoint::node),
                Codec.INT.fieldOf("marker").forGetter(Endpoint::marker),
                Direction.CODEC.fieldOf("normal").forGetter(Endpoint::normal),
                Vec3.CODEC.fieldOf("anchor").forGetter(Endpoint::anchor)
        ).apply(instance, Endpoint::new));
        private static final StreamCodec<FriendlyByteBuf, Endpoint> STREAM_CODEC = StreamCodec.of((buffer, endpoint) -> {
            buffer.writeVarInt(endpoint.node());
            buffer.writeVarInt(endpoint.marker());
            buffer.writeEnum(endpoint.normal());
            buffer.writeVec3(endpoint.anchor());
        }, buffer -> new Endpoint(buffer.readVarInt(), buffer.readVarInt(), buffer.readEnum(Direction.class), buffer.readVec3()));

        Endpoint withNode(int index) {
            return new Endpoint(index, marker, normal, anchor);
        }
    }

    /** A cut block face in the first hull node's local coordinates, pointing at the second hull node. */
    public record CutFace(BlockPos block, Direction normal) {
        static final Codec<CutFace> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("block").forGetter(CutFace::block),
                Direction.CODEC.fieldOf("normal").forGetter(CutFace::normal)
        ).apply(instance, CutFace::new));

        Vec3 center() {
            return Vec3.atCenterOf(block).relative(normal, 0.5);
        }
    }

    public record Link(Endpoint first, Endpoint second, boolean surface, boolean separable, int separationStage,
                       List<CutFace> cutFaces, @Nullable ShipJoint joint) {
        static final Codec<Link> FLIGHT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Endpoint.CODEC.fieldOf("first").forGetter(Link::first),
                Endpoint.CODEC.fieldOf("second").forGetter(Link::second),
                Codec.BOOL.optionalFieldOf("surface", false).forGetter(Link::surface),
                Codec.BOOL.optionalFieldOf("separable", false).forGetter(Link::separable),
                StageCodecs.FLIGHT.optionalFieldOf("separation_stage", -1).forGetter(Link::separationStage),
                CutFace.CODEC.listOf().optionalFieldOf("cut_faces", List.of()).forGetter(Link::cutFaces),
                ShipJoint.CODEC.optionalFieldOf("joint").forGetter(link -> Optional.ofNullable(link.joint()))
        ).apply(instance, (first, second, surface, separable, stage, cuts, joint) ->
                new Link(first, second, surface, separable, stage, cuts, joint.orElse(null))));
        static final Codec<Link> CODEC = FLIGHT_CODEC.validate(link -> link.separationStage() < MAX_STAGES
                ? DataResult.success(link) : DataResult.error(() -> "Invalid assembly separation stage"));
        private static final StreamCodec<FriendlyByteBuf, Link> STREAM_CODEC = StreamCodec.composite(
                Endpoint.STREAM_CODEC, Link::first, Endpoint.STREAM_CODEC, Link::second,
                ByteBufCodecs.BOOL, Link::surface, ByteBufCodecs.BOOL, Link::separable,
                ByteBufCodecs.VAR_INT, Link::separationStage, Link::new);

        public Link {
            cutFaces = List.copyOf(cutFaces);
        }

        public Link(Endpoint first, Endpoint second, boolean surface, boolean separable, int separationStage) {
            this(first, second, surface, separable, separationStage, List.of());
        }

        public Link(Endpoint first, Endpoint second, boolean surface, boolean separable, int separationStage,
                List<CutFace> cutFaces) {
            this(first, second, surface, separable, separationStage, cutFaces, null);
        }

        int other(int node) {
            if (first.node() == node) {
                return second.node();
            }
            return second.node() == node ? first.node() : -1;
        }

        boolean uses(int node, int marker) {
            return first.node() == node && first.marker() == marker || second.node() == node && second.marker() == marker;
        }

        boolean docking() {
            return separable && separationStage == -1;
        }

        Link withNodes(int firstIndex, int secondIndex) {
            return new Link(first.withNode(firstIndex), second.withNode(secondIndex), surface, separable, separationStage, cutFaces, joint);
        }

        Link withStage(int stage) {
            return new Link(first, second, surface, separable, stage, cutFaces, joint);
        }

        Link withJoint(ShipJoint changed) {
            return new Link(first, second, surface, separable, separationStage, cutFaces, changed);
        }
    }

    public record Branch(int node, int parent, int link) {}

    public List<Branch> tree(Set<Integer> detachedLinks) {
        return nodes.isEmpty() ? List.of() : tree(0, detachedLinks);
    }

    List<Branch> tree(int root, Set<Integer> detachedLinks) {
        return tree(links, root, detachedLinks, new boolean[nodes.size()]);
    }

    static List<Branch> tree(List<Link> links, int root, Set<Integer> detachedLinks, boolean[] visited) {
        List<Branch> tree = new ArrayList<>();
        visited[root] = true;
        tree.add(new Branch(root, -1, -1));
        for (int i = 0; i < tree.size(); i++) {
            int parent = tree.get(i).node();
            for (int j = 0; j < links.size(); j++) {
                int next = links.get(j).other(parent);
                if (next >= 0 && !visited[next] && !detachedLinks.contains(j)) {
                    visited[next] = true;
                    tree.add(new Branch(next, parent, j));
                }
            }
        }
        return tree;
    }

    List<List<Integer>> components(Set<Integer> detachedLinks) {
        return components(nodes.size(), links, detachedLinks, -1);
    }

    static List<List<Integer>> components(int nodeCount, List<Link> links, Set<Integer> detachedLinks, int removedNode) {
        boolean[] visited = new boolean[nodeCount];
        if (removedNode >= 0) {
            visited[removedNode] = true;
        }
        List<List<Integer>> components = new ArrayList<>();
        for (int node = 0; node < nodeCount; node++) {
            if (!visited[node]) {
                components.add(tree(links, node, detachedLinks, visited).stream().map(Branch::node).toList());
            }
        }
        return components;
    }

    public AABB bounds() {
        return nodes.stream().map(Node::bounds).reduce(AABB::minmax).orElse(new AABB(0, 0, 0, 1, 1, 1));
    }

    public boolean isMarkerUsed(int node, int marker) {
        return links.stream().anyMatch(link -> link.uses(node, marker));
    }

    public boolean isValid() {
        return (hasHull() ? hasCommandNode() : !nodes.isEmpty() && nodes.getFirst().isCommandNode()) && isSaveableBlueprint();
    }

    public boolean isSaveableBlueprint() {
        return hasBlueprintLayout() && unpairedHalf() == null && MarkerShellAssembly.obstructionDiagnostics(this).isEmpty();
    }

    // Keep legacy blueprints and drafts decodable so the player can repair them at the table.
    @Nullable
    BlockPos unpairedHalf() {
        for (var node : nodes) {
            if (node.hull() != null && node.hull().unpairedHalf() != null) {
                return node.hullOrigin().offset(node.hull().unpairedHalf());
            }
        }
        return null;
    }

    boolean hasBlueprintLayout() {
        return withinAssemblyLimits() && hasBlueprintOrigin() && isValidLayout();
    }

    boolean withinAssemblyLimits() {
        boolean hasHull = hasHull();
        return nodes.size() <= MAX_ASSEMBLY_NODES && partCount() <= MAX_PARTS
                && stageCount <= MAX_STAGES && links.size() <= (hasHull ? MAX_ASSEMBLY_NODE_LINKS : MAX_LINKS)
                && (hasHull || nodes.stream().allMatch(node -> node.pose().valid()));
    }

    int maxFlightLinks() {
        return hasHull() ? MAX_MERGED_NODE_LINKS : MAX_MERGED_PART_LINKS;
    }

    public boolean hasCommandNode() {
        return nodes.stream().anyMatch(Node::isCommandNode);
    }

    private boolean hasBlueprintOrigin() {
        // Hull layouts retain their whole-block origin and may include docking links.
        return hasHull() || !nodes.isEmpty() && nodes.getFirst().pose().equals(PartPose.ROOT)
                && links.stream().noneMatch(Link::docking);
    }

    boolean isValidLayout() {
        int parts = partCount();
        int hulls = hullNodeCount();
        if (nodes.isEmpty() || nodes.size() > MAX_MERGED_NODES || parts > MAX_MERGED_PARTS || hulls > MAX_MERGED_HULL_NODES
                || links.size() > maxFlightLinks() || stageCount < 1 || stageCount > MAX_MERGED_STAGES) {
            return false;
        }
        Map<BlockPos, Node> hullCells = hulls == 1 && parts == 0 && links.isEmpty() ? null : new HashMap<>();
        for (Node node : nodes) {
            if (!node.hasGeometry() || !validStage(node.engineStage(), node.hasType(PartType.ENGINE))
                    || !validStage(node.parachuteStage(), node.hasType(PartType.PARACHUTE))) {
                return false;
            }
            if (node.hull() != null) {
                if (node.pose().rotation() != PartPose.ROOT.rotation()
                        || !node.pose().position().equals(Vec3.atLowerCornerOf(node.hullOrigin()))) {
                    return false;
                }
                if (hullCells == null) {
                    continue;
                }
                int before = hullCells.size();
                BlockPos origin = node.hullOrigin();
                node.hull().forEach((pos, material) -> hullCells.put(origin.offset(pos), node));
                if (hullCells.size() - before != node.hull().size()) {
                    return false;
                }
            }
        }
        List<AABB> bounds = new ArrayList<>(parts);
        for (Node node : nodes) {
            if (!node.pose().validRotation()) {
                return false;
            }
            if (node.part() == null) {
                continue;
            }
            if (hulls != 0) {
                var occupied = node.part().proceduralTank().isPresent()
                        ? ShipCollisionLayout.rasterize(node.part(), node.pose().origin(), node.pose().rotation()).keySet()
                        : PartBox.fromPart(node.part(), node.pose().origin(), node.pose().rotation()).coveredCells();
                for (BlockPos pos : occupied) {
                    if (hullCells.containsKey(pos)) {
                        return false;
                    }
                }
            }
            AABB box = node.bounds();
            if (bounds.stream().anyMatch(box::intersects)) {
                return false;
            }
            bounds.add(box);
        }
        Set<Long> usedMarkers = new HashSet<>();
        Set<Long> hullPairs = new HashSet<>();
        var attachedShells = new BitSet();
        for (Link link : links) {
            if (!hasNode(link.first().node()) || !hasNode(link.second().node()) || link.first().node() == link.second().node()
                    || (!link.docking() && !validStage(link.separationStage(), link.separable()))
                    || !validLink(link, hullCells)
                    || (link.separable() && !link.cutFaces().isEmpty() && !hullPairs.add(pairKey(
                            Math.min(link.first().node(), link.second().node()), Math.max(link.first().node(), link.second().node()))))
                    || !addMarker(usedMarkers, link.first()) || !addMarker(usedMarkers, link.second())) {
                return false;
            }
            if (!attachShellOnce(attachedShells, link.first().node()) || !attachShellOnce(attachedShells, link.second().node())) {
                return false;
            }
        }
        return tree(Set.of()).size() == nodes.size();
    }

    private boolean attachShellOnce(BitSet attached, int node) {
        if (nodes.get(node).shell() == null) {
            return true;
        }
        if (attached.get(node)) {
            return false;
        }
        attached.set(node);
        return true;
    }

    private static long pairKey(int first, int second) {
        return (long) first << 32 | second;
    }

    private static boolean addMarker(Set<Long> markers, Endpoint endpoint) {
        return endpoint.marker() < 0 || markers.add(pairKey(endpoint.node(), endpoint.marker()));
    }

    private boolean validLink(Link link, Map<BlockPos, Node> hullCells) {
        Node first = nodes.get(link.first().node());
        Node second = nodes.get(link.second().node());
        if (link.docking()) {
            return link.joint() == null && ShipDocking.validLink(first, second, link);
        }
        if (link.joint() != null && (first.hull() == null || second.hull() == null || link.separable())) {
            return false;
        }
        if (first.shell() != null || second.shell() != null) {
            var shell = first.shell() != null ? first.shell() : second.shell();
            return (first.hull() != null || second.hull() != null)
                    && link.surface() && link.separable() == (shell.kind() == Kind.FAIRING)
                    && link.cutFaces().isEmpty()
                    && link.first().marker() == -1 && link.second().marker() == -1
                    && first.pose().rotation().rotate(link.first().normal())
                            == second.pose().rotation().rotate(link.second().normal()).getOpposite()
                    && first.point(link.first().anchor()).equals(second.point(link.second().anchor()));
        }
        if (first.hull() == null && second.hull() == null) {
            return link.cutFaces().isEmpty() && ShipPlacement.validLink(nodes, link);
        }
        if (!link.surface()) {
            return false;
        }
        if (first.hull() != null && second.hull() != null) {
            return validHullCut(link, first, second, hullCells);
        }
        if (!link.cutFaces().isEmpty()) {
            return false;
        }
        if (first.hull() == null) {
            return validHullLink(second, link.second(), first, link.first(), link.separable(), hullCells);
        }
        return validHullLink(first, link.first(), second, link.second(), link.separable(), hullCells);
    }

    private static boolean validHullCut(Link link, Node first, Node second, Map<BlockPos, Node> hullCells) {
        var faces = new HashSet<>(link.cutFaces());
        if ((!link.separable() && link.joint() == null) || faces.isEmpty()
                || link.first().marker() != -1 || link.second().marker() != -1 || faces.size() != link.cutFaces().size()) {
            return false;
        }
        CutFace anchor = link.cutFaces().getFirst();
        if (link.first().normal() != anchor.normal() || link.second().normal() != anchor.normal().getOpposite()
                || anchor.center().distanceToSqr(link.first().anchor()) != 0
                || first.point(anchor.center()).distanceToSqr(second.point(link.second().anchor())) != 0) {
            return false;
        }
        // A saved cut records contacts between the captured nodes, including faces reached by expansion.
        for (CutFace face : link.cutFaces()) {
            var block = first.hullOrigin().offset(face.block());
            if (hullCells.get(block) != first || hullCells.get(block.relative(face.normal())) != second) {
                return false;
            }
        }
        return link.joint() == null || validJointBlocks(link.joint(), first, second, hullCells, faces, anchor);
    }

    private static boolean validJointBlocks(ShipJoint joint, Node first, Node second, Map<BlockPos, Node> hullCells,
            Set<CutFace> faces, CutFace anchor) {
        boolean hasBase = false;
        var normalAxis = anchor.normal().getAxis();
        double plane = new CutFace(first.hullOrigin().offset(anchor.block()), anchor.normal()).center().get(normalAxis);
        for (var block : joint.blocks()) {
            var owner = hullCells.get(block);
            var material = owner == null ? null : owner.hull().at(block.subtract(owner.hullOrigin()));
            var normal = JointBlock.output(material == null ? null : material.state());
            if (normal == null || normal.getAxis() != normalAxis || new CutFace(block, normal).center().get(normalAxis) != plane) {
                return false;
            }
            var other = hullCells.get(block.relative(normal));
            if (other == null || owner == other) {
                return false;
            }
            boolean carriage = material.state().getBlock() instanceof JointBlock.Carriage;
            if (carriage) {
                var rail = other.hull().at(block.relative(normal).subtract(other.hullOrigin()));
                if (rail == null || !JointBlock.engaged(material.state(), rail.state())) {
                    return false;
                }
            }
            if (owner == first && other == second || owner == second && other == first) {
                boolean firstOwner = owner == first;
                var from = (firstOwner ? block : block.relative(normal)).subtract(first.hullOrigin());
                if (!faces.contains(new CutFace(from, firstOwner ? normal : normal.getOpposite()))) {
                    return false;
                }
                hasBase |= (firstOwner != carriage) == joint.firstIsBase();
            }
        }
        return hasBase;
    }

    private static boolean validHullLink(Node hull, Endpoint side, Node part, Endpoint attached, boolean separable,
            Map<BlockPos, Node> hullCells) {
        Direction normal = side.normal();
        Vec3 point = hull.point(side.anchor());
        BlockPos cell = BlockPos.containing(point.relative(normal, -0.5));
        if (side.marker() != -1 || hullCells.get(cell) != hull
                || part.point(attached.anchor()).distanceToSqr(point) != 0
                || part.pose().rotation().rotate(attached.normal()) != normal.getOpposite()) {
            return false;
        }
        if (attached.marker() >= 0) {
            Vec3 contact = ShipPlacement.hullSeparatorContact(part, attached.marker(), cell, normal);
            return separable && contact != null && contact.distanceToSqr(point) == 0;
        }
        if (attached.marker() != -1 || point.distanceToSqr(Vec3.atCenterOf(cell).relative(normal, 0.5)) != 0
                || !ShipPlacement.fitsHullFace(part, cell, normal)) {
            return false;
        }
        return !separable || ShipPlacement.markedHullFace(hull.hull().at(cell.subtract(hull.hullOrigin())).state(), normal);
    }

    private boolean validStage(int stage, boolean hasAction) {
        return hasAction ? stage >= 0 && stage < stageCount : stage == -1;
    }

    private boolean hasNode(int index) {
        return index >= 0 && index < nodes.size();
    }

    ShipDesign remove(int node) {
        if (node == 0) {
            return EMPTY;
        }
        Set<Integer> removedLinks = new HashSet<>();
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).other(node) >= 0) {
                removedLinks.add(i);
            }
        }
        var members = tree(removedLinks).stream().map(Branch::node).toList();
        // A parts-only blueprint uses the root pod's frame once the last hull node is gone.
        var frame = hasHull() && members.stream().noneMatch(index -> nodes.get(index).hull() != null)
                ? nodes.getFirst().pose() : PartPose.ROOT;
        return subset(members, removedLinks, frame, stageCount, IntUnaryOperator.identity());
    }

    ShipDesign withoutLinks(Set<Integer> detachedLinks) {
        List<Link> kept = new ArrayList<>();
        for (int index = 0; index < links.size(); index++) {
            if (!detachedLinks.contains(index)) {
                kept.add(links.get(index));
            }
        }
        return new ShipDesign(nodes, kept, stageCount);
    }

    ShipDesign subset(List<Integer> members, Set<Integer> detachedLinks, BlockPos offset) {
        return subset(members, detachedLinks, new PartPose(offset.multiply(4), PartPose.ROOT.rotation()), stageCount,
                IntUnaryOperator.identity());
    }

    ShipDesign subset(List<Integer> members, Set<Integer> cuts, PartPose frame, int count, IntUnaryOperator stageMap) {
        var keptNodes = new ArrayList<Node>(members.size());
        for (int member : members) {
            Node node = nodes.get(member);
            keptNodes.add(node.reframe(node.pose().relativeTo(frame), stageMap));
        }
        var keptLinks = remapLinks(links, indices(nodes.size(), members), cuts).stream()
                .map(link -> {
                    if (link.joint() != null) {
                        var joint = link.joint().relativeTo(frame);
                        if (members.size() != nodes.size() && joint.blocks().size() > 1) {
                            joint = joint.withBlocks(joint.blocks().stream().filter(block -> hasJointContact(keptNodes, block)).toList());
                        }
                        return link.withJoint(joint);
                    }
                    return link.separationStage() < 0 ? link : link.withStage(stageMap.applyAsInt(link.separationStage()));
                }).toList();
        return new ShipDesign(keptNodes, keptLinks, count);
    }

    private static boolean hasJointContact(List<Node> nodes, BlockPos marker) {
        for (var node : nodes) {
            var material = node.hull() == null ? null : node.hull().at(marker.subtract(node.hullOrigin()));
            if (material != null) {
                var output = JointBlock.output(material.state());
                return output != null && nodes.stream().anyMatch(other -> other != node && other.hull() != null
                        && other.hull().at(marker.relative(output).subtract(other.hullOrigin())) != null);
            }
        }
        return false;
    }

    static int[] indices(int count, List<Integer> members) {
        int[] indices = new int[count];
        Arrays.fill(indices, -1);
        for (int i = 0; i < members.size(); i++) {
            indices[members.get(i)] = i;
        }
        return indices;
    }

    static List<Link> remapLinks(List<Link> links, int[] indices, Set<Integer> detachedLinks) {
        var keptLinks = new ArrayList<Link>();
        for (int index = 0; index < links.size(); index++) {
            Link link = links.get(index);
            int first = indices[link.first().node()];
            int second = indices[link.second().node()];
            if (first >= 0 && second >= 0 && !detachedLinks.contains(index)) {
                keptLinks.add(link.withNodes(first, second));
            }
        }
        return keptLinks;
    }

    ShipDesign moveEngine(int index, int stage) {
        var updated = new ArrayList<>(nodes);
        Node node = nodes.get(index);
        updated.set(index, node.withStages(stage, node.parachuteStage()));
        return new ShipDesign(updated, links, stageCount);
    }

    ShipDesign moveParachute(int index, int stage) {
        var updated = new ArrayList<>(nodes);
        Node node = nodes.get(index);
        updated.set(index, node.withStages(node.engineStage(), stage));
        return new ShipDesign(updated, links, stageCount);
    }

    ShipDesign moveSeparator(int index, int stage) {
        var updated = new ArrayList<>(links);
        var fairing = HullFairings.groups(this).stream().filter(group -> group.links().contains(index))
                .findFirst().orElse(null);
        for (int member : fairing == null ? List.of(index) : fairing.links()) {
            updated.set(member, links.get(member).withStage(stage));
        }
        return new ShipDesign(nodes, updated, stageCount);
    }

    public boolean lastStageEmpty() {
        int last = stageCount - 1;
        return nodes.stream().noneMatch(node -> node.engineStage() == last || node.parachuteStage() == last)
                && links.stream().noneMatch(link -> link.separationStage() == last);
    }
}
