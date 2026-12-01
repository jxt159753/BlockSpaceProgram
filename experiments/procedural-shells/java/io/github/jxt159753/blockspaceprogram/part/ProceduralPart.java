package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Saved shape of a trial part. Meshes and physics samples are derived from these parameters. */
public record ProceduralPart(Kind kind, RevolvedProfile profile, int quadrant, boolean collision) {
    public static final int MIN_DIMENSION = 2;
    public static final int MAX_DIAMETER = 32;
    public static final int MAX_LENGTH = 64;
    private static final Codec<Ring> RING = RecordCodecBuilder.create(instance -> instance.group(
            Codec.doubleRange(0, 2048).fieldOf("y").forGetter(Ring::y),
            Codec.doubleRange(0, 1024).fieldOf("radius").forGetter(Ring::radius)
    ).apply(instance, Ring::new));
    public static final Codec<ProceduralPart> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(Kind::values).fieldOf("kind").forGetter(ProceduralPart::kind),
            RING.listOf(2, 16).xmap(RevolvedProfile::new, RevolvedProfile::rings)
                    .fieldOf("profile").forGetter(ProceduralPart::profile),
            Codec.intRange(0, 3).optionalFieldOf("quadrant", 0).forGetter(ProceduralPart::quadrant),
            Codec.BOOL.optionalFieldOf("collision", false).forGetter(ProceduralPart::collision)
    ).apply(instance, ProceduralPart::new));

    public static ProceduralPart tank(int bottom, int top, int length, boolean collision) {
        if (bottom < MIN_DIMENSION || bottom > MAX_DIAMETER || top < MIN_DIMENSION || top > MAX_DIAMETER
                || length < MIN_DIMENSION || length > MAX_LENGTH) {
            throw new IllegalArgumentException("Tank dimensions are outside the trial range");
        }
        return new ProceduralPart(Kind.TANK, new RevolvedProfile(List.of(
                new Ring(0, bottom / 8.0), new Ring(length / 4.0, top / 8.0))), 0, collision);
    }

    public boolean isCover() {
        return kind != Kind.TANK;
    }

    public double start() {
        return quadrant * Math.PI / 2;
    }

    public double span() {
        return kind == Kind.FAIRING ? Math.PI : 2 * Math.PI;
    }

    public double center() {
        return Math.ceil(profile.radius() * 4) / 4;
    }

    public double massArea() {
        return profile.area(kind == Kind.TANK) * span() / (2 * Math.PI);
    }

    public Vec3 point(Point point) {
        return new Vec3(center() + point.x(), point.y(), center() + point.z());
    }

    public AABB bounds() {
        return new AABB(0, 0, 0, center() * 2, Math.ceil(profile.height() * 4) / 4, center() * 2);
    }

    public List<PartConnector> connectors() {
        if (kind != Kind.TANK) {
            return List.of();
        }
        return List.of(connector(profile.rings().getFirst(), Direction.DOWN),
                connector(profile.rings().getLast(), Direction.UP));
    }

    private PartConnector connector(Ring ring, Direction direction) {
        int quarters = (int) Math.round(8 * ring.radius());
        int width = Math.ceilDiv(quarters, 4);
        return new PartConnector(PartConnector.Kind.STACK,
                new Vec3(center(), ring.y(), center()), direction, width, width, quarters);
    }

    public Vec3 sampleCenter() {
        Vec3 sum = Vec3.ZERO;
        double weight = 0;
        for (var sample : samples()) {
            sum = sum.add(point(sample.position()).scale(sample.weight()));
            weight += sample.weight();
        }
        return sum.scale(1 / weight);
    }

    public List<RevolvedProfile.Sample> samples() {
        return profile.samples(start(), span(), kind == Kind.TANK);
    }

    public BakedPart bake(ProceduralShellMaterials.Material material) {
        boolean tank = kind == Kind.TANK;
        double volume = tank ? profile.volume() : 0;
        double mass = massArea() * material.surfaceDensity() + volume * material.volumeDensity();
        var properties = new BlockPartProperties(mass, tank ? Map.of(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "fuel"), 50 * volume) : Map.of(),
                0, 0, 0, material.drag(), material.heat(), 0, 0, 8, 0);
        return new BakedPart(BakedPart.Geometry.filledBox(new BlockPos(1, 1, 1)), properties, sampleCenter(),
                new BakedPart.InertiaTensor(0, 0, 0, 0, 0, 0),
                tank ? Set.of(PartType.FUEL_TANK) : Set.of(), 1, List.of(), List.of(),
                Optional.empty(), Optional.of(Component.translatable("procedural_shells.blockspaceprogram." + kind.key)),
                List.of(), List.of(), Optional.of(this));
    }

    public enum Kind implements StringRepresentable {
        TANK("tank"), INTERSTAGE("interstage"), FAIRING("fairing");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        @Override
        public String getSerializedName() {
            return key;
        }
    }
}
