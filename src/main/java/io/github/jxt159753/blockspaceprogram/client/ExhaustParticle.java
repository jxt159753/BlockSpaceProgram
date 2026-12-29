package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import java.util.function.Supplier;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ExhaustParticle extends TextureSheetParticle {
    private static ShaderInstance trailShader;
    private static ShaderInstance steamShader;
    private static boolean drawingAfterSky;
    private static final ParticleRenderType TRAIL_RENDER_TYPE = exhaustType(() -> trailShader);
    private static final ParticleRenderType STEAM_RENDER_TYPE = exhaustType(() -> steamShader);

    private static ParticleRenderType exhaustType(Supplier<ShaderInstance> shader) {
        return (tesselator, textures) -> {
            // Iris sky composition would overwrite these particles because they do not write depth.
            if (shader.get() == null || (!drawingAfterSky && BlockSpaceProgram.isIrisShaderPackInUse())) {
                return null;
            }
            var buffer = ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT.begin(tesselator, textures);
            RenderSystem.setShader(shader);
            RenderSystem.depthMask(false);
            return buffer;
        };
    }

    enum Style {
        DUST(34, 0.57F, 0.84F, 1.75F, 0.06F, 0.955F),
        VACUUM_DUST(8, 0.19F, 0.66F, 1, 0, 1),
        STEAM(30, 0.50F, 0.76F, 1.9F, 0.04F, 0.97F),
        IGNITION_STEAM(116, 2.15F, 0.92F, 3.5F, 0.025F, 0.945F),
        TRAIL(600, 0.60F, 0.65F, 1.6F, 0.003F, 1);

        final int lifetime;
        final float size;
        final float opacity;
        final float expansion;
        final float spin;
        final float friction;

        Style(int lifetime, float size, float opacity, float expansion, float spin, float friction) {
            this.lifetime = lifetime;
            this.size = size;
            this.opacity = opacity;
            this.expansion = expansion;
            this.spin = spin;
            this.friction = friction;
        }
    }

    private Style style;
    private float spin;
    private float opacity;
    private float lift;

    private ExhaustParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
            Style style) {
        super(level, x, y, z);
        setParticleSpeed(dx, dy, dz);
        hasPhysics = false;
        roll = oRoll = random.nextFloat() * Mth.TWO_PI;
        applyStyle(style);
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSprite(BlockSpaceProgram.EXHAUST_DUST.get(), (type, level, x, y, z, dx, dy, dz) ->
                new ExhaustParticle(level, x, y, z, dx, dy, dz, Style.DUST));
        event.registerSprite(BlockSpaceProgram.EXHAUST_STEAM.get(), (type, level, x, y, z, dx, dy, dz) ->
                new ExhaustParticle(level, x, y, z, dx, dy, dz, Style.STEAM));
        event.registerSprite(BlockSpaceProgram.EXHAUST_TRAIL.get(), (type, level, x, y, z, dx, dy, dz) ->
                new ExhaustParticle(level, x, y, z, dx, dy, dz, Style.TRAIL));
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "exhaust_trail");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.PARTICLE),
                loaded -> trailShader = loaded);
        var steam = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "ignition_steam");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), steam, DefaultVertexFormat.PARTICLE),
                loaded -> steamShader = loaded);
    }

    static void drawAfterSky(Camera camera, float partialTick) {
        var game = Minecraft.getInstance();
        drawingAfterSky = true;
        try {
            game.particleEngine.render(game.gameRenderer.lightTexture(), camera, partialTick, null,
                    type -> type == TRAIL_RENDER_TYPE || type == STEAM_RENDER_TYPE);
        } finally {
            drawingAfterSky = false;
        }
    }

    void applyStyle(Style style) {
        this.style = style;
        lifetime = Math.round(style.lifetime * (0.8F + 0.4F * random.nextFloat()));
        quadSize = style.size * (0.75F + 0.5F * random.nextFloat());
        friction = style.friction;
        spin = random.nextBoolean() ? style.spin : -style.spin;
        opacity = style.opacity;
        setAlpha(opacity);
    }

    void setTrailAppearance(float radius, float density) {
        quadSize = radius;
        opacity = style.opacity * density;
        setAlpha(opacity);
    }

    void startSteam(boolean groundJet) {
        applyStyle(Style.IGNITION_STEAM);
        // Thin, fast jets skirt the ground. Behind them, denser billows rise at different rates.
        if (groundJet) {
            quadSize *= 0.7F;
            lifetime = Math.round(lifetime * 0.65F);
            lift = 0.0014F;
        } else {
            lift = 0.005F + random.nextFloat() * 0.007F;
        }
        tintSteam();
    }

    private void tintSteam() {
        float heat = Math.max(0, 1 - age / 16F);
        setColor(1, 1 - 0.23F * heat, 1 - 0.49F * heat);
    }

    @Override
    protected int getLightColor(float partialTick) {
        int light = super.getLightColor(partialTick);
        if (style != Style.IGNITION_STEAM && style != Style.TRAIL) return light;
        int sky = LightTexture.sky(light);
        // The client light engine can lag behind newly received terrain at launch.
        if (sky == 0 && level.dimensionType().hasSkyLight()
                && level.hasChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4)
                && y >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z))) {
            sky = 15;
        }
        int flash = style == Style.IGNITION_STEAM ? 15 - age / 2 : 0;
        return LightTexture.pack(Math.max(LightTexture.block(light), flash), sky);
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) {
            remove();
            return;
        }
        xo = x;
        yo = y;
        zo = z;
        // Sable resolves nearby sublevels in Particle.tick even when block physics is disabled.
        setPos(x + xd, y + yd, z + zd);
        xd *= friction;
        yd *= friction;
        zd *= friction;
        if (style == Style.IGNITION_STEAM) {
            yd += age < 28 ? lift : 0.002;
            tintSteam();
        }
        oRoll = roll;
        roll += spin;
        setAlpha(opacity * Math.max(0, 1 - (float) age / lifetime));
    }

    @Override
    public float getQuadSize(float partialTick) {
        float progress = Math.min(1, (age + partialTick) / lifetime);
        if (style == Style.IGNITION_STEAM) {
            float remaining = Math.max(0, 1 - progress * 1.5F);
            progress = 1 - remaining * remaining * remaining;
        }
        return quadSize * Mth.lerp(progress, 1, style.expansion);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return switch (style) {
            case TRAIL -> TRAIL_RENDER_TYPE;
            case IGNITION_STEAM -> STEAM_RENDER_TYPE;
            default -> ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        };
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        // The trail shader can draw the same bearing beyond the world projection's far plane.
        return style == Style.TRAIL ? AABB.INFINITE : super.getRenderBoundingBox(partialTick);
    }
}
