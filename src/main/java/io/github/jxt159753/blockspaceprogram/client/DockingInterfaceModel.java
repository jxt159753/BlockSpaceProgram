package io.github.jxt159753.blockspaceprogram.client;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock.Piece;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class DockingInterfaceModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<List<BakedQuad>> MESH = new ModelProperty<>();
    private final Map<Profile, List<BakedQuad>> meshes;
    private final TextureAtlasSprite front;
    private final TextureAtlasSprite links;
    private final TextureAtlasSprite ring;
    private final TextureAtlasSprite wall;
    private final TextureAtlasSprite back;

    private DockingInterfaceModel(BakedModel original, TextureAtlasSprite front, TextureAtlasSprite links,
            TextureAtlasSprite ring, TextureAtlasSprite back, Map<Profile, List<BakedQuad>> meshes) {
        super(original);
        this.front = front;
        this.links = links;
        this.ring = ring;
        this.back = back;
        this.wall = original.getParticleIcon(ModelData.EMPTY);
        this.meshes = meshes;
    }

    @SubscribeEvent
    public static void registerColor(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> state.getValue(ConnectedHullBlock.COLOR).getTextureDiffuseColor(),
                BlockSpaceProgram.DOCKING_INTERFACE.get());
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var meshes = new ConcurrentHashMap<Profile, List<BakedQuad>>();
        var front = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/docking_interface_front")));
        var links = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/docking_interface_links")));
        var back = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/connector_back")));
        var ring = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/docking_ring")));
        for (var state : BlockSpaceProgram.DOCKING_INTERFACE.get().getStateDefinition().getPossibleStates()) {
            if (DockingInterfaceBlock.isHatch(state)) continue;
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                    (key, model) -> new DockingInterfaceModel(model, front, links, ring, back, meshes));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        Direction facing = state.getValue(FACING);
        var shape = state.getValue(DockingInterfaceBlock.PROFILE);
        int mask = connections(level, pos, facing);
        if (mask == 0 && shape == Shape.SQUARE
                && state.getValue(ConnectedHullBlock.COLOR) == net.minecraft.world.item.DyeColor.WHITE) {
            return data;
        }
        Piece piece = null;
        if (shape == Shape.SMOOTH) {
            var rings = WorldHullShells.rings();
            if (level instanceof PartBlockView part) piece = part.dockingPiece(pos);
            else if (level instanceof ShipWrenchClient.ProposedBlockView preview) piece = preview.pieces().get(pos);
            else if (rings != null) piece = rings.at(pos);
        }
        var profile = new Profile(facing, mask, shape != Shape.SQUARE, piece);
        return data.derive().with(MESH, meshes.computeIfAbsent(profile, this::build)).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType type) {
        var mesh = data.get(MESH);
        if (mesh == null) return originalModel.getQuads(state, side, random, data, type);
        return side == null ? mesh : List.of();
    }

    static int connections(BlockAndTintGetter level, BlockPos pos, Direction facing) {
        Direction u = facing.getAxis() == Direction.Axis.X ? Direction.UP : Direction.EAST;
        Direction v = facing.getAxis() == Direction.Axis.Z ? Direction.UP : Direction.SOUTH;
        int mask = 0;
        for (int i = 0; i < 4; ++i) {
            var adjacent = level.getBlockState(pos.relative(i < 2 ? u : v, (i & 1) == 0 ? -1 : 1));
            if (DockingInterfaceBlock.isPort(adjacent) && adjacent.getValue(FACING) == facing) mask |= 1 << i;
        }
        return mask;
    }

    // The profile grid uses -u,+u,-v,+v. The seal atlas uses top,right,bottom,left.
    static int sealTile(int mask) {
        return (mask >> 3) | (mask & 6) | ((mask & 1) << 3);
    }

    private List<BakedQuad> build(Profile profile) {
        var mesh = new ArrayList<BakedQuad>();
        int steps = profile.curved ? 8 : 1;
        int tile = sealTile(profile.mask);
        var face = profile.piece != null ? ring : tile == 0 ? front : links;
        var grid = new Point[steps + 1][steps + 1];
        for (int x = 0; x <= steps; x++) {
            for (int y = 0; y <= steps; y++) {
                Point point = profile.point((double) x / steps - 0.5, (double) y / steps - 0.5);
                grid[x][y] = profile.piece == null && tile != 0 ? point.seal(tile) : point;
            }
        }
        var builder = new QuadBakingVertexConsumer();
        builder.setShade(true);
        for (int x = 0; x < steps; x++) {
            for (int y = 0; y < steps; y++) {
                var a = grid[x][y];
                var b = grid[x + 1][y];
                var c = grid[x + 1][y + 1];
                var d = grid[x][y + 1];
                mesh.add(profile.quad(builder, face, false, a.top(), b.top(), c.top(), d.top()));
                mesh.add(profile.quad(builder, back, true, d.bottom(), c.bottom(), b.bottom(), a.bottom()));
                if (x == 0 && (profile.mask & 1) == 0) mesh.add(profile.wall(builder, wall, d, a));
                if (x == steps - 1 && (profile.mask & 2) == 0) mesh.add(profile.wall(builder, wall, b, c));
                if (y == 0 && (profile.mask & 4) == 0) mesh.add(profile.wall(builder, wall, a, b));
                if (y == steps - 1 && (profile.mask & 8) == 0) mesh.add(profile.wall(builder, wall, c, d));
            }
        }
        return List.copyOf(mesh);
    }

    record Point(Vec3 front, Vec3 back, double x, double y, double u, double v) {
        Point seal(int tile) {
            // quad() flips V. Keep all samples inside the selected 1/4 by 1/4 cell.
            return new Point(front, back, x, y, (tile % 4 + 0.004 + u * 0.992) / 4,
                    (3 - tile / 4 + 0.004 + v * 0.992) / 4);
        }

        Vertex top() { return new Vertex(front, u, v); }
        Vertex bottom() { return new Vertex(back, x, y); }
    }

    record Vertex(Vec3 pos, double u, double v) {}

    record Profile(Direction facing, int mask, boolean curved, @Nullable Piece piece) {
        Point point(double x, double y) {
            double px = x, py = y;
            double u = x, v = y;
            if (piece != null) {
                // Concentric square contours become circles. Every tile maps the same
                // shared grid vertices, including the inner edge of a hollow ring.
                double cx = piece.u() * 0.5, cy = piece.v() * 0.5;
                double dx = x + cx, dy = y + cy;
                double distance = Math.hypot(dx, dy);
                double scale = distance == 0 ? 0 : Math.max(Math.abs(dx), Math.abs(dy)) / distance;
                px = dx * scale - cx;
                py = dy * scale - cy;
                u = dx * scale / piece.size();
                v = dy * scale / piece.size();
            } else if (curved && (mask & (x < 0 ? 1 : 2)) == 0 && (mask & (y < 0 ? 4 : 8)) == 0) {
                double dx = Math.abs(x) - 0.125, dy = Math.abs(y) - 0.125;
                if (dx > 0 && dy > 0) {
                    double scale = Math.max(dx, dy) / Math.hypot(dx, dy);
                    px = Math.copySign(0.125 + dx * scale, x);
                    py = Math.copySign(0.125 + dy * scale, y);
                }
            }
            return new Point(position(px, py, 0.5), position(px, py, -0.5), x + 0.5, y + 0.5, u + 0.5, v + 0.5);
        }

        Vec3 position(double u, double v, double depth) {
            double w = depth * facing.getAxisDirection().getStep();
            return switch (facing.getAxis()) {
                case X -> new Vec3(w + 0.5, u + 0.5, v + 0.5);
                case Y -> new Vec3(u + 0.5, w + 0.5, v + 0.5);
                case Z -> new Vec3(u + 0.5, v + 0.5, w + 0.5);
            };
        }

        BakedQuad wall(QuadBakingVertexConsumer builder, TextureAtlasSprite sprite, Point a, Point b) {
            double u0 = a.x == b.x ? a.y : a.x, u1 = a.x == b.x ? b.y : b.x;
            return quad(builder, sprite, true, new Vertex(a.back, u0, 0), new Vertex(b.back, u1, 0),
                    new Vertex(b.front, u1, 1), new Vertex(a.front, u0, 1));
        }

        BakedQuad quad(QuadBakingVertexConsumer builder, TextureAtlasSprite sprite, boolean tint,
                Vertex a, Vertex b, Vertex c, Vertex d) {
            boolean reverse = (facing.getAxis() == Direction.Axis.Y) != (facing.getAxisDirection() == Direction.AxisDirection.NEGATIVE);
            var normal = b.pos.subtract(a.pos).cross(d.pos.subtract(a.pos)).normalize().scale(reverse ? -1 : 1);
            builder.setDirection(Direction.getNearest(normal.x, normal.y, normal.z));
            builder.setTintIndex(tint ? 0 : -1);
            builder.setSprite(sprite);
            for (var vertex : reverse ? List.of(d, c, b, a) : List.of(a, b, c, d)) {
                builder.addVertex((float) vertex.pos.x, (float) vertex.pos.y, (float) vertex.pos.z)
                        .setColor(-1).setUv(sprite.getU((float) (0.001 + 0.998 * vertex.u)),
                                sprite.getV((float) (0.001 + 0.998 * (1 - vertex.v))))
                        .setNormal((float) normal.x, (float) normal.y, (float) normal.z);
            }
            return builder.bakeQuad();
        }
    }
}
