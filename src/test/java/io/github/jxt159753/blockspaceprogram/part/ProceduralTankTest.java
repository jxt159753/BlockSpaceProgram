package io.github.jxt159753.blockspaceprogram.part;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProceduralTankTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void referenceCylinderUsesCappedSurfaceAndRoundsCostUp() {
        var tank = ProceduralTank.create(10, 10, 16, DyeColor.WHITE);
        var stats = tank.stats(ShellMaterial.Kind.TANK.defaults());
        assertEquals(20, stats.cost());
        assertEquals(981.747704, stats.fuelCapacity(), 1e-6);
        assertEquals(204.203522, stats.dryMass(), 1e-6);
        assertTrue(ProceduralTank.validDimensions(2, 32, 64));
        assertFalse(ProceduralTank.validDimensions(1, 10, 16));
        assertFalse(ProceduralTank.validDimensions(10, 33, 16));
        assertFalse(ProceduralTank.validDimensions(10, 10, 65));
    }

    @Test
    public void snapshotsProfileColorAndMaterialWithExactQuarterBlockConnectors() {
        var tank = ProceduralTank.create(11, 9, 64, DyeColor.CYAN);
        var material = new ShellMaterial(8, 3, 900, 1.25, 75);
        var stats = tank.stats(material);
        var part = tank.bake(material);
        assertEquals(16, part.localBounds().getYsize(), 0);
        assertEquals(1, part.nextScale(), 0);
        assertEquals(Direction.DOWN, part.connectors().getFirst().normal());
        assertEquals(11, part.connectors().getFirst().sizeQuarters());
        assertEquals(Direction.UP, part.connectors().getLast().normal());
        assertEquals(9, part.connectors().getLast().sizeQuarters());
        assertEquals(2.25, part.connectors().getLast().modelFace(part.scale()).getXsize(), 0);
        assertEquals(stats.dryMass(), part.properties().mass(), 0);
        assertEquals(stats.fuelCapacity(), part.properties().fuelCapacity().values().iterator().next(), 0);
        assertEquals(900, part.properties().heatResistance(), 0);
        assertEquals(1.25, part.properties().dragCoefficient(), 0);

        var nbt = (CompoundTag) BakedPart.CODEC.encodeStart(NbtOps.INSTANCE, part).getOrThrow();
        assertFalse(nbt.contains("blocks"));
        assertEquals(part, BakedPart.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            BakedPart.STREAM_CODEC.encode(buffer, part);
            buffer.writeInt(123);
            assertEquals(part, BakedPart.STREAM_CODEC.decode(buffer));
            assertEquals(123, buffer.readInt());
        } finally {
            buffer.release();
        }
    }
}
