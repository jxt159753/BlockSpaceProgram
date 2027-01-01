package io.github.jxt159753.blockspaceprogram.assembly;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** The portable envelope. File and clipboard use the same compressed bytes. */
public record BlueprintFile(String name, String author, String description, String version, CompoundTag design) {
    public static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_RAW = 4 * 1024 * 1024;
    private static final String PREFIX = "BSP1:";
    public static final int MAX_CODE = PREFIX.length() + 4 * ((MAX_BYTES + 2) / 3);

    public BlueprintFile {
        checkText(name, 64);
        checkText(author, 64);
        checkText(description, 256);
        checkText(version, 128);
        if (name.isBlank() || version.isBlank() || design.isEmpty()) throw new IllegalArgumentException();
    }

    private static void checkText(String text, int limit) {
        if (text.length() > limit || text.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException();
    }

    public byte[] encode() throws IOException {
        var root = new CompoundTag();
        root.putInt("format_version", 1);
        root.putString("mod_version", version);
        root.putString("name", name);
        root.putString("author", author);
        root.putString("description", description);
        root.put("design", design);
        var raw = new ByteArrayOutputStream();
        NbtIo.write(root, new DataOutputStream(raw));
        if (raw.size() > MAX_RAW) throw new IOException("Blueprint exceeds uncompressed limit");
        var bytes = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(bytes)) {
            raw.writeTo(gzip);
        }
        if (bytes.size() > MAX_BYTES) throw new IOException("Blueprint exceeds file limit");
        return bytes.toByteArray();
    }

    public static BlueprintFile decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("Blueprint exceeds file limit");
        byte[] raw;
        try (var gzip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            raw = gzip.readNBytes(MAX_RAW + 1);
            if (raw.length > MAX_RAW) throw new IOException("Blueprint exceeds uncompressed limit");
        }
        var input = new DataInputStream(new ByteArrayInputStream(raw));
        var root = NbtIo.read(input, NbtAccounter.create(16L * 1024 * 1024));
        if (input.read() != -1 || !root.contains("format_version", Tag.TAG_INT) || root.getInt("format_version") != 1) {
            throw new IOException("Unsupported blueprint format");
        }
        return new BlueprintFile(root.getString("name"), root.getString("author"), root.getString("description"),
                root.getString("mod_version"), root.getCompound("design"));
    }

    public static String code(byte[] bytes) {
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException();
        return PREFIX + Base64.getEncoder().encodeToString(bytes);
    }

    public static byte[] parseCode(String code) {
        if (code.length() > MAX_CODE || !code.startsWith(PREFIX)) throw new IllegalArgumentException();
        byte[] bytes = Base64.getDecoder().decode(code.substring(PREFIX.length()));
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException();
        return bytes;
    }
}
