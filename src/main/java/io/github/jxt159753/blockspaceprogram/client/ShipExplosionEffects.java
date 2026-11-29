package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.ShipExplosion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipExplosionEffects {
    private ShipExplosionEffects() {}

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSprite(BlockSpaceProgram.EXPLOSION_FLASH.get(), (type, level, x, y, z, dx, dy, dz) ->
                new BlastParticle(level, x, y, z, dx, dy, dz, Style.FLASH));
        event.registerSprite(BlockSpaceProgram.EXPLOSION_SMOKE.get(), (type, level, x, y, z, dx, dy, dz) ->
                new BlastParticle(level, x, y, z, dx, dy, dz, Style.SMOKE));
        event.registerSprite(BlockSpaceProgram.EXPLOSION_DEBRIS.get(), (type, level, x, y, z, dx, dy, dz) ->
                new BlastParticle(level, x, y, z, dx, dy, dz, Style.DEBRIS));
    }

    public static void receive(ShipExplosion explosion, boolean onboard) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        ShipSoundClient.explosion(minecraft, explosion, onboard);
        var random = minecraft.level.random;
        var setting = minecraft.options.particles().get();
        float radius = explosion.radius();
        Vec3 center = explosion.position();
        ShipCameraShake.explosion(center, radius);
        spawn(minecraft, BlockSpaceProgram.EXPLOSION_FLASH.get(), center, Vec3.ZERO, 0.85F * radius, 8);
        if (setting == ParticleStatus.MINIMAL) {
            return;
        }

        float density = Mth.clamp(explosion.relativeDensity(), 0, 1);
        float countScale = setting == ParticleStatus.DECREASED ? 0.5F : 1;
        int smokeCount = Math.round(Math.min(84, 6 * radius) * countScale);
        int debrisCount = Math.round(Math.min(72, 5 * radius) * countScale);
        for (int index = 0; index < smokeCount; index++) {
            Vec3 direction = direction(random);
            Vec3 start = center.add(direction.scale(0.28 * random.nextFloat() * radius));
            Vec3 velocity = direction.scale(0.035 * radius * (0.5 + random.nextFloat()))
                    .add(0, 0.045 * density, 0);
            int lifetime = Math.round(Mth.lerp(density, 4, 30)) + random.nextInt(4);
            spawn(minecraft, BlockSpaceProgram.EXPLOSION_SMOKE.get(), start, velocity,
                    radius * (0.19F + 0.19F * random.nextFloat()), lifetime);
        }
        for (int index = 0; index < debrisCount; index++) {
            Vec3 direction = direction(random);
            Vec3 start = center.add(direction.scale(0.18 * radius));
            Vec3 velocity = direction.scale(0.14 * radius * (0.5 + random.nextFloat()));
            spawn(minecraft, BlockSpaceProgram.EXPLOSION_DEBRIS.get(), start, velocity,
                    0.06F + 0.025F * radius * random.nextFloat(), 12 + random.nextInt(8));
        }
    }

    private static Vec3 direction(RandomSource random) {
        return new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
    }

    private static void spawn(Minecraft minecraft, SimpleParticleType type, Vec3 position, Vec3 velocity,
            float size, int lifetime) {
        // Counts are chosen above. LevelRenderer would apply another distance and particle-setting filter.
        if (minecraft.particleEngine.createParticle(type, position.x, position.y, position.z,
                velocity.x, velocity.y, velocity.z) instanceof BlastParticle particle) {
            particle.resize(size, lifetime);
        }
    }

    private enum Style {
        FLASH(1, 0, 1),
        SMOKE(0.92F, 0, 0.65F),
        DEBRIS(0.93F, 0.45F, 1);

        final float friction;
        final float gravity;
        final float opacity;

        Style(float friction, float gravity, float opacity) {
            this.friction = friction;
            this.gravity = gravity;
            this.opacity = opacity;
        }
    }

    private static final class BlastParticle extends TextureSheetParticle {
        private final Style style;

        BlastParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, Style style) {
            super(level, x, y, z);
            this.style = style;
            setParticleSpeed(dx, dy, dz);
            friction = style.friction;
            gravity = style.gravity;
            setAlpha(style.opacity);
            hasPhysics = style == Style.DEBRIS;
            roll = oRoll = random.nextFloat() * Mth.TWO_PI;
            lifetime = 10;
        }

        void resize(float size, int lifetime) {
            quadSize = size;
            this.lifetime = lifetime;
        }

        @Override
        public void tick() {
            super.tick();
            setAlpha(style.opacity * Math.max(0, 1F - (float) age / lifetime));
        }

        @Override
        public float getQuadSize(float partialTick) {
            return style == Style.DEBRIS ? quadSize : quadSize * Mth.lerp((age + partialTick) / lifetime, 0.65F, 1.25F);
        }

        @Override
        protected int getLightColor(float partialTick) {
            return style == Style.FLASH ? LightTexture.FULL_BRIGHT : super.getLightColor(partialTick);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
