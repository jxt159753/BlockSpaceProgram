package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.List;
import java.util.Optional;

/** A profile and the material properties fixed at assembly time. */
public record RevolvedShell(Kind kind, RevolvedProfile profile, double mass, double heatResistance, double dragCoefficient) {
    private static final Codec<Ring> RING_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.validate(value -> Double.isFinite(value) ? DataResult.success(value)
                    : DataResult.error(() -> "Non-finite ring height")).fieldOf("height").forGetter(Ring::y),
            ShellMaterial.NONNEGATIVE.fieldOf("radius").forGetter(Ring::radius)
    ).apply(instance, Ring::new));
    private static final Codec<RevolvedProfile> PROFILE_CODEC = RING_CODEC.listOf(2, RevolvedProfile.MAX_RINGS)
            .comapFlatMap(RevolvedShell::decodeProfile, RevolvedProfile::rings);
    public static final Codec<RevolvedShell> CODEC = RecordCodecBuilder.<RevolvedShell>create(instance -> instance.group(
            Kind.CODEC.fieldOf("kind").forGetter(RevolvedShell::kind),
            PROFILE_CODEC.fieldOf("profile").forGetter(RevolvedShell::profile),
            ShellMaterial.NONNEGATIVE.optionalFieldOf("mass").forGetter(shell -> Optional.of(shell.mass())),
            ShellMaterial.NONNEGATIVE.optionalFieldOf("heat_resistance", 0.0).forGetter(RevolvedShell::heatResistance),
            ShellMaterial.NONNEGATIVE.optionalFieldOf("drag_coefficient", 1.0).forGetter(RevolvedShell::dragCoefficient)
    ).apply(instance, (kind, profile, mass, heat, drag) -> new RevolvedShell(kind, profile,
            mass.orElseGet(() -> kind.defaults().mass(kind, profile)), heat, drag)))
            .validate(shell -> Double.isFinite(shell.mass()) ? DataResult.success(shell)
                    : DataResult.error(() -> "Non-finite shell mass"));

    public static RevolvedShell create(Kind kind, RevolvedProfile profile, ShellMaterial material) {
        return new RevolvedShell(kind, profile, material.mass(kind, profile),
                material.heatResistance(), material.dragCoefficient());
    }

    public List<RevolvedProfile.Quad> mesh() {
        return geometry().mesh(0, span(), kind == Kind.TANK);
    }

    public List<RevolvedProfile.Sample> massSamples() {
        return geometry().samples(0, span(), false);
    }

    public RevolvedProfile.Point sampleCenter() {
        double x = 0, y = 0, z = 0, total = 0;
        for (var sample : massSamples()) {
            double weight = sample.weight();
            x += sample.position().x() * weight;
            y += sample.position().y() * weight;
            z += sample.position().z() * weight;
            total += weight;
        }
        return new RevolvedProfile.Point(x / total, y / total, z / total);
    }

    private RevolvedProfile geometry() {
        return kind == Kind.FAIRING ? profile.tessellateFairingNose() : profile;
    }

    private double span() {
        // A fairing node is the +Z half. The node's existing pose sets the seam and selects the side.
        return kind == Kind.FAIRING ? Math.PI : 2 * Math.PI;
    }

    private static DataResult<RevolvedProfile> decodeProfile(List<Ring> rings) {
        try {
            var profile = new RevolvedProfile(rings);
            if (Double.isFinite(profile.area(true)) && Double.isFinite(profile.volume())) {
                return DataResult.success(profile);
            }
            return DataResult.error(() -> "Non-finite shell dimensions");
        } catch (IllegalArgumentException ex) {
            return DataResult.error(ex::getMessage);
        }
    }
}
