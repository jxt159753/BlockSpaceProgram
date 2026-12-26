package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.fullHullFace;
import static io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.isBoundary;
import static io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.message;

import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.AttachedParts;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.HullContact;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.assembly.WorldAssembly.Group;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A face flood interleaved with whole placed-part groups. All live world access stays on the level thread. */
public final class WorldHullSurvey {
    private static final Direction[] SIDES = Direction.values();

    private final Level level;
    private final WorldWrapping.XAxis wrapping;
    private final BlockPos origin;
    private final int limit;
    private final @Nullable Function<UUID, PlacedPartEntity> lookup;
    private final LongSet seen = new LongOpenHashSet();
    private final LongSet chunks = new LongOpenHashSet();
    private final LongSet partFaces = new LongOpenHashSet();
    private final Set<UUID> attachedIds = new HashSet<>();
    private final Set<Group> expanded = new HashSet<>();
    private final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
    private final Map<PlacedPartEntity, List<HullContact>> contacts = new HashMap<>();
    private Iterator<PlacedPartEntity> nearby = Collections.emptyIterator();
    private @Nullable AABB added;
    private @Nullable BlockState unsupported;
    private int partCount;
    private int initialBlocks;
    final Map<BlockPos, BlockState> structure;
    final Map<Group, List<PlacedPartEntity>> groups = new LinkedHashMap<>();
    List<PlacedPartEntity> parts = List.of();
    AttachedParts attached = AttachedParts.EMPTY;
    @Nullable Component error;

    static WorldHullSurvey server(ServerLevel level, BlockPos start, WorldWrapping.XAxis wrapping) {
        return new WorldHullSurvey(level, start, wrapping, ShipServerConfig.MAX_HULL_BLOCKS.get(),
                new LinkedHashMap<>(), id -> level.getEntity(id) instanceof PlacedPartEntity part ? part : null);
    }

    public static WorldHullSurvey preview(Level level, BlockPos start, int limit, Function<UUID, PlacedPartEntity> lookup) {
        return new WorldHullSurvey(level, start, WorldWrapping.in(level), limit, new LinkedHashMap<>(), lookup);
    }

    static @Nullable Component collectBlocks(Level level, BlockPos start, WorldWrapping.XAxis wrapping,
            Map<BlockPos, BlockState> blocks) {
        var survey = new WorldHullSurvey(level, start, wrapping, ShipServerConfig.MAX_HULL_BLOCKS.get(), blocks, null);
        survey.advance(Integer.MAX_VALUE);
        return survey.error;
    }

    private WorldHullSurvey(Level level, BlockPos start, WorldWrapping.XAxis wrapping, int limit,
            Map<BlockPos, BlockState> structure, @Nullable Function<UUID, PlacedPartEntity> lookup) {
        this.level = level;
        this.wrapping = wrapping;
        this.origin = start;
        this.limit = limit;
        this.structure = structure;
        this.lookup = lookup;
        seen.add(wrapping.fold(start).asLong());
        if (!loaded(start)) {
            error = message("world_bounds");
            return;
        }
        var state = level.getBlockState(start);
        if (isBoundary(state)) {
            error = message("hull_start");
        } else {
            capture(start, state);
        }
    }

    /** Servers run to completion. The world renderer yields between batches of blocks or parts. */
    public boolean advance(int steps) {
        while (error == null) {
            if (steps-- <= 0) {
                return false;
            }
            if (nearby.hasNext()) {
                collectPart(nearby.next());
            } else if (!pending.isEmpty()) {
                expand(pending.removeFirst());
            } else if (unsupported != null) {
                error = message("hull_unsupported", unsupported.getBlock().getName());
            } else if (lookup == null) {
                break;
            } else if (added != null) {
                // Only newly captured cells can bring another group into the survey.
                if (initialBlocks == 0) {
                    initialBlocks = structure.size();
                }
                var candidates = new ArrayList<>(WorldPartPlacement.nearbyParts(level, added, wrapping));
                candidates.sort(Comparator.comparing(PlacedPartEntity::getUUID));
                nearby = candidates.iterator();
                added = null;
            } else {
                finishParts();
                break;
            }
        }
        return true;
    }

    boolean faceConnected() {
        return structure.size() == initialBlocks;
    }

    private void expand(BlockPos pos) {
        for (var direction : SIDES) {
            var next = pos.relative(direction);
            if (!level.isInWorldBounds(next) || !seen.add(wrapping.fold(next).asLong())) {
                continue;
            }
            if (!loaded(next)) {
                error = message("world_bounds");
                return;
            }
            var state = level.getBlockState(next);
            if (!isBoundary(state)) {
                capture(next, state);
                if (error != null) {
                    return;
                }
            }
        }
    }

    private boolean loaded(BlockPos pos) {
        if (level.isClientSide) {
            chunks.add(ChunkPos.asLong(pos));
            return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                    && level.getWorldBorder().isWithinBounds(pos);
        }
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    private void capture(BlockPos pos, BlockState state) {
        if (!HullBlock.canCapture(level, pos, state)) {
            if (unsupported == null) {
                unsupported = state;
            }
            return;
        }
        // Keep the geometry in the continuous frame around the selected block.
        structure.put(pos, state);
        pending.addLast(pos);
        if (lookup != null) {
            added = added == null ? new AABB(pos) : added.minmax(new AABB(pos));
        }
        if (structure.size() > limit) {
            error = message("hull_too_large", limit);
        }
    }

    private void collectPart(PlacedPartEntity part) {
        if (!part.isPickable()) {
            return;
        }
        if (sharesCell(part.getBoundingBox())) {
            error = message("hull_collision");
            return;
        }
        var group = level instanceof ServerLevel server ? WorldAssembly.get(server).group(part) : part.syncedGroup(lookup);
        if (expanded.contains(group)) {
            return;
        }
        var faces = worldContacts(part, group).stream()
                .filter(face -> fullHullFace(level, structure.get(face.block()), face)).toList();
        if (faces.isEmpty()) {
            return;
        }
        if (group == null) {
            attachedIds.add(part.getUUID());
            attachedIds.add(part.groupLeader());
            error = message("world_group");
            return;
        }
        var members = groups.get(group);
        if (members == null) {
            partCount += group.members().size();
            if (partCount > ShipDesign.MAX_PARTS) {
                error = message("part_limit");
                return;
            }
            members = new ArrayList<>();
            for (var member : group.members()) {
                attachedIds.add(member.id());
                var placed = lookup.apply(member.id());
                if (placed == null || !placed.isPickable()
                        || level.isClientSide && (placed.groupSize() != group.members().size()
                                || !placed.groupLeader().equals(group.members().getFirst().id()))) {
                    error = message("world_group");
                    return;
                }
                members.add(placed);
            }
            groups.put(group, members);
        }
        // A part's own separator can attach with partial overlap. Only full faces extend the survey.
        if (faces.stream().anyMatch(face -> face.marker() < 0)) {
            expanded.add(group);
            for (var member : members) {
                addPartFaces(worldContacts(member, group));
                if (error != null) {
                    return;
                }
            }
        }
    }

    private List<HullContact> worldContacts(PlacedPartEntity part, @Nullable Group group) {
        return contacts.computeIfAbsent(part, key -> HullAssembly.hullContacts(
                Node.placed(key.part(), HullAssembly.pose(key, Vec3.atLowerCornerOf(origin), wrapping)), origin,
                group == null ? List.of() : group.links(), group == null ? 0 : group.indexOf(key.getUUID())));
    }

    private void addPartFaces(List<HullContact> faces) {
        for (var face : faces) {
            var block = face.block();
            long cell = wrapping.fold(block).asLong();
            if (face.marker() >= 0 || !level.isInWorldBounds(block) || seen.contains(cell)) {
                continue;
            }
            partFaces.add(cell);
            if (!loaded(block)) {
                if (level.isClientSide) {
                    error = message("world_bounds");
                    return;
                }
                continue;
            }
            var state = level.getBlockState(block);
            if (!isBoundary(state) && fullHullFace(level, state, face)) {
                seen.add(cell);
                capture(block, state);
                if (error != null) {
                    return;
                }
            }
        }
    }

    private void finishParts() {
        if (!groups.isEmpty()) {
            parts = groups.values().stream().flatMap(List::stream).toList();
            if (parts.stream().anyMatch(part -> sharesCell(part.getBoundingBox()))) {
                error = message("hull_collision");
                return;
            }
            contacts.replaceAll((part, faces) -> faces.stream()
                    .filter(face -> fullHullFace(level, structure.get(face.block()), face)).toList());
            attached = HullAssembly.worldParts(parts, contacts, groups, Vec3.atLowerCornerOf(origin), wrapping);
        }
    }

    private boolean sharesCell(AABB box) {
        var nearest = wrapping.nearestCopy(Vec3.atLowerCornerOf(origin), box);
        for (BlockPos pos : WorldPartPlacement.coveredBlocks(nearest)) {
            if (structure.containsKey(pos)) {
                return true;
            }
        }
        return false;
    }

    public boolean watches(BlockPos pos) {
        long key = wrapping.fold(pos).asLong();
        return seen.contains(key) || partFaces.contains(key);
    }

    public boolean watchesChunk(long chunk) {
        return chunks.contains(chunk);
    }

    public boolean watchesPart(UUID id, AABB bounds) {
        return attachedIds.contains(id) || sharesCell(bounds.inflate(1.0e-6));
    }

    /** No level, block entities or mutable placed entities are handed to the fitting worker. */
    public @Nullable FairingSnapshot snapshot() {
        return error == null ? new FairingSnapshot(Collections.unmodifiableMap(structure), origin, attached) : null;
    }

    public record FairingSnapshot(Map<BlockPos, BlockState> blocks, BlockPos origin, AttachedParts parts) {
        public Map<BlockPos, HullFairings.WorldFit> fit(ShellMaterial material, NoseConeStyles.Settings styles,
                Map<BlockPos, HullFairings.WorldFit> previous) {
            return HullAssembly.worldFairings(blocks, origin, parts, material, styles, previous);
        }
    }
}
