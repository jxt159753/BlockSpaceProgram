package io.github.jxt159753.blockspaceprogram.compat.exotic_worlds;

import com.exoticworlds.api.v1.ExoticWorldsApi;
import com.exoticworlds.api.v1.ToroidalShape;
import com.exoticworlds.api.v1.net.PacketRewriters;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.WorldPlace;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.Optional;
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

public final class ExoticWorldsCompat implements WorldWrapping {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ExoticWorldsCompat() {}

    public static WorldWrapping register() {
        NeoForge.EVENT_BUS.addListener(ExoticWorldsCompat::logShapes);
        PacketRewriters.registerServerboundPayload(WorldPlace.class,
                (packet, seam) -> new WorldPlace(packet.target(), packet.hand(), seam.toServer(packet.hit()), packet.options()));
        return new ExoticWorldsCompat();
    }

    @Override
    public XAxis xAxis(Level level) {
        var system = level.isClientSide() ? ExoticWorldsClientCompat.system()
                : level instanceof ServerLevel serverLevel && serverLevel.getServer().overworld() != null
                        ? OrbitalSavedData.get(serverLevel.getServer()).system() : OrbitalSystem.legacy();
        var body = system.bodyInDimension(level.dimension().location());
        if (body == null) {
            return XAxis.NONE;
        }
        var shape = level.isClientSide() ? ExoticWorldsClientCompat.shapeOf(level) : ExoticWorldsApi.shapeOf(level);
        return shape.map(value -> matching(value, PlanetFrame.worldWidth(body))).orElse(XAxis.NONE);
    }

    private static XAxis matching(ToroidalShape shape, double expectedWidth) {
        if (!shape.loops(Axis.X) || !shape.decomposesPerAxis() || !shape.preservesLocalIndices()) {
            return XAxis.NONE;
        }
        return XAxis.matching(expectedWidth, shape.minBlock(Axis.X), shape.widthBlocks(Axis.X), shape.loops(Axis.Z));
    }

    private static void logShapes(ServerStartedEvent event) {
        var server = event.getServer();
        var system = OrbitalSavedData.get(server).system();
        for (var level : server.getAllLevels()) {
            var id = level.dimension().location();
            var body = system.bodyInDimension(id);
            Optional<ToroidalShape> found = ExoticWorldsApi.shapeOf(level);
            if (found.isEmpty()) {
                LOGGER.info("Exotic Worlds geometry for {}: unwrapped", id);
                continue;
            }
            var shape = found.get();
            String x = describe(shape, Axis.X);
            String z = describe(shape, Axis.Z);
            if (body == null) {
                LOGGER.info("Exotic Worlds geometry for {}: X {}, Z {}", id, x, z);
                continue;
            }
            double expectedWidth = PlanetFrame.worldWidth(body);
            if (matching(shape, expectedWidth).width() > 0) {
                LOGGER.info("Exotic Worlds geometry for {}: X {}, Z {}; BlockSpaceProgram seam handling enabled",
                        id, x, z);
            } else {
                LOGGER.warn("Exotic Worlds geometry for {}: X {}, Z {}; BlockSpaceProgram requires a centered X cylinder "
                        + "of {} blocks for seam handling", id, x, z, (long) expectedWidth);
            }
        }
    }

    private static String describe(ToroidalShape shape, Axis axis) {
        return shape.loops(axis) ? "[" + shape.minChunk(axis) + ", " + shape.maxChunk(axis) + ") ("
                + shape.widthChunks(axis) + " chunks)" : "unwrapped";
    }
}
