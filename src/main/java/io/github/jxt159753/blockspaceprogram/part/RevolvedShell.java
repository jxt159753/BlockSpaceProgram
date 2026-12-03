package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Appearance;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.DyeColor;

/** A profile and the material properties fixed at assembly time. */
public record RevolvedShell(Kind kind, RevolvedProfile profile, double mass, double heatResistance,
                            double dragCoefficient, Optional<Appearance> nose, Optional<Style> fairingStyle,
                            Optional<DyeColor> color) {
    private static final Codec<Ring> RING_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.validate(value -> Double.isFinite(value) ? DataResult.success(value)
                    : DataResult.error(() -> "Non-finite ring height")).fieldOf("height").forGetter(Ring::y),
            ShellMaterial.NONNEGATIVE.fieldOf("radius").forGetter(Ring::radius)
    ).apply(instance, Ring::new));
    static final Codec<RevolvedProfile> PROFILE_CODEC = RING_CODEC.listOf(2, RevolvedProfile.MAX_RINGS)
            .comapFlatMap(RevolvedShell::decodeProfile, RevolvedProfile::rings);
    public static final Codec<RevolvedShell> CODEC = RecordCodecBuilder.<RevolvedShell>create(instance -> instance.group(
            Kind.CODEC.fieldOf("kind").forGetter(RevolvedShell::kind),
            PROFILE_CODEC.fieldOf("profile").forGetter(RevolvedShell::profile),
            ShellMaterial.NONNEGATIVE.optionalFieldOf("mass").forGetter(shell -> Optional.of(shell.mass())),
            ShellMaterial.NONNEGATIVE.optionalFieldOf("heat_resistance", 0.0).forGetter(RevolvedShell::heatResistance),
            ShellMaterial.NONNEGATIVE.optionalFieldOf("drag_coefficient", 1.0).forGetter(RevolvedShell::dragCoefficient),
            Appearance.CODEC.optionalFieldOf("nose").forGetter(RevolvedShell::nose),
            Style.CODEC.optionalFieldOf("fairing_style").forGetter(RevolvedShell::fairingStyle),
            DyeColor.CODEC.optionalFieldOf("color").forGetter(RevolvedShell::color)
    ).apply(instance, RevolvedShell::decode))
            .validate(RevolvedShell::validate);

    public RevolvedShell(Kind kind, RevolvedProfile profile, double mass, double heatResistance, double dragCoefficient) {
        this(kind, profile, mass, heatResistance, dragCoefficient, Optional.empty());
    }

    public RevolvedShell(Kind kind, RevolvedProfile profile, double mass, double heatResistance,
            double dragCoefficient, Optional<Appearance> nose) {
        this(kind, profile, mass, heatResistance, dragCoefficient, nose, Optional.empty(), Optional.empty());
    }

    private static RevolvedShell decode(Kind kind, RevolvedProfile profile, Optional<Double> mass,
            double heatResistance, double dragCoefficient, Optional<Appearance> nose, Optional<Style> fairingStyle,
            Optional<DyeColor> color) {
        double dryMass = mass.orElseGet(() -> kind.defaults().mass(kind, geometry(kind, profile, nose, fairingStyle)));
        return new RevolvedShell(kind, profile, dryMass, heatResistance, dragCoefficient, nose, fairingStyle, color);
    }

    private static DataResult<RevolvedShell> validate(RevolvedShell shell) {
        if (!Double.isFinite(shell.mass())) {
            return DataResult.error(() -> "Non-finite shell mass");
        }
        if (shell.kind() == Kind.NOSE_CONE) {
            if (shell.nose().isEmpty() || !isNoseProfile(shell.profile())) {
                return DataResult.error(() -> "Invalid nose cone control profile or appearance");
            }
        } else if (shell.nose().isPresent()) {
            return DataResult.error(() -> "Nose cone appearance on a different shell kind");
        }
        if (shell.kind() != Kind.FAIRING && shell.fairingStyle().isPresent()) {
            return DataResult.error(() -> "Fairing style on a different shell kind");
        }
        if (shell.kind() != Kind.INTERSTAGE && shell.color().isPresent()) {
            return DataResult.error(() -> "Interstage color on a different shell kind");
        }
        return DataResult.success(shell);
    }

    private static boolean isNoseProfile(RevolvedProfile profile) {
        var rings = profile.rings();
        return rings.size() == 2 && rings.getFirst().y() == 0 && rings.getFirst().radius() > 0
                && rings.getLast().radius() == 0;
    }

    public static RevolvedShell create(Kind kind, RevolvedProfile profile, ShellMaterial material) {
        var geometry = geometry(kind, profile, Optional.empty(), Optional.empty());
        return new RevolvedShell(kind, profile, material.mass(kind, geometry),
                material.heatResistance(), material.dragCoefficient());
    }

    public static RevolvedShell fairing(RevolvedProfile profile, ShellMaterial material, Style style, double dragCoefficient) {
        double mass = material.mass(Kind.FAIRING, profile.tessellateFairing(style.silhouette()));
        return new RevolvedShell(Kind.FAIRING, profile, mass, material.heatResistance(), dragCoefficient,
                Optional.empty(), Optional.of(style), Optional.empty());
    }

    public static RevolvedShell interstage(RevolvedProfile profile, ShellMaterial material, DyeColor color) {
        return new RevolvedShell(Kind.INTERSTAGE, profile, material.mass(Kind.INTERSTAGE, profile),
                material.heatResistance(), material.dragCoefficient(), Optional.empty(), Optional.empty(), Optional.of(color));
    }

    public DyeColor interstageColor() {
        return color.orElse(DyeColor.WHITE);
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

    public RevolvedProfile geometry() {
        return geometry(kind, profile, nose, fairingStyle);
    }

    private static RevolvedProfile geometry(Kind kind, RevolvedProfile profile, Optional<Appearance> nose,
            Optional<Style> fairingStyle) {
        return switch (kind) {
            case NOSE_CONE -> nose.isPresent() && isNoseProfile(profile)
                    ? nose.get().style().silhouette().tessellate(profile) : profile;
            case FAIRING -> profile.tessellateFairing(fairingStyle.orElse(Style.OGIVE).silhouette());
            default -> profile;
        };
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
