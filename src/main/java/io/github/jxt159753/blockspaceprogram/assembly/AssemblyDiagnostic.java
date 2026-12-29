package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** An assembly problem and its markers, all in the design's whole-block coordinate frame. */
public record AssemblyDiagnostic(Severity severity, Component message, List<BlockPos> cells, List<CutFace> faces,
        @Nullable Ghost ghost, @Nullable Arrow arrow, @Nullable Frame frame) {
    static final int MAX_ENTRIES = 16;
    static final int MAX_HIGHLIGHTS = MarkerShellAssembly.MAX_HIGHLIGHTS;

    private static final Codec<AssemblyDiagnostic> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("error").forGetter(AssemblyDiagnostic::isError),
            ComponentSerialization.CODEC.fieldOf("message").forGetter(AssemblyDiagnostic::message),
            BlockPos.CODEC.listOf(0, MAX_HIGHLIGHTS).optionalFieldOf("cells", List.of()).forGetter(AssemblyDiagnostic::cells),
            CutFace.CODEC.listOf(0, MAX_HIGHLIGHTS).optionalFieldOf("faces", List.of()).forGetter(AssemblyDiagnostic::faces),
            Ghost.CODEC.optionalFieldOf("ghost").forGetter(value -> Optional.ofNullable(value.ghost())),
            Arrow.CODEC.optionalFieldOf("arrow").forGetter(value -> Optional.ofNullable(value.arrow())),
            Frame.CODEC.optionalFieldOf("frame").forGetter(value -> Optional.ofNullable(value.frame()))
    ).apply(instance, (error, message, cells, faces, ghost, arrow, frame) -> new AssemblyDiagnostic(
            error ? Severity.ERROR : Severity.WARNING, message, cells, faces,
            ghost.orElse(null), arrow.orElse(null), frame.orElse(null))));

    static final Codec<List<AssemblyDiagnostic>> LIST_CODEC = CODEC.listOf(0, MAX_ENTRIES).validate(diagnostics ->
            diagnostics.stream().mapToInt(AssemblyDiagnostic::highlightCount).sum() <= MAX_HIGHLIGHTS
                    ? DataResult.success(diagnostics) : DataResult.error(() -> "Too many assembly diagnostic highlights"));

    public AssemblyDiagnostic {
        cells = List.copyOf(cells);
        faces = List.copyOf(faces);
    }

    public AssemblyDiagnostic(Severity severity, Component message, List<BlockPos> cells, List<CutFace> faces) {
        this(severity, message, cells, faces, null, null, null);
    }

    static AssemblyDiagnostic error(Component message) {
        return new AssemblyDiagnostic(Severity.ERROR, message, List.of(), List.of());
    }

    static AssemblyDiagnostic unpairedHalf(BlockPos pos) {
        return new AssemblyDiagnostic(Severity.ERROR, Component.translatable("assembly.blockspaceprogram.hull_unpaired_half"),
                List.of(pos), List.of());
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }

    @Nullable
    static Component firstError(List<AssemblyDiagnostic> diagnostics) {
        return diagnostics.stream().filter(AssemblyDiagnostic::isError).map(AssemblyDiagnostic::message)
                .findFirst().orElse(null);
    }

    static List<AssemblyDiagnostic> limited(List<AssemblyDiagnostic> diagnostics) {
        var sorted = diagnostics.stream().sorted(Comparator.comparing(AssemblyDiagnostic::severity)).limit(MAX_ENTRIES).toList();
        var limited = new ArrayList<AssemblyDiagnostic>(sorted.size());
        int remaining = MAX_HIGHLIGHTS;
        int reserved = (int) sorted.stream().filter(value -> value.highlightCount() > 0).count();
        for (var value : sorted) {
            if (value.highlightCount() > 0) {
                reserved--;
            }
            int faces = Math.min(value.faces.size(), remaining - reserved);
            int cells = Math.min(value.cells.size(), remaining - reserved - faces);
            limited.add(faces + cells == value.highlightCount() ? value : new AssemblyDiagnostic(value.severity,
                    value.message, value.cells.subList(0, cells), value.faces.subList(0, faces),
                    value.ghost, value.arrow, value.frame));
            remaining -= faces + cells;
        }
        return List.copyOf(limited);
    }

    private int highlightCount() {
        return cells.size() + faces.size();
    }

    public enum Severity { ERROR, WARNING }

    public record Ghost(RevolvedProfile profile, Style style, Vec3 axis) {
        private static final Codec<Ghost> CODEC = RecordCodecBuilder.<Ghost>create(instance -> instance.group(
                RevolvedShell.PROFILE_CODEC.fieldOf("profile").forGetter(Ghost::profile),
                Style.CODEC.fieldOf("style").forGetter(Ghost::style),
                Vec3.CODEC.fieldOf("axis").forGetter(Ghost::axis)
        ).apply(instance, Ghost::new)).validate(ghost -> ghost.profile().isFairingControlProfile()
                ? DataResult.success(ghost) : DataResult.error(() -> "Invalid fairing ghost profile"));
    }

    public record Arrow(Vec3 start, Direction direction, int blocks) {
        private static final Codec<Arrow> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Vec3.CODEC.fieldOf("start").forGetter(Arrow::start),
                Direction.CODEC.fieldOf("direction").forGetter(Arrow::direction),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("blocks").forGetter(Arrow::blocks)
        ).apply(instance, Arrow::new));
    }

    /** Opposite corners of a horizontal outline in the plane of the fairing base's top face. */
    public record Frame(BlockPos min, BlockPos max) {
        private static final Codec<Frame> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("min").forGetter(Frame::min),
                BlockPos.CODEC.fieldOf("max").forGetter(Frame::max)
        ).apply(instance, Frame::new));
    }
}
