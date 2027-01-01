package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.BlueprintFile;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

record BlueprintLibrary(Path directory) {
    static final String EXTENSION = ".bspcraft";
    private static final Pattern RESERVED = Pattern.compile("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?");

    static boolean validName(String name) {
        return !name.isBlank() && name.equals(name.strip()) && name.length() <= 64 && !name.endsWith(".")
                && !RESERVED.matcher(name).matches() && name.chars().noneMatch(c -> Character.isISOControl(c)
                || "<>:\"/\\|?*".indexOf(c) >= 0);
    }

    private static boolean blueprint(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION)
                && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS);
    }

    List<Path> list() throws IOException {
        if (Files.notExists(directory)) return List.of();
        try (var files = Files.list(directory)) {
            return files.filter(BlueprintLibrary::blueprint).sorted(Comparator.comparing(
                    path -> path.getFileName().toString(), String.CASE_INSENSITIVE_ORDER)).toList();
        }
    }

    static byte[] read(Path path) throws IOException {
        if (!blueprint(path)) throw new IOException("Expected a blueprint file");
        try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            var bytes = stream.readNBytes(BlueprintFile.MAX_BYTES + 1);
            if (bytes.length > BlueprintFile.MAX_BYTES) throw new IOException("Blueprint too large");
            return bytes;
        }
    }

    Path save(String name, byte[] bytes) throws IOException {
        if (!validName(name) || bytes.length > BlueprintFile.MAX_BYTES) throw new IllegalArgumentException();
        Files.createDirectories(directory);
        for (int copy = 1; copy <= 999; copy++) {
            var file = directory.resolve(name + (copy == 1 ? "" : " (" + copy + ")") + EXTENSION);
            try {
                return Files.write(file, bytes, StandardOpenOption.CREATE_NEW);
            } catch (FileAlreadyExistsException taken) {
                // Never truncate a file, even when another process creates it after listing.
            }
        }
        throw new IOException("No available name");
    }
}
