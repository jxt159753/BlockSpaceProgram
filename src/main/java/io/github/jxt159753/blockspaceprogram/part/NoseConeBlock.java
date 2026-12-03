package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.Locale;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

/** The stored block provides the anchor and paint for a generated nose cone. */
public final class NoseConeBlock extends Block {
    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    public static final EnumProperty<DyeColor> COLOR = ConnectedHullBlock.COLOR;
    public static final BooleanProperty HIDDEN = BooleanProperty.create("hidden");
    private static BiPredicate<Level, BlockPos> inSubLevel = (level, pos) -> false;

    public NoseConeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(STYLE, Style.OGIVE).setValue(COLOR, DyeColor.WHITE)
                .setValue(HIDDEN, false));
    }

    public static boolean isMarker(BlockState state) {
        return state != null && state.getBlock() instanceof NoseConeBlock;
    }

    public static boolean isVisible(BlockState state) {
        return isMarker(state) && !state.getValue(HIDDEN);
    }

    private static boolean isHidden(BlockState state) {
        return isMarker(state) && state.getValue(HIDDEN);
    }

    public static BlockState visibleState(BlockState state) {
        return isHidden(state) ? state.setValue(HIDDEN, false) : state;
    }

    public static void setSubLevelLookup(BiPredicate<Level, BlockPos> lookup) {
        inSubLevel = lookup;
    }

    public static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            chunk.findBlocks(NoseConeBlock::isHidden, (pos, state) -> {
                if (!inSubLevel.test(level, pos)) {
                    level.scheduleTick(pos, state.getBlock(), 1);
                }
            });
        }
    }

    public static Appearance appearance(BlockState state) {
        return new Appearance(state.getValue(STYLE), state.getValue(COLOR));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STYLE, COLOR, HIDDEN);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var below = context.getClickedPos().below();
        var state = level.getBlockState(below);
        return context.getClickedFace() == Direction.UP && !state.canBeReplaced() && !state.is(BlockSpaceProgram.HULL_BOUNDARY)
                && !isMarker(state) && !(state.getBlock() instanceof InterstageShroudBlock)
                && (!FairingPanelBlock.isPanel(state) || FairingPanelBlock.isSmooth(state))
                && BakingTableBlock.canCopyBlock(level, below, state)
                ? defaultBlockState() : null;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        if (level instanceof ServerLevel && isHidden(state) && !inSubLevel.test(level, pos)) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (isHidden(state) && !inSubLevel.test(level, pos)) {
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (isHidden(state)) {
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }

    public enum Style implements StringRepresentable {
        OGIVE(NoseConeProfile.OGIVE), CONE(NoseConeProfile.CONE), BLUNT(NoseConeProfile.BLUNT), DOME(NoseConeProfile.DOME);

        private final NoseConeProfile silhouette;
        private final String id;
        private static final Style[] ORDER = values();
        static final Codec<Style> CODEC = StringRepresentable.fromEnum(Style::values);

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
