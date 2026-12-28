package io.github.jxt159753.blockspaceprogram.client;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemEditor;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemEditor.Planet;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemSettings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.WorldDataConfiguration;
import org.jetbrains.annotations.Nullable;

/** Owned by one CreateWorldScreen. Vanilla copies the temporary packs only when the player creates the world. */
public final class StarSystemPack {
    private final String name = "bsp-system-" + UUID.randomUUID() + ".zip";
    private final String id = "file/" + name;
    @Nullable private Values applied;
    @Nullable private byte[] contents;

    public interface Host {
        void bsp$openStarSystem();
    }

    record Values(StarSystemSettings settings, Map<ResourceLocation, Planet> edits) {
        Values {
            edits = Map.copyOf(edits);
        }
    }

    public void open(CreateWorldScreen parent, Path directory, PackRepository packs,
                     BiConsumer<WorldDataConfiguration, Consumer<WorldDataConfiguration>> reload) {
        var game = Minecraft.getInstance();
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, packs.getSelectedPacks().stream()
                .filter(pack -> !pack.getId().equals(id)).map(Pack::open).toList())) {
            var editor = new StarSystemEditor(resources);
            var initial = packs.getSelectedIds().contains(id) && applied != null
                    ? applied : new Values(editor.settings(), Map.of());
            game.setScreen(new StarSystemScreen(parent, editor, initial, (values, files) -> {
                if (values.equals(initial)) {
                    game.setScreen(parent);
                    return;
                }
                var previous = applied;
                var backup = contents;
                var config = parent.getUiState().getSettings().dataConfiguration();
                var enabled = new ArrayList<>(config.dataPacks().getEnabled());
                var disabled = new ArrayList<>(config.dataPacks().getDisabled());
                enabled.remove(id);
                disabled.remove(id);
                if (!files.isEmpty()) enabled.add(id);
                var next = new WorldDataConfiguration(new DataPackConfig(enabled, disabled), config.enabledFeatures());
                replace(directory, packs, values, files.isEmpty() ? null : archive(files));
                // Force vanilla's resource reload even when editing a pack that was already enabled.
                reload.accept(next, ignored -> {
                    try {
                        replace(directory, packs, previous, backup);
                    } catch (IOException error) {
                        LogUtils.getLogger().error("Could not restore the temporary star system pack", error);
                    }
                    game.setScreen(parent);
                });
            }));
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().error("Could not open the selected celestial data packs", error);
            game.setScreen(new AlertScreen(() -> game.setScreen(parent), Component.translatable("world.blockspaceprogram.title"),
                    Component.translatable("world.blockspaceprogram.read_error")));
        }
    }

    private void replace(Path directory, PackRepository packs, @Nullable Values values, @Nullable byte[] bytes) throws IOException {
        Path target = directory.resolve(name);
        if (bytes == null) {
            Files.deleteIfExists(target);
        } else {
            Path staged = Files.createTempFile(directory, "bsp-", ".tmp");
            try {
                Files.write(staged, bytes);
                Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(staged);
            }
        }
        packs.reload();
        contents = bytes;
        applied = values;
    }

    private static byte[] archive(Map<ResourceLocation, JsonObject> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            var metadata = new JsonObject();
            var pack = new JsonObject();
            pack.addProperty("pack_format", SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA));
            var description = new JsonObject();
            description.addProperty("translate", "world.blockspaceprogram.pack");
            description.addProperty("fallback", "BlockSpaceProgram star system");
            pack.add("description", description);
            metadata.add("pack", pack);
            write(zip, "pack.mcmeta", metadata);
            for (var entry : files.entrySet()) {
                var file = entry.getKey();
                write(zip, "data/" + file.getNamespace() + "/" + file.getPath(), entry.getValue());
            }
        }
        return bytes.toByteArray();
    }

    private static void write(ZipOutputStream zip, String name, JsonObject json) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(json.toString().getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
