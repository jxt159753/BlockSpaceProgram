package io.github.jxt159753.blockspaceprogram.client;

import com.google.common.cache.CacheBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.FairingPanelBlock;
import io.github.jxt159753.blockspaceprogram.part.FairingSlope;
import io.github.jxt159753.blockspaceprogram.part.FairingSlope.Cell;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class FairingPanelModel extends BakedModelWrapper<BakedModel> {
    static final Direction[] SIDES = Direction.values();
    static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final ModelProperty<Map<Direction, List<BakedQuad>>> QUADS = new ModelProperty<>();
    private final Map<Layout, Map<Direction, List<BakedQuad>>> meshes = CacheBuilder.newBuilder().maximumSize(1024)
            .<Layout, Map<Direction, List<BakedQuad>>>build().asMap();

    private FairingPanelModel(BakedModel original) {
        super(original);
    }

    @SubscribeEvent
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        var id = BlockSpaceProgram.FAIRING_PANEL.getId();
        var wrappers = new IdentityHashMap<BakedModel, FairingPanelModel>();
        event.getModels().replaceAll((key, original) -> key.id().equals(id)
                && !key.variant().equals(ModelResourceLocation.INVENTORY_VARIANT)
                ? wrappers.computeIfAbsent(original, FairingPanelModel::new) : original);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        var sample = new Sample(level, pos, state);
        Profile center = profile(sample, 0, 0, 0);
        var neighbors = new EnumMap<Direction, Profile>(Direction.class);
        int covered = 0;
        for (var side : SIDES) {
            int x = side.getStepX(), y = side.getStepY(), z = side.getStepZ();
            var neighbor = sample.state(x, y, z);
            if (sample.panel(x, y, z)) {
                neighbors.put(side, profile(sample, x, y, z));
            } else if (neighbor.canOcclude() && Block.isShapeFullBlock(
                    neighbor.getFaceOcclusionShape(level, pos.relative(side), side.getOpposite()))) {
                covered |= 1 << side.ordinal();
            }
        }
        var layout = new Layout(center, Map.copyOf(neighbors), covered);
        return data.derive().with(QUADS, meshes.computeIfAbsent(layout, key ->
                FairingPanelMesh.bake(key, originalModel.getParticleIcon()))).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        if (state != null && FairingPanelBlock.isHidden(state)) {
            return List.of();
        }
        var quads = data.get(QUADS);
        if (quads == null) {
            return originalModel.getQuads(state, side, random, data, renderType);
        }
        return side == null ? List.of() : quads.getOrDefault(side, List.of());
    }

    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
        // Like rounded tanks, the inset surfaces take light from the neighboring cell.
        return TriState.FALSE;
    }

    private static Profile profile(Sample sample, int x, int y, int z) {
        FairingSlope.Neighborhood local = sample.neighborhood(x, y, z);
        int connected = 0;
        int slopes = 0;
        for (int i = 0; i < HORIZONTAL.length; i++) {
            var side = HORIZONTAL[i];
            int dx = side.getStepX(), dz = side.getStepZ();
            if (local.at(dx, 0, dz) == Cell.PANEL) {
                connected |= 1 << i;
            }
            slopes |= FairingSlope.find(local, dx, dz, 1).ordinal() << (3 * i);
            slopes |= FairingSlope.find(local, dx, dz, -1).ordinal() << (3 * (i + 4));
        }
        boolean rounded = sample.rounded(x, y, z);
        return new Profile(rounded, connected, slopes, rounded ? cornerJoins(sample, x, y, z) : List.of());
    }

    private static List<CornerJoin> cornerJoins(Sample sample, int x, int y, int z) {
        var joins = new ArrayList<CornerJoin>();
        // A corner can sweep into the next row of panels as the outline tapers inward.
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                for (int ox = 0; ox <= 2; ox++) {
                    for (int oz = 0; oz <= 2; oz++) {
                        int cx = x + sx * ox, cz = z + sz * oz;
                        if (!sample.rounded(cx, y, cz) || sample.panel(cx + sx, y, cz) || sample.panel(cx, y, cz + sz)
                                || !sample.panel(cx - sx, y, cz) || !sample.panel(cx, y, cz - sz)) {
                            continue;
                        }
                        var local = sample.neighborhood(cx, y, cz);
                        for (int step = -1; step <= 1; step += 2) {
                            var slope = FairingSlope.find(local, sx, 0, step);
                            int setback = slope == FairingSlope.SHALLOW_START ? 2 : 1;
                            if (slope == FairingSlope.VERTICAL || slope == FairingSlope.SHALLOW_END
                                    || ox > setback || oz > setback || slope != FairingSlope.find(local, 0, sz, step)) {
                                continue;
                            }
                            int tx = cx - sx * setback, tz = cz - sz * setback;
                            int ty = y + (slope == FairingSlope.STEEP_START ? 2 : 1) * step;
                            if (!sample.rounded(tx, ty, tz) || sample.panel(tx + sx, ty, tz) || sample.panel(tx, ty, tz + sz)) {
                                continue;
                            }
                            boolean narrow = sample.absent(tx - sx, ty, tz) || sample.absent(tx, ty, tz - sz);
                            joins.add(new CornerJoin(sx * ox, sz * oz, sx, sz, step > 0, slope,
                                    narrow ? 0.5 / setback : 0));
                        }
                    }
                }
            }
        }
        return List.copyOf(joins);
    }

    record Layout(Profile center, Map<Direction, Profile> neighbors, int covered) {}

    record CornerJoin(int x, int z, int sx, int sz, boolean upper, FairingSlope slope, double radiusLossPerBlock) {
        boolean matches(double nx, double nz) {
            return nx * sx > 0 && nz * sz > 0;
        }
    }

    record Profile(boolean rounded, int connected, int slopes, List<CornerJoin> joins) {
        private static final FairingSlope[] SLOPES = FairingSlope.values();

        FairingSlope slope(int edge, boolean upper) {
            return SLOPES[(slopes >>> (3 * (edge + (upper ? 0 : 4)))) & 7];
        }
    }

    private static final class Sample {
        private final BlockAndTintGetter level;
        private final BlockPos origin;
        private final BlockState[] states = new BlockState[125];
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        Sample(BlockAndTintGetter level, BlockPos origin, BlockState center) {
            this.level = level;
            this.origin = origin;
            states[62] = center;
        }

        BlockState state(int x, int y, int z) {
            if (!inside(x, y, z)) {
                return Blocks.AIR.defaultBlockState();
            }
            int index = ((y + 2) * 5 + z + 2) * 5 + x + 2;
            var state = states[index];
            if (state == null) {
                state = level.getBlockState(cursor.setWithOffset(origin, x, y, z));
                states[index] = state;
            }
            return state;
        }

        boolean panel(int x, int y, int z) {
            var state = state(x, y, z);
            return FairingPanelBlock.isPanel(state) && !FairingPanelBlock.isHidden(state);
        }

        boolean rounded(int x, int y, int z) {
            var state = state(x, y, z);
            return panel(x, y, z) && state.getValue(FairingPanelBlock.SHAPE) != Shape.SQUARE;
        }

        boolean absent(int x, int y, int z) {
            return inside(x, y, z) && !panel(x, y, z);
        }

        FairingSlope.Neighborhood neighborhood(int x, int y, int z) {
            return (dx, dy, dz) -> {
                var state = state(x + dx, y + dy, z + dz);
                return panel(x + dx, y + dy, z + dz) ? Cell.PANEL
                        : state.isAir() || FairingPanelBlock.isHidden(state) ? Cell.AIR : Cell.OTHER;
            };
        }

        private static boolean inside(int x, int y, int z) {
            return Math.abs(x) <= 2 && Math.abs(y) <= 2 && Math.abs(z) <= 2;
        }
    }
}
