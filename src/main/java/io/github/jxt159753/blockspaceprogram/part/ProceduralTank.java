package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;

/** A painted, capped frustum. Dimensions are set in quarters of a metre. */
public record ProceduralTank(RevolvedProfile profile, DyeColor color) {
    public static final int MIN_DIMENSION = 2;
    public static final int MAX_DIAMETER = 32;
    public static final int MAX_LENGTH = 64;
    private static final ResourceLocation FUEL = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "fuel");

    static final Codec<ProceduralTank> CODEC = RecordCodecBuilder.<ProceduralTank>create(instance -> instance.group(
            RevolvedShell.PROFILE_CODEC.fieldOf("profile").forGetter(ProceduralTank::profile),
            DyeColor.CODEC.optionalFieldOf("color", DyeColor.WHITE).forGetter(ProceduralTank::color)
    ).apply(instance, ProceduralTank::new)).validate(tank -> {
        var rings = tank.profile().rings();
        return rings.size() == 2 && rings.getFirst().y() == 0
                && validDimension(rings.getFirst().radius() * 8, MAX_DIAMETER)
                && validDimension(rings.getLast().radius() * 8, MAX_DIAMETER)
                && validDimension(tank.profile().height() * 4, MAX_LENGTH)
                ? DataResult.success(tank) : DataResult.error(() -> "Invalid procedural tank profile");
    });

    public static boolean validDimensions(int bottom, int top, int length) {
        return validDimension(bottom, MAX_DIAMETER) && validDimension(top, MAX_DIAMETER)
                && validDimension(length, MAX_LENGTH);
    }

    private static boolean validDimension(double quarters, int maximum) {
        return quarters >= MIN_DIMENSION && quarters <= maximum && quarters == Math.rint(quarters);
    }

    public static ProceduralTank create(int bottom, int top, int length, DyeColor color) {
        if (!validDimensions(bottom, top, length)) {
            throw new IllegalArgumentException("Invalid procedural tank dimensions");
        }
        return new ProceduralTank(new RevolvedProfile(List.of(new Ring(0, bottom / 8.0),
                new Ring(length / 4.0, top / 8.0))), color);
    }

    public double axis() {
        // Keep connector centres on the quarter-block placement grid for odd diameters.
        return Math.ceil(profile.radius() * 4) / 4;
    }

    Vec3 modelSize() {
        double width = 2 * axis();
        return new Vec3(width, profile.height(), width);
    }

    public List<RevolvedProfile.Quad> mesh() {
        return profile.mesh(0, 2 * Math.PI, true);
    }

    List<PartConnector> connectors() {
        return List.of(connector(profile.rings().getFirst(), Direction.DOWN),
                connector(profile.rings().getLast(), Direction.UP));
    }

    private PartConnector connector(Ring ring, Direction direction) {
        int diameter = (int) (ring.radius() * 8);
        int width = Math.ceilDiv(diameter, 4);
        return new PartConnector(PartConnector.Kind.STACK, new Vec3(axis(), ring.y(), axis()),
                direction, width, width, diameter);
    }

    Component name() {
        int bottom = (int) (profile.rings().getFirst().radius() * 8);
        int top = (int) (profile.rings().getLast().radius() * 8);
        String length = formatDimension((int) (profile.height() * 4));
        return bottom == top
                ? Component.translatable("item.blockspaceprogram.procedural_tank", formatDimension(bottom), length)
                : Component.translatable("item.blockspaceprogram.procedural_tank_tapered",
                        formatDimension(bottom), formatDimension(top), length);
    }

    public static String formatDimension(int quarters) {
        return quarters % 4 == 0 ? Integer.toString(quarters / 4) : Double.toString(quarters / 4.0);
    }

    Vec3 centerOfVolume() {
        double a = profile.rings().getFirst().radius();
        double b = profile.rings().getLast().radius();
        double y = profile.height() * (a * a + 2 * a * b + 3 * b * b) / (4 * (a * a + a * b + b * b));
        return new Vec3(axis(), y, axis());
    }

    public Stats stats(ShellMaterial material) {
        double volume = profile.volume();
        return new Stats((int) Math.ceil(volume), material.mass(ShellMaterial.Kind.TANK, profile),
                volume * material.fuelDensity());
    }

    public BakedPart bake(ShellMaterial material) {
        var stats = stats(material);
        var properties = new BlockPartProperties(stats.dryMass(), Map.of(FUEL, stats.fuelCapacity()),
                0, 0, 0, material.dragCoefficient(), material.heatResistance(), 0, 0,
                BlockPartProperties.DEFAULT.impactResistance());
        return BakedPart.tank(this, properties);
    }

    public record Stats(int cost, double dryMass, double fuelCapacity) {
        public boolean finite() {
            return Double.isFinite(dryMass + fuelCapacity);
        }
    }
}
