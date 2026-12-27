package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.BitSet;
import java.util.function.IntUnaryOperator;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.PlacedPartEntity;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class PartRenderingClient {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BlockSpaceProgram.PLACED_PART.get(), PlacedPartRenderer::new);
        event.registerEntityRenderer(BlockSpaceProgram.ASSEMBLED_SHIP.get(), AssembledShipRenderer::new);
        event.registerEntityRenderer(BlockSpaceProgram.SHELL_DEBRIS.get(), ShellDebrisRenderer::new);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(BlockSpaceProgram.ASSEMBLY_MENU.get(), AssemblyScreen::new);
        event.register(BlockSpaceProgram.WORLD_ASSEMBLY_MENU.get(), AssemblyScreen::new);
        event.register(BlockSpaceProgram.HULL_PREVIEW_MENU.get(), AssemblyScreen::new);
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "part_cutout");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.NEW_ENTITY),
                PartMeshRenderer::setCutoutShader);
        var viewport = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "assembly_viewport");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), viewport, DefaultVertexFormat.NEW_ENTITY),
                PartMeshRenderer::setViewportShader);
    }

    @SubscribeEvent
    public static void registerItemRenderer(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private PartItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new PartItemRenderer(Minecraft.getInstance());
                }
                return renderer;
            }
        }, BlockSpaceProgram.PART);
    }

    @SubscribeEvent
    public static void registerPartModels(ModelEvent.RegisterAdditional event) {
        var resources = Minecraft.getInstance().getResourceManager();
        var models = FileToIdConverter.json("models");
        for (var file : resources.listResources("models/part", id -> id.getPath().endsWith(".json")).keySet()) {
            event.register(ModelResourceLocation.standalone(models.fileToId(file)));
        }
    }

    @SubscribeEvent
    public static void useCustomItemRenderer(ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation id = ModelResourceLocation.inventory(BlockSpaceProgram.PART.getId());
        event.getModels().computeIfPresent(id, (key, model) -> new BakedModelWrapper<>(model) {
            @Override
            public boolean isCustomRenderer() {
                return true;
            }

            @Override
            public BakedModel applyTransform(ItemDisplayContext context, PoseStack poses, boolean leftHand) {
                originalModel.applyTransform(context, poses, leftHand);
                return this;
            }
        });
    }

    @SubscribeEvent
    public static void clearMeshes(ModelEvent.BakingCompleted event) {
        PartMeshRenderer.clear();
        WorldHullShells.reloadMeshes();
    }

    private static final class PartItemRenderer extends BlockEntityWithoutLevelRenderer {
        private PartItemRenderer(Minecraft game) {
            super(game.getBlockEntityRenderDispatcher(), game.getEntityModels());
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poses, MultiBufferSource buffers,
                int light, int overlay) {
            PartMeshRenderer.renderItem(stack.get(BlockSpaceProgram.PART_DATA), poses, buffers, light, overlay);
        }
    }

    private static final class PlacedPartRenderer extends EntityRenderer<PlacedPartEntity> {
        private PlacedPartRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void render(PlacedPartEntity entity, float yaw, float partialTick, PoseStack poses,
                MultiBufferSource buffers, int light) {
            var part = entity.part();
            if (part != null) {
                poses.pushPose();
                poses.mulPose(PartPose.orientation(entity.rotation()));
                PartMeshRenderer.render(part, poses, buffers, light);
                CollisionDebugClient.renderPlacedPart(part, poses, buffers);
                poses.popPose();
            }
            super.render(entity, yaw, partialTick, poses, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(PlacedPartEntity entity) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }

    static int partLight(Level level, BlockPos position, int light) {
        int worldLight = LevelRenderer.getLightColor(level, position);
        return LightTexture.pack(Math.max(LightTexture.block(light), LightTexture.block(worldLight)),
                LightTexture.sky(worldLight));
    }

    static void renderShipParts(ShipDesign design, BitSet damage, PoseStack poses, MultiBufferSource buffers,
            boolean flying, IntUnaryOperator light) {
        renderShipParts(design, damage, poses, buffers, flying, light, null);
    }

    static void renderShipParts(ShipDesign design, BitSet damage, PoseStack poses, MultiBufferSource buffers,
            boolean flying, IntUnaryOperator light, java.util.function.IntConsumer transform) {
        if (flying && design.hasHull()) {
            var tanks = PartMeshRenderer.smoothTanks(design);
            if (transform == null) {
                PartMeshRenderer.renderSmoothTanks(tanks, poses, buffers, light);
            } else {
                for (var tank : tanks.shells()) {
                    var shell = tank.shell();
                    poses.pushPose();
                    transform.accept(tank.node());
                    poses.translate(shell.axis().x(), shell.baseY(), shell.axis().z());
                    PartMeshRenderer.renderSmoothTank(shell, poses, buffers, light.applyAsInt(tank.node()));
                    poses.popPose();
                }
            }
        }
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (node.part() != null || node.shell() != null && !damage.get(index)) {
                if (transform != null) {
                    poses.pushPose();
                    transform.accept(index);
                }
                AssemblyViewport.renderPart(node, poses, buffers, light.applyAsInt(index));
                if (transform != null) poses.popPose();
            }
        }
    }

    private static final class AssembledShipRenderer extends EntityRenderer<AssembledShipEntity> {
        private AssembledShipRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public boolean shouldRender(AssembledShipEntity entity, Frustum frustum,
                double cameraX, double cameraY, double cameraZ) {
            var design = entity.design();
            if (entity.isFlyingShip() && design != null && ModList.get().isLoaded("sable")
                    && (design.hasHull() || ReentryFlameRenderer.active(entity) || SableSolarPanelRenderer.hasWings(entity))) {
                var visible = SableShipRendering.shouldRender(entity, design, frustum, cameraX, cameraY, cameraZ);
                if (visible != null) {
                    return visible;
                }
            }
            return super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ);
        }

        @Override
        public void render(AssembledShipEntity entity, float yaw, float partialTick, PoseStack poses,
                MultiBufferSource buffers, int light) {
            if (LiveShipHandoff.hides(entity.getUUID())) {
                return;
            }
            var design = entity.design();
            if (design != null) {
                poses.pushPose();
                boolean flying = entity.isFlyingShip();
                boolean sable = flying && ModList.get().isLoaded("sable");
                if (!flying) {
                    poses.mulPose(PartPose.orientation(entity.launchRotation()));
                }
                if (!flying && design.hasHull()) {
                    PartMeshRenderer.renderHull(design, poses, buffers, light);
                }
                renderShipParts(design, entity.damagedParts(), poses, buffers, flying, index -> sable
                        ? SableShipRendering.partLight(entity, design.nodes().get(index), index, partialTick, light) : light,
                        sable && entity.jointPlotId(1) != null
                                ? node -> SableShipRendering.transform(entity, node, partialTick, poses) : null);
                if (sable) {
                    SableSolarPanelRenderer.render(entity, design, partialTick, poses, buffers, light);
                    TelescopicStrutRenderer.render(entity, design, partialTick, poses, buffers, light);
                    SableGridFinRenderer.render(entity, design, partialTick, poses, buffers, light);
                }
                if (flying) {
                    ReentryFlameRenderer.render(entity, design, partialTick, poses, buffers);
                    EnginePlumeRenderer.render(entity, design, partialTick, poses, buffers);
                }
                if (entity.level().dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
                    OrbitalRegionClient.shipRendered(entity.getUUID());
                }
                poses.popPose();
            }
            super.render(entity, yaw, partialTick, poses, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(AssembledShipEntity entity) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }
}
