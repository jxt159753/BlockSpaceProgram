package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** The stored block provides the anchor and paint for a generated nose cone. */
public final class NoseConeBlock extends ShellMarkerBlock {
    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    public static final EnumProperty<DyeColor> COLOR = ConnectedHullBlock.COLOR;

    public NoseConeBlock(Properties properties) {
        super(properties, Direction.UP);
        registerDefaultState(defaultBlockState().setValue(STYLE, Style.OGIVE).setValue(COLOR, DyeColor.WHITE));
    }

    public static boolean isVisibleNose(BlockState state) {
        return isVisible(state) && state.getBlock() instanceof NoseConeBlock;
    }

    public static Appearance appearance(BlockState state) {
        return new Appearance(state.getValue(STYLE), state.getValue(COLOR));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STYLE, COLOR);
    }

    public enum Style implements StringRepresentable {
        OGIVE(NoseConeProfile.OGIVE), CONE(NoseConeProfile.CONE), BLUNT(NoseConeProfile.BLUNT), DOME(NoseConeProfile.DOME);

        private final NoseConeProfile silhouette;
        private final String id;
        private static final Style[] ORDER = values();
        public static final Codec<Style> CODEC = StringRepresentable.fromEnum(Style::values);

        Style(NoseConeProfile silhouette) {
            this.silhouette = silhouette;
            id = name().toLowerCase(Locale.ROOT);
        }

        public NoseConeProfile silhouette() {
            return silhouette;
        }

        public Style next() {
            return ORDER[(ordinal() + 1) % ORDER.length];
        }

        public Component label() {
            return Component.translatable("nose_cones.blockspaceprogram.style." + id);
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public record Appearance(Style style, DyeColor color) {
        public static final Codec<Appearance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Style.CODEC.fieldOf("style").forGetter(Appearance::style),
                DyeColor.CODEC.fieldOf("color").forGetter(Appearance::color)
        ).apply(instance, Appearance::new));
    }
}
