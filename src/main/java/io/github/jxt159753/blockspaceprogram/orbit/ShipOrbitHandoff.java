package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.slf4j.Logger;

/** Moves ships between dimension-local Sable bodies and the shared orbit store on the server thread. */
final class ShipOrbitHandoff {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double HANDOFF_LOOKAHEAD_SECONDS = 10;
    private static final double MAX_FIT_VELOCITY_ERROR = 0.001;
    private static final TicketType<ChunkPos> HANDOFF_TICKET = TicketType.create(
            "blockspaceprogram:handoff", Comparator.comparingLong(ChunkPos::toLong), 3 * OrbitalSavedData.TICKS_PER_SECOND);

    private ShipOrbitHandoff() {}

    static void tick(MinecraftServer server, OrbitalSavedData data, double previousSeconds, boolean warped,
            Map<ResourceLocation, Double> descentRadii) {
        var system = data.system();
        var region = OrbitalRegion.get(server);
        var space = server.getLevel(BlockSpaceProgram.ORBITAL_SPACE);
        var warp = data.timeWarp();
        if (space != null) {
            region.tick(space, data, previousSeconds, warped);
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level == space) {
                continue;
            }
            var body = system.bodyInDimension(level.dimension().location());
            var boundary = boundary(level, body);
            if (body != null) {
                for (var ship : SableShipFlight.activeShips(level)) {
                    OrbitalMilestones.inDimension(level, system, body, ship, data.orbitSeconds());
                    if (boundary != null && space != null && data.orbitTicks() % OrbitalRegion.CONTACT_INTERVAL == 0) {
                        preloadAscent(level, boundary, body, space, data, region, ship.activeFlight());
                    }
                }
            }
            double ascentY = boundary == null ? Double.POSITIVE_INFINITY : boundary.seaLevel() + boundary.ascent();
            var ascents = SableShipFlight.takeAscents(level, ascentY);
            if (boundary == null) {
                continue;
            }
            for (var ship : ascents) {
                var flight = ship.activeFlight();
                if (flight == null || data.ship(ship.getUUID()) != null) {
                    continue;
                }
                Orbit orbit;
                var propellant = ship.propellant();
                try {
                    var motion = flight.motion();
                    var frame = dimensionFrame(level, system, body, boundary.seaLevel(), motion.center(),
                            data.orbitSeconds());
                    if (frame == null) {
                        continue;
                    }
                    orbit = fit(body, frame.toOrbit(motion.velocity()), data.orbitSeconds());
                    if (flight.carriesPlayer()) {
                        pauseWarpForTransfer(level, warp, flight);
                        if (!region.enter(data, ship, orbit, motion, frame.dimensionToInertialRotation())) {
                            continue;
                        }
                        if (level.dimension().equals(Level.OVERWORLD) && level.players().isEmpty()
                                && OrbitalTimeWarp.isPrivateWorld(server)) {
                            ((DepartureChunkUnloads) level.getChunkSource().chunkMap).bsp$budgetDepartureUnloads();
                        }
                    } else {
                        storeFlight(data, ship, motion, orbit, frame.dimensionToInertialRotation());
                    }
                } catch (RuntimeException error) {
                    LOGGER.warn("Could not put ship {} on orbit", ship.getUUID(), error);
                    continue;
                }
                NeoForge.EVENT_BUS.post(ShipOrbitEvent.enteredOrbit(ship.getUUID(), ship.owner(), orbit, propellant));
            }
        }
        checkDescents(server, data, previousSeconds, descentRadii);
        if (!warped && warp.watchingHandoff()) {
            warp.updateHandoff(server, approachingCrewHandoff(server, data, region, space));
        }
    }

    private static boolean approachingCrewHandoff(MinecraftServer server, OrbitalSavedData data, OrbitalRegion region,
            @Nullable ServerLevel space) {
        var owner = server.getPlayerList().getPlayers().stream().filter(OrbitalTimeWarp::canUse).findFirst().orElse(null);
        var ship = owner == null ? null : SableShipFlight.carriedShip(owner);
        if (ship == null) {
            return false;
        }
        var level = owner.serverLevel();
        var system = data.system();
        if (level == space) {
            if (region.awaitingDescent(ship.getUUID())) {
                return true;
            }
            var state = region.absoluteShipState(ship, data);
            if (state == null) {
                return false;
            }
            double now = data.orbitSeconds();
            var body = system.centerAt(state.position(), now);
            var target = surfaceLevel(server, body);
            var boundary = boundary(target, body);
            if (boundary == null) {
                return false;
            }
            var relative = state.subtract(system.bodyState(body.id(), now));
            double radius = relative.position().length();
            double closingSpeed = -relative.position().dot(relative.velocity()) / radius;
            return OrbitalTimeWarp.approachingHandoff(radius - (body.radius() + boundary.descent()), closingSpeed);
        }
        var body = system.bodyInDimension(level.dimension().location());
        var boundary = boundary(level, body);
        if (boundary == null) {
            return false;
        }
        var motion = ship.activeFlight().motion();
        double distance = boundary.seaLevel() + boundary.ascent() - motion.center().y;
        return distance >= 0 && PlanetFrame.isInProjection(body, motion.center())
                && OrbitalTimeWarp.approachingHandoff(distance, motion.velocity().y);
    }

    static void pauseWarpForTransfer(ServerLevel source, OrbitalTimeWarp warp, SableShipFlight flight) {
        // A ship can cross between samples, for example after a sudden change in velocity.
        if (warp.watchingHandoff() && source.players().stream()
                .anyMatch(player -> OrbitalTimeWarp.canUse(player) && flight.carries(player))) {
            warp.pauseForTransfer(source.getServer());
        }
    }

    private static void preloadAscent(ServerLevel level, Boundary boundary, CelestialBody body,
            ServerLevel space, OrbitalSavedData data, OrbitalRegion region, SableShipFlight flight) {
        var motion = flight.motion();
        double height = boundary.seaLevel() + boundary.ascent() - motion.center().y;
        if (height < 0 || motion.velocity().y <= 0 || height > motion.velocity().y * HANDOFF_LOOKAHEAD_SECONDS
                || !flight.carriesPlayer()) {
            return;
        }
        var system = data.system();
        double now = data.orbitSeconds();
        var frame = dimensionFrame(level, system, body, boundary.seaLevel(), motion.center(), now);
        if (frame != null) {
            var state = frame.toOrbit(motion.velocity()).add(system.bodyState(body.id(), now));
            var position = region.entryPosition(space, data, state);
            if (position != null && validPosition(space, position)) {
                requestHandoffChunks(space, position, flight.handoffRadius() + 1);
            }
        }
    }

    @Nullable
    static PlanetFrame dimensionFrame(ServerLevel level, OrbitalSystem system, CelestialBody body, double seaLevel,
            Vec3 position, double seconds) {
        return PlanetFrame.isInProjection(body, position)
                ? PlanetFrame.atDimension(system, body, seaLevel, WorldWrapping.in(level).fold(position), seconds) : null;
    }

    static Map<ResourceLocation, Double> descentRadii(MinecraftServer server, OrbitalSystem system) {
        var radii = new HashMap<ResourceLocation, Double>();
        for (var body : system.bodies()) {
            double radius = descentRadius(server, body);
            if (radius > 0) {
                radii.put(body.id(), radius);
            }
        }
        return radii;
    }

    static boolean crossedDescent(MinecraftServer server, OrbitalSavedData data, Orbit orbit) {
        var system = data.system();
        double radius = descentRadius(server, system.body(orbit.center()));
        return OrbitalDescent.reached(OrbitalDescent.firstTime(system, orbit, radius), data.orbitSeconds());
    }

    @Nullable
    private static ServerLevel surfaceLevel(MinecraftServer server, CelestialBody body) {
        return body.dimension() == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, body.dimension()));
    }

    private static double descentRadius(MinecraftServer server, CelestialBody body) {
        var level = surfaceLevel(server, body);
        var boundary = boundary(level, body);
        return boundary == null ? 0 : body.radius() + boundary.descent();
    }

    static double atmosphereRadius(CelestialBody body) {
        if (body.dimension() == null) return 0;
        var profile = PlanetFlightProperties.profile(body.dimension());
        return profile != null && profile.flight().hasAtmosphere()
                ? body.radius() + profile.flight().atmosphereTop() : 0;
    }

    private static void checkDescents(MinecraftServer server, OrbitalSavedData data, double previousSeconds,
            Map<ResourceLocation, Double> radii) {
        var system = data.system();
        double now = data.orbitSeconds();
        boolean retry = server.getTickCount() % OrbitalSavedData.TICKS_PER_SECOND == 0;
        var returned = new ArrayList<ShipOrbitEvent>();
        for (OrbitingShip ship : data.ships()) {
            var orbit = ship.orbit();
            double radius = radii.getOrDefault(orbit.center(), 0.0);
            if (radius == 0) {
                continue;
            }
            var descent = data.pendingDescent(ship.id());
            double crossing = descent == null ? OrbitalDescent.firstTime(system, orbit, radius) : descent.seconds();
            if (crossing > now + HANDOFF_LOOKAHEAD_SECONDS || (!retry && crossing <= previousSeconds)) {
                continue;
            }
            var body = system.body(orbit.center());
            ServerLevel level = surfaceLevel(server, body);
            var boundary = boundary(level, body);
            if (boundary == null) {
                continue;
            }
            try {
                // Use the boundary state even when a fast ship has passed through it during this tick.
                var state = descent == null ? system.relativeState(orbit, crossing) : descent.state(system);
                var frame = PlanetFrame.atOrbit(system, body, boundary.seaLevel(), state.position(), crossing);
                var position = WorldWrapping.in(level).fold(frame.dimensionPosition());
                if (!validPosition(level, position)) {
                    continue;
                }
                boolean ready = requestHandoffChunks(level, position, 0);
                if (descent == null || !ready) {
                    continue;
                }
                var motion = toDimension(ship, frame, position, frame.toDimensionVelocity(state.velocity()));
                checkEnergy(body, state, PlanetFrame.atDimension(system, body, boundary.seaLevel(), motion.center(), crossing)
                        .toOrbit(motion.velocity()));
                var restored = restoreFlight(data, level, ship, motion, frame.dimensionToInertialRotation().conjugate(), true);
                if (restored != null) {
                    returned.add(ShipOrbitEvent.leftOrbit(ship.id(), ship.ownerId(), body.dimension(), orbit, restored.propellant()));
                }
            } catch (RuntimeException error) {
                LOGGER.warn("Could not return ship {} to {}", ship.id(), body.id(), error);
            }
        }
        returned.forEach(event -> data.remove(event.shipId()));
        returned.forEach(NeoForge.EVENT_BUS::post);
    }

    static void placeInOrbit(ServerLevel level, UUID id, Orbit orbit) {
        var data = OrbitalSavedData.get(level.getServer());
        var system = data.system();
        var body = system.body(orbit.center());
        var state = system.relativeState(orbit, data.orbitSeconds());
        var profile = body.dimension() == null ? null : PlanetFlightProperties.profile(body.dimension());
        double minimumAltitude = profile == null ? 0 : profile.handoff().map(PlanetFlightProperties.HandoffHeights::descent)
                .orElse(0.0);
        if (!(state.position().length() >= body.radius() + minimumAltitude)
                || !Double.isFinite(state.specificEnergy(body.gravitationalParameter()))) {
            throw new IllegalArgumentException("The orbit must start at or above the destination's descent altitude");
        }
        var existing = data.ship(id);
        if (existing != null) {
            // A debug placement replaces the planned path, which invalidates any queued burn.
            data.put(new OrbitingShip(id, orbit, existing.orientation(), existing.angularVelocity(), existing.shipData()));
            return;
        }
        var ship = physicalShip(level, id);
        var flight = ship.activeFlight();
        if (flight.carriesPlayer()) {
            throw new IllegalArgumentException("The ship is carrying a player");
        }
        var departure = requireBodyInDimension(system, level);
        var motion = flight.motion();
        var position = WorldWrapping.in(level).fold(motion.center());
        var frame = PlanetFrame.atDimension(system, departure, seaLevel(departure), position, data.orbitSeconds());
        storeFlight(data, ship, motion, orbit, frame.dimensionToInertialRotation());
    }

    static Vec3 placeInDimension(ServerLevel level, UUID id, Vec3 requested, Vec3 velocity) {
        Vec3 position = WorldWrapping.in(level).fold(requested);
        if (!validPosition(level, position) || !Double.isFinite(velocity.lengthSqr())) {
            throw new IllegalArgumentException("Expected a position inside the world and a finite velocity");
        }
        var data = OrbitalSavedData.get(level.getServer());
        var existing = data.ship(id);
        if (existing == null) {
            var flight = physicalShip(level, id).activeFlight();
            var motion = flight.motion();
            flight.setMotion(new Motion(position, velocity, motion.orientation(), motion.angularVelocity()));
        } else {
            var system = data.system();
            var body = requireBodyInDimension(system, level);
            var frame = PlanetFrame.atDimension(system, body, seaLevel(body), position, data.orbitSeconds());
            var motion = toDimension(existing, frame, position, velocity);
            if (restoreFlight(data, level, existing, motion, frame.dimensionToInertialRotation().conjugate(), false) == null) {
                throw new IllegalArgumentException("Unable to restore the saved ship in this dimension");
            }
            data.remove(id);
        }
        return position;
    }

    static void storeFlight(OrbitalSavedData data, AssembledShipEntity ship, Motion motion, Orbit orbit,
            Quaterniondc rotation) {
        var orientation = new Quaterniond(rotation).mul(motion.orientation());
        var angular = motion.angularVelocity();
        var inertialAngular = rotation.transform(new Vector3d(angular.x, angular.y, angular.z));
        var snapshot = new OrbitingShip(ship.getUUID(), orbit, orientation,
                new Vec3(inertialAngular.x, inertialAngular.y, inertialAngular.z), ship.orbitSnapshot());
        var flight = ship.activeFlight();
        data.store(snapshot, flight.handoffControls(rotation, orientation));
        flight.removeForOrbit();
    }

    @Nullable
    static AssembledShipEntity restoreFlight(OrbitalSavedData data, ServerLevel level, OrbitingShip ship, Motion motion,
            Quaterniondc rotation, boolean reentry) {
        return restoreFlight(data, level, ship, motion, rotation, reentry, reentry);
    }

    @Nullable
    static AssembledShipEntity restoreFlight(OrbitalSavedData data, ServerLevel level, OrbitingShip ship, Motion motion,
            Quaterniondc rotation, boolean reentry, boolean incremental) {
        long gameTime = level.getServer().overworld().getGameTime();
        var source = data.restoreSource(ship);
        if (source == null || ship.debrisExpired(gameTime, ShipServerConfig.debrisLifetimeTicks())) {
            return null;
        }
        var restored = AssembledShipEntity.restoreFromOrbit(level, ship.id(), source::snapshot, motion, reentry,
                incremental ? source : null, source::valid);
        var controls = data.handoffControls(ship.id());
        if (restored != null && controls != null) {
            var flight = restored.activeFlight();
            try {
                flight.inheritHandoffControls(controls, rotation);
            } catch (RuntimeException error) {
                flight.removeForOrbit();
                throw error;
            }
        }
        return restored;
    }

    @Nullable
    static RegionDescent regionDescent(MinecraftServer server, OrbitalSystem system, AssembledShipEntity ship, OrbitalState absolute,
            double now, boolean forecast) {
        var body = system.centerAt(absolute.position(), now);
        var level = surfaceLevel(server, body);
        var boundary = boundary(level, body);
        if (boundary == null) {
            return null;
        }
        var state = absolute.subtract(system.bodyState(body.id(), now));
        double radius = body.radius() + boundary.descent();
        if (state.position().lengthSqr() > radius * radius || state.position().dot(state.velocity()) >= 0) {
            if (forecast) {
                preloadRegionDescent(level, system, body, boundary, ship, state, now);
            }
            return null;
        }
        var frame = PlanetFrame.atOrbit(system, body, boundary.seaLevel(), state.position(), now);
        Vec3 velocity = frame.toDimensionVelocity(state.velocity());
        checkEnergy(body, state, PlanetFrame.atDimension(system, body, boundary.seaLevel(), frame.dimensionPosition(), now)
                .toOrbit(velocity));
        return validPosition(level, frame.dimensionPosition()) ? new RegionDescent(level, frame, velocity) : null;
    }

    private static void preloadRegionDescent(ServerLevel level, OrbitalSystem system, CelestialBody body, Boundary boundary,
            AssembledShipEntity ship, OrbitalState state, double now) {
        var flight = ship.activeFlight();
        if (flight == null) {
            return;
        }
        double mu = body.gravitationalParameter();
        OrbitElements path;
        try {
            path = OrbitElements.fromState(mu, state, now);
        } catch (IllegalArgumentException error) {
            // A radial trajectory can still hand off from its live state at the boundary.
            return;
        }
        double crossing = path.inwardCrossing(mu, body.radius() + boundary.descent(), now);
        if (crossing <= now + HANDOFF_LOOKAHEAD_SECONDS) {
            var frame = PlanetFrame.atOrbit(system, body, boundary.seaLevel(), path.stateAt(mu, crossing).position(), crossing);
            if (validPosition(level, frame.dimensionPosition())) {
                requestHandoffChunks(level, frame.dimensionPosition(), flight.handoffRadius() + 1);
            }
        }
    }

    private static boolean requestHandoffChunks(ServerLevel level, Vec3 position, double radius) {
        var wrapping = WorldWrapping.in(level);
        var center = wrapping.fold(position);
        var chunks = level.getChunkSource();
        int minX = SectionPos.posToSectionCoord(center.x - radius);
        int maxX = SectionPos.posToSectionCoord(center.x + radius);
        int minZ = SectionPos.posToSectionCoord(center.z - radius);
        int maxZ = SectionPos.posToSectionCoord(center.z + radius);
        boolean ready = true;
        // Sable looks up terrain underneath the whole body, even above the build height.
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                var block = new BlockPos(SectionPos.sectionToBlockCoord(x), 0, SectionPos.sectionToBlockCoord(z));
                var chunk = new ChunkPos(wrapping.fold(block));
                chunks.addRegionTicket(HANDOFF_TICKET, chunk, 2, chunk);
                ready &= chunks.isPositionTicking(chunk.toLong());
            }
        }
        return ready;
    }

    record RegionDescent(ServerLevel level, PlanetFrame frame, Vec3 velocity) {
        boolean ready(AssembledShipEntity ship) {
            var flight = ship.activeFlight();
            return flight != null && requestHandoffChunks(level, frame.dimensionPosition(), flight.handoffRadius() + 1);
        }

        boolean transfer(AssembledShipEntity ship, long orbitTicks) {
            var flight = ship.activeFlight();
            var before = flight.motion();
            var localToInertial = OrbitalRegion.toInertialRotation();
            var motion = toDimension(frame, WorldWrapping.in(level).fold(frame.dimensionPosition()), velocity,
                    new Quaterniond(localToInertial).mul(before.orientation()), OrbitalRegion.toInertial(before.angularVelocity()));
            return flight.transfer(level, motion, frame.dimensionToInertialRotation().conjugate().mul(localToInertial),
                    true, orbitTicks, null, null, OrbitalRegion.entryBuildMode(ship.design().hullBlockCount(),
                            ShipServerConfig.batchBuildMinHullBlocks())) != null;
        }
    }

    private static Motion toDimension(OrbitingShip ship, PlanetFrame frame, Vec3 position, Vec3 velocity) {
        return toDimension(frame, position, velocity, ship.orientation(), ship.angularVelocity());
    }

    private static Motion toDimension(PlanetFrame frame, Vec3 position, Vec3 velocity, Quaterniond attitude, Vec3 angular) {
        var orientation = frame.dimensionToInertialRotation().conjugate().mul(attitude).normalize();
        return new Motion(position, velocity, orientation, frame.toDimensionDirection(angular));
    }

    static Orbit fit(CelestialBody body, OrbitalState state, double seconds) {
        double mu = body.gravitationalParameter();
        var elements = OrbitElements.fromState(mu, state, seconds);
        var fitted = elements.stateAt(mu, seconds);
        checkEnergy(body, state, fitted);
        if (!(state.position().distanceTo(fitted.position()) <= 0.01)
                || !(state.velocity().distanceTo(fitted.velocity()) <= MAX_FIT_VELOCITY_ERROR)) {
            throw new IllegalArgumentException("Orbit fitting did not preserve position and velocity");
        }
        return new Orbit(body.id(), elements);
    }

    static Orbit fitWithRadialFallback(CelestialBody body, OrbitalState state, double seconds) {
        try {
            return fit(body, state, seconds);
        } catch (IllegalArgumentException error) {
            Vec3 position = state.position();
            Vec3 velocity = state.velocity();
            double horizontalSpeed = position.cross(velocity).length() / position.length();
            if (!(horizontalSpeed <= MAX_FIT_VELOCITY_ERROR)) {
                throw error;
            }
            // A conic needs a plane. Choose a well-conditioned perpendicular to the radial direction.
            Vec3 radial = position.normalize();
            Vec3 axis = Math.abs(radial.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            Vec3 tangent = radial.cross(axis).normalize();
            double correction = Math.copySign(0.5 * MAX_FIT_VELOCITY_ERROR, velocity.dot(tangent));
            var adjusted = new OrbitalState(position, velocity.add(tangent.scale(correction)));
            var orbit = fit(body, adjusted, seconds);
            var fittedVelocity = orbit.elements().stateAt(body.gravitationalParameter(), seconds).velocity();
            if (!(velocity.distanceTo(fittedVelocity) <= MAX_FIT_VELOCITY_ERROR)) {
                throw error;
            }
            return orbit;
        }
    }

    private static void checkEnergy(CelestialBody body, OrbitalState before, OrbitalState after) {
        double mu = body.gravitationalParameter();
        double energy = before.specificEnergy(mu);
        double tolerance = Math.max(1e-4, Math.abs(energy) * 1e-9);
        if (!Double.isFinite(energy) || !(Math.abs(energy - after.specificEnergy(mu)) <= tolerance)) {
            throw new IllegalArgumentException("Handoff did not preserve specific orbital energy");
        }
    }

    private static AssembledShipEntity physicalShip(ServerLevel level, UUID id) {
        if (level.getEntity(id) instanceof AssembledShipEntity ship && ship.activeFlight() != null) {
            if (ship.activeFlight().isWrenchCarried() || ship.activeFlight().building()) {
                throw new IllegalArgumentException("The ship is being carried or lowered");
            }
            return ship;
        }
        throw new IllegalArgumentException("No loaded Sable ship with that UUID in this dimension");
    }

    private static CelestialBody requireBodyInDimension(OrbitalSystem system, ServerLevel level) {
        var dimension = level.dimension().location();
        var body = system.bodyInDimension(dimension);
        if (body == null) {
            throw new IllegalArgumentException("No celestial body for dimension " + dimension);
        }
        return body;
    }

    private static double seaLevel(CelestialBody body) {
        var profile = PlanetFlightProperties.profile(body.dimension());
        if (profile == null) {
            throw new IllegalArgumentException("No ship flight properties for " + body.id());
        }
        return profile.flight().seaLevel();
    }

    static boolean validPosition(ServerLevel level, Vec3 position) {
        return Double.isFinite(position.lengthSqr()) && Level.isInSpawnableBounds(BlockPos.containing(position))
                && level.getWorldBorder().isWithinBounds(position);
    }

    @Nullable
    private static Boundary boundary(@Nullable ServerLevel level, @Nullable CelestialBody body) {
        if (level == null || body == null) {
            return null;
        }
        var profile = PlanetFlightProperties.profile(body.dimension());
        if (profile == null || profile.handoff().isEmpty()) {
            return null;
        }
        double seaLevel = profile.flight().seaLevel();
        var heights = profile.handoff().orElseThrow();
        return seaLevel + heights.descent() > level.getMaxBuildHeight()
                ? new Boundary(seaLevel, heights.ascent(), heights.descent()) : null;
    }

    private record Boundary(double seaLevel, double ascent, double descent) {}
}
