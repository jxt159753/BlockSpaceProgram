package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.*;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.common.IOUtilities;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorldAssemblyTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void validEmptyTablesCanBeRewrittenButCompletelyBrokenTablesCannot() throws Exception {
        for (boolean broken : List.of(false, true)) {
            var tag = new CompoundTag();
            var groups = new ListTag();
            if (broken) groups.add(new CompoundTag());
            tag.put("groups", groups);
            tag.put("hull_joints", new ListTag());
            var file = folder.newFile();
            var root = new CompoundTag();
            root.put("data", tag);
            NbtIo.writeCompressed(root, file.toPath());
            var before = Files.readAllBytes(file.toPath());

            var loaded = WorldAssembly.load(tag, RegistryAccess.EMPTY);
            loaded.restoreJoints(List.of(joint()));
            loaded.save(file, RegistryAccess.EMPTY);
            IOUtilities.waitUntilIOWorkerComplete();
            if (broken) {
                assertArrayEquals(before, Files.readAllBytes(file.toPath()));
            } else {
                var saved = NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap()).getCompound("data");
                assertEquals(1, saved.getList("hull_joints", Tag.TAG_COMPOUND).size());
            }
        }
    }

    @Test
    public void brokenAndOverlappingGroupsDoNotStealMembersOrDiscardJoints() {
        var first = member();
        var second = member();
        var last = member();
        var intact = pair(first, second);
        var overlap = pair(last, second);
        var independent = new WorldAssembly.Group(List.of(last), List.of(), 1);
        var groups = new ListTag();
        groups.add(WorldAssembly.Group.CODEC.encodeStart(NbtOps.INSTANCE, intact).getOrThrow());
        groups.add(new CompoundTag());
        groups.add(WorldAssembly.Group.CODEC.encodeStart(NbtOps.INSTANCE, overlap).getOrThrow());
        groups.add(WorldAssembly.Group.CODEC.encodeStart(NbtOps.INSTANCE, independent).getOrThrow());
        var original = new WorldAssembly();
        original.restoreJoints(List.of(joint()));
        var tag = original.save(new CompoundTag(), RegistryAccess.EMPTY);
        tag.put("groups", groups);

        var loaded = WorldAssembly.load(tag, RegistryAccess.EMPTY);
        var saved = loaded.save(new CompoundTag(), RegistryAccess.EMPTY);
        var decoded = WorldAssembly.Group.CODEC.listOf().parse(NbtOps.INSTANCE, saved.get("groups")).getOrThrow();
        assertEquals(2, decoded.size());
        assertEquals(Set.of(intact, independent), Set.copyOf(decoded));
        assertEquals(1, saved.getList("hull_joints", Tag.TAG_COMPOUND).size());
        assertEquals(tag.get("hull_joints"), saved.get("hull_joints"));
    }

    private static WorldAssembly.RestoredJoint joint() {
        var joint = new ShipJoint(true, Direction.UP, Vec3.ZERO, List.of(BlockPos.ZERO), JointPerformance.HINGE, 15, 5, 0);
        return new WorldAssembly.RestoredJoint(joint, List.of(new ShipDesign.CutFace(BlockPos.ZERO, Direction.UP)));
    }

    private static WorldAssembly.Member member() {
        return new WorldAssembly.Member(UUID.randomUUID(), -1, -1, RecoveryPlan.NONE);
    }

    private static WorldAssembly.Group pair(WorldAssembly.Member a, WorldAssembly.Member b) {
        var link = new ShipDesign.Link(new ShipDesign.Endpoint(0, -1, Direction.UP, new Vec3(0.5, 1, 0.5)),
                new ShipDesign.Endpoint(1, -1, Direction.DOWN, new Vec3(0.5, 0, 0.5)), true, false, -1);
        return new WorldAssembly.Group(List.of(a, b), List.of(link), 1);
    }
}
