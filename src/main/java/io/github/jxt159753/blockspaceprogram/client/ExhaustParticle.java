package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ExhaustParticle extends TextureSheetParticle {
    private static ShaderInstance trailShader;
    private static final ParticleRenderType TRAIL_RENDER_TYPE = (tesselator, textures) -> {
        if (trailShader == null) {
            return null;
        }
        var buffer = ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT.begin(tesselator, textures);
        RenderSystem.setShader(() -> trailShader);
        RenderSystem.depthMask(false);
        return buffer;
    };

    enum Style {
        DUST(34, 0.57F, 0.84F, 1.75F, 0.06F, 0.955F),
        VACUUM_DUST(8, 0.19F, 0.66F, 1, 0, 1),
        STEAM(30, 0.50F, 0.76F, 1.9F, 0.04F, 0.97F),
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
        oRoll = roll;
        roll += spin;
        setAlpha(opacity * Math.max(0, 1 - (float) age / lifetime));
    }

    @Override
    public float getQuadSize(float partialTick) {
        return quadSize * Mth.lerp(Math.min(1, (age + partialTick) / lifetime), 1, style.expansion);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return style == Style.TRAIL ? TRAIL_RENDER_TYPE : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        // The trail shader can draw the same bearing beyond the world projection's far plane.
        return style == Style.TRAIL ? AABB.INFINITE : super.getRenderBoundingBox(partialTick);
    }
}
