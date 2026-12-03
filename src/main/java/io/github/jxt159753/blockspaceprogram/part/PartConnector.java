package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A planar rectangle in the part's local coordinates. Stack connectors are square. */
public record PartConnector(Kind kind, Vec3 center, Direction normal, int width, int height, int sizeQuarters) {
    private static final Codec<Integer> SIDE = Codec.intRange(1, Part.MAX_SIDE);
    static final Codec<PartConnector> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Kind.CODEC.fieldOf("kind").forGetter(PartConnector::kind),
            Vec3.CODEC.fieldOf("center").forGetter(PartConnector::center),
            Direction.CODEC.fieldOf("normal").forGetter(PartConnector::normal),
            SIDE.fieldOf("width").forGetter(PartConnector::width),
            SIDE.fieldOf("height").forGetter(PartConnector::height)
    ).apply(instance, PartConnector::new));
    static final StreamCodec<FriendlyByteBuf, PartConnector> STREAM_CODEC = StreamCodec.of((buffer, connector) -> {
        buffer.writeEnum(connector.kind());
        buffer.writeVec3(connector.center());
        buffer.writeEnum(connector.normal());
        buffer.writeByte(connector.width());
        buffer.writeByte(connector.height());
    }, buffer -> new PartConnector(buffer.readEnum(Kind.class), buffer.readVec3(),
            buffer.readEnum(Direction.class), buffer.readUnsignedByte(), buffer.readUnsignedByte()));

    public PartConnector(Kind kind, Vec3 center, Direction normal, int width, int height) {
        this(kind, center, normal, width, height, kind.isStack() ? width * 4 : 0);
    }

    public enum Kind implements StringRepresentable {
        STACK, SEPARATION, DOCKING, SURFACE;

        private static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        public boolean isStack() {
            return this != SURFACE;
        }

        public boolean separable() {
            return this == SEPARATION || dockable();
        }

        public boolean dockable() {
            return this == DOCKING;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public boolean matchesStackSize(PartConnector other) {
        return kind.isStack() && other.kind.isStack() && sizeQuarters == other.sizeQuarters;
    }

    public double faceWidth() {
        return kind.isStack() ? sizeQuarters / 4.0 : width;
    }

    public double faceHeight() {
        return kind.isStack() ? sizeQuarters / 4.0 : height;
    }

    public AABB modelFace() {
        Direction u = tangent(normal);
        Direction v = secondTangent(normal);
        Vec3 half = Vec3.atLowerCornerOf(u.getNormal()).scale(faceWidth() / 2)
                .add(Vec3.atLowerCornerOf(v.getNormal()).scale(faceHeight() / 2));
        return new AABB(center.subtract(half), center.add(half));
    }

    public static Direction tangent(Direction normal) {
        return normal.getAxis() == Direction.Axis.X ? Direction.UP : Direction.EAST;
    }

    private static Direction secondTangent(Direction normal) {
        return normal.getAxis() == Direction.Axis.Z ? Direction.UP : Direction.SOUTH;
    }
}
