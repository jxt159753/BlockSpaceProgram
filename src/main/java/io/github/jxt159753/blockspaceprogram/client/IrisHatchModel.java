package io.github.jxt159753.blockspaceprogram.client;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.DockingInterfaceModel.Point;
import io.github.jxt159753.blockspaceprogram.client.DockingInterfaceModel.Profile;
import io.github.jxt159753.blockspaceprogram.client.DockingInterfaceModel.Vertex;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock.Piece;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.IrisHatch;
import io.github.jxt159753.blockspaceprogram.part.NozzleSquare;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class IrisHatchModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<List<BakedQuad>> MESH = new ModelProperty<>();
    private final Map<Mesh, List<BakedQuad>> cache;
    private final TextureAtlasSprite frame;
    private final TextureAtlasSprite blades;

    private IrisHatchModel(BakedModel model, Map<Mesh, List<BakedQuad>> cache, TextureAtlasSprite blades) {
        super(model);
        this.cache = cache;
        this.frame = model.getParticleIcon(ModelData.EMPTY);
        this.blades = blades;
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var cache = new ConcurrentHashMap<Mesh, List<BakedQuad>>();
        var blades = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/iris_hatch")));
        for (var state : BlockSpaceProgram.DOCKING_INTERFACE.get().getStateDefinition().getPossibleStates()) {
            if (DockingInterfaceBlock.isHatch(state)) {
                event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                        (key, model) -> new IrisHatchModel(model, cache, blades));
            }
        }
    }

    record Frame(NozzleSquare layout, Shape shape) {
        static Frame at(Function<BlockPos, BlockState> lookup, BlockPos pos, BlockState state) {
            var layout = IrisHatch.layout(lookup, pos, state);
            var shape = state.getValue(DockingInterfaceBlock.PROFILE);
            var axis = state.getValue(FACING).getAxis();
            for (int i = 0; i < layout.size(); i++) {
                for (int j = 0; j < layout.size(); j++) {
                    var cell = pos.relative(IrisHatch.right(axis), i - layout.column())
                            .relative(IrisHatch.up(axis), j - layout.row());
                    if (lookup.apply(cell).getValue(DockingInterfaceBlock.PROFILE) != shape) {
                        return new Frame(layout, Shape.ROUNDED);
                    }
                }
            }
            return new Frame(layout, shape);
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        boolean preview = level instanceof PartBlockView || level instanceof ShipWrenchClient.ProposedBlockView;
        var rings = WorldHullShells.rings();
        var group = preview ? Frame.at(level::getBlockState, pos, state) : rings == null ? null : rings.frame(pos);
        if (group == null) group = new Frame(new NozzleSquare(1, 0, 0), state.getValue(DockingInterfaceBlock.PROFILE));
        var mesh = new Mesh(group, state.getValue(FACING).getAxis(),
                preview && state.getValue(DockingInterfaceBlock.MODE) == DockingInterfaceBlock.Mode.CLOSED);
        return data.derive().with(MESH, cache.computeIfAbsent(mesh, key -> key.build(frame, blades))).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType layer) {
        var mesh = data.get(MESH);
        if (mesh == null) return originalModel.getQuads(state, side, random, data, layer);
        return side == null ? mesh : List.of();
    }

    /** Use the same contour and edge samples as the docking ring, down to the shared vertices. */
    private record Mesh(Frame frame, Direction.Axis axis, boolean closedPreview) {
        List<BakedQuad> build(TextureAtlasSprite rim, TextureAtlasSprite blades) {
            var group = frame.layout();
            int size = group.size();
            int u = axis == Direction.Axis.X ? group.row() : group.column();
            int v = axis == Direction.Axis.X ? group.column() : group.row();
            int mask = (u > 0 ? 1 : 0) | (u < size - 1 ? 2 : 0) | (v > 0 ? 4 : 0) | (v < size - 1 ? 8 : 0);
            var piece = new Piece(size, 2 * u + 1 - size, 2 * v + 1 - size, true);
            var normal = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
            var profile = new Profile(normal, mask, frame.shape() != Shape.SQUARE, frame.shape() == Shape.SMOOTH ? piece : null);
            var quads = new ArrayList<BakedQuad>();
            var builder = new QuadBakingVertexConsumer();
            builder.setShade(true);
            for (int side = 0; side < 4; ++side) {
                if ((mask & 1 << side) != 0) continue;
                for (int step = 0; step < 8; step++) {
                    var a = edge(profile, side, step);
                    var b = edge(profile, side, step + 1);
                    var c = inner(profile, piece, b);
                    var d = inner(profile, piece, a);
                    double s = step / 8.0, t = (step + 1) / 8.0;
                    quads.add(profile.quad(builder, rim, true, new Vertex(a.front(), s, 0), new Vertex(b.front(), t, 0),
                            new Vertex(c.front(), t, 1), new Vertex(d.front(), s, 1)));
                    quads.add(profile.quad(builder, rim, true, new Vertex(d.back(), s, 1), new Vertex(c.back(), t, 1),
                            new Vertex(b.back(), t, 0), new Vertex(a.back(), s, 0)));
                    quads.add(profile.wall(builder, rim, a, b));
                    quads.add(profile.wall(builder, rim, c, d));
                    // A blueprint or a static mesh has no block entity to animate the aperture.
                    if (closedPreview) {
                        var center = new Vertex(profile.position(-piece.u() / 2.0, -piece.v() / 2.0, 0), 0.5, 0.5);
                        var first = blade(d);
                        var second = blade(c);
                        quads.add(profile.quad(builder, blades, false, first, second, center, center));
                        quads.add(profile.quad(builder, blades, false, second, first, center, center));
                    }
                }
            }
            return List.copyOf(quads);
        }

        private static Point edge(Profile profile, int side, int step) {
            double t = step / 8.0 - 0.5;
            return switch (side) {
                case 0 -> profile.point(-0.5, -t);
                case 1 -> profile.point(0.5, t);
                case 2 -> profile.point(t, -0.5);
                default -> profile.point(-t, 0.5);
            };
        }

        private static Point inner(Profile profile, Piece piece, Point point) {
            double u = piece.u() / 2.0, v = piece.v() / 2.0;
            double x = point.x() - 0.5 + u, y = point.y() - 0.5 + v;
            // A small overlap hides the seam between the frame and the independently animated blades.
            double scale = (piece.size() * 0.5 - 0.13) / Math.hypot(x, y);
            double px = x * scale - u, py = y * scale - v;
            return new Point(profile.position(px, py, 0.5), profile.position(px, py, -0.5),
                    point.x(), point.y(), x / piece.size() + 0.5, y / piece.size() + 0.5);
        }

        private static Vertex blade(Point p) {
            Vec3 center = p.front().lerp(p.back(), 0.5);
            return new Vertex(center, p.u(), p.v());
        }
    }
}
