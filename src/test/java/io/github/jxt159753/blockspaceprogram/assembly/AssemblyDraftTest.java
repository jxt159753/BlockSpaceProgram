package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.BeforeClass;
import org.junit.Test;

public class AssemblyDraftTest {
    private final AttachmentHolder holder = new AttachmentHolder() {};

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void malformedDraftOpensEmptyAndLogsWarning() {
        var logger = (Logger) LogManager.getLogger(AssemblyDraft.class);
        var warnings = new ArrayList<String>();
        var appender = new AbstractAppender("assembly-draft-test", null, null, false, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getLevel() == Level.WARN) {
                    warnings.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        appender.start();
        logger.addAppender(appender);
        try {
            var draft = AssemblyDraft.SERIALIZER.read(holder, StringTag.valueOf("invalid design"), RegistryAccess.EMPTY);
            assertSame(ShipDesign.EMPTY, draft.design());
            assertTrue(draft.loadFailed());
            assertNull(AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY));
            assertTrue(warnings.stream().anyMatch(message -> message.startsWith("Failed to read saved assembly design:")));
        } finally {
            logger.removeAppender(appender);
            appender.stop();
        }
    }

    @Test
    public void preservesStagesBeforeAnyPartsArePlaced() {
        var design = new ShipDesign(List.of(), List.of(), 3);
        var draft = new AssemblyDraft(design, false);
        var tag = AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY);

        assertEquals(draft, AssemblyDraft.SERIALIZER.read(holder, tag, RegistryAccess.EMPTY));
    }
}
