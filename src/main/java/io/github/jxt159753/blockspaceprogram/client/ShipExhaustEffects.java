package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.client.ExhaustParticle.Style;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipExhaustEffects {
    private static final int TRACE_INTERVAL = 3;
    private static final int MAX_PARTICLES_PER_TICK = 32;
    private static final int DUST_GRAY = 0xFFDBD9D4;

    private ShipExhaustEffects() {}

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AssembledShipEntity ship)
                || !(ship.level() instanceof ClientLevel level)
                || !ship.isFlyingShip()
                || (ship.tickCount + ship.getId()) % TRACE_INTERVAL != 0) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        var setting = minecraft.options.particles().get();
        if (setting == ParticleStatus.MINIMAL) {
            return;
        }
        var design = ship.design();
        double throttle = ship.throttle() * 0.01;
        var firing = ship.firingEngines();
        if (design == null || throttle <= 0 || firing.isEmpty()) {
            return;
        }

        boolean sable = ModList.get().isLoaded("sable");
        double density = ship.relativeAirDensity();
        var impacts = new ArrayList<Impact>();
        double requested = 0;
        int engineIndex = 0;
        for (var node : design.nodes()) {
            for (var engine : node.engines()) {
                if (!firing.get(engineIndex++)) {
                    continue;
                }
                double thrust = engine.performance().thrust();
                double range = ExhaustImpact.range(thrust, throttle);
                if (range <= 0) {
                    continue;
                }
                var outlet = engine.outlet();
                var exhaust = node.pose().rotation().rotate(outlet.exhaust());
                var from = ship.position().add(node.point(outlet.point()).relative(exhaust, 0.008));
                var to = from.relative(exhaust, range);
                var ray = sable ? SableExhaustRaycast.worldRay(ship, from, to) : ray(from, to);
                if (ray != null) {
                    var impact = trace(level, ray, thrust, throttle, density);
                    if (impact != null) {
                        impacts.add(impact);
                        requested += impact.count();
                    }
                }
            }
        }
        if (impacts.isEmpty()) {
            return;
        }

        double scale = Math.min(1, MAX_PARTICLES_PER_TICK / requested);
        if (setting == ParticleStatus.DECREASED) {
            scale *= 0.5;
        }
        // Round the running total so even small contributions share the ship's particle budget.
        double total = level.random.nextFloat();
        for (var impact : impacts) {
            double next = total + scale * impact.count();
            int count = (int) next - (int) total;
            total = next;
            for (int index = 0; index < count; index++) {
                spawn(minecraft, level, impact);
            }
        }
    }

    static ClipContext ray(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty());
    }

    @Nullable
    private static Impact trace(ClientLevel level, ClipContext ray, double thrust, double throttle, double density) {
        var hit = level.clip(ray);
        if (hit.getType() == HitResult.Type.MISS) {
            return null;
        }
        Vec3 location = hit.getLocation();
        double count = ExhaustImpact.particleCount(thrust, throttle, ray.getFrom().distanceTo(location), density);
        if (count <= 0) {
            return null;
        }
        var pos = hit.getBlockPos();
        var state = level.getBlockState(pos);
        var fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            // In a waterlogged block the nearer shape determines whether the ray hit water or solid.
            var solid = ray.getBlockShape(state, level, pos).clip(ray.getFrom(), ray.getTo(), pos);
            if (solid == null || !solid.getLocation().equals(location)) {
                return fluid.is(FluidTags.WATER) && density > 0 && !hit.isInside()
                        ? new Impact(location, hit.getDirection(), Style.STEAM, 0xFFFFFFFF, count) : null;
            }
        }
        var mapColor = state.getMapColor(level, pos);
        int tint = mapColor == MapColor.NONE ? DUST_GRAY : FastColor.ARGB32.lerp(0.55F, DUST_GRAY,
                FastColor.ARGB32.opaque(mapColor.col));
        return new Impact(location, hit.getDirection(), density > 0 ? Style.DUST : Style.VACUUM_DUST, tint, count);
    }

    private static void spawn(Minecraft minecraft, ClientLevel level, Impact impact) {
        var random = level.random;
        var face = impact.face();
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var span = face.getAxis().isVertical() ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        double angle = random.nextDouble() * Math.TAU;
        var radial = span.scale(Math.cos(angle)).add(normal.cross(span).scale(Math.sin(angle)));
        Vec3 start = impact.position().add(normal.scale(0.06)).add(radial.scale(0.22 * random.nextDouble()));
        double speed = random.nextDouble();
        var style = impact.style();
        Vec3 velocity = switch (style) {
            case DUST -> radial.scale(0.14 + 0.17 * speed).add(normal.scale(0.033 + 0.047 * random.nextDouble()));
            case VACUUM_DUST -> radial.scale(0.25 + 0.24 * speed);
            case STEAM -> radial.scale(0.045 + 0.07 * speed).add(0, 0.075 + 0.07 * random.nextDouble(), 0);
        };
        var type = style == Style.STEAM ? BlockSpaceProgram.EXHAUST_STEAM.get() : BlockSpaceProgram.EXHAUST_DUST.get();
        // Counts already respect the particle option and the ship budget.
        if (minecraft.particleEngine.createParticle(type, start.x, start.y, start.z, velocity.x, velocity.y, velocity.z)
                instanceof ExhaustParticle particle) {
            if (style == Style.VACUUM_DUST) {
                particle.applyStyle(style);
            }
            int color = impact.color();
            particle.setColor(FastColor.ARGB32.red(color) / 255F, FastColor.ARGB32.green(color) / 255F,
                    FastColor.ARGB32.blue(color) / 255F);
        }
    }

    private record Impact(Vec3 position, Direction face, Style style, int color, double count) {}
}
