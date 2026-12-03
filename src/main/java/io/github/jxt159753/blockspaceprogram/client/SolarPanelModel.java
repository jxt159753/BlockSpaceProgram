package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipSolarPanel;
import io.github.jxt159753.blockspaceprogram.assembly.SolarPanelDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

final class SolarPanelModel {
    static final ResourceLocation HINGE = texture("hinge");
    static final RenderType SOLID = RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS);
    static final RenderType DEBRIS = RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
    private static final ResourceLocation CELLS = texture("cells");
    private static final ResourceLocation BACK = texture("back");
    private static final ResourceLocation EDGE = texture("edge");

    private SolarPanelModel() {}

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/solar_panel_" + name);
    }

    static List<Piece> pieces(ShipSolarPanel panel, double progress) {
        var forward = panel.extension();
        var up = panel.normalVector();
        return SolarPanelDeployment.sections(progress, panel.scale(), panel.length()).stream().map(section -> {
            double cos = Math.cos(section.angle());
            double sin = Math.sin(section.angle());
            return new Piece(panel.root().add(forward.scale(section.along())).add(up.scale(section.normal())),
                    forward.scale(cos).add(up.scale(sin)), up.scale(cos).subtract(forward.scale(sin)),
                    section.length(), panel.scale(), SolarPanelDeployment.THICKNESS * panel.scale());
        }).toList();
    }

    static void render(Piece piece, VertexConsumer vertices, PoseStack.Pose pose, int light, int color, boolean hinge) {
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        var edge = atlas.apply(hinge ? HINGE : EDGE);
        var front = hinge ? edge : atlas.apply(CELLS);
        var back = hinge ? edge : atlas.apply(BACK);
        Vec3 center = piece.center();
        Vec3 x = piece.forward().scale(piece.length() / 2);
        Vec3 y = piece.normal().cross(piece.forward()).scale(piece.width() / 2);
        Vec3 z = piece.normal().scale(piece.thickness() / 2);
        face(vertices, pose, center.add(z), x, y, front, light, color);
        face(vertices, pose, center.subtract(z), x, y.scale(-1), back, light, color);
        face(vertices, pose, center.add(x), y, z, edge, light, color);
        face(vertices, pose, center.subtract(x), y, z.scale(-1), edge, light, color);
        face(vertices, pose, center.add(y), z, x, edge, light, color);
        face(vertices, pose, center.subtract(y), z, x.scale(-1), edge, light, color);
    }

    private static void face(VertexConsumer vertices, PoseStack.Pose pose, Vec3 center, Vec3 u, Vec3 v, TextureAtlasSprite sprite,
            int light, int color) {
        Vec3 normal = u.normalize().cross(v.normalize());
        vertex(vertices, pose, center.subtract(u).subtract(v), normal, sprite.getU0(), sprite.getV1(), light, color);
        vertex(vertices, pose, center.add(u).subtract(v), normal, sprite.getU1(), sprite.getV1(), light, color);
        vertex(vertices, pose, center.add(u).add(v), normal, sprite.getU1(), sprite.getV0(), light, color);
        vertex(vertices, pose, center.subtract(u).add(v), normal, sprite.getU0(), sprite.getV0(), light, color);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, Vec3 point, Vec3 normal,
            float u, float v, int light, int color) {
        vertices.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(color)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    record Piece(Vec3 center, Vec3 forward, Vec3 normal, double length, double width, double thickness) {}

    static final class Visuals {
        final ShipDesign design;
        final List<Wing> wings;
        final AABB bounds;
        BitSet broken;

        Visuals(ShipDesign design, BitSet deployed, BitSet broken, double time) {
            this.design = design;
            this.broken = broken;
            wings = ShipSolarPanel.mounts(design).stream().map(mount -> {
                var part = design.nodes().get(mount.node()).part();
                return new Wing(mount, deployed.get(mount.node()),
                        part != null && (part.displayModel().isPresent() || part.name().isPresent()), time);
            }).toList();
            var box = design.bounds();
            for (var wing : wings) {
                box = box.minmax(wing.panel.extendedBounds().inflate(wing.panel.length()));
            }
            bounds = box;
        }

        void render(BitSet damage, double time, PoseStack stack, MultiBufferSource buffers, IntUnaryOperator light) {
            if (!wings.isEmpty()) {
                var vertices = buffers.getBuffer(SolarPanelModel.SOLID);
                for (var wing : wings) {
                    wing.render(broken, damage, time, stack, vertices, light.applyAsInt(wing.panel.node()));
                }
            }
        }

        @Nullable SolarPanelDeployment.Status status(BitSet damage, double time) {
            if (wings.isEmpty()) {
                return null;
            }
            boolean deployed = false;
            for (var wing : wings) {
                if (!damage.get(wing.panel.node()) && !broken.get(wing.panel.index())) {
                    if (wing.progress(time) != (wing.target ? 1 : 0)) {
                        return SolarPanelDeployment.Status.MOVING;
                    }
                    deployed |= wing.target;
                }
            }
            return deployed ? SolarPanelDeployment.Status.DEPLOYED : SolarPanelDeployment.Status.RETRACTED;
        }
    }

    static final class Wing {
        final ShipSolarPanel panel;
        private final boolean drawHinge;
        private boolean target;
        private double started;
        private double initial;

        Wing(ShipSolarPanel panel, boolean deployed, boolean drawHinge, double time) {
            this.panel = panel;
            this.drawHinge = drawHinge;
            target = deployed;
            initial = deployed ? 1 : 0;
            started = time;
        }

        double progress(double time) {
            return SolarPanelDeployment.progress(initial, target, time - started, panel.performance().deployTime());
        }

        void target(boolean deployed, double time) {
            if (target != deployed) {
                initial = progress(time);
                started = time;
                target = deployed;
            }
        }

        void render(BitSet broken, BitSet damage, double time, PoseStack stack, VertexConsumer vertices, int light) {
            if (drawHinge) {
                double thickness = SolarPanelDeployment.THICKNESS * panel.scale();
                var hinge = new SolarPanelModel.Piece(panel.root().relative(panel.facing().getOpposite(), thickness / 2),
                        panel.extension(), panel.normalVector(), thickness, panel.scale(), thickness);
                SolarPanelModel.render(hinge, vertices, stack.last(), light, 0xFFFFFFFF, true);
            }
            if (!broken.get(panel.index()) && !damage.get(panel.node())) {
                for (var piece : SolarPanelModel.pieces(panel, progress(time))) {
                    SolarPanelModel.render(piece, vertices, stack.last(), light, 0xFFFFFFFF, false);
                }
            }
        }
    }

}
