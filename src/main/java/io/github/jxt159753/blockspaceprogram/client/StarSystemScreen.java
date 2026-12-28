package io.github.jxt159753.blockspaceprogram.client;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.client.StarSystemPack.Values;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemEditor;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemEditor.Planet;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystemSettings;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

final class StarSystemScreen extends Screen {
    private static final BigDecimal KM = BigDecimal.valueOf(1000);
    private static final int ACCENT = 0xFF89E6F7;
    private static final int LABEL = 0xFFD4E3F5;
    private static final int ERROR = 0xFFFF9881;
    private final Screen parent;
    private final StarSystemEditor editor;
    private final Apply apply;
    private final boolean wrapping = ModList.get().isLoaded("exotic_worlds");
    private final Map<ResourceLocation, Fields> fields = new LinkedHashMap<>();
    private ResourceLocation selected;
    private String spacing, shape, seed;
    private int left, right, top, column;
    private EditBox radius, gravity, axis, seedBox;
    private Button done;
    private Values values;
    private Map<ResourceLocation, JsonObject> files;
    private Component status;
    private String escapeSpeed;

    interface Apply {
        void save(Values values, Map<ResourceLocation, JsonObject> files) throws IOException;
    }

    private record Fields(String radius, String gravity, String axis) {
        Fields(Planet planet) {
            this(number(planet.radius(), KM), number(planet.gravity(), BigDecimal.ONE),
                    planet.fixedAxis() == 0 ? "" : number(planet.fixedAxis(), KM));
        }
    }

    StarSystemScreen(Screen parent, StarSystemEditor editor, Values initial, Apply apply) {
        super(text("title"));
        this.parent = parent;
        this.editor = editor;
        this.apply = apply;
        selected = editor.bodies().getFirst();
        load(initial);
    }

    private void load(Values initial) {
        spacing = initial.settings().spacing();
        shape = initial.settings().shape();
        seed = initial.settings().seed();
        for (var id : editor.bodies()) {
            fields.put(id, new Fields(initial.edits().getOrDefault(id, editor.planet(id))));
        }
    }

    @Override
    protected void init() {
        top = height / 2 - 111;
        column = Math.min(180, width / 2 - 22);
        left = width / 2 - column - 12;
        right = width / 2 + 12;
        addRenderableWidget(CycleButton.<String>builder(StarSystemScreen::option)
                .withValues("", "near", "medium", "far").withInitialValue(spacing)
                .withTooltip(value -> Tooltip.create(text("spacing.tip")))
                .create(left, top + 52, column, 20, text("spacing"), (button, value) -> {
                    spacing = value;
                    update();
                }));
        addRenderableWidget(CycleButton.<String>builder(StarSystemScreen::option)
                .withValues("", "regular", "natural").withInitialValue(shape)
                .withTooltip(value -> Tooltip.create(text("shape.tip")))
                .create(left, top + 79, column, 20, text("shape"), (button, value) -> {
                    shape = value;
                    update();
                }));
        seedBox = input(left, 121, "seed", seed);
        seedBox.setHint(text("inherit").copy().withStyle(ChatFormatting.GRAY));
        addRenderableWidget(CycleButton.builder(StarSystemScreen::bodyName)
                .withValues(fields.keySet()).withInitialValue(selected)
                .create(right, top + 52, column, 20, text("body"), (button, value) -> {
                    selected = value;
                    rebuildWidgets();
                }));
        var draft = fields.get(selected);
        radius = input(right, 90, "radius", draft.radius());
        if (wrapping) radius.setTooltip(Tooltip.create(text("radius.wrap")));
        gravity = input(right, 122, "gravity", draft.gravity());
        axis = input(right, 154, "axis", draft.axis());
        int buttonWidth = (right + column - left - 12) / 3;
        addRenderableWidget(Button.builder(text("reset"), button -> {
            load(new Values(editor.settings(), Map.of()));
            rebuildWidgets();
        }).bounds(left, top + 202, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(width / 2 - buttonWidth / 2, top + 202, buttonWidth, 20).build());
        done = addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> save())
                .bounds(right + column - buttonWidth, top + 202, buttonWidth, 20).build());
        update();
    }

    private EditBox input(int x, int y, String key, String value) {
        var box = addRenderableWidget(new EditBox(font, x, top + y, column, 17, text(key)));
        box.setMaxLength(64);
        box.setValue(value);
        box.setTooltip(Tooltip.create(text(key + ".tip")));
        box.setResponder(ignored -> update());
        return box;
    }

    private void update() {
        seed = seedBox.getValue();
        fields.put(selected, new Fields(radius.getValue(), gravity.getValue(), axis.getValue()));
        var range = editor.axisRange(selected, spacing);
        String hint = number(range.min(), KM);
        if (range.min() != range.max()) hint += "–" + number(range.max(), KM);
        axis.setHint(text("automatic", hint).copy().withStyle(ChatFormatting.GRAY));
        done.active = false;
        escapeSpeed = "—";
        StarSystemSettings settings;
        try {
            settings = new StarSystemSettings(spacing, shape, seed.trim());
            seedBox.setTextColor(LABEL);
        } catch (NumberFormatException error) {
            seedBox.setTextColor(ERROR);
            status = text("invalid_seed");
            return;
        }
        var edits = new LinkedHashMap<ResourceLocation, Planet>();
        for (var entry : fields.entrySet()) {
            var id = entry.getKey();
            var input = entry.getValue();
            double r = positive(input.radius(), KM);
            double g = positive(input.gravity(), BigDecimal.ONE);
            double a = input.axis().isBlank() ? 0 : positive(input.axis(), KM);
            if (id.equals(selected)) {
                radius.setTextColor(r >= 1 && Double.isFinite(r) ? LABEL : ERROR);
                gravity.setTextColor(Double.isFinite(g) ? LABEL : ERROR);
                axis.setTextColor(Double.isFinite(a) ? LABEL : ERROR);
            }
            if (!Double.isFinite(r) || r < 1 || !Double.isFinite(g) || !Double.isFinite(a)) {
                status = text("invalid_planet", bodyName(id));
                return;
            }
            var planet = new Planet(r, g, a);
            if (!planet.equals(editor.planet(id))) edits.put(id, planet);
        }
        values = new Values(settings, edits);
        try {
            files = editor.overrides(settings, edits, wrapping);
            var period = editor.periodSeconds(selected, spacing, edits);
            if (!Double.isFinite(period.max())) {
                status = text("invalid_orbit");
                return;
            }
            var planet = edits.getOrDefault(selected, editor.planet(selected));
            escapeSpeed = Long.toString(Math.round(planet.escapeSpeed()));
            String minutes = minutes(period.min());
            if (period.min() != period.max()) minutes += "–" + minutes(period.max());
            status = text("summary", bodyName(selected), minutes);
            done.active = true;
        } catch (IllegalArgumentException error) {
            status = text("invalid_orbit");
        }
    }

    private void save() {
        try {
            apply.save(values, files);
        } catch (IOException error) {
            LogUtils.getLogger().error("Could not write the temporary star system pack", error);
            status = text("write_error");
        }
    }

    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        graphics.fillGradient(0, 0, width, height, 0xFF090F1D, 0xFF14283E);
        for (int i = 1; i < 120; i++) {
            int x = (i * 7919) % width, y = (i * i * 37 + 13) % height;
            graphics.fill(x, y, x + 1, y + 1, i % 5 == 0 ? 0xFF87ADC8 : 0xFF375674);
        }
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        graphics.drawCenteredString(font, text("scope"), width / 2, top + 14, 0xFFAFBED6);
        panel(graphics, left, "orbits");
        panel(graphics, right, "surface");
        graphics.drawString(font, text("seed"), left, top + 108, LABEL);
        graphics.drawString(font, text("radius"), right, top + 78, LABEL);
        graphics.drawString(font, text("gravity"), right, top + 110, LABEL);
        graphics.drawString(font, text("axis"), right, top + 142, LABEL);
        drawPlanet(graphics, left + 15, top + 158);
        graphics.drawString(font, text("escape"), left + 36, top + 147, 0xFFAFBED6);
        graphics.drawString(font, text("speed", escapeSpeed), left + 36, top + 160, ACCENT);
        graphics.drawCenteredString(font, status, width / 2, top + 185, done.active ? LABEL : ERROR);
    }

    private void panel(GuiGraphics graphics, int x, String key) {
        graphics.fill(x - 8, top + 30, x + column + 8, top + 178, 0xFF1B2B41);
        graphics.fill(x - 8, top + 30, x + column + 8, top + 31, 0xFF4A829B);
        graphics.drawString(font, text(key), x, top + 37, ACCENT);
    }

    private void drawPlanet(GuiGraphics graphics, int x, int y) {
        boolean home = selected.equals(OrbitalSystem.MOTHER_PLANET);
        int color = home ? 0xFF469CDF : selected.equals(OrbitalSystem.CINDER) ? 0xFFFF9955
                : selected.equals(OrbitalSystem.RIME) ? 0xFFA8E4FF : 0xFFC0BEC9;
        for (int dy = -12; dy <= 12; dy++) {
            int half = (int) Math.sqrt(150 - dy * dy);
            graphics.fill(x - half, y + dy, x + half + 1, y + dy + 1, color);
            if (dy >= -8 && dy <= 8) {
                int start = x - 6 + dy / 3 + (dy * dy % 5);
                int size = 3 + (dy + 8) % 4;
                graphics.fill(start, y + dy, start + size, y + dy + 1, home ? 0xFF71CBA1 : 0x442A3153);
            }
            int dusk = Math.clamp(half / 2 - dy / 3, -half, half);
            graphics.fill(x + dusk, y + dy, x + half + 1, y + dy + 1, 0x99041228);
            graphics.fill(x - half, y + dy, x - half + 1, y + dy + 1, 0x77E8F8FF);
        }
    }

    private static String minutes(double seconds) {
        double minutes = seconds / 60;
        return String.format(Locale.ROOT, minutes >= 1e6 || minutes < 0.1 ? "%.3g" : "%.1f", minutes);
    }

    private static double positive(String input, BigDecimal unit) {
        try {
            double value = new BigDecimal(input.trim()).multiply(unit).doubleValue();
            return value > 0 && Double.isFinite(value) ? value : Double.NaN;
        } catch (NumberFormatException error) {
            return Double.NaN;
        }
    }

    private static String number(double value, BigDecimal unit) {
        var decimal = BigDecimal.valueOf(value).divide(unit).stripTrailingZeros();
        String plain = decimal.toPlainString();
        return plain.length() <= 24 ? plain : decimal.toString();
    }

    private static Component bodyName(ResourceLocation id) {
        return Component.translatable("map.blockspaceprogram.body." + id.getPath());
    }

    private static Component option(String value) {
        return text(value.isEmpty() ? "inherit" : value);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("world.blockspaceprogram." + key, args);
    }
}
