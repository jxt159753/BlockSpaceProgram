package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.ShipExplosion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipJoints;
import io.github.jxt159753.blockspaceprogram.assembly.ShipSoundMix;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipSoundClient {
    private static final Map<AssembledShipEntity, FlightSounds> FLIGHTS = new IdentityHashMap<>();
    private static final int IGNITION_LEAD_TICKS = 4;
    private static final int IGNITION_QUIET_TICKS = 10;
    private static final int MOTOR_RANGE = 24;
    private static final int SOUND_RETRY_TICKS = 10;
    @Nullable private static Blast pendingBlast;
    private static boolean handoffReset;

    private ShipSoundClient() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (pendingBlast != null) {
            if (pendingBlast.level == game.level && game.player != null) {
                Listener.current(game).oneShot(BlockSpaceProgram.SHIP_EXPLOSION.get(), SoundSource.BLOCKS,
                        pendingBlast.position, pendingBlast.volume, pendingBlast.pitch);
            }
            pendingBlast = null;
        }
        var sounds = game.getSoundManager();
        FLIGHTS.entrySet().removeIf(entry -> {
            var ship = entry.getKey();
            if (game.player != null && ship.level() == game.level && !ship.isRemoved() && ship.isFlyingShip()) {
                return false;
            }
            entry.getValue().stop(sounds);
            return true;
        });
        if (game.level == null || game.player == null || game.isPaused() || !ModList.get().isLoaded("sable")) {
            return;
        }

        var listener = Listener.current(game);
        for (var entity : game.level.entitiesForRendering()) {
            if (!(entity instanceof AssembledShipEntity ship) || ship.isRemoved() || !ship.isFlyingShip()) {
                continue;
            }
            if (LiveShipHandoff.hides(ship.getUUID())) {
                continue;
            }
            var design = ship.design();
            var frame = SableShipSounds.frame(ship, game.player, listener.wrapping);
            if (design == null || frame == null) {
                var old = FLIGHTS.remove(ship);
                if (old != null) {
                    old.stop(sounds);
                }
                continue;
            }
            float density = ship.relativeAirDensity();
            var playback = new Playback(listener, frame, ShipSoundMix.gain(density, frame.onboard()),
                    ShipSoundMix.pitch(density, frame.onboard()));
            FLIGHTS.computeIfAbsent(ship, ignored -> new FlightSounds()).update(ship, design, playback);
        }
    }

    static @Nullable FlightSounds takeLoops(AssembledShipEntity source) {
        return FLIGHTS.remove(source);
    }

    static void putLoops(AssembledShipEntity target, FlightSounds loops) {
        loops.tickOffset = loops.lastTick - target.tickCount;
        FLIGHTS.put(target, loops);
    }

    public static void resetForHandoff(Runnable stop) {
        handoffReset = true;
        try {
            stop.run();
        } finally {
            handoffReset = false;
        }
    }

    public static boolean isHandoffReset() {
        return handoffReset;
    }

    public static boolean keepDuringHandoff(SoundInstance sound) {
        return sound.getSource() == SoundSource.MUSIC || LiveShipHandoff.keepsSound(sound);
    }

    private record Blast(ClientLevel level, Vec3 position, float volume, float pitch) {}

    static void explosion(Minecraft game, ShipExplosion explosion, boolean onboard) {
        float radius = explosion.radius();
        var listener = Listener.current(game);
        var position = explosion.position();
        float gain = (float) -Math.expm1(-radius / 3.0) * ShipSoundMix.gain(explosion.relativeDensity(), onboard);
        // The ship carries the blast to its occupants, even before their camera has followed a new mount.
        float volume = onboard ? gain : listener.volume(position, gain, Math.min(112, 16 + 8 * radius));
        // A crash can break many nodes in one tick. Keep the loudest impact at this listener.
        if (volume > 0 && (pendingBlast == null || pendingBlast.level != game.level || volume > pendingBlast.volume)) {
            pendingBlast = new Blast(game.level, position, volume, ShipSoundMix.pitch(explosion.relativeDensity(), onboard));
        }
    }

    private static float distanceGain(double distance, double range) {
        return (float) Math.max(0, 1 - distance / range);
    }

    private record Listener(SoundManager sounds, Vec3 camera, WorldWrapping.XAxis wrapping) {
        static Listener current(Minecraft game) {
            return new Listener(game.getSoundManager(), game.gameRenderer.getMainCamera().getPosition(),
                    WorldWrapping.in(game.level));
        }

        float volume(Vec3 position, float gain, double range) {
            return gain * distanceGain(camera.distanceTo(position), range);
        }

        void oneShot(SoundEvent sound, SoundSource source, Vec3 position, float volume, float pitch) {
            if (volume > 0) {
                sounds.play(new SimpleSoundInstance(sound.getLocation(), source, volume, pitch,
                        SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE,
                        position.x, position.y, position.z, false));
            }
        }
    }

    private record Playback(Listener listener, SableShipSounds.Frame frame, float gain, float pitch) {
        Vec3 position(Vec3 local) {
            return listener.wrapping.nearestCopy(listener.camera, frame.toWorld().apply(local));
        }

        double distance(Vec3 local, Vec3 position) {
            var eye = frame.localEye();
            return eye == null ? listener.camera.distanceTo(position) : eye.distanceTo(local);
        }

        float volume(Vec3 local, Vec3 position, float sourceGain, double range, boolean engine) {
            float attenuation = distanceGain(distance(local, position), range);
            if (engine && frame.onboard()) {
                return ShipSoundMix.onboardEngineGain(sourceGain * attenuation) * gain;
            }
            return sourceGain * gain * attenuation;
        }
    }

    static final class FlightSounds {
        private final EngineLoop chemical = new EngineLoop(BlockSpaceProgram.SHIP_ENGINE_CHEMICAL.get());
        private final EngineLoop electric = new EngineLoop(BlockSpaceProgram.SHIP_ENGINE_ELECTRIC.get());
        private final Loop joint = new Loop(BlockSpaceProgram.SHIP_JOINT_MOTOR.get());
        private final Loop rcs = new Loop(BlockSpaceProgram.SHIP_RCS.get());
        private final Loop reentry = new Loop(BlockSpaceProgram.SHIP_REENTRY.get());
        @Nullable private ShipDesign layout;
        private List<ShipJoints.Connection> connections = List.of();
        private boolean initialized;
        private int ignitionReady;
        private int tickOffset;
        private int lastTick;

        void update(AssembledShipEntity ship, ShipDesign design, Playback playback) {
            var firing = ship.firingEngines();
            var openings = ship.rcsOpenings();
            var settings = ship.engineSettings();
            double throttle = ship.throttle() * 0.01;
            var chemicalThrust = new Emitter();
            var electricThrust = new Emitter();
            var rcsThrust = new Emitter();
            if (!firing.isEmpty() || openings.length > 0) {
                int engineIndex = 0;
                int rcsIndex = 0;
                for (int nodeIndex = 0; nodeIndex < design.nodes().size(); nodeIndex++) {
                    var node = design.nodes().get(nodeIndex);
                    var engines = node.engines();
                    for (int i = 0; i < engines.size(); i++) {
                        if (firing.get(engineIndex++)) {
                            var engine = engines.get(i);
                            var emitter = engine.electricPower() > 0 ? electricThrust : chemicalThrust;
                            double output = throttle * settings.get(nodeIndex, i).opening();
                            var local = SableShipRendering.local(ship, nodeIndex, 1, node.point(engine.outlet().point()));
                            emitter.add(local, engine.performance().thrust() * output);
                        }
                    }
                    for (var thruster : node.rcs()) {
                        int index = rcsIndex++;
                        if (index < openings.length && openings[index] > 0) {
                            double opening = (double) openings[index] / AssembledShipEntity.RCS_MAX_OPENING;
                            var local = SableShipRendering.local(ship, nodeIndex, 1, node.point(thruster.outlet().point()));
                            rcsThrust.add(local, opening * thruster.performance().thrust());
                        }
                    }
                }
            }

            int tick = ship.tickCount + tickOffset;
            lastTick = tick;
            // A mixed bank starting together shares a single ignition. Ignore rapid throttle chatter.
            boolean lightChemical = chemicalThrust.thrust > 0 && !chemical.firing;
            boolean lightElectric = electricThrust.thrust > 0 && !electric.firing;
            boolean ignite = initialized && tick >= ignitionReady;
            if (lightChemical || lightElectric) ignitionReady = tick + IGNITION_QUIET_TICKS;
            chemical.update(tick, playback, chemicalThrust, ignite && lightChemical);
            electric.update(tick, playback, electricThrust, ignite && lightElectric && !lightChemical);
            updateMotor(ship, design, tick, playback);
            double rcsPower = rcsThrust.thrust / 350;
            rcs.update(tick, playback, rcsThrust.center(), (float) (-0.48 * Math.expm1(-rcsPower)),
                    Math.min(36, 12 + 8 * Math.sqrt(rcsPower)), false);
            // The temperature ratio is positive even at ambient temperature.
            float heat = ship.reentryWindward().lengthSquared() == 0 ? 0 : Math.clamp(ship.reentryHeatRatio(), 0, 1);
            reentry.update(tick, playback, heat > 0 ? design.bounds().getCenter() : Vec3.ZERO, 0.68F * heat, 48, false);
            initialized = true;
        }

        private void updateMotor(AssembledShipEntity ship, ShipDesign design, int tick, Playback playback) {
            if (layout != design) {
                layout = design;
                connections = ShipJoints.connections(design);
            }
            // Keep a single motor channel, but locate it at the nearest moving mechanism.
            double nearest = MOTOR_RANGE;
            Vec3 source = Vec3.ZERO;
            for (var reading : ship.jointReadings()) {
                if (!reading.moving() || reading.locked() || reading.number() < 1 || reading.number() > connections.size()) {
                    continue;
                }
                var link = connections.get(reading.number() - 1);
                var local = SableShipRendering.local(ship, link.motorNode(design), 1, link.joint().origin());
                double distance = playback.distance(local, playback.position(local));
                if (distance < nearest) {
                    nearest = distance;
                    source = local;
                }
            }
            joint.update(tick, playback, source, nearest < MOTOR_RANGE ? 0.42F : 0, MOTOR_RANGE, false);
        }

        void stop(SoundManager sounds) {
            chemical.loop.stop(sounds);
            electric.loop.stop(sounds);
            joint.stop(sounds);
            rcs.stop(sounds);
            reentry.stop(sounds);
        }

        boolean owns(SoundInstance sound) {
            return chemical.loop.playing == sound || electric.loop.playing == sound
                    || joint.playing == sound || rcs.playing == sound || reentry.playing == sound;
        }
    }

    private static final class Emitter {
        private double thrust;
        private Vec3 weighted = Vec3.ZERO;

        void add(Vec3 point, double force) {
            thrust += force;
            weighted = weighted.add(point.scale(force));
        }

        Vec3 center() {
            return thrust > 0 ? weighted.scale(1 / thrust) : Vec3.ZERO;
        }
    }

    private static final class EngineLoop {
        private final Loop loop;
        private boolean firing;
        private int loopStart;

        EngineLoop(SoundEvent event) {
            loop = new Loop(event);
        }

        void update(int tick, Playback playback, Emitter emitter, boolean ignite) {
            double power = emitter.thrust / 80_000;
            float gain = (float) -Math.expm1(-Math.sqrt(power));
            double range = Math.min(96, 20 + 24 * Math.sqrt(power));
            boolean working = emitter.thrust > 0;
            Vec3 local = emitter.center();
            if (ignite) {
                Vec3 position = playback.position(local);
                float volume = playback.volume(local, position, 0.85F * gain, range, true);
                playback.listener.oneShot(BlockSpaceProgram.SHIP_ENGINE_IGNITE.get(), SoundSource.NEUTRAL,
                        position, volume, playback.pitch);
                loopStart = tick + IGNITION_LEAD_TICKS;
            }
            firing = working;
            loop.update(tick, playback, local, working && tick >= loopStart ? gain : 0, range, true);
        }
    }

    private static final class Loop {
        private final SoundEvent event;
        @Nullable private ShipLoop playing;
        private int retryAt;

        Loop(SoundEvent event) {
            this.event = event;
        }

        void update(int tick, Playback playback, Vec3 local, float gain, double range, boolean engine) {
            var listener = playback.listener;
            if (playback.gain <= 0) {
                stop(listener.sounds);
                return;
            }
            if (gain <= 0) {
                if (playing != null && playing.fadeOut()) stop(listener.sounds);
                return;
            }
            Vec3 position = playback.position(local);
            // OpenAL sets the linear range once. Mix distance here so thrust can change it while the loop plays.
            float volume = playback.volume(local, position, gain, range, engine);
            if (volume <= 0) {
                stop(listener.sounds);
            } else if (playing != null && listener.sounds.isActive(playing)) {
                playing.update(position, volume, playback.pitch);
            } else if (playing == null || tick >= retryAt) {
                playing = new ShipLoop(event);
                playing.update(position, volume, playback.pitch);
                listener.sounds.play(playing);
                retryAt = tick + SOUND_RETRY_TICKS;
            }
        }

        void stop(SoundManager sounds) {
            if (playing != null) {
                sounds.stop(playing);
                playing = null;
            }
        }
    }

    private static final class ShipLoop extends AbstractTickableSoundInstance {
        ShipLoop(SoundEvent sound) {
            super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            volume = 0;
            looping = true;
            attenuation = Attenuation.NONE;
        }

        void update(Vec3 position, float gain, float tone) {
            x = position.x;
            y = position.y;
            z = position.z;
            volume = ShipSoundMix.loopVolume(volume, gain);
            pitch = tone;
        }

        boolean fadeOut() {
            volume = ShipSoundMix.loopVolume(volume, 0);
            return volume == 0;
        }

        @Override
        public void tick() {
            // FlightSounds updates all channels from the same ship state in one pass.
        }
    }
}
