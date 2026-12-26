package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Per-dimension positions survive chunk unloads. Rebuild connected pad centers only after edits. */
final class LandingSites extends SavedData {
    private static final Factory<LandingSites> FACTORY = new Factory<>(LandingSites::new, LandingSites::load);
    private static final int PAD_LIMIT = 1024;
    private static final Direction[] FACES = Direction.values();
    private final Set<BlockPos> markers = new TreeSet<>();
    private final Set<BlockPos> pads = new TreeSet<>();
    private final List<Vec3> targets = new ArrayList<>();
    private WorldWrapping.XAxis topology;

    static LandingSites get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "blockspaceprogram_landing_sites");
    }

    static LandingSites load(CompoundTag tag, HolderLookup.Provider registries) {
        var sites = new LandingSites();
        for (long pos : tag.getLongArray("markers")) sites.markers.add(BlockPos.of(pos));
        for (long pos : tag.getLongArray("pads")) sites.pads.add(BlockPos.of(pos));
        return sites;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("markers", markers.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("pads", pads.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    void update(BlockPos pos, boolean pad, boolean placed) {
        var blocks = pad ? pads : markers;
        if (placed ? blocks.add(pos.immutable()) : blocks.remove(pos)) {
            topology = null;
            setDirty();
        }
    }

    @Nullable Vec3 nearest(Vec3 impact, double radius, WorldWrapping.XAxis wrapping) {
        if (!wrapping.equals(topology)) {
            rebuild(wrapping);
        }
        return nearest(impact, radius, wrapping, targets.size());
    }

    @Nullable Vec3 nearestMarker(Vec3 origin, double radius, WorldWrapping.XAxis wrapping) {
        if (!wrapping.equals(topology)) rebuild(wrapping);
        return nearest(origin, radius, wrapping, markers.size());
    }

    private @Nullable Vec3 nearest(Vec3 impact, double radius, WorldWrapping.XAxis wrapping, int count) {
        Vec3 nearest = null;
        double best = radius * radius;
        for (int i = 0; i < count; i++) {
            var target = targets.get(i);
            double distance = wrapping.delta(impact, target).horizontalDistanceSqr();
            if (distance < best || nearest == null && distance == best) {
                best = distance;
                nearest = target;
            }
        }
        return nearest;
    }

    private void rebuild(WorldWrapping.XAxis wrapping) {
        targets.clear();
        for (var pos : markers) {
            targets.add(wrapping.fold(Vec3.atBottomCenterOf(pos.above())));
        }
        var remaining = new HashSet<>(pads);
        var queue = new ArrayDeque<BlockPos>();
        for (var first : pads) {
            if (!remaining.remove(first)) continue;
            queue.add(first);
            int count = 0;
            var origin = Vec3.atBottomCenterOf(first.above());
            double west = origin.x, east = origin.x, north = origin.z, south = origin.z, top = origin.y;
            while (!queue.isEmpty()) {
                var pos = queue.remove();
                // Visit the entire connected component to avoid creating phantom targets past the cap.
                if (++count <= PAD_LIMIT) {
                    var point = wrapping.nearestCopy(origin, Vec3.atBottomCenterOf(pos.above()));
                    west = Math.min(west, point.x);
                    east = Math.max(east, point.x);
                    north = Math.min(north, point.z);
                    south = Math.max(south, point.z);
                    top = Math.max(top, point.y);
                }
                for (var face : FACES) {
                    var neighbor = wrapping.fold(pos.relative(face));
                    if (remaining.remove(neighbor)) queue.add(neighbor);
                }
            }
            targets.add(wrapping.fold(new Vec3((west + east) * 0.5, top, (north + south) * 0.5)));
        }
        topology = wrapping;
    }
}
