package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.GridFinDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipGridFins;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix3d;
import org.joml.Quaternionf;
import org.joml.Vector3d;

final class SableGridFinRenderer {
    private static final Map<AssembledShipEntity, Visuals> SHIPS = new IdentityHashMap<>();

    private SableGridFinRenderer() {}

    static boolean isPlotBlock(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        return level != null && Sable.HELPER.getContaining(level, pos) instanceof ClientSubLevel;
    }

    static void remove(AssembledShipEntity ship) {
        SHIPS.remove(ship);
    }

    static void clear() {
        SHIPS.clear();
    }

    static Visuals visuals(AssembledShipEntity ship, ShipDesign design, float partialTick) {
        double tick = ship.tickCount + (double) partialTick;
        var visuals = SHIPS.get(ship);
        if (visuals == null || visuals.design != design) {
            visuals = new Visuals(design, ship.gridFinsDeployed(), tick);
            SHIPS.put(ship, visuals);
        } else if (tick > visuals.lastTick) {
            visuals.fins.advance(ship.gridFinsDeployed(), (tick - visuals.lastTick) / 20);
            visuals.lastTick = tick;
        }
        return visuals;
    }

    static void render(AssembledShipEntity ship, ShipDesign design, float partialTick,
            PoseStack stack, MultiBufferSource buffers, int light) {
        var visuals = visuals(ship, design, partialTick);
        if (!visuals.fins.mounts().isEmpty()) {
            visuals.render(ship.damagedParts(), stack, buffers,
                    node -> SableShipRendering.partLight(ship, design.nodes().get(node), node, partialTick, light),
                    node -> SableShipRendering.transform(ship, node, partialTick, stack));
        }
    }

    static final class Visuals {
        private final ShipDesign design;
        private final ShipGridFins fins;
        private final Quaternionf[] orientation;
        private double lastTick;

        Visuals(ShipDesign design, boolean deployed, double tick) {
            this.design = design;
            fins = new ShipGridFins(design, deployed);
            lastTick = tick;
            orientation = new Quaternionf[fins.mounts().size()];
            for (int i = 0; i < orientation.length; i++) {
                var fin = fins.mounts().get(i);
                // In the north-facing model the hinge is -X and the outer face points along -Z.
                var axes = new Matrix3d(fin.axis().negate(new Vector3d()), fin.outward().cross(fin.axis(), new Vector3d()),
                        fin.outward().negate(new Vector3d()));
                orientation[i] = new Quaternionf().setFromNormalized(axes);
            }
        }

        void render(BitSet damage, PoseStack stack, MultiBufferSource buffers, IntUnaryOperator light,
                IntConsumer transform) {
            var dispatcher = Minecraft.getInstance().getBlockRenderer();
            var folded = BlockSpaceProgram.GRID_FIN.get().defaultBlockState();
            for (int i = 0; i < orientation.length; i++) {
                var fin = fins.mounts().get(i);
                if (damage.get(fin.node())) continue;
                var hinge = fin.hinge();
                stack.pushPose();
                transform.accept(fin.node());
                stack.translate(hinge.x(), hinge.y(), hinge.z());
                stack.mulPose(orientation[i]);
                stack.mulPose(Axis.XN.rotation((float) GridFinDeployment.angle(fins.progress(i))));
                stack.translate(-0.5, 0, -1);
                dispatcher.renderSingleBlock(folded, stack, buffers, light.applyAsInt(fin.node()),
                        OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
                stack.popPose();
            }
        }
    }
}
