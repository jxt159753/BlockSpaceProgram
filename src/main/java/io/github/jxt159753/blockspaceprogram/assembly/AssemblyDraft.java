package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public record AssemblyDraft(ShipDesign design, boolean loadFailed, Editor editor) {
    private static final String EDITOR_KEY = "editor";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AssemblyDraft EMPTY = new AssemblyDraft(ShipDesign.EMPTY, false);

    public AssemblyDraft(ShipDesign design, boolean loadFailed) {
        this(design, loadFailed, Editor.EMPTY);
    }

    // A layout can be edited before a command node is installed.
    private static final Codec<ShipDesign> CODEC = Codec.either(ShipDesign.FLIGHT_CODEC,
            Codec.intRange(2, ShipDesign.MAX_STAGES).fieldOf("empty_stages").codec())
            .xmap(saved -> saved.map(Function.identity(), stages -> new ShipDesign(List.of(), List.of(), stages)),
                    design -> design.nodes().isEmpty() ? Either.right(design.stageCount()) : Either.left(design))
            .validate(design -> design.withinAssemblyLimits() ? DataResult.success(design)
                    : DataResult.error(() -> "Assembly draft exceeds design limits"));

    static final IAttachmentSerializer<Tag, AssemblyDraft> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public AssemblyDraft read(IAttachmentHolder holder, Tag tag, HolderLookup.Provider registries) {
            try {
                var context = registries.createSerializationContext(NbtOps.INSTANCE);
                ShipDesign design = CODEC.parse(context, tag).getOrThrow();
                var savedEditor = tag instanceof CompoundTag data ? data.get(EDITOR_KEY) : null;
                Editor editor = savedEditor == null ? Editor.EMPTY : Editor.CODEC.parse(context, savedEditor).getOrThrow();
                if (design.hasHull() && (!(savedEditor instanceof CompoundTag data) || !data.contains("diagnostics"))) {
                    // Older drafts stored only a single error and nose obstruction positions.
                    editor = new Editor(editor.settings(), AssemblyHullEditor.diagnose(
                            new AssemblyHullEditor.Grid(design), editor.settings()));
                }
                return new AssemblyDraft(design, false, editor);
            } catch (RuntimeException error) {
                LOGGER.warn("Failed to read saved assembly design: {}", error.getMessage());
                return new AssemblyDraft(ShipDesign.EMPTY, true);
            }
        }

        @Nullable
        @Override
        public Tag write(AssemblyDraft draft, HolderLookup.Provider registries) {
            if (draft.design().equals(ShipDesign.EMPTY)) {
                return null;
            }
            var context = registries.createSerializationContext(NbtOps.INSTANCE);
            Tag tag = CODEC.encodeStart(context, draft.design()).getOrThrow();
            if (tag instanceof CompoundTag data && !draft.editor().equals(Editor.EMPTY)) {
                data.put(EDITOR_KEY, Editor.CODEC.encodeStart(context, draft.editor()).getOrThrow());
            }
            return tag;
        }
    };

    public static AttachmentType<AssemblyDraft> attachmentType() {
        return AttachmentType.builder(() -> EMPTY).serialize(SERIALIZER).copyOnDeath()
                .copyHandler((draft, holder, registries) -> draft).build();
    }

    @SubscribeEvent
    private static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            flush(player);
        }
    }

    @SubscribeEvent
    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            flush(player);
        }
    }

    @SubscribeEvent
    private static void stopping(ServerStoppingEvent event) {
        event.getServer().getPlayerList().getPlayers().forEach(AssemblyDraft::flush);
    }

    private static void flush(ServerPlayer player) {
        if (player.containerMenu instanceof AssemblyMenu menu) {
            menu.flushDraft(player);
        }
    }

    record Seam(BlockPos position, Axis axis) {
        private static final Codec<Seam> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("position").forGetter(Seam::position),
                Axis.CODEC.fieldOf("axis").forGetter(Seam::axis)
        ).apply(instance, Seam::new));
    }

    public record Editor(AssemblyHullEditor.Settings settings, List<AssemblyDiagnostic> diagnostics) {
        static final Editor EMPTY = new Editor(AssemblyHullEditor.Settings.EMPTY, List.of());
        private static final Codec<Editor> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.optionalFieldOf("anchor").forGetter(editor -> Optional.ofNullable(editor.settings().anchor())),
                Seam.CODEC.listOf().optionalFieldOf("seams", List.of()).forGetter(editor -> editor.settings().seams()
                        .entrySet().stream().map(entry -> new Seam(entry.getKey(), entry.getValue())).toList()),
                BlockPos.CODEC.listOf().optionalFieldOf("disabled_interstages", List.of())
                        .forGetter(editor -> List.copyOf(editor.settings().disabledInterstages())),
                AssemblyDiagnostic.LIST_CODEC.optionalFieldOf("diagnostics").forGetter(editor -> Optional.of(editor.diagnostics()))
        ).apply(instance, (anchor, seams, disabled, diagnostics) -> new Editor(
                new AssemblyHullEditor.Settings(anchor.orElse(null), seams.stream().collect(
                        Collectors.toMap(Seam::position, Seam::axis)), Set.copyOf(disabled)), diagnostics.orElse(List.of()))));

        @Nullable Component layoutError() {
            return AssemblyDiagnostic.firstError(diagnostics);
        }

        Editor withCurrentShellObstructions(ShipDesign design) {
            var updated = new ArrayList<>(MarkerShellAssembly.obstructionDiagnostics(design));
            diagnostics.stream().filter(value -> !MarkerShellAssembly.isObstruction(value)).forEach(updated::add);
            var limited = AssemblyDiagnostic.limited(updated);
            return limited.equals(diagnostics) ? this : new Editor(settings, limited);
        }

        static Editor fromBlueprint(AssemblyHullEditor.Grid grid) {
            var settings = AssemblyHullEditor.Settings.fromBlueprint(grid);
            var warnings = AssemblyHullEditor.diagnose(grid, settings).stream().filter(value -> !value.isError()).toList();
            return new Editor(settings, warnings).withCurrentShellObstructions(grid.design());
        }
    }
}
