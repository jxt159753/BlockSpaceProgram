package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.WorldHullRegions.Visibility;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.client.model.geometry.StandaloneGeometryBakingContext;
import net.neoforged.neoforge.client.model.obj.ObjLoader;
import net.neoforged.neoforge.client.model.obj.ObjModel;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class FuelTankModel extends BakedModelWrapper<BakedModel> {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int FLAT_PROFILE = 0;
    private static final int ROUNDED_PROFILE = 16;
    private static final int DISCONNECTED = -1;
    private static final ModelProperty<Layout> LAYOUT = new ModelProperty<>();
    private static final Layout HIDDEN = new Layout(null, null, null, false);

    private final Map<String, BakedModel> parts;
    private final Layout standaloneSquare;
    private final Layout standaloneRounded;

    private FuelTankModel(BakedModel empty, Map<String, BakedModel> parts) {
        super(empty);
        this.parts = Map.copyOf(parts);
        standaloneSquare = standalone(FLAT_PROFILE);
        standaloneRounded = standalone(ROUNDED_PROFILE);
    }

    @SubscribeEvent
    public static void registerLoader(ModelEvent.RegisterGeometryLoaders event) {
        IGeometryLoader<Geometry> loader = (json, context) -> new Geometry(ObjLoader.INSTANCE.read(json, context));
        event.register(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "fuel_tank"), loader);
    }

    @SubscribeEvent
    public static void registerColor(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> tint == 0 ? state.getValue(FuelTankBlock.COLOR).getTextureDiffuseColor() : -1,
                BlockSpaceProgram.FUEL_TANK.get(), BlockSpaceProgram.SEPARATOR_TANK.get());
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (state.getRenderShape() == RenderShape.INVISIBLE) {
            return data;
        }
        var visibility = WorldHullShells.visibility(level);
        if (visibility.hides(pos, state)) {
            return data.derive().with(LAYOUT, HIDDEN).build();
        }
        int sides = horizontalMask(level, pos, state, visibility);
        int profile = profile(state, sides);
        var above = pos.above();
        var below = pos.below();
        var upper = visibleNeighbor(level, above, visibility);
        var lower = visibleNeighbor(level, below, visibility);
        boolean top = profile != connectedProfile(level, above, state, upper, Direction.UP, visibility);
        boolean bottom = profile != connectedProfile(level, below, state, lower, Direction.DOWN, visibility);
        boolean topCap = top && !coversFace(level, above, upper, Direction.DOWN);
        boolean bottomCap = bottom && !coversFace(level, below, lower, Direction.UP);
        var layout = tank(profile, sides, (top ? 1 : 0) | (bottom ? 2 : 0),
                PartConnectorBlock.separationNormal(state), topCap, bottomCap);
        return data.derive().with(LAYOUT, layout).build();
    }

    private static int horizontalMask(BlockAndTintGetter level, BlockPos pos, BlockState state, Visibility visibility) {
        int sides = 0;
        for (int i = 0; i < HORIZONTAL.length; i++) {
            var side = HORIZONTAL[i];
            if (connects(state, visibleNeighbor(level, pos.relative(side), visibility), side)) {
                sides |= 1 << i;
            }
        }
        return sides;
    }

    private static int connectedProfile(BlockAndTintGetter level, BlockPos pos, BlockState state, BlockState neighbor,
            Direction side, Visibility visibility) {
        if (!connects(state, neighbor, side)) {
            return DISCONNECTED;
        }
        int profile = FuelTankBlock.shape(neighbor) == FuelTankBlock.Shape.SQUARE
                ? FLAT_PROFILE : profile(neighbor, horizontalMask(level, pos, neighbor, visibility));
        // A half cylinder has a mounting shoe only when the cut faces away from its one neighbor.
        // Keep the exposed cap where that shoe starts or stops in a vertical stack.
        int mask = profile & ~ROUNDED_PROFILE;
        if (Integer.bitCount(mask) == 1) {
            var end = HORIZONTAL[Integer.numberOfTrailingZeros(mask)].getOpposite();
            if ((PartConnectorBlock.separationNormal(state) == end) != (PartConnectorBlock.separationNormal(neighbor) == end)) {
                return DISCONNECTED;
            }
        }
        return profile;
    }

    private static BlockState visibleNeighbor(BlockAndTintGetter level, BlockPos pos, Visibility visibility) {
        var state = level.getBlockState(pos);
        return visibility.hides(pos, state) ? Blocks.AIR.defaultBlockState() : state;
    }

    private static boolean connects(BlockState state, BlockState neighbor, Direction side) {
        return neighbor.getRenderShape() != RenderShape.INVISIBLE && FuelTankBlock.connects(state, neighbor, side);
    }

    private static int profile(BlockState state, int sides) {
        if (FuelTankBlock.shape(state) == FuelTankBlock.Shape.SQUARE || Integer.bitCount(sides) >= 3
                || sides == 0b0101 || sides == 0b1010) {
            return FLAT_PROFILE;
        }
        return ROUNDED_PROFILE | sides;
    }

    private static boolean coversFace(BlockAndTintGetter level, BlockPos pos, BlockState state, Direction face) {
        // Rounded tanks have an empty occlusion shape. Keep the neighbor's faces and omit our covered cap.
        return state.canOcclude() && Block.isShapeFullBlock(state.getFaceOcclusionShape(level, pos, face));
    }

    private Layout standalone(int profile) {
        return tank(profile, 0, 3, null, true, true);
    }

    private Layout tank(int profile, int sides, int bands, @Nullable Direction mark, boolean top, boolean bottom) {
        // A cut stays visible on adjacent walls and caps even when the marked face is covered.
        var suffix = mark == null ? "" : "_" + mark.getName();
        return new Layout(parts.get("wall_" + Integer.toHexString(profile | sides) + "_" + bands + suffix),
                top ? cap(profile, Direction.UP, mark) : null,
                bottom ? cap(profile, Direction.DOWN, mark) : null, profile != FLAT_PROFILE);
    }

    private BakedModel cap(int profile, Direction direction, @Nullable Direction mark) {
        String suffix = direction == mark ? "_marked" : "";
        if (mark != null && mark.getAxis().isHorizontal()) {
            suffix = "_" + mark.getName();
        }
        return parts.get("cap_" + Integer.toHexString(profile) + "_" + direction.getName() + suffix);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        var layout = layout(state, data);
        var part = side == Direction.UP ? layout.top() : side == Direction.DOWN ? layout.bottom() : layout.walls();
        return part == null ? List.of() : part.getQuads(state, side, random, data, renderType);
    }

    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
        return layout(state, data).curved() ? TriState.FALSE : super.useAmbientOcclusion(state, data, renderType);
    }

    private Layout layout(@Nullable BlockState state, ModelData data) {
        if (state != null && state.getRenderShape() == RenderShape.INVISIBLE) {
            return HIDDEN;
        }
        var layout = data.get(LAYOUT);
        if (layout != null) {
            return layout;
        }
        if (state == null) {
            return standaloneSquare;
        }
        int profile = profile(state, 0);
        var mark = PartConnectorBlock.separationNormal(state);
        if (mark != null) {
            return tank(profile, 0, 3, mark, true, true);
        }
        return profile == FLAT_PROFILE ? standaloneSquare : standaloneRounded;
    }

    private record Layout(@Nullable BakedModel walls, @Nullable BakedModel top, @Nullable BakedModel bottom, boolean curved) {}

    private static BakedModel outsideLighting(BakedModel model) {
        // Light the inset wall from the side it faces. The tank itself blocks light across the cell.
        var faces = new EnumMap<Direction, List<BakedQuad>>(Direction.class);
        var random = RandomSource.create(0);
        for (var side : Direction.values()) {
            faces.put(side, new ArrayList<>(model.getQuads(null, side, random, ModelData.EMPTY, null)));
        }
        for (var quad : model.getQuads(null, null, random, ModelData.EMPTY, null)) {
            faces.get(quad.getDirection()).add(quad);
        }
        return new BakedModelWrapper<>(model) {
            @Override
            public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                    ModelData data, @Nullable RenderType renderType) {
                return faces.getOrDefault(side, List.of());
            }
        };
    }

    private record Geometry(ObjModel obj) implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
                Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
            var parts = new HashMap<String, BakedModel>();
            var visibility = new Object2BooleanOpenHashMap<String>();
            obj.getRootComponentNames().forEach(name -> visibility.put(name, false));
            var singleGroup = StandaloneGeometryBakingContext.builder(context).withVisibleComponents(visibility)
                    .build(obj.modelLocation);
            var empty = obj.bake(singleGroup, baker, sprites, state, overrides);
            for (String name : obj.getRootComponentNames()) {
                if (context.isComponentVisible(name, true)) {
                    visibility.put(name, true);
                    var part = obj.bake(singleGroup, baker, sprites, state, overrides);
                    // Curved wall groups have the ROUNDED_PROFILE bit in their two-digit hex key.
                    parts.put(name, name.startsWith("wall_") && name.indexOf('_', 5) == 7
                            ? outsideLighting(part) : part);
                    visibility.put(name, false);
                }
            }
            return new FuelTankModel(empty, parts);
        }
    }
}
