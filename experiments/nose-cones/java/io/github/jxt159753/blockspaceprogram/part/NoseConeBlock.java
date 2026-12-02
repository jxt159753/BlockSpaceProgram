package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** The stored block provides the anchor and paint for a generated nose cone. */
public final class NoseConeBlock extends Block {
    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    public static final EnumProperty<DyeColor> COLOR = ConnectedHullBlock.COLOR;

    public NoseConeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(STYLE, Style.OGIVE).setValue(COLOR, DyeColor.WHITE));
    }

    public static boolean isMarker(BlockState state) {
        return state != null && state.getBlock() instanceof NoseConeBlock;
    }

    public static Appearance appearance(BlockState state) {
        return new Appearance(state.getValue(STYLE), state.getValue(COLOR));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STYLE, COLOR);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    public enum Style implements StringRepresentable {
        OGIVE(NoseConeProfile.OGIVE), CONE(NoseConeProfile.CONE), BLUNT(NoseConeProfile.BLUNT), DOME(NoseConeProfile.DOME);

        private final NoseConeProfile silhouette;
        private final String id;

        Style(NoseConeProfile silhouette) {
            this.silhouette = silhouette;
            id = name().toLowerCase(Locale.ROOT);
        }

        public NoseConeProfile silhouette() {
            return silhouette;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public record Appearance(Style style, DyeColor color) {
        public static final Codec<Appearance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StringRepresentable.fromEnum(Style::values).fieldOf("style").forGetter(Appearance::style),
                DyeColor.CODEC.fieldOf("color").forGetter(Appearance::color)
        ).apply(instance, Appearance::new));
    }
}
