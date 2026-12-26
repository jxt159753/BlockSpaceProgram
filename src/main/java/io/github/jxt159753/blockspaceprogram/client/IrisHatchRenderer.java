package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.IrisHatch;
import io.github.jxt159753.blockspaceprogram.part.IrisHatchLayout;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class IrisHatchRenderer implements BlockEntityRenderer<IrisHatch> {
    private static final ResourceLocation BLADE = ResourceLocation.fromNamespaceAndPath(
            BlockSpaceProgram.MOD_ID, "textures/block/iris_blade.png");
    private static final int STEPS = 6;
    private static final float[] X = new float[8 * STEPS + 1], Y = new float[8 * STEPS + 1];
    private final WeakHashMap<IrisHatch, Motion> motion = new WeakHashMap<>();

    static {
        for (int i = 0; i < X.length; i++) {
            double angle = Math.PI * i / (4 * STEPS);
            X[i] = (float) Math.cos(angle);
            Y[i] = (float) Math.sin(angle);
        }
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BlockSpaceProgram.IRIS_HATCH_ENTITY.get(), context -> new IrisHatchRenderer());
    }

    @Override
    public AABB getRenderBoundingBox(IrisHatch tile) {
        return new AABB(tile.getBlockPos()).expandTowards(2, 2, 2);
    }

    @Override
    public void render(IrisHatch tile, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        var state = tile.getBlockState();
        var level = tile.getLevel();
        var pos = tile.getBlockPos();
        if (level == null || !DockingInterfaceBlock.isHatch(state)) return;
        var rings = WorldHullShells.rings();
        var frame = rings == null ? null : rings.frame(pos);
        var layout = frame == null ? IrisHatch.layout(level::getBlockState, pos, state) : frame.layout();
        if (layout.column() != 0 || layout.row() != 0) return;
        var axis = state.getValue(BlockStateProperties.FACING).getAxis();
        boolean open = state.getValue(DockingInterfaceBlock.MODE) == DockingInterfaceBlock.Mode.OPEN;
        double now = level.getGameTime() + (double) partialTick;
        var animation = motion.get(tile);
        if (animation == null || open != animation.open()) {
            float start = animation == null ? (open ? 1 : 0) : animation.at(now);
            motion.put(tile, animation = new Motion(start, open, now));
        }

        var forward = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        light = Math.max(LevelRenderer.getLightColor(level, pos.relative(forward)),
                LevelRenderer.getLightColor(level, pos.relative(forward.getOpposite())));
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        if (axis == Direction.Axis.X) pose.mulPose(Axis.YN.rotationDegrees(90));
        if (axis == Direction.Axis.Y) pose.mulPose(Axis.XP.rotationDegrees(90));
        float radius = layout.size() * 0.5F - 0.125F;
        pose.translate(radius - 0.375F, radius - 0.375F, 0);
        pose.scale(radius, radius, radius);
        draw(pose.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(BLADE)), light, overlay, animation.at(now));
        pose.popPose();
    }

    // Each leading edge pivots at a fixed point on the unit circle. The moving end is
    // tangent to the aperture. Adjacent blades share the exact same vertices.
    private static void draw(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, float radius) {
        if (radius >= 1) return;
        float cosine = radius * radius, sine = radius * (float) Math.sqrt(1 - cosine);
        for (int i = 0; i < 8 * STEPS; ++i) {
            int j = i + 1;
            float u = (i % STEPS) / (float) STEPS, next = (i % STEPS + 1) / (float) STEPS;
            vertex(pose, buffer, light, overlay, X[i], Y[i], u, 1);
            vertex(pose, buffer, light, overlay, X[j], Y[j], next, 1);
            vertex(pose, buffer, light, overlay, X[j] * cosine + Y[j] * sine, Y[j] * cosine - X[j] * sine, next, 0);
            vertex(pose, buffer, light, overlay, X[i] * cosine + Y[i] * sine, Y[i] * cosine - X[i] * sine, u, 0);
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay,
            float x, float y, float u, float v) {
        buffer.addVertex(pose, x, y, 0).setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(pose, 0, 0, 1);
    }

    private record Motion(float start, boolean open, double time) {
        float at(double now) {
            return IrisHatchLayout.fraction(start, open, (float) (now - time));
        }
    }
}
