package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankBlockEntity;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class StorageTankModel extends BakedModelWrapper<BakedModel> {
    private static final float FRAME_WIDTH = 1.5F;
    private static final Direction[] DIRECTIONS = Direction.values();
    private final Map<Direction, List<List<BakedQuad>>> frames;

    private StorageTankModel(BakedModel original, Map<Direction, List<List<BakedQuad>>> frames) {
        super(original);
        this.frames = frames;
    }

    @SubscribeEvent
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        var material = new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/storage_tank_frame"));
        var sprite = event.getTextureGetter().apply(material);
        var frames = bakeFrames(sprite);
        for (var state : BlockSpaceProgram.STORAGE_TANK.get().getStateDefinition().getPossibleStates()) {
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                    (key, model) -> new StorageTankModel(model, frames));
        }
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        var connected = data.get(StorageTankBlockEntity.CONNECTED_FACES);
        int connections = connected == null ? 0 : connected;
        if (side != null && hasNeighbor(connections, side)) {
            return List.of();
        }
        var panel = originalModel.getQuads(state, side, random, data, renderType);
        if (side == null || panel.isEmpty()) {
            return panel;
        }
        var frame = frames.get(side).get(connections);
        if (frame.isEmpty()) {
            return panel;
        }
        var quads = new ArrayList<BakedQuad>(panel.size() + frame.size());
        quads.addAll(panel);
        quads.addAll(frame);
        return quads;
    }

    static boolean hasNeighbor(int connections, Direction side) {
        return (connections & (1 << side.ordinal())) != 0;
    }

    private static Map<Direction, List<List<BakedQuad>>> bakeFrames(TextureAtlasSprite sprite) {
        var frames = new EnumMap<Direction, List<List<BakedQuad>>>(Direction.class);
        var bakery = new FaceBakery();
        for (Direction face : DIRECTIONS) {
            var masks = new ArrayList<List<BakedQuad>>(1 << DIRECTIONS.length);
            for (int mask = 0; mask < (1 << DIRECTIONS.length); mask++) {
                var quads = new ArrayList<BakedQuad>();
                for (Direction edge : DIRECTIONS) {
                    if (edge.getAxis() != face.getAxis() && !hasNeighbor(mask, edge)) {
                        quads.add(frameQuad(bakery, sprite, face, edge, mask));
                    }
                }
                masks.add(List.copyOf(quads));
            }
            frames.put(face, List.copyOf(masks));
        }
        return frames;
    }

    private static BakedQuad frameQuad(FaceBakery bakery, TextureAtlasSprite sprite, Direction face, Direction edge, int mask) {
        var from = new Vector3f();
        var to = new Vector3f(16);
        int axis = edge.getAxis().ordinal();
        if (edge.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
            from.setComponent(axis, 16 - FRAME_WIDTH);
        } else {
            to.setComponent(axis, FRAME_WIDTH);
        }
        // Earlier strips cover the corners. Trim the remaining strips so the quads do not overlap.
        for (Direction other : DIRECTIONS) {
            if (other.ordinal() < edge.ordinal() && other.getAxis() != edge.getAxis()
                    && other.getAxis() != face.getAxis() && !hasNeighbor(mask, other)) {
                int otherAxis = other.getAxis().ordinal();
                if (other.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
                    to.setComponent(otherAxis, 16 - FRAME_WIDTH);
                } else {
                    from.setComponent(otherAxis, FRAME_WIDTH);
                }
            }
        }
        boolean vertical = face.getAxis().isHorizontal() && edge.getAxis().isHorizontal();
        var uv = new BlockFaceUV(new float[]{0, 0, vertical ? 4 : 16, vertical ? 16 : 4}, 0);
        var element = new BlockElementFace(face, -1, "#frame", uv);
        return bakery.bakeQuad(from, to, element, sprite, face, BlockModelRotation.X0_Y0, null, true);
    }
}
