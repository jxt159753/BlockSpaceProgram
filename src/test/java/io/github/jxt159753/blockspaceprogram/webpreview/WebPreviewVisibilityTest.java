package io.github.jxt159753.blockspaceprogram.webpreview;

import static org.junit.Assert.*;

import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

public class WebPreviewVisibilityTest {
    @Test
    public void corruptPublicationIsSkippedWithoutChangingOtherOwners() {
        var owner = UUID.randomUUID();
        var valid = UUID.randomUUID();
        var malformed = UUID.randomUUID();
        var data = new CompoundTag();
        data.putUUID("old_invalid_id", owner);
        data.putUUID(valid.toString(), owner);
        data.putIntArray(malformed.toString(), new int[]{1, 2});
        data.putUUID("1-1-1-1-1", owner);
        var visibility = WebPreviewVisibility.load(data, RegistryAccess.EMPTY);
        var saved = visibility.save(new CompoundTag(), RegistryAccess.EMPTY);
        assertEquals(1, saved.size());
        var reopened = WebPreviewVisibility.load(saved, RegistryAccess.EMPTY);
        assertTrue(reopened.isPublic(valid, owner));
        assertFalse(reopened.isPublic(valid, UUID.randomUUID()));
        assertFalse(reopened.isPublic(malformed, owner));
        assertFalse(reopened.isPublic(UUID.fromString("1-1-1-1-1"), owner));
    }
}
