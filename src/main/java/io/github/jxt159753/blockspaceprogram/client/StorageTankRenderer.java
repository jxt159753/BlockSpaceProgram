package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankBlock;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class StorageTankRenderer implements BlockEntityRenderer<StorageTankBlockEntity> {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final int DIRECTION_COUNT = Direction.values().length;
    private static final float INSET = 0.016F;

    @SubscribeEvent
    public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BlockSpaceProgram.STORAGE_TANK_ENTITY.get(), context -> new StorageTankRenderer());
    }

    @SubscribeEvent
    public static void registerFluid(RegisterClientExtensionsEvent event) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/fuel_still");
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/fuel_flow");
            }
        }, BlockSpaceProgram.FUEL_TYPE);
    }

    @SubscribeEvent
    public static void setFluidLayer(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemBlockRenderTypes.setRenderLayer(BlockSpaceProgram.FUEL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(BlockSpaceProgram.FLOWING_FUEL.get(), RenderType.translucent());
        });
    }

    @Override
    public void render(StorageTankBlockEntity tank, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        if (!tank.getBlockState().getValue(StorageTankBlock.WINDOW)) {
            return;
        }
        int connections = tank.connectedFaces();
        if (StorageTankModel.hasNeighbor(connections, Direction.NORTH) && StorageTankModel.hasNeighbor(connections, Direction.SOUTH)
                && StorageTankModel.hasNeighbor(connections, Direction.WEST) && StorageTankModel.hasNeighbor(connections, Direction.EAST)) {
            return;
        }
        float surface = (float) tank.liquidHeightAboveBlockBase();
        var contents = tank.getFluidInTank(0);
        if (surface <= 0 || contents.isEmpty()) {
            return;
        }
        var attributes = IClientFluidTypeExtensions.of(contents.getFluid());
        var texture = attributes.getStillTexture(contents);
        if (texture == null) {
            return;
        }
        var sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
        var buffer = buffers.getBuffer(RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS));
        int color = attributes.getTintColor(contents);
        var bounds = new float[DIRECTION_COUNT];
        bounds[FaceInfo.Constants.MIN_X] = inset(connections, Direction.WEST);
        bounds[FaceInfo.Constants.MAX_X] = 1 - inset(connections, Direction.EAST);
        bounds[FaceInfo.Constants.MIN_Z] = inset(connections, Direction.NORTH);
        bounds[FaceInfo.Constants.MAX_Z] = 1 - inset(connections, Direction.SOUTH);
        bounds[FaceInfo.Constants.MIN_Y] = 0;
        bounds[FaceInfo.Constants.MAX_Y] = Math.min(surface, 1);
        for (Direction side : SIDES) {
            if (!StorageTankModel.hasNeighbor(connections, side)) {
                face(pose.last(), buffer, sprite, side, bounds, color, packedLight, packedOverlay);
            }
        }
        if (surface <= 1) {
            face(pose.last(), buffer, sprite, Direction.UP, bounds, color, packedLight, packedOverlay);
        }
    }

    private static float inset(int connections, Direction side) {
        return StorageTankModel.hasNeighbor(connections, side) ? 0 : INSET;
    }

    private static void face(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite sprite, Direction face,
            float[] bounds, int color, int light, int overlay) {
        var info = FaceInfo.fromFacing(face);
        for (int i = 0; i < 4; i++) {
            var vertex = info.getVertexInfo(i);
            float u = i < 2 ? sprite.getU0() : sprite.getU1();
            float v = i == 0 || i == 3 ? sprite.getV0() : sprite.getV1();
            buffer.addVertex(pose, bounds[vertex.xFace], bounds[vertex.yFace], bounds[vertex.zFace])
                    .setColor(color).setUv(u, v).setOverlay(overlay).setLight(light)
                    .setNormal(pose, face.getStepX(), face.getStepY(), face.getStepZ());
        }
    }
}
