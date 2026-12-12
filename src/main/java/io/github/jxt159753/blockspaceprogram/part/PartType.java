package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public enum PartType implements StringRepresentable {
    STRUCTURAL,
    ENGINE,
    COMMAND_POD,
    FUEL_TANK,
    SEPARATOR,
    LANDING_LEG,
    PARACHUTE,
    PROBE_CORE;

    static final StringRepresentable.EnumCodec<PartType> CODEC = StringRepresentable.fromEnum(PartType::values);

    public static final TagKey<Block> ENGINE_NOZZLES = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "engine_nozzles"));
    public static final TagKey<Block> COMMAND_SEATS = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "command_seats"));
    public static final TagKey<Block> CONTROL_CORES = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "control_cores"));
    public static final TagKey<Block> LANDING_LEGS = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "landing_legs"));

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static boolean hasCommandNode(Set<PartType> types) {
        return types.contains(COMMAND_POD) || types.contains(PROBE_CORE);
    }

    public static boolean isProbeCore(BlockState state) {
        return state.is(CONTROL_CORES) && !state.is(COMMAND_SEATS);
    }

    /** Classifies the scanned structure on the logical server. A part can serve multiple functions. */
    static Set<PartType> classify(Iterable<BlockState> blocks, boolean hasEngines, boolean hasParachutes, boolean hasFuel) {
        Set<PartType> types = EnumSet.noneOf(PartType.class);
        if (hasEngines) {
            types.add(ENGINE);
        }
        if (hasParachutes) {
            types.add(PARACHUTE);
        }
        if (hasFuel) {
            types.add(FUEL_TANK);
        }
        for (BlockState block : blocks) {
            if (block.isAir()) {
                continue;
            }
            if (block.is(CONTROL_CORES)) {
                types.add(block.is(COMMAND_SEATS) ? COMMAND_POD : PROBE_CORE);
            }
            if (block.is(LANDING_LEGS)) {
                types.add(LANDING_LEG);
            }
            if (block.getBlock() instanceof DockingInterfaceBlock
                    || block.getBlock() instanceof PartConnectorBlock marker && marker.kind().separable()) {
                types.add(SEPARATOR);
            }
        }
        return types.isEmpty() ? Set.of(STRUCTURAL) : Set.copyOf(types);
    }
}
