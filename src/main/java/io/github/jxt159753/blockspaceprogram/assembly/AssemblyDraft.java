package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public record AssemblyDraft(ShipDesign design, boolean loadFailed) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AssemblyDraft EMPTY = new AssemblyDraft(ShipDesign.EMPTY, false);

    // Removing a hull branch can leave a layout without a command node. It still belongs in the draft.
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
                ShipDesign design = CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).getOrThrow();
                return new AssemblyDraft(design, false);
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
            return CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), draft.design()).getOrThrow();
        }
    };

    public static AttachmentType<AssemblyDraft> attachmentType() {
        return AttachmentType.builder(() -> EMPTY).serialize(SERIALIZER).copyOnDeath()
                .copyHandler((draft, holder, registries) -> draft).build();
    }
}
