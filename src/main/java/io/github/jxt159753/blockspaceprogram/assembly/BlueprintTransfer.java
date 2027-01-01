package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintNetworking.Action;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintNetworking.Reply;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintNetworking.Request;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

/** One in-flight upload or confirmed preview per server-side assembly table menu. */
final class BlueprintTransfer {
    private int id;
    private int revision;
    private int total;
    private long deadline;
    private long nextStart;
    private ByteArrayOutputStream upload;
    private ShipDesign preview;

    void clear() {
        preview = null;
        upload = null;
    }

    void expire(int currentRevision) {
        if (revision != currentRevision || System.nanoTime() - deadline >= 0) clear();
    }

    void handle(AssemblyMenu menu, ServerPlayer player, Request request) {
        expire(menu.revision());
        if (request.action() == Action.CANCEL) {
            if (id == request.id()) clear();
            return;
        }
        if (request.revision() != menu.revision()) {
            error(menu, player, request, message("expired"));
            return;
        }
        if (request.action() == Action.LOAD || request.action() == Action.INSERT) {
            if (preview == null || id != request.id()) {
                error(menu, player, request, message("expired"));
                return;
            }
            var design = preview;
            clear();
            menu.applyShared(player, design, request.insertion());
            return;
        }
        try {
            if (request.offset() == 0) {
                long now = System.nanoTime();
                if (nextStart != 0 && now - nextStart < 0) throw new PortableBlueprint.Problem("busy");
                nextStart = now + TimeUnit.MILLISECONDS.toNanos(250);
                clear();
                revision = menu.revision();
                id = request.id();
                if (request.action() == Action.EXPORT) {
                    if (menu.hasAssemblyErrors()) throw new PortableBlueprint.Problem("invalid");
                    String version = ModList.get().getModContainerById(BlockSpaceProgram.MOD_ID).orElseThrow()
                            .getModInfo().getVersion().toString();
                    var file = new BlueprintFile("Blueprint", "", "", version, PortableBlueprint.export(menu.design()));
                    PacketDistributor.sendToPlayer(player, new Reply(menu.containerId, revision, id, Component.empty(),
                            file.encode(), Optional.empty()));
                    return;
                }
                total = request.total();
                deadline = now + TimeUnit.SECONDS.toNanos(20);
                upload = new ByteArrayOutputStream();
            }
            if (upload == null || request.id() != id || total <= 0 || total > BlueprintFile.MAX_BYTES
                    || total != request.total() || request.offset() != upload.size()
                    || request.bytes().length != Math.min(Request.SLICE, total - upload.size())) {
                throw new PortableBlueprint.Problem("invalid");
            }
            upload.writeBytes(request.bytes());
            if (upload.size() != total) return;
            var file = BlueprintFile.decode(upload.toByteArray());
            upload = null;
            var design = PortableBlueprint.restore(file.design(), ShipServerConfig.MAX_HULL_BLOCKS.get());
            if (design.flightLayoutBytes(player.registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
                throw new PortableBlueprint.Problem(Component.translatable("assembly.blockspaceprogram.hull_layout_limit"));
            }
            preview = design;
            deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
            PacketDistributor.sendToPlayer(player, new Reply(menu.containerId, revision, id, Component.empty(),
                    new byte[0], Optional.of(design)));
        } catch (PortableBlueprint.Problem failure) {
            error(menu, player, request, failure.message);
        } catch (IOException | RuntimeException failure) {
            error(menu, player, request, message("invalid"));
        }
    }

    private static Component message(String suffix) {
        return Component.translatable("assembly.blockspaceprogram.share_" + suffix);
    }

    private void error(AssemblyMenu menu, ServerPlayer player, Request request, Component error) {
        if (request.id() == id) clear();
        PacketDistributor.sendToPlayer(player, new Reply(menu.containerId, menu.revision(), request.id(), error,
                new byte[0], Optional.empty()));
    }
}
