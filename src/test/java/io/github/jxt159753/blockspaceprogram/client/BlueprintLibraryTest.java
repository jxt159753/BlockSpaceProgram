package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BlueprintLibraryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void safeNamesAndNoOverwrites() throws Exception {
        var library = new BlueprintLibrary(temp.getRoot().toPath().resolve("blueprints"));
        for (var invalid : List.of("", ".", "..", "../a", "D:\\x", "a/b", "CON", "prn.txt", "test.", "a:b")) {
            assertThrows(IllegalArgumentException.class, () -> library.save(invalid, new byte[]{1}));
        }
        assertTrue(library.list().isEmpty());
        var first = library.save("长征五号", new byte[]{1});
        var second = library.save("长征五号", new byte[]{2});
        assertNotEquals(first, second);
        Files.writeString(library.directory().resolve("notes.txt"), "not a blueprint");
        assertEquals(2, library.list().size());
        assertArrayEquals(new byte[]{1}, BlueprintLibrary.read(first));
        assertArrayEquals(new byte[]{2}, BlueprintLibrary.read(second));
    }
}
