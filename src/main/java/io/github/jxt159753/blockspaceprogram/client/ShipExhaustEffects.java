package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.client.ExhaustParticle.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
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
    private static final double MAX_TRAIL_JUMP = 256;
    private static final double REST_DISTANCE = 0.35;
    private static final int REST_INTERVAL = 8;
    private static final int DUST_GRAY = 0xFFDBD9D4;
    private static final WeakHashMap<AssembledShipEntity, ExhaustState> STATES = new WeakHashMap<>();

    private ShipExhaustEffects() {}

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AssembledShipEntity ship)
                || !(ship.level() instanceof ClientLevel level)
                || !ship.isFlyingShip()) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        var setting = minecraft.options.particles().get();
        var design = ship.design();
        float throttle = ship.throttle() * 0.01F;
        var firing = ship.firingEngines();
        if (design == null || throttle <= 0 || firing.isEmpty()) {
            STATES.remove(ship);
            return;
        }

        int tick = ship.tickCount;
        var previous = STATES.get(ship);
        boolean continuous = previous != null && previous.design() == design && previous.tick() == tick - 1;
        var ignition = continuous ? previous.ignition() : new ExhaustIgnition();
        ignition.tick(firing);
        float density = Mth.clamp(ship.relativeAirDensity(), 0, 1);
        boolean particles = setting != ParticleStatus.MINIMAL;
        boolean traceImpacts = particles && (tick + ship.getId()) % TRACE_INTERVAL == 0;
        boolean traceTrails = particles && density >= ExhaustTrail.MIN_DENSITY;
        var lastTips = continuous ? previous.tips() : null;
        var nextTips = traceTrails ? new TrailTip[firing.length()] : null;
        STATES.put(ship, new ExhaustState(design, tick, ignition, nextTips));
        if (!traceImpacts && !traceTrails) {
            return;
        }

        boolean sable = ModList.get().isLoaded("sable");
        UnaryOperator<Vec3> world = sable ? SableExhaustRaycast.worldTransform(ship) : UnaryOperator.identity();
        if (world == null) {
            return;
        }
        var impacts = new ArrayList<Impact>();
        var trails = new ArrayList<TrailSegment>();
        double impactCount = 0;
        int shipSeed = EnginePlumeRenderer.animationSeed(ship.getUUID());
        int engineIndex = 0;
        var settings = ship.engineSettings();
        for (int nodeIndex = 0; nodeIndex < design.nodes().size(); nodeIndex++) {
            var node = design.nodes().get(nodeIndex);
            if (sable && ship.jointPlotId(1) != null) {
                int part = nodeIndex;
                world = point -> SableShipRendering.world(ship, part, 1, point.subtract(ship.position()));
            }
            var engines = node.engines();
            for (int i = 0; i < engines.size(); i++) {
                int index = engineIndex++;
                float output = (float) (throttle * settings.get(nodeIndex, i).opening());
                if (!firing.get(index) || output <= 0) {
                    continue;
                }
                var engine = engines.get(i);
                boolean leaveTrail = traceTrails && engine.electricPower() == 0;
                if (!traceImpacts && !leaveTrail) {
                    continue;
                }

                double thrust = engine.performance().thrust();
                var outlet = engine.outlet();
                var exhaust = node.pose().rotation().rotate(outlet.exhaust());
                var nozzle = ship.position().add(node.point(outlet.point())
                        .relative(exhaust, EnginePlumeRenderer.OUTLET_OFFSET));
                // Sample immediately on ignition, even between the staggered ground checks.
                boolean starting = leaveTrail && ignition.justStarted(index);
                double range = traceImpacts || starting ? ExhaustImpact.range(thrust, output) : 0;
                if (range > 0) {
                    var ray = ray(world.apply(nozzle), world.apply(nozzle.relative(exhaust, range)));
                    var impact = trace(level, ray, thrust, output, density, sable);
                    if (impact != null) {
                        impacts.add(impact);
                        impactCount += impact.count();
                        double steam = leaveTrail && impact.face() == Direction.UP
                                ? ignition.steamCount(index, impact.count(), ray.getFrom().distanceTo(impact.position()), density)
                                : 0;
                        if (steam > 0) {
                            impacts.add(new Impact(impact.position(), impact.face(), Style.IGNITION_STEAM,
                                    0xFFFFFFFF, steam));
                            impactCount += steam;
                        }
                    }
                }
                if (leaveTrail) {
                    float engineSize = Mth.clamp((float) Math.pow(thrust / 66_667, 0.25), 0.2F, 4);
                    float radius = EnginePlumeRenderer.outletRadius(engine.exitArea());
                    float length = EnginePlumeRenderer.engineLength(radius, output, density, false,
                            EnginePlumeRenderer.animationTick(), shipSeed + index);
                    var tip = world.apply(nozzle.relative(exhaust, length));
                    var last = lastTips != null && index < lastTips.length ? lastTips[index] : null;
                    if (last != null && last.position().distanceToSqr(tip) > MAX_TRAIL_JUMP * MAX_TRAIL_JUMP) {
                        last = null;
                    }
                    double movement = last == null ? 0 : last.position().distanceTo(tip);
                    if (last == null || movement >= REST_DISTANCE || tick - last.tick() >= REST_INTERVAL) {
                        Vec3 emitted = last == null ? null : last.emitted();
                        Vec3 start = emitted == null ? tip : emitted;
                        nextTips[index] = new TrailTip(tip, tick, emitted);
                        trails.add(new TrailSegment(index, start, tip, start.distanceTo(tip), engineSize,
                                ExhaustTrail.requestedParticles(movement)));
                    } else {
                        nextTips[index] = last;
                    }
                }
            }
        }
        double quality = setting == ParticleStatus.DECREASED ? 0.5 : 1;
        int trailCount = emitTrails(minecraft, level, trails, nextTips, tick, density, quality);
        if (impacts.isEmpty()) {
            return;
        }

        double scale = Math.min(quality, (MAX_PARTICLES_PER_TICK * quality - trailCount) / impactCount);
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

    private static int emitTrails(Minecraft minecraft, ClientLevel level, List<TrailSegment> trails,
            TrailTip[] tips, int tick, float density, double quality) {
        if (trails.isEmpty()) {
            return 0;
        }
        int requested = trails.stream().mapToInt(TrailSegment::requested).sum();
        double scale = quality * Math.min(1, (double) ExhaustTrail.MAX_PER_TICK / requested);
        double total = level.random.nextFloat();
        for (var segment : trails) {
            double next = total + scale * segment.requested();
            int count = (int) next - (int) total;
            total = next;
            if (count == 0) {
                continue;
            }
            float radius = ExhaustTrail.radius(segment.engineSize(), segment.distance(), count);
            for (int index = 1; index <= count; index++) {
                Vec3 point = segment.start().lerp(segment.end(), (double) index / count);
                if (minecraft.particleEngine.createParticle(BlockSpaceProgram.EXHAUST_TRAIL.get(),
                        point.x, point.y, point.z, 0, 0, 0) instanceof ExhaustParticle particle) {
                    particle.setTrailAppearance(radius, density);
                }
            }
            tips[segment.engineIndex()] = new TrailTip(segment.end(), tick, segment.end());
        }
        return (int) total;
    }

    private static ClipContext ray(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty());
    }

    @Nullable
    private static Impact trace(ClientLevel level, ClipContext ray, double thrust, double throttle, double density,
            boolean sable) {
        var hit = sable ? SableExhaustRaycast.clip(level, ray) : level.clip(ray);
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
            case IGNITION_STEAM -> radial.scale(0.16 + 1.12 * speed).add(0, 0.035 + 0.095 * random.nextDouble(), 0);
            case TRAIL -> throw new IllegalArgumentException("Expected an exhaust impact");
        };
        var type = style == Style.STEAM || style == Style.IGNITION_STEAM
                ? BlockSpaceProgram.EXHAUST_STEAM.get() : BlockSpaceProgram.EXHAUST_DUST.get();
        // Counts already respect the particle option and the ship budget.
        if (minecraft.particleEngine.createParticle(type, start.x, start.y, start.z, velocity.x, velocity.y, velocity.z)
                instanceof ExhaustParticle particle) {
            if (style == Style.IGNITION_STEAM) {
                particle.startSteam(speed > 0.67);
                return;
            }
            if (style == Style.VACUUM_DUST) {
                particle.applyStyle(style);
            }
            int color = impact.color();
            particle.setColor(FastColor.ARGB32.red(color) / 255F, FastColor.ARGB32.green(color) / 255F,
                    FastColor.ARGB32.blue(color) / 255F);
        }
    }

    private record Impact(Vec3 position, Direction face, Style style, int color, double count) {}

    // Keep the sampling cadence independent of whether the particle budget admitted a puff.
    private record TrailTip(Vec3 position, int tick, @Nullable Vec3 emitted) {}

    private record ExhaustState(ShipDesign design, int tick, ExhaustIgnition ignition, @Nullable TrailTip[] tips) {}

    private record TrailSegment(int engineIndex, Vec3 start, Vec3 end, double distance, float engineSize, int requested) {}
}
