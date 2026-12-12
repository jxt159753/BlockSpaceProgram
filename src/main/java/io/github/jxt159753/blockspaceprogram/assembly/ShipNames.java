package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import org.jetbrains.annotations.Nullable;

public final class ShipNames {
    public static final int MAX_CODE_POINTS = 32;
    public static final int MAX_INPUT_LENGTH = 256;

    private ShipNames() {}

    public static Validation validate(String input) {
        if (input.codePoints().anyMatch(ShipNames::invalidCharacter)) {
            return new Validation("", Problem.INVALID_TEXT);
        }
        int start = 0;
        int end = input.length();
        while (start < end && isSpace(input.codePointAt(start))) {
            start += Character.charCount(input.codePointAt(start));
        }
        while (start < end && isSpace(input.codePointBefore(end))) {
            end -= Character.charCount(input.codePointBefore(end));
        }
        if (input.codePointCount(start, end) > MAX_CODE_POINTS) {
            return new Validation("", Problem.TOO_LONG);
        }
        return new Validation(input.substring(start, end), null);
    }

    private static boolean invalidCharacter(int codePoint) {
        return codePoint == '§' || Character.isISOControl(codePoint) || codePoint == 0x2028 || codePoint == 0x2029
                || codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE;
    }

    private static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    /** Only literal names are used in the ship lists. Do not resolve components in the server's locale. */
    public static String customName(@Nullable Component component) {
        if (component != null && component.getContents() instanceof PlainTextContents literal) {
            return validate(literal.text()).name();
        }
        return "";
    }

    public static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    public enum Problem { INVALID_TEXT, TOO_LONG }

    public record Validation(String name, @Nullable Problem problem) {}

    public record Label(String name, String suffix) {
        public String text() {
            return name + suffix;
        }
    }

    /** Disambiguation is calculated across the ships offered in a particular view. */
    public static final class Labels {
        private final Map<UUID, String> names;
        private final Map<String, Integer> counts = new HashMap<>();

        public Labels(Map<UUID, String> names) {
            this.names = Map.copyOf(names);
            this.names.forEach((id, name) -> counts.merge(name.isEmpty() ? shortId(id) : name, 1, Integer::sum));
        }

        public Label get(UUID id) {
            var shortId = shortId(id);
            var name = customName(id);
            if (name.isEmpty()) {
                return new Label(shortId, "");
            }
            return new Label(name, counts.getOrDefault(name, 0) > 1 ? " (" + shortId + ")" : "");
        }

        public String customName(UUID id) {
            return names.getOrDefault(id, "");
        }
    }
}
