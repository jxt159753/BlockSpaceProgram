package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.BlueprintFile;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintNetworking.Action;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.StagePerformance;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

public final class BlueprintScreen extends Screen {
    private static final int WHITE = 0xFFF1F5FB;
    private static final int MUTED = 0xFFAFBED1;
    private static final int ALERT = 0xFFFF977B;
    private static int sequence;

    private final AssemblyScreen parent;
    private final boolean exporting;
    private final BlueprintLibrary library;
    private List<Path> files = List.of();
    private int page;
    private int rows;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int column;
    private int id;
    private int revision;
    private boolean pending;
    private boolean copy;
    private boolean confirm;
    private Component status = Component.empty();
    private int statusColor = MUTED;
    private EditBox name;
    private EditBox author;
    private EditBox description;
    private AssemblyViewport viewport;
    private ShipDesign preview;
    private BlueprintFile file;
    private byte[] bytes;
    private long deltaV;
    private Button load;
    private Button insert;
    private Button save;

    BlueprintScreen(AssemblyScreen parent, boolean exporting) {
        super(text(exporting ? "export" : "library"));
        this.parent = parent;
        this.exporting = exporting;
        library = new BlueprintLibrary(Minecraft.getInstance().gameDirectory.toPath().resolve("blockspaceprogram/blueprints"));
        if (exporting) show(parent.getMenu().design());
        else refresh();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram.share_" + key, args);
    }

    private void refresh() {
        try {
            files = library.list();
        } catch (IOException | RuntimeException e) {
            status(text("io"), ALERT);
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(560, width - 12);
        panelHeight = Math.min(332, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        column = (panelWidth - 26) / 2;
        int x = left + 8;
        int bottom = top + panelHeight - 25;
        viewport = new AssemblyViewport(x + column + 10, top + 24, column, panelHeight - 119);
        if (preview != null) viewport.showDesign(preview, null);
        if (exporting) {
            name = field("name", 64, top + 39, name == null ? "" : name.getValue());
            author = field("author", 64, top + 77, author == null ? minecraft.getUser().getName() : author.getValue());
            description = field("description", 256, top + 115, description == null ? "" : description.getValue());
            setInitialFocus(name);
            button("file", x, bottom, column, () -> export(false));
            button("copy", x + column + 10, bottom, column - 60, () -> export(true));
        } else {
            rows = Math.max(1, (panelHeight - 113) / 18);
            page = Math.clamp(page, 0, Math.max(0, (files.size() - 1) / rows));
            for (int i = 0; i < rows && page * rows + i < files.size(); i++) {
                var path = files.get(page * rows + i);
                String label = path.getFileName().toString();
                var title = Component.literal(label.substring(0, label.length() - BlueprintLibrary.EXTENSION.length()));
                addRenderableWidget(Button.builder(title, b -> read(path))
                        .bounds(x, top + 24 + i * 18, column, 17).tooltip(Tooltip.create(Component.literal(label))).build());
            }
            int pager = top + 25 + rows * 18;
            addRenderableWidget(Button.builder(Component.literal("‹"), b -> changePage(-1))
                    .bounds(x, pager, 22, 16).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal("›"), b -> changePage(1))
                    .bounds(x + column - 22, pager, 22, 16).build()).active = (page + 1) * rows < files.size();
            int half = (column - 2) / 2;
            button("open", x, pager + 19, half, this::choose);
            button("paste", x + half + 2, pager + 19, column - half - 2, this::paste);
            load = button("load", x, bottom, half, this::load);
            insert = button("insert", x + half + 2, bottom, column - half - 2, this::insert);
            save = button("keep", x + column + 10, bottom, column - 60, this::keep);
        }
        button("back", left + panelWidth - 64, bottom, 56, this::onClose);
    }

    private EditBox field(String key, int limit, int y, String value) {
        var field = new EditBox(font, left + 9, y, column - 2, 16, text(key));
        field.setMaxLength(limit);
        field.setValue(value);
        return addRenderableWidget(field);
    }

    private Button button(String key, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(text(key), b -> action.run()).bounds(x, y, w, 18).build());
    }

    private void changePage(int step) {
        page += step;
        rebuildWidgets();
    }

    private void status(Component message, int color) {
        status = message;
        statusColor = color;
    }

    private void begin() {
        id = ++sequence;
        revision = parent.getMenu().revision();
        pending = true;
        status(text("checking"), MUTED);
    }

    private void export(boolean clipboard) {
        if (pending) return;
        if (!BlueprintLibrary.validName(name.getValue())) {
            status(text("bad_name"), ALERT);
            return;
        }
        copy = clipboard;
        begin();
        BlueprintNetworking.send(parent.getMenu(), id, Action.EXPORT, null);
    }

    private void finishExport(byte[] result) throws IOException {
        var exported = BlueprintFile.decode(result);
        var output = new BlueprintFile(name.getValue(), author.getValue(), description.getValue(),
                exported.version(), exported.design()).encode();
        if (copy) {
            String code = BlueprintFile.code(output);
            minecraft.keyboardHandler.setClipboard(code);
            boolean success = minecraft.keyboardHandler.getClipboard().equals(code);
            status(text(success ? "copied" : "clipboard"), success ? WHITE : ALERT);
        } else {
            saved(library.save(name.getValue(), output));
        }
    }

    private void saved(Path path) {
        status(text("saved", path.getFileName().toString()), WHITE);
    }

    private void choose() {
        try (var stack = MemoryStack.stackPush()) {
            var filters = stack.pointers(stack.UTF8("*" + BlueprintLibrary.EXTENSION));
            String path = TinyFileDialogs.tinyfd_openFileDialog(text("open").getString(), "", filters, null, false);
            if (path != null) read(Path.of(path));
        } catch (RuntimeException | LinkageError e) {
            status(text("io"), ALERT);
        }
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (!exporting && paths.size() == 1) read(paths.getFirst());
    }

    private void read(Path path) {
        try {
            inspect(BlueprintLibrary.read(path));
        } catch (IOException | RuntimeException e) {
            resetPreview();
            status(text("io"), ALERT);
        }
    }

    private void paste() {
        try {
            inspect(BlueprintFile.parseCode(minecraft.keyboardHandler.getClipboard().strip()));
        } catch (RuntimeException e) {
            resetPreview();
            status(text("clipboard"), ALERT);
        }
    }

    private void resetPreview() {
        if (preview != null || pending) BlueprintNetworking.send(parent.getMenu(), id, Action.CANCEL, null);
        preview = null;
        pending = false;
        confirm = false;
    }

    private void inspect(byte[] data) {
        resetPreview();
        try {
            file = BlueprintFile.decode(data);
            bytes = data;
            begin();
            BlueprintNetworking.preview(parent.getMenu(), id, bytes);
        } catch (IOException | RuntimeException e) {
            pending = false;
            status(text("invalid"), ALERT);
        }
    }

    public static void receive(BlueprintNetworking.Reply reply) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof BlueprintScreen screen && screen.pending && screen.id == reply.id()
                && screen.parent.getMenu().containerId == reply.container()) {
            screen.accept(reply);
        } else if (!reply.error().equals(Component.empty()) && mc.player != null
                && mc.player.containerMenu.containerId == reply.container()) {
            mc.player.displayClientMessage(reply.error(), false);
        }
    }

    private void accept(BlueprintNetworking.Reply reply) {
        pending = false;
        if (!reply.error().equals(Component.empty())) {
            status(reply.error(), ALERT);
        } else if (reply.revision() != revision || parent.getMenu().revision() != revision) {
            status(text("expired"), ALERT);
        } else if (exporting) {
            try {
                finishExport(reply.file());
            } catch (IOException | RuntimeException e) {
                status(text(copy ? "clipboard" : "io"), ALERT);
            }
        } else if (reply.design().isPresent()) {
            show(reply.design().get());
            viewport.showDesign(preview, null);
            status(Component.literal(file.description()), MUTED);
        }
    }

    private void show(ShipDesign design) {
        preview = design;
        deltaV = Math.round(StagePerformance.calculate(design).stream().mapToDouble(StagePerformance::deltaV).sum());
    }

    private void keep() {
        try {
            if (!BlueprintLibrary.validName(file.name())) {
                status(text("bad_name"), ALERT);
                return;
            }
            saved(library.save(file.name(), bytes));
            refresh();
            rebuildWidgets();
        } catch (IOException | RuntimeException e) {
            status(text("io"), ALERT);
        }
    }

    private void load() {
        if (!confirm && !parent.getMenu().design().nodes().isEmpty()) {
            confirm = true;
            status(text("replace"), ALERT);
            return;
        }
        BlueprintNetworking.send(parent.getMenu(), id, Action.LOAD, null);
        minecraft.setScreen(parent);
    }

    private void insert() {
        if (parent.getMenu().design().nodes().isEmpty()) {
            load();
        } else {
            minecraft.setScreen(parent);
            parent.insertShared(id, preview);
        }
    }

    @Override
    public void onClose() {
        if (!exporting) resetPreview();
        minecraft.setScreen(parent);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (viewport.contains(x, y)) {
            viewport.orbit(dx, dy);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (viewport.contains(x, y)) {
            viewport.zoom(dy);
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var menu = parent.getMenu();
        if (minecraft.player == null || minecraft.player.containerMenu != menu) {
            minecraft.setScreen(null);
            return;
        }
        int x = left + 8;
        int right = x + column + 10;
        int bottom = top + panelHeight;
        g.fill(0, 0, width, height, 0xF4111721);
        g.fill(left, top, left + panelWidth, bottom, 0xFF1C283A);
        g.fill(left, top, left + panelWidth, top + 21, 0xFF263247);
        g.drawCenteredString(font, title, width / 2, top + 6, WHITE);
        if (exporting) {
            g.drawString(font, text("name"), x, top + 26, MUTED);
            g.drawString(font, text("author"), x, top + 64, MUTED);
            g.drawString(font, text("description"), x, top + 102, MUTED);
            g.drawWordWrap(font, text("location"), x, top + 140, column, MUTED);
        } else {
            if (preview != null && revision != menu.revision()) {
                resetPreview();
                status(text("expired"), ALERT);
            }
            if (files.isEmpty()) g.drawWordWrap(font, text("empty"), x, top + 32, column, MUTED);
            g.drawCenteredString(font, (page + 1) + " / " + (1 + Math.max(0, files.size() - 1) / rows),
                    x + column / 2, top + 29 + rows * 18, MUTED);
            load.active = save.active = preview != null;
            load.setMessage(text(confirm ? "confirm" : "load"));
            insert.active = preview != null && (preview.hasHull() || menu.design().nodes().isEmpty());
            if (preview != null && !insert.active) {
                insert.setTooltip(Tooltip.create(Component.translatable("assembly.blockspaceprogram.insert_requires_hull")));
            } else {
                insert.setTooltip(null);
            }
        }
        if (preview != null) {
            viewport.render(g, viewport.frame(preview), preview, List.of(), true, null, -1, null, null, null, null, null);
            if (!exporting) {
                var label = file.name() + (file.author().isBlank() ? "" : " · " + file.author());
                g.drawString(font, font.plainSubstrByWidth(label, column), right, bottom - 91, WHITE);
            }
            boolean over = preview.partCount() > menu.maximumParts()
                    || menu.maximumHullBlocks() > 0 && preview.hullBlockCount() > menu.maximumHullBlocks();
            g.drawString(font, text(preview.hasCommandNode() ? "ship" : "module",
                    preview.partCount(), preview.stageCount()), right, bottom - 79, over ? ALERT : MUTED);
            g.drawString(font, String.format(Locale.ROOT, "%.1f kg   Δv %d m/s", preview.fullMass(), deltaV),
                    right, bottom - 67, WHITE);
            if (over) g.drawString(font, text("limit"), right, bottom - 55, ALERT);
        } else {
            g.drawWordWrap(font, text("hint"), right, top + 32, column, MUTED);
        }
        var lines = font.split(status, panelWidth - 16);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.drawString(font, lines.get(i), x, bottom - 45 + i * 10, statusColor);
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (lines.size() > 2 && mouseY >= bottom - 45 && mouseY < bottom - 25) {
            g.renderTooltip(font, status, mouseX, mouseY);
        }
    }
}
