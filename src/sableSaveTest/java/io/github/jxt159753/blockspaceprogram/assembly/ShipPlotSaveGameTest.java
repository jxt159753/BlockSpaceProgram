package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("minecraft")
@PrefixGameTestTemplate(false)
public class ShipPlotSaveGameTest {
    @GameTest(template = "bastion/mobs/empty")
    public static void discardAndSaveInOneTick(GameTestHelper helper) {
        var level = helper.getLevel();
        var container = SubLevelContainer.getContainer(level);
        var blocks = Map.of(
                BlockPos.ZERO, BlockSpaceProgram.PROBE_CORE.get().defaultBlockState(),
                BlockPos.ZERO.east(), JointBlock.withFacing(
                        BlockSpaceProgram.TELESCOPIC_STRUT.get().defaultBlockState(), Direction.DOWN),
                BlockPos.ZERO.east().below(), Blocks.IRON_BLOCK.defaultBlockState());
        var layout = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(BlockPos.ZERO),
                HullAssembly.AttachedParts.EMPTY, Map.of(), 384, ShipDesign.MAX_HULL_NODES, false, false,
                (marker, shell, cells, blocked) -> {});
        helper.assertTrue(layout.error() == null && ShipJoints.segments(layout.design()).size() == 2,
                "Expected two rigid segments");
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.FLIGHT_LAYOUT, layout.design());
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(0, 5, 0)));
        var removed = AssembledShipEntity.spawn(level, blueprint.copy(), origin, OctahedralGroup.IDENTITY, null);
        var survivor = AssembledShipEntity.spawn(level, blueprint, origin.add(8, 0, 0), OctahedralGroup.IDENTITY, null);
        var removedIds = plots(helper, removed);
        var survivorIds = plots(helper, survivor);
        removed.discard();
        level.save(null, false, false);
        for (var id : removedIds) {
            helper.assertTrue(container.getSubLevel(id) == null, "Discarded plot remained registered");
        }
        for (var id : survivorIds) {
            var plot = container.getSubLevel(id);
            helper.assertTrue(plot != null && !plot.isRemoved(), "Live plot was removed");
        }
        // As the only test, success requests shutdown without another physics step.
        survivor.discard();
        helper.succeed();
    }

    private static List<UUID> plots(GameTestHelper helper, AssembledShipEntity ship) {
        helper.assertTrue(ship != null && ship.activeFlight() != null, "Expected a live Sable ship");
        var flight = ship.activeFlight();
        return List.of(flight.bodyId(), flight.jointPlotIds().getUUID("1"));
    }
}
