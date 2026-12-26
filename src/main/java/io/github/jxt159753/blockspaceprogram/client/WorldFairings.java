package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings.WorldFit;
import io.github.jxt159753.blockspaceprogram.assembly.PlacedPartEntity;
import io.github.jxt159753.blockspaceprogram.assembly.WorldHullSurvey;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Predicate;
import net.minecraft.Util;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The level thread surveys edited structures. A worker fits each snapshot; only the render thread owns the meshes. */
final class WorldFairings implements AutoCloseable {
    private static final int SEARCH_STEP = 32;

    private final ClientLevel level;
    private final Set<BlockPos> bases = new HashSet<>();
    private final LinkedHashSet<BlockPos> pending = new LinkedHashSet<>();
    private final Map<UUID, TrackedPart> parts = new HashMap<>();
    private final Map<BlockPos, WorldHullSurvey> surveys = new HashMap<>();
    private final Map<BlockPos, WorldFit> fits = new HashMap<>();
    private final Map<BlockPos, Instance> instances = new HashMap<>();
    private final Map<Shape, Mesh> meshes = new HashMap<>();
    private @Nullable WorldHullSurvey search;
    private @Nullable CompletableFuture<Result> worker;
    private @Nullable NoseConeStyles.Settings styles;
    private @Nullable ShellMaterial material;
    private int limit;
    private boolean iris;
    private boolean reload;

    WorldFairings(ClientLevel level) {
        this.level = level;
    }

    void track(BlockPos base, boolean present) {
        if (present) {
            if (bases.add(base)) {
                pending.add(base);
            }
        } else if (bases.remove(base)) {
            pending.remove(base);
            surveys.remove(base);
            hide(base);
        }
    }

    void chunkChanged(long chunk, @Nullable LongSet markers) {
        invalidate(survey -> survey.watchesChunk(chunk), markers == null);
        for (var base : List.copyOf(bases)) {
            if (ChunkPos.asLong(base) == chunk && (markers == null || !markers.contains(base.asLong()))) {
                track(base, false);
            }
        }
        if (markers != null) {
            markers.forEach((long cell) -> track(BlockPos.of(cell), true));
        }
    }

    void blockChanged(BlockPos pos) {
        if (!surveys.isEmpty()) {
            invalidate(survey -> survey.watches(pos), false);
        }
    }

    void addPart(PlacedPartEntity part) {
        parts.put(part.getUUID(), new TrackedPart(part));
    }

    void removePart(PlacedPartEntity part) {
        var previous = parts.get(part.getUUID());
        if (previous != null && previous.entity == part) {
            parts.remove(part.getUUID());
            partChanged(previous);
        }
    }

    private PlacedPartEntity part(UUID id) {
        var tracked = parts.get(id);
        return tracked == null ? null : tracked.entity;
    }

    private void partChanged(TrackedPart part) {
        var id = part.entity.getUUID();
        invalidate(survey -> survey.watchesPart(id, part.bounds) || survey.watchesPart(id, part.entity.getBoundingBox()), false);
    }

    private void invalidate(Predicate<WorldHullSurvey> changed, boolean hide) {
        surveys.entrySet().removeIf(entry -> {
            if (!changed.test(entry.getValue())) {
                return false;
            }
            if (entry.getValue() == search) {
                search = null; // The old worker can finish, but cannot publish.
            }
            if (hide) {
                hide(entry.getKey());
            }
            pending.add(entry.getKey());
            return true;
        });
    }

    void invalidateAll() {
        search = null;
        surveys.clear();
        pending.addAll(bases);
    }

    void reloadMeshes() {
        reload = true;
    }

    void advance(long deadline) {
        int nextLimit = ShipClientConfig.WORLD_FAIRINGS.get() ? BlockSpaceProgram.maxHullBlocks() : 0;
        var nextStyles = NoseConeStyles.client();
        var nextMaterial = NoseConeStyles.clientFairing();
        boolean shaders = BlockSpaceProgram.isIrisShaderPackInUse();
        if (reload || iris != shaders || limit != nextLimit) {
            reload = false;
            iris = shaders;
            limit = nextLimit;
            close();
            invalidateAll();
        }
        if (limit == 0 || bases.isEmpty()) {
            if (worker != null && worker.isDone()) {
                worker = null;
            }
            return;
        }
        if (!nextStyles.equals(styles) || !nextMaterial.equals(material)) {
            styles = nextStyles;
            material = nextMaterial;
            invalidateAll();
        }
        for (var part : parts.values()) {
            if (part.revision != part.entity.placementRevision() || !part.bounds.equals(part.entity.getBoundingBox())) {
                partChanged(part);
                part.revision = part.entity.placementRevision();
                part.bounds = part.entity.getBoundingBox();
            }
        }
        // Leave time for the remaining world shells and for publishing meshes on this frame.
        deadline = Math.min(deadline, System.nanoTime() + 600_000L);
        while (System.nanoTime() < deadline) {
            if (worker != null) {
                if (!worker.isDone()) {
                    return;
                }
                try {
                    var result = worker.join();
                    if (search != null) {
                        publish(result);
                    }
                } catch (CompletionException error) {
                    LogUtils.getLogger().warn("Could not fit world fairings", error);
                    hideCurrent();
                }
                worker = null;
                search = null;
                return;
            }
            if (search == null) {
                if (pending.isEmpty()) {
                    return;
                }
                var base = pending.removeFirst();
                search = WorldHullSurvey.preview(level, base, limit, this::part);
                surveys.put(base, search);
            }
            if (search.advance(SEARCH_STEP)) {
                var snapshot = search.snapshot();
                if (snapshot == null) {
                    hideCurrent();
                    search = null;
                    continue;
                }
                var previous = new HashMap<BlockPos, WorldFit>();
                for (var base : bases) {
                    if (snapshot.blocks().containsKey(base)) {
                        surveys.put(base, search);
                        pending.remove(base);
                        if (fits.containsKey(base)) {
                            previous.put(base, fits.get(base));
                        }
                    }
                }
                var cached = Set.copyOf(meshes.keySet());
                worker = CompletableFuture.supplyAsync(() -> fit(snapshot, previous, cached, nextMaterial, nextStyles),
                        Util.backgroundExecutor());
                return;
            }
        }
    }

    private void hideCurrent() {
        surveys.forEach((pos, survey) -> {
            if (survey == search) {
                hide(pos);
            }
        });
    }

    private static Result fit(WorldHullSurvey.FairingSnapshot snapshot, Map<BlockPos, WorldFit> previous, Set<Shape> cached,
            ShellMaterial material, NoseConeStyles.Settings styles) {
        var fits = snapshot.fit(material, styles, previous);
        var geometry = new HashMap<Shape, Geometry>();
        for (var fit : fits.values()) {
            var shell = fit.shell();
            if (shell != null) {
                var shape = new Shape(shell);
                if (!cached.contains(shape)) {
                    geometry.computeIfAbsent(shape, key -> new Geometry(shell.geometry()));
                }
            }
        }
        return new Result(fits, geometry);
    }

    private void publish(Result result) {
        surveys.forEach((base, survey) -> {
            if (survey != search) {
                return;
            }
            var fit = result.fits().get(base);
            if (fit == null || fit.shell() == null) {
                hide(base);
                if (fit != null) {
                    fits.put(base, fit);
                }
                return;
            }
            fits.put(base, fit);
            var shape = new Shape(fit.shell());
            var old = instances.get(base);
            if (old != null && old.mesh.shape.equals(shape)) {
                return;
            }
            var mesh = meshes.computeIfAbsent(shape, key -> new Mesh(key, fit.shell(), result.geometry().get(key)));
            mesh.references++;
            instances.put(base, new Instance(base, mesh));
            release(old);
        });
    }

    @Nullable Component error(BlockPos base) {
        var fit = fits.get(base);
        return fit == null ? null : fit.error();
    }

    private void hide(BlockPos base) {
        fits.remove(base);
        release(instances.remove(base));
    }

    private void release(@Nullable Instance instance) {
        if (instance != null && --instance.mesh.references == 0) {
            meshes.remove(instance.mesh.shape);
            instance.mesh.close();
        }
    }

    @Override
    public void close() {
        meshes.values().forEach(Mesh::close);
        meshes.clear();
        instances.clear();
        fits.clear();
    }

    boolean hasInstances() {
        return !instances.isEmpty();
    }

    void draw(WorldShellMesh.Batch batch, Vec3 eye, Frustum frustum, boolean shadow) {
        double distance = ShipClientConfig.FAIRING_CUTAWAY_DISTANCE.get();
        for (var instance : instances.values()) {
            if (!frustum.isVisible(instance.bounds)) {
                continue;
            }
            boolean cutaway = instance.bounds.distanceToSqr(eye) < distance * distance;
            if (!cutaway || eye.z >= instance.axis.z) {
                batch.draw(instance.mesh.north, instance.axis, shadow ? LightTexture.FULL_BRIGHT
                        : PartRenderingClient.partLight(level, instance.north, 0));
            }
            if (!cutaway || eye.z < instance.axis.z) {
                batch.draw(instance.mesh.south, instance.axis, shadow ? LightTexture.FULL_BRIGHT
                        : PartRenderingClient.partLight(level, instance.south, 0));
            }
        }
    }

    private static final class TrackedPart {
        private final PlacedPartEntity entity;
        private AABB bounds;
        private int revision = -1;

        private TrackedPart(PlacedPartEntity entity) {
            this.entity = entity;
            bounds = entity.getBoundingBox();
        }
    }

    private record Result(Map<BlockPos, WorldFit> fits, Map<Shape, Geometry> geometry) {}

    private record Shape(RevolvedProfile profile, Style style) {
        private Shape(RevolvedShell shell) {
            this(shell.profile(), shell.fairingStyle().orElseThrow());
        }
    }

    private record Geometry(List<Quad> north, List<Quad> south) {
        private Geometry(RevolvedProfile profile) {
            this(profile.mesh(Math.PI, Math.PI, false), profile.mesh(0, Math.PI, false));
        }
    }

    private static final class Mesh implements AutoCloseable {
        private final Shape shape;
        private final WorldShellMesh north;
        private final WorldShellMesh south;
        private int references;

        private Mesh(Shape shape, RevolvedShell shell, @Nullable Geometry geometry) {
            this.shape = shape;
            // The last user of a shared shape can disappear while a worker is fitting a new instance.
            var data = geometry == null ? new Geometry(shell.geometry()) : geometry;
            north = new WorldShellMesh(vertices -> ShellMesh.bakeShell(shell, data.north(), vertices));
            south = new WorldShellMesh(vertices -> ShellMesh.bakeShell(shell, data.south(), vertices));
        }

        @Override
        public void close() {
            north.close();
            south.close();
        }
    }

    private static final class Instance {
        private final Mesh mesh;
        private final Vec3 axis;
        private final AABB bounds;
        private final BlockPos north;
        private final BlockPos south;

        private Instance(BlockPos base, Mesh mesh) {
            this.mesh = mesh;
            axis = Vec3.atBottomCenterOf(base.above());
            var profile = mesh.shape.profile();
            double radius = profile.radius();
            bounds = new AABB(axis.x - radius, axis.y + profile.rings().getFirst().y(), axis.z - radius,
                    axis.x + radius, axis.y + profile.rings().getLast().y(), axis.z + radius);
            double y = (bounds.minY + bounds.maxY) / 2;
            // Here the payload still occupies terrain cells. The flight probes at the lobe centers can be inside it.
            north = BlockPos.containing(axis.x, y, bounds.minZ - 0.5);
            south = BlockPos.containing(axis.x, y, bounds.maxZ + 0.5);
        }
    }
}
