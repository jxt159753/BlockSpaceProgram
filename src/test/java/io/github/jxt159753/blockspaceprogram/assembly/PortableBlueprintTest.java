package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.*;

import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class PortableBlueprintTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    private static ShipDesign hull(int count) {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            blocks.put(new BlockPos(i % 32, i / 1024, i / 32 % 32),
                    (i % 2 == 0 ? Blocks.STONE : Blocks.SMOOTH_STONE).defaultBlockState());
        }
        var result = AssemblyHullEditor.apply(new AssemblyHullEditor.Grid(ShipDesign.EMPTY),
                AssemblyHullEditor.Settings.EMPTY, blocks, count);
        assertNull(result.error());
        return result.design();
    }

    private static BlueprintFile file(ShipDesign design) {
        return new BlueprintFile("长征五号", "Pilot", "Test", "0.5.0", PortableBlueprint.export(design));
    }

    @Test
    public void largeModuleRoundTripsThroughBothEnvelopes() throws IOException {
        var design = hull(8192);
        var file = file(design);
        byte[] bytes = file.encode();
        assertArrayEquals(bytes, BlueprintFile.parseCode(BlueprintFile.code(bytes)));
        assertEquals(file, BlueprintFile.decode(bytes));
        var restored = PortableBlueprint.restore(BlueprintFile.decode(bytes).design(), 8192);
        assertEquals(8192, restored.hullBlockCount());
        assertFalse(restored.hasCommandNode());
        assertEquals(LaunchPayment.requiredMaterials(design), LaunchPayment.requiredMaterials(restored));
        assertEquals(new AssemblyHullEditor.Grid(design).blocks(), new AssemblyHullEditor.Grid(restored).blocks());
        assertThrows(IllegalArgumentException.class, () -> PortableBlueprint.restore(file.design(), 8191));
    }

    @Test
    public void tankIsRebakedAndForeignStatsAreIgnored() throws IOException {
        var tank = ProceduralTank.create(8, 6, 16, DyeColor.YELLOW).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
        var design = new ShipDesign(List.of(ShipDesign.Node.placed(tank, PartPose.ROOT)), List.of(), 1);
        var root = BlueprintFile.decode(file(design).encode()).design();
        var node = root.getList("nodes", Tag.TAG_COMPOUND).getCompound(0);
        assertFalse(node.contains("properties"));
        node.putDouble("thrust", 10000000);
        assertEquals(design, PortableBlueprint.restore(root, 1));
        node.remove("tank");
        node.putString("template", "bsp_test:missing");
        var missing = assertThrows(PortableBlueprint.Problem.class, () -> PortableBlueprint.restore(root, 1));
        assertTrue(missing.message.toString().contains("bsp_test:missing"));
    }

    @Test
    public void restoresAttachedTanksWithoutAcceptingSuppliedStats() throws IOException {
        var tank = ProceduralTank.create(4, 4, 4, DyeColor.BLUE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
        var placed = ShipPlacement.place(hull(1), tank, new ShipPlacement.Request(0, -1, -1, Direction.UP,
                Direction.DOWN, Vec3.atBottomCenterOf(BlockPos.ZERO.above()), 0, 1));
        assertNull(placed.error());
        var pair = ShipPlacement.place(placed.design(), tank, new ShipPlacement.Request(1, 1, 0, Direction.UP,
                Direction.DOWN, Vec3.ZERO, 0, 1));
        assertNull(pair.error());
        var original = pair.design();
        var root = BlueprintFile.decode(file(original).encode()).design();
        var restored = PortableBlueprint.restore(root, 16);
        assertEquals(original.fullMass(), restored.fullMass(), 0);
        assertEquals(2, restored.partCount());
        assertEquals(2, restored.links().size());
        assertTrue(restored.isSaveableBlueprint());
        root.getList("links", Tag.TAG_COMPOUND).getCompound(0).putLong("cell", BlockPos.ZERO.above().asLong());
        assertThrows(IllegalArgumentException.class, () -> PortableBlueprint.restore(root, 16));
    }

    @Test
    public void invalidStatesAndOverlappingCellsAreRejected() {
        var root = file(hull(2)).design();
        var node = root.getList("nodes", Tag.TAG_COMPOUND).getCompound(0);
        var positions = node.getLongArray("cells");
        positions[1] = positions[0];
        assertThrows(IllegalArgumentException.class, () -> PortableBlueprint.restore(root, 2));
        var unknown = file(hull(1)).design();
        unknown.getList("palette", Tag.TAG_COMPOUND).getCompound(0).putString("Name", "bsp_test:missing");
        assertThrows(PortableBlueprint.Problem.class, () -> PortableBlueprint.restore(unknown, 2));
        var invalid = file(hull(1)).design();
        invalid.getList("palette", Tag.TAG_COMPOUND).getCompound(0).putString("Name", "minecraft:bedrock");
        assertThrows(IllegalArgumentException.class, () -> PortableBlueprint.restore(invalid, 2));
    }

    @Test
    public void storedBlockResourcesCannotBeImportedAsDesignProperties() {
        var root = file(hull(1)).design();
        var charged = Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES, 4);
        root.getList("palette", Tag.TAG_COMPOUND).set(0, BlockState.CODEC.encodeStart(NbtOps.INSTANCE, charged).getOrThrow());
        assertThrows(PortableBlueprint.Problem.class, () -> PortableBlueprint.restore(root, 1));
    }

    @Test
    public void boundsCompressedAndExpandedInput() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> BlueprintFile.parseCode("BSP2:QQ=="));
        assertThrows(IllegalArgumentException.class, () -> BlueprintFile.parseCode("BSP1:???"));
        assertThrows(IOException.class, () -> BlueprintFile.decode(new byte[BlueprintFile.MAX_BYTES + 1]));
        var bytes = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(bytes)) {
            gzip.write(new byte[4 * 1024 * 1024 + 1]);
        }
        assertThrows(IOException.class, () -> BlueprintFile.decode(bytes.toByteArray()));
    }
}
