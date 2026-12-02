package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Quaternionf;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class AssemblyViewportTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void picksTheFrontPartAndItsVisibleFaceFromEitherSide() {
        var part = BakedPart.bake(Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState())).orElseThrow();
        var north = new ShipDesign.Node(part, PartPose.ROOT, -1);
        var south = new ShipDesign.Node(part, new PartPose(new BlockPos(0, 0, 4), OctahedralGroup.IDENTITY), -1);
        var link = new ShipDesign.Link(
                new ShipDesign.Endpoint(0, -1, Direction.SOUTH, new Vec3(0.5, 0.5, 1)),
                new ShipDesign.Endpoint(1, -1, Direction.NORTH, new Vec3(0.5, 0.5, 0)),
                true, false, -1);
        var design = new ShipDesign(List.of(north, south), List.of(link), 1);
        var viewport = new AssemblyViewport(0, 0, 100, 100);

        var facingSouth = new AssemblyViewport.Frame(design.bounds(), new Quaternionf(), 20);
        var fromSouth = viewport.pick(facingSouth, design, 50, 50);
        assertEquals(1, fromSouth.node());
        assertEquals(Direction.SOUTH, fromSouth.normal());

        var facingNorth = new AssemblyViewport.Frame(design.bounds(), new Quaternionf().rotationY(Mth.PI), 20);
        var fromNorth = viewport.pick(facingNorth, design, 50, 50);
        assertEquals(0, fromNorth.node());
        assertEquals(Direction.NORTH, fromNorth.normal());
    }
}
