package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineSettings;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import java.util.BitSet;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class EnginePlumeRenderer {
    static final double OUTLET_OFFSET = 0.008;
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID,
            "textures/effect/engine_plume.png");
    private static final RenderType ADDITIVE = RenderType.create("bsp_engine_plume", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TEXTURE, true, false))
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource AFTER_SKY = MultiBufferSource.immediate(new ByteBufferBuilder(1536));

    private static final float TICKS_PER_SECOND = 20;
    private static final float JITTER_HZ = 15;
    private static final float JITTER = 0.08F;
    private static final float HALO_RADIUS = 1.5F;
    private static final float HALO_CORNER = Mth.sqrt(2) * HALO_RADIUS;
    private static final float CHEMICAL_AIR_RADIUS = 1.12F;
    private static final float CHEMICAL_VACUUM_RADIUS = 5.00F;
    private static final float RCS_MAX_RADIUS = 0.13F;
    private static final float RCS_LENGTH = 0.80F;
    private static final float TEXTURE_REPEATS = 2.4F;
    private static final float FLOW_LENGTHS_PER_SECOND = 2.3F;
    // The left half of the atlas repeats along the ribbon. The right half holds the halo and shock tiles.
    private static final float HALF_TEXEL = 0.5F / 256;
    private static final Section[] CHEMICAL = {
            new Section(0,    1.00F, 1.00F, 0xF5FFDA73),
            new Section(.12F, 1.04F, 1.65F, 0xEBFFBA51),
            new Section(.28F, CHEMICAL_AIR_RADIUS, 2.55F, 0xBFFF932E),
            new Section(.52F, 1.02F, 3.60F, 0x89FF7525),
            new Section(.74F,  .78F, 4.35F, 0x5CCB481D),
            new Section(.90F,  .54F, 4.80F, 0x298D2918),
            new Section(1,     .22F, CHEMICAL_VACUUM_RADIUS, 0x008D2918)
    };
    private static final Section[] CORE = {
            new Section(0,    .69F, 0xF6FFFFFF),
            new Section(.25F, .66F, 0xCDFFF7D7),
            new Section(.56F, .54F, 0x65FFCD8E),
            new Section(.80F, .39F, 0x27FFBD73),
            new Section(1,    .21F, 0x00FFBD73)
    };
    private static final Section[] ELECTRIC = {
            new Section(0,    1.00F, 0x81B3C4FF),
            new Section(.08F,  .54F, 0xA393B5FF),
            new Section(.33F,  .44F, 0x787F88FF),
            new Section(.65F,  .31F, 0x537868FF),
            new Section(.88F,  .21F, 0x226C59CB),
            new Section(1,     .10F, 0x006C59CB)
    };
    private static final Section[] RCS = {
            new Section(0,    1.00F, 0xCEF6FBFF),
            new Section(.26F, 1.30F, 0xACF4F9FF),
            new Section(.64F, 1.08F, 0x58E4EEFF),
            new Section(1,     .48F, 0x00E4EEFF)
    };

    private EnginePlumeRenderer() {}

    static void render(AssembledShipEntity ship, ShipDesign design, float partialTick, PoseStack poses,
            MultiBufferSource buffers) {
        render(Visuals.capture(ship), design, ship.getUUID(), partialTick, poses, buffers,
                ship.jointPlotId(1) != null && net.neoforged.fml.ModList.get().isLoaded("sable")
                        ? node -> SableShipRendering.transform(ship, node, partialTick, poses) : null);
    }

    static void render(Visuals visuals, ShipDesign design, UUID ship, float partialTick, PoseStack poses,
            MultiBufferSource buffers) {
        render(visuals, design, ship, partialTick, poses, buffers, null);
    }

    static void render(Visuals visuals, ShipDesign design, UUID ship, float partialTick, PoseStack poses,
            MultiBufferSource buffers, IntConsumer transform) {
        if (BlockSpaceProgram.isIrisShaderPackInUse()) {
            if (BlockSpaceProgram.isIrisShadowPass()) {
                return;
            }
            buffers = AFTER_SKY;
        }
        renderPlumes(visuals, design, animationTick() + (double) partialTick, animationSeed(ship),
                poses, buffers, transform);
    }

    static void drawAfterSky() {
        AFTER_SKY.endBatch();
    }

    static AABB extendCullingBounds(AssembledShipEntity ship, ShipDesign design, AABB bounds) {
        var firing = ship.firingEngines();
        byte[] rcs = ship.rcsOpenings();
        float throttle = ship.throttle() * 0.01F;
        if ((firing.isEmpty() || throttle == 0) && rcs.length == 0) {
            return bounds;
        }

        float density = Mth.clamp(ship.relativeAirDensity(), 0, 1);
        var settings = ship.engineSettings();
        int engineIndex = 0;
        int rcsIndex = 0;
        for (int nodeIndex = 0; nodeIndex < design.nodes().size(); nodeIndex++) {
            var node = design.nodes().get(nodeIndex);
            var engines = node.engines();
            for (int i = 0; i < engines.size(); i++) {
                float output = (float) (throttle * settings.get(nodeIndex, i).opening());
                if (firing.get(engineIndex++) && output > 0) {
                    var engine = engines.get(i);
                    boolean electric = engine.electricPower() > 0;
                    float radius = outletRadius(engine.exitArea());
                    float length = engineLength(radius, output, density, electric, 1 + JITTER);
                    float width = electric ? HALO_CORNER
                            : Math.max(HALO_CORNER, Mth.lerp(density, CHEMICAL_VACUUM_RADIUS, CHEMICAL_AIR_RADIUS));
                    bounds = bounds.minmax(plumeBounds(node, engine.outlet(), length, radius * width));
                }
            }
            for (var thruster : node.rcs()) {
                int index = rcsIndex++;
                if (index < rcs.length && rcs[index] != 0) {
                    float opening = (float) rcs[index] / AssembledShipEntity.RCS_MAX_OPENING;
                    float length = RCS_LENGTH * Mth.sqrt(opening) * (1 + JITTER);
                    bounds = bounds.minmax(plumeBounds(node, thruster.outlet(), length, RCS_MAX_RADIUS * HALO_CORNER));
                }
            }
        }
        return bounds;
    }

    private static AABB plumeBounds(ShipDesign.Node node, PartEngine.Outlet outlet, float length, float width) {
        var exhaust = node.pose().rotation().rotate(outlet.exhaust());
        var origin = outletPosition(node, outlet, exhaust);
        return new AABB(origin, origin.relative(exhaust, length)).inflate(width);
    }

    private static Vec3 outletPosition(ShipDesign.Node node, PartEngine.Outlet outlet, Direction exhaust) {
        return node.point(outlet.point()).relative(exhaust, OUTLET_OFFSET);
    }

    private static void renderPlumes(Visuals visuals, ShipDesign design, double tick, int shipSeed, PoseStack poses,
            MultiBufferSource buffers, IntConsumer transform) {
        var firing = visuals.firing();
        byte[] rcs = visuals.rcs();
        float throttle = visuals.throttle();
        if ((firing.isEmpty() || throttle == 0) && rcs.length == 0) {
            return;
        }

        var buffer = buffers.getBuffer(ADDITIVE);
        float density = visuals.density();
        double seconds = tick / TICKS_PER_SECOND;
        int engineIndex = 0;
        int rcsIndex = 0;
        for (int nodeIndex = 0; nodeIndex < design.nodes().size(); nodeIndex++) {
            var node = design.nodes().get(nodeIndex);
            if (transform != null) {
                poses.pushPose();
                transform.accept(nodeIndex);
            }
            var pose = poses.last().pose();
            var engines = node.engines();
            for (int i = 0; i < engines.size(); i++) {
                int index = engineIndex++;
                float output = (float) (throttle * visuals.settings().get(nodeIndex, i).opening());
                if (output <= 0 || !firing.get(index)) {
                    continue;
                }
                var engine = engines.get(i);
                float radius = outletRadius(engine.exitArea());
                var jet = Jet.at(buffer, pose, node, engine.outlet());
                drawEngine(jet, radius, output, density, engine.electricPower() > 0, tick, shipSeed + index);
            }
            for (var thruster : node.rcs()) {
                int index = rcsIndex++;
                if (index >= rcs.length || rcs[index] == 0) {
                    continue;
                }
                float opening = (float) rcs[index] / AssembledShipEntity.RCS_MAX_OPENING;
                int seed = ~shipSeed - index;
                float radius = Mth.lerp(opening, 0.07F, RCS_MAX_RADIUS);
                float length = RCS_LENGTH * Mth.sqrt(opening) * jitter(seconds, seed);
                float brightness = opening * jitter(seconds, ~seed);
                var jet = Jet.at(buffer, pose, node, thruster.outlet());
                jet.layer(RCS, radius, length, density, brightness, flow(seconds, seed));
                jet.halo(radius, 0xA4F6FBFF, brightness);
            }
            if (transform != null) poses.popPose();
        }
    }

    private static void drawEngine(Jet jet, float radius, float throttle, float density, boolean electric,
            double tick, int seed) {
        float length = engineLength(radius, throttle, density, electric, tick, seed);
        double seconds = tick / TICKS_PER_SECOND;
        float brightness = (float) Math.pow(throttle, 0.60) * jitter(seconds, ~seed);
        float phase = flow(seconds, seed);
        if (electric) {
            jet.layer(ELECTRIC, radius, length, density, brightness, phase);
            jet.halo(radius, 0x8DADAAFF, brightness);
            return;
        }

        jet.layer(CHEMICAL, radius, length, density, brightness * Mth.lerp(density, .32F, 1), phase);
        jet.layer(CORE, radius, length * Mth.lerp(density, .27F, .60F), density, brightness, phase + .45F);
        float shockStrength = (float) Mth.smoothstep(Mth.clamp((density - .20F) / .30F, 0, 1));
        if (shockStrength > 0) {
            jet.shocks(radius, length, density, shockStrength * brightness);
        }
        jet.halo(radius, 0xCDFFDAA3, brightness);
    }

    static float outletRadius(double exitArea) {
        return (float) Math.sqrt(exitArea / Math.PI);
    }

    static int animationSeed(UUID ship) {
        return Mth.murmurHash3Mixer(ship.hashCode());
    }

    static int animationTick() {
        return Minecraft.getInstance().gui.getGuiTicks();
    }

    record Visuals(BitSet firing, byte[] rcs, float throttle, float density, ShipEngineSettings settings) {
        static Visuals capture(AssembledShipEntity ship) {
            return new Visuals(ship.firingEngines(), ship.rcsOpenings(), ship.throttle() * 0.01F,
                    Mth.clamp(ship.relativeAirDensity(), 0, 1), ship.engineSettings());
        }
    }

    // Smoke particles evaluate the same outer plume length at the last client tick.
    static float engineLength(float radius, float throttle, float density, boolean electric, double tick, int seed) {
        return engineLength(radius, throttle, density, electric, jitter(tick / TICKS_PER_SECOND, seed));
    }

    private static float engineLength(float radius, float throttle, float density, boolean electric, float jitter) {
        float lengthScale = 2 * radius * Mth.sqrt(throttle) * jitter;
        return electric ? 5.8F * lengthScale : 4.7F * lengthScale * Mth.lerp(density, .78F, 1);
    }

    private static float flow(double seconds, int seed) {
        return (float) Mth.frac(noise(seed) - seconds * FLOW_LENGTHS_PER_SECOND * TEXTURE_REPEATS);
    }

    static float jitter(double seconds, int seed) {
        double sample = seconds * JITTER_HZ;
        int interval = Mth.floor(sample);
        int key = seed + interval * 31;
        float weight = (float) Mth.smoothstep(Mth.frac(sample));
        return 1 + JITTER * (2 * Mth.lerp(weight, noise(key), noise(key + 31)) - 1);
    }

    private static float noise(int seed) {
        return (Mth.murmurHash3Mixer(seed) >>> 8) * 0x1.0p-24F;
    }

    private static int fade(int argb, float strength) {
        return (argb & 0xFFFFFF) | Math.min(255, Math.round((argb >>> 24) * strength)) << 24;
    }

    private record Section(float position, float airRadius, float vacuumRadius, int color) {
        Section(float position, float radius, int color) {
            this(position, radius, radius, color);
        }
    }

    private record Jet(VertexConsumer buffer, Vector3f origin, Vector3f axis, Vector3f side, Vector3f up,
                       float sideVisibility) {
        static Jet at(VertexConsumer buffer, Matrix4f pose, ShipDesign.Node node, PartEngine.Outlet outlet) {
            var exhaust = node.pose().rotation().rotate(outlet.exhaust());
            var origin = pose.transformPosition(outletPosition(node, outlet, exhaust).toVector3f());
            var axis = pose.transformDirection(new Vector3f(exhaust.step())).normalize();
            var eye = origin.lengthSquared() > 1e-8F ? new Vector3f(origin).negate().normalize() : new Vector3f(0, 0, 1);
            var side = axis.cross(eye, new Vector3f());
            float sine = side.length();
            if (sine < 1e-4F) {
                side = (Math.abs(eye.y) < .9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0)).cross(eye);
            }
            side.normalize();
            return new Jet(buffer, origin, axis, side, eye.cross(side, new Vector3f()), Math.min(1, 4 * sine));
        }

        void layer(Section[] sections, float radius, float length, float density, float brightness, float phase) {
            float strength = sideVisibility * brightness;
            for (int i = 1; i < sections.length; i++) {
                Section near = sections[i - 1];
                Section far = sections[i];
                strip(length * near.position, length * far.position,
                        radius * Mth.lerp(density, near.vacuumRadius, near.airRadius),
                        radius * Mth.lerp(density, far.vacuumRadius, far.airRadius),
                        fade(near.color, strength), fade(far.color, strength),
                        HALF_TEXEL, .5F - HALF_TEXEL,
                        phase + near.position * TEXTURE_REPEATS, phase + far.position * TEXTURE_REPEATS);
            }
        }

        void shocks(float radius, float length, float density, float brightness) {
            float spacing = Mth.lerp(density, .16F, .135F);
            float halfLength = length * Mth.lerp(density, .085F, .051F);
            for (int i = 0; i < 4; i++) {
                float center = length * (.14F + i * spacing);
                float width = radius * (.80F - i * .085F);
                int color = fade(0xEFFFEDD0, brightness * sideVisibility * (1 - .14F * i));
                strip(center - halfLength, center + halfLength, width, width, color, color,
                        .5F + HALF_TEXEL, 1 - HALF_TEXEL, .5F + HALF_TEXEL, 1 - HALF_TEXEL);
            }
        }

        void halo(float radius, int color, float brightness) {
            var across = new Vector3f(side).mul(HALO_RADIUS * radius);
            var rise = new Vector3f(up).mul(HALO_RADIUS * radius);
            int tint = fade(color, brightness * Mth.lerp(sideVisibility, 1, .55F));
            float u0 = .5F + HALF_TEXEL;
            float u1 = 1 - HALF_TEXEL;
            float v0 = HALF_TEXEL;
            float v1 = .5F - HALF_TEXEL;
            vertex(new Vector3f(origin).sub(across).sub(rise), u0, v0, tint);
            vertex(new Vector3f(origin).add(across).sub(rise), u1, v0, tint);
            vertex(new Vector3f(origin).add(across).add(rise), u1, v1, tint);
            vertex(new Vector3f(origin).sub(across).add(rise), u0, v1, tint);
        }

        private void strip(float near, float far, float nearWidth, float farWidth, int nearColor, int farColor,
                float u0, float u1, float v0, float v1) {
            var a = new Vector3f(origin).fma(near, axis);
            var b = new Vector3f(origin).fma(far, axis);
            vertex(new Vector3f(a).fma(-nearWidth, side), u0, v0, nearColor);
            vertex(a.fma(nearWidth, side), u1, v0, nearColor);
            vertex(new Vector3f(b).fma(farWidth, side), u1, v1, farColor);
            vertex(b.fma(-farWidth, side), u0, v1, farColor);
        }

        private void vertex(Vector3f point, float u, float v, int color) {
            buffer.addVertex(point.x, point.y, point.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        }
    }
}
