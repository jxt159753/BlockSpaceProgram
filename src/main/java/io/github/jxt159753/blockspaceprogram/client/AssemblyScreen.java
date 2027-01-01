package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Operation;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyMenu;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Action;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintInsertion;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.Interstage;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.RecoveryPlan;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipPlacement;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRcs;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.assembly.ShipStageActions;
import io.github.jxt159753.blockspaceprogram.assembly.StagePerformance;
import io.github.jxt159753.blockspaceprogram.facility.Facility;
import io.github.jxt159753.blockspaceprogram.part.ParachutePerformance;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.lwjgl.glfw.GLFW;

final class AssemblyScreen extends Screen implements MenuAccess<AssemblyMenu> {
    private static final int LEFT = 10;
    private static final int TOOLS_Y = 27;
    private static final int INVENTORY_COLUMNS = 12;
    private static final int SLOT = 18;
    private static final int CHIP = 15;
    private static final int FAIRING_BUTTON_WIDTH = 23;
    private static final int RCS_CARD_HEIGHT = 78;
    private static final int GIMBAL_CARD_HEIGHT = 48;
    private static final int POWER_CARD_HEIGHT = 36;
    private static final int STATS = 46;
    private static final int STAGE_STATS_Y = 25;
    private static final int WHITE = AssemblyColors.NEUTRAL;
    private static final int MUTED = 0xFFAEBECF;
    private static final int OVER_LIMIT = AssemblyColors.ERROR;

    private final AssemblyMenu menu;
    private AssemblyViewport viewport;
    private int stageLeft;
    private int viewTop;
    private int viewBottom;
    private int hullRevision;
    private boolean canToggleFairings;
    private boolean canToggleInterstages;
    private boolean canEditHull;
    private boolean hullTools = true;
    private Operation blockOperation = Operation.PLACE;
    private Scope blockScope = Scope.SINGLE;
    private Direction blockDirection = Direction.NORTH;
    private DyeColor blockColor = DyeColor.WHITE;
    @Nullable private AssemblyHullEditor.Request previewRequest;
    @Nullable private AssemblyHullEditor.Plan previewPlan;
    private int previewRevision = -1;
    private ItemStack previewBrush = ItemStack.EMPTY;
    private boolean inserting;
    private int sharedId;
    private int sharedRevision;
    @Nullable private ShipDesign sharedDesign;
    @Nullable private Button exportButton;
    private Direction insertionFace = Direction.UP;
    @Nullable private Component messageBeforeInsertion;
    @Nullable private BlueprintInsertion.Source insertionSource;
    @Nullable private CheckedInsertion checkedInsertion;
    private int inventoryTop;
    private int stageScroll;
    private int selectedSlot = -1;
    private boolean stackMode = true;
    private boolean orbiting;
    private int sourceIndex;
    private int turns;
    private int symmetry = 1;
    private Button appearance;
    private Button segments;
    private Button previousDiagnostic;
    private Button nextDiagnostic;
    private Button locateDiagnostic;
    private List<AssemblyDiagnostic> diagnostics = List.of();
    private int selectedDiagnostic;
    private Button modeButton;
    private Button sourceButton;
    private Button turnButton;
    private Button symmetryButton;
    private Button addStage;
    private Button removeStage;
    private Button save;
    private Button load;
    @Nullable private Button insert;
    private Button undo;
    private Button redo;
    @Nullable
    private Button clear;
    private Button assemble;
    @Nullable
    private AssemblyNetworking.History shownHistory;
    private ShipDesign shownDesign;
    private double wetMass;
    private double fuelCapacity;
    private double electricCapacity;
    private double generation;
    private double wheelPower;
    private int powerCardHeight;
    private List<StageCard> cards = List.of();
    private int stageContentHeight;
    private int rcsCardTop;
    private double[] rcsForces = {};
    private Vector3dc gimbalTorque = new Vector3d();
    @Nullable
    private StageAction dragged;
    private int dragRevision;

    private final AssemblyViewport.View previousView = AssemblyViewport.view();

    AssemblyScreen(AssemblyMenu menu, Inventory inventory, Component title) {
        super(title);
        this.menu = menu;
        if (menu.stackPlane() != null) AssemblyViewport.setView(AssemblyViewport.View.APPEARANCE);
    }

    @Override
    public AssemblyMenu getMenu() {
        return menu;
    }

    @Override
    protected void init() {
        stageLeft = width - LEFT - Mth.clamp(width / 3, 126, 204);
        inventoryTop = height - LEFT - SLOT * 3;
        viewTop = menu.isHullPreview() ? 73 : menu.isWorldAssembly() ? 62 : 51;
        viewBottom = menu.isWorldAssembly() ? height - LEFT - 35 : inventoryTop - 22;
        int viewWidth = stageLeft - LEFT - 6;
        viewport = new AssemblyViewport(LEFT, viewTop, viewWidth, viewBottom - viewTop);
        hullRevision = -1;
        shownDesign = null;
        int segmentsWidth = font.width(text("view_segments")) + 12;
        int appearanceWidth = font.width(text("view_appearance")) + 12;
        int segmentsX = LEFT + viewWidth - 5 - segmentsWidth;
        appearance = viewButton(segmentsX - 2 - appearanceWidth, appearanceWidth, "view_appearance",
                AssemblyViewport.View.APPEARANCE);
        segments = viewButton(segmentsX, segmentsWidth, "view_segments", AssemblyViewport.View.SEGMENTS);
        previousDiagnostic = diagnosticButton(Component.literal("‹"), 16, () -> selectDiagnostic(-1));
        nextDiagnostic = diagnosticButton(Component.literal("›"), 16, () -> selectDiagnostic(1));
        locateDiagnostic = diagnosticButton(text("diagnostic_locate"), font.width(text("diagnostic_locate")) + 10,
                viewport::toggleLocation);
        if (menu.readOnly()) {
            return;
        }
        addStage = button(width - LEFT - 39, TOOLS_Y, 18, "plus", "add_stage", () -> edit(Action.ADD_STAGE, -1, -1));
        removeStage = button(width - LEFT - 19, TOOLS_Y, 19, "minus", "remove_stage", () -> edit(Action.REMOVE_STAGE, -1, -1));
        var connection = minecraft.getConnection();
        canEditHull = !menu.isWorldAssembly() && connection != null
                && NetworkRegistry.hasChannel(connection, AssemblyNetworking.HullEdit.TYPE.id());
        canToggleFairings = (menu.isHullPreview() || canEditHull) && connection != null
                && NetworkRegistry.hasChannel(connection, AssemblyNetworking.ToggleFairing.TYPE.id());
        canToggleInterstages = (menu.isHullPreview() || canEditHull) && connection != null
                && NetworkRegistry.hasChannel(connection, AssemblyNetworking.ToggleInterstage.TYPE.id());
        if (menu.isWorldAssembly()) {
            String tip = ShipServerConfig.supplyFuel()
                    ? (menu.stackPlane() == null ? "world_supply_tip" : "stack_supply_tip")
                    : (menu.stackPlane() == null ? "world_assemble_tip" : "stack_assemble_tip");
            assemble = button(LEFT, height - LEFT - 20, viewWidth, "world_assemble", tip, this::assemble);
            if (ShipServerConfig.supplyPower()) {
                assemble.setTooltip(Tooltip.create(text(tip).copy().append("\n").append(text("world_power_tip"))));
            }
            assemble.active = !menu.design().nodes().isEmpty();
            return;
        }

        int toolWidth = (viewWidth - 6) / 4;
        boolean blockTools = usesHullTools();
        modeButton = button(LEFT, TOOLS_Y, toolWidth, "stack", blockTools ? "hull_mode_tip" : "mode_tip", () -> {
            if (inserting) {
                stopInsertion();
            } else if (usesHullTools()) {
                blockOperation = Operation.values()[(blockOperation.ordinal() + 1) % Operation.values().length];
            } else {
                stackMode = !stackMode;
                sourceIndex = 0;
            }
        });
        sourceButton = button(LEFT + toolWidth + 2, TOOLS_Y, toolWidth, "source_button",
                blockTools ? "hull_scope_tip" : "source_tip", () -> {
                    if (inserting) {
                        insertionFace = Direction.values()[(insertionFace.ordinal() + 1) % Direction.values().length];
                    } else if (usesHullTools()) {
                        blockScope = Scope.values()[(blockScope.ordinal() + 1) % Scope.values().length];
                    } else {
                        sourceIndex++;
                    }
                });
        turnButton = button(LEFT + (toolWidth + 2) * 2, TOOLS_Y, toolWidth, "turn_button",
                blockTools ? "hull_direction_tip" : "turn_tip", () -> {
                    if (inserting || !usesHullTools()) {
                        turns = (turns + 1) % 4;
                    } else if (blockOperation == Operation.PAINT) {
                        blockColor = DyeColor.byId((blockColor.getId() + 1) % DyeColor.values().length);
                    } else {
                        blockDirection = Direction.values()[(blockDirection.ordinal() + 1) % Direction.values().length];
                    }
                });
        symmetryButton = button(LEFT + (toolWidth + 2) * 3, TOOLS_Y, toolWidth, "symmetry_button", "symmetry_tip",
                () -> symmetry = symmetry == 4 ? 1 : symmetry * 2);
        int blueprintX = Math.max(LEFT + INVENTORY_COLUMNS * SLOT + 8, stageLeft);
        int blueprintWidth = width - LEFT - blueprintX;
        boolean sharing = connection != null && NetworkRegistry.hasChannel(connection, BlueprintNetworking.Request.TYPE.id());
        boolean canGenerateTank = connection != null
                && NetworkRegistry.hasChannel(connection, AssemblyNetworking.GenerateTank.TYPE.id());
        boolean canInsert = connection != null
                && NetworkRegistry.hasChannel(connection, AssemblyNetworking.BlueprintInsert.TYPE.id());
        save = button(blueprintX, inventoryTop, blueprintWidth, "save", "save_tip",
                () -> {
                    stopInsertion();
                    edit(menu.confirmingOverwrite(selectedSlot) ? Action.OVERWRITE : Action.SAVE, selectedSlot, -1);
                });
        int loadWidth = canInsert ? (blueprintWidth - 2) / 2 : blueprintWidth;
        int row = sharing ? 14 : canGenerateTank ? 18 : 24;
        int loadY = inventoryTop + row;
        load = button(blueprintX, loadY, loadWidth, "load", "load_tip", () -> {
            stopInsertion();
            edit(Action.LOAD, selectedSlot, -1);
        });
        if (canInsert) {
            insert = button(blueprintX + loadWidth + 2, loadY, blueprintWidth - loadWidth - 2, "insert", "insert_tip",
                    this::startInsertion);
        }
        // Keep the blueprint controls within the three inventory rows at the smallest GUI scale.
        int buttonHeight = sharing ? 13 : canGenerateTank ? 16 : 20;
        save.setHeight(buttonHeight);
        load.setHeight(buttonHeight);
        if (insert != null) insert.setHeight(buttonHeight);
        if (canGenerateTank) {
            int tankY = inventoryTop + (sharing ? 3 : 2) * row;
            button(blueprintX, tankY, blueprintWidth, "procedural_tank", "procedural_tank_tip",
                    () -> minecraft.setScreen(new ProceduralTankScreen(this))).setHeight(buttonHeight);
        }
        if (sharing) {
            int half = (blueprintWidth - 2) / 2;
            button(blueprintX, inventoryTop + 2 * row, half, "share_import", "share_import_tip",
                    () -> openLibrary(false)).setHeight(buttonHeight);
            exportButton = button(blueprintX + half + 2, inventoryTop + 2 * row, blueprintWidth - half - 2,
                    "share_export", "share_export_tip", () -> openLibrary(true));
            exportButton.setHeight(buttonHeight);
        }

        int undoWidth = font.width(text("undo")) + 12;
        int redoWidth = font.width(text("redo")) + 12;
        boolean canClear = connection != null
                && NetworkRegistry.hasChannel(connection, AssemblyNetworking.Clear.TYPE.id());
        int clearWidth = canClear ? font.width(text("clear")) + 12 : 0;
        int historyX = (width - undoWidth - redoWidth - 2 - (canClear ? clearWidth + 2 : 0)) / 2;
        undo = button(historyX, 2, undoWidth, "undo", "undo_tip", () -> edit(Action.UNDO, -1, -1));
        redo = button(historyX + undoWidth + 2, 2, redoWidth, "redo", "redo_tip", () -> edit(Action.REDO, -1, -1));
        if (canClear) {
            clear = button(historyX + undoWidth + redoWidth + 4, 2, clearWidth, "clear", "clear_tip",
                    () -> PacketDistributor.sendToServer(new AssemblyNetworking.Clear(menu.containerId, menu.revision())));
            clear.active = !menu.design().equals(ShipDesign.EMPTY);
        }
        undo.active = false;
        redo.active = false;
        shownHistory = null;
        updateHistoryButtons();
    }

    private Button button(int x, int y, int width, String label, String tooltip, Runnable action) {
        return addRenderableWidget(Button.builder(text(label), button -> action.run()).bounds(x, y, width, 20)
                .tooltip(Tooltip.create(text(tooltip))).build());
    }

    private Button viewButton(int x, int width, String label, AssemblyViewport.View view) {
        // The viewport's models are in front of the ordinary widget layer.
        return addWidget(Button.builder(text(label), button -> AssemblyViewport.setView(view))
                .bounds(x, viewTop + 5, width, 16).build());
    }

    private boolean overViewport(double x, double y) {
        return viewport.contains(x, y) && !appearance.isMouseOver(x, y) && !segments.isMouseOver(x, y);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        ShipDesign design = menu.design();
        refreshHull(design);
        if (design != shownDesign) {
            updateStages(design);
        }
        var blueprint = selectedInsertion();
        boolean blockTools = !inserting && usesHullTools();
        Part part = inserting || blockTools ? null : selectedPart();
        var source = source(part);
        boolean world = menu.isWorldAssembly();
        var frame = viewport.frame(design);
        boolean inspectShells = world || !inserting && !hasShiftDown() && part == null
                && (!blockTools || blockOperation == Operation.PLACE && !(selectedStack().getItem() instanceof BlockItem));
        boolean overViewport = overViewport(mouseX, mouseY);
        var hover = overViewport ? viewport.pick(frame, design, mouseX, mouseY, inspectShells) : null;
        boolean stackTarget = !world && !inserting && !blockTools && stackMode;
        int marker = stackTarget && hover != null ? viewport.stackMarker(design, hover, frame) : -1;
        var request = world || inserting || blockTools ? null : request(design, hover, source, marker);
        var preview = request == null || part == null ? null : ShipPlacement.place(design, part, request);
        List<ShipDesign.Node> incoming = previewNodes(design, part, preview);
        var obstruction = preview == null ? null : preview.obstruction();
        Component placementError = null;
        if (obstruction != null) {
            placementError = obstruction.message();
        } else if (preview != null && preview.error() != null) {
            placementError = text(preview.error());
        }
        var blockRequest = blockTools && overViewport ? blockRequest(design, hover) : null;
        var blockPlan = blockRequest == null || !showsBlockPreview() ? null : blockPreview(blockRequest);
        if (blockPlan != null && blockPlan.error() != null) {
            placementError = blockPlan.error();
        }
        if (!world && !inserting && !blockTools && hover != null && request == null) {
            if (stackMode && design.nodes().get(hover.node()).hull() != null) {
                placementError = text("hull_no_stack");
            } else if (part != null) {
                placementError = text(source == null ? "source" : "target");
            }
        }
        InsertionAim aim = blueprint == null || !overViewport ? null
                : insertionAim(design, hover, frame, mouseX, mouseY);
        var ghost = aim == null ? null : checkInsertion(blueprint, aim);
        if (blueprint != null) {
            placementError = !blueprint.design().hasHull() ? text("insert_requires_hull")
                    : ghost == null ? null : ghost.preview().error();
        }

        graphics.fill(0, 0, width, height, 0xF4111721);
        graphics.fill(0, 0, width, 24, 0xFF263247);
        graphics.drawString(font, title, LEFT, 8, WHITE);
        int partCount = design.partCount();
        int maximumParts = menu.maximumParts();
        Component count = text("parts", partCount, maximumParts);
        graphics.drawString(font, count, width - LEFT - font.width(count), world ? 8 : 3,
                partCount > maximumParts ? OVER_LIMIT : MUTED);
        int hullBlocks = design.hullBlockCount();
        int maximumHullBlocks = menu.maximumHullBlocks();
        Object hullLimit = maximumHullBlocks == 0
                ? Component.translatable("facility.blockspaceprogram.unlimited") : maximumHullBlocks;
        Component hullCount = text("world_hull_blocks", hullBlocks, hullLimit);
        boolean hullOverLimit = maximumHullBlocks > 0 && hullBlocks > maximumHullBlocks;
        if (!world) {
            graphics.drawString(font, hullCount, width - LEFT - font.width(hullCount), 13, hullOverLimit ? OVER_LIMIT : MUTED);
        }
        graphics.drawString(font, text("stages"), stageLeft + 1, TOOLS_Y + 6, WHITE);
        var stage = stageAt(mouseX, mouseY);
        var hoveredAction = stage == null || dragged != null ? null : stageActionAt(stage, mouseY);
        var wideBlock = hoveredAction != null && overStageButton(mouseX) && interstage(hoveredAction) == Interstage.Status.OFF
                ? menu.interstageFallback(hoveredAction.index()) : null;
        var markers = viewport.render(graphics, frame, design, incoming, placementError == null, hover, marker,
                blockPlan, ghost, hoveredAction == null ? null : hoveredAction.focus(), wideBlock, obstruction);
        drawStages(graphics, mouseX, mouseY, hover == null ? -1 : hover.node());
        if (world) {
            double maximumMass = menu.maximumMass();
            boolean massOverLimit = maximumMass > 0 && wetMass > maximumMass;
            var facility = Facility.LAUNCH_PAD;
            graphics.drawString(font, text("world_mass", facility.usage(wetMass, massOverLimit), facility.maximum(maximumMass)),
                    LEFT, TOOLS_Y + 1, massOverLimit ? OVER_LIMIT : WHITE);
            graphics.drawString(font, hullCount, LEFT, TOOLS_Y + 12, hullOverLimit ? OVER_LIMIT : WHITE);
            if (menu.isHullPreview()) {
                graphics.drawString(font, text("hull_nodes", design.hullNodeCount(), ShipDesign.MAX_HULL_NODES),
                        LEFT, TOOLS_Y + 23, WHITE);
            }
            var initialFuel = ShipServerConfig.supplyFuel()
                    ? text("world_supply", facility.quantity(menu.recoveredFuel()), facility.quantity(fuelCapacity))
                    : text("world_fuel_capacity", facility.quantity(fuelCapacity));
            graphics.drawString(font, initialFuel, LEFT, viewTop - 12, WHITE);
            if (!menu.readOnly()) {
                assemble.active = !menu.hullUpdatePending() && !design.nodes().isEmpty()
                        && !menu.hasAssemblyErrors();
            }
        } else {
            drawInventory(graphics, mouseX, mouseY);
            updatePlacementTools(blockTools, source);
            updateBlueprintButtons();
            updateHistoryButtons();
            if (clear != null) {
                clear.active = !design.equals(ShipDesign.EMPTY);
            }
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, AssemblyViewport.OVERLAY_Z);
        drawViewportHints(graphics, design, hover, part, request, !incoming.isEmpty() || blockPlan != null && !blockPlan.blocks().isEmpty());
        int statusTop = drawStatus(graphics, placementError, mouseX, mouseY, partialTick);
        drawLegend(graphics, markers, statusTop);
        drawViewButtons(graphics, mouseX, mouseY, partialTick);
        graphics.pose().popPose();
        if (!menu.readOnly()) {
            addStage.active = !menu.hullUpdatePending() && (!world || !design.nodes().isEmpty())
                    && design.stageCount() < ShipDesign.MAX_STAGES;
            removeStage.active = !menu.hullUpdatePending() && design.stageCount() > 1 && design.lastStageEmpty();
        }
        super.render(graphics, mouseX, mouseY, partialTick);

        if (dragged != null) {
            Component label = dragged.label();
            graphics.fill(mouseX + 3, mouseY + 2, mouseX + font.width(label) + 11, mouseY + 16, 0xFF446187);
            graphics.drawString(font, label, mouseX + 7, mouseY + 5, WHITE);
        } else {
            int slot = slotAt(mouseX, mouseY);
            if (slot >= 0 && !menu.getSlot(slot).getItem().isEmpty()) {
                graphics.renderTooltip(font, menu.getSlot(slot).getItem(), mouseX, mouseY);
            } else {
                drawStageTooltip(graphics, mouseX, mouseY);
            }
        }
    }

    private void refreshHull(ShipDesign design) {
        if (hullRevision != menu.revision()) {
            viewport.showDesign(design, menu.stackPlane());
            hullRevision = menu.revision();
        }
        var entries = menu.diagnostics();
        if (!diagnostics.equals(entries)) {
            int retained = diagnostics.isEmpty() ? -1 : entries.indexOf(diagnostics.get(selectedDiagnostic));
            selectedDiagnostic = Math.max(0, retained);
            diagnostics = entries;
        }
        viewport.showDiagnostics(diagnostics, selectedDiagnostic);
    }

    private Button diagnosticButton(Component label, int width, Runnable action) {
        var button = Button.builder(label, ignored -> action.run()).bounds(0, 0, width, 16).build();
        button.visible = false;
        return addWidget(button);
    }

    private void selectDiagnostic(int step) {
        if (diagnostics.size() > 1) {
            selectedDiagnostic = Math.floorMod(selectedDiagnostic + step, diagnostics.size());
            viewport.showDiagnostics(diagnostics, selectedDiagnostic);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    private static List<ShipDesign.Node> previewNodes(ShipDesign design, @Nullable Part part,
            @Nullable ShipPlacement.Result preview) {
        if (preview == null) {
            return List.of();
        }
        if (!preview.candidates().isEmpty()) {
            return preview.candidates();
        }
        return design.nodes().isEmpty() && part != null ? List.of(new ShipDesign.Node(part, PartPose.ROOT, -1)) : List.of();
    }

    private void drawViewportHints(GuiGraphics graphics, ShipDesign design, @Nullable AssemblyViewport.Hit hit,
            @Nullable Part incoming, @Nullable ShipPlacement.Request request, boolean hasPreview) {
        int right = stageLeft - 6;
        int maxWidth = right - LEFT - 10;
        if (design.nodes().isEmpty() && !menu.isWorldAssembly() && !hasPreview) {
            var lines = font.split(text(canEditHull ? "first_block" : "first_part"), maxWidth);
            int y = (viewTop + viewBottom - lines.size() * font.lineHeight) / 2;
            for (var line : lines) {
                graphics.drawString(font, line, (LEFT + right - font.width(line)) / 2, y, WHITE);
                y += font.lineHeight;
            }
        }
        if (hit == null) {
            return;
        }
        boolean segmentView = AssemblyViewport.view() == AssemblyViewport.View.SEGMENTS;
        int swatchWidth = segmentView ? 11 : 0;
        int y = viewTop + 5;
        int widthBesideButtons = appearance.getX() - LEFT - 10 - swatchWidth;
        if (widthBesideButtons < 80) {
            y = appearance.getBottom() + 4;
        } else {
            maxWidth = widthBesideButtons;
        }
        var node = design.nodes().get(hit.node());
        List<FormattedCharSequence> labels = new ArrayList<>();
        if (node.hull() != null) {
            labels.addAll(font.split(text("hull_node_label", hit.node() + 1, node.hull().size()), maxWidth));
        } else if (node.shell() != null) {
            var kind = node.shell().kind().name().toLowerCase(Locale.ROOT);
            labels.addAll(font.split(text("part_label", text("part_number", hit.node() + 1), text("shell_" + kind)), maxWidth));
        } else {
            Part part = node.part();
            Component name = part.name().orElseGet(() -> Component.translatable(BlockSpaceProgram.PART.get().getDescriptionId()));
            labels.addAll(font.split(text("part_label", text("part_number", hit.node() + 1), name), maxWidth));
            var types = ComponentUtils.formatList(part.types().stream().sorted().toList(),
                    type -> Component.translatable("part_type.blockspaceprogram." + type.getSerializedName()));
            labels.addAll(font.split(types, maxWidth));
        }
        if (incoming != null && request != null && request.partMarker() >= 0) {
            var connector = incoming.connectors().get(request.partMarker());
            labels.addAll(font.split(text("preview_size", connector.faceWidth(),
                    connector.faceHeight()), maxWidth));
        }
        double torque = node.wheelTorque(ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get());
        if (torque > 0) {
            labels.addAll(font.split(PartTooltips.wheelTorque(torque), maxWidth));
        }
        int labelMaxWidth = maxWidth;
        node.engines().stream().mapToDouble(engine -> engine.performance().gimbalDegrees()).distinct()
                .forEach(angle -> labels.addAll(font.split(PartTooltips.gimbal(angle), labelMaxWidth)));
        int x = LEFT + 5;
        int labelWidth = labels.stream().mapToInt(font::width).max().orElse(0);
        graphics.fill(x - 2, y - 2, x + swatchWidth + labelWidth + 2, y + labels.size() * font.lineHeight + 1, 0xDE131D2B);
        if (segmentView) {
            graphics.fill(x, y + 1, x + 7, y + 8, viewport.segmentColor(hit.node()));
        }
        for (var line : labels) {
            graphics.drawString(font, line, x + swatchWidth, y, WHITE);
            y += font.lineHeight;
        }
    }

    private void drawLegend(GuiGraphics graphics, Map<AssemblyViewport.Marker, Integer> markers, int statusTop) {
        if (markers.isEmpty()) {
            return;
        }
        int x = LEFT + 5;
        int bottom = Math.min(viewBottom - 4, statusTop - 4);
        int y = bottom - markers.size() * font.lineHeight;
        java.util.function.BiFunction<AssemblyViewport.Marker, Integer, Component> label = (marker, count) ->
                marker == AssemblyViewport.Marker.JOINT ? text(marker.label, viewport.hull().segmentCount(), count)
                        : text(marker.label, count);
        int labelWidth = markers.entrySet().stream()
                .mapToInt(entry -> font.width(label.apply(entry.getKey(), entry.getValue()))).max().orElse(0);
        graphics.fill(x - 2, y - 2, x + 11 + labelWidth + 2, bottom + 1, 0xDE131D2B);
        for (var entry : markers.entrySet()) {
            var marker = entry.getKey();
            if (marker.color != 0) {
                graphics.fill(x, y + 1, x + 7, y + 8, marker.color);
            }
            graphics.drawString(font, label.apply(marker, entry.getValue()), x + (marker.color == 0 ? 0 : 11), y, WHITE);
            y += font.lineHeight;
        }
    }

    private void drawViewButtons(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        appearance.render(graphics, mouseX, mouseY, partialTick);
        segments.render(graphics, mouseX, mouseY, partialTick);
        var selected = AssemblyViewport.view() == AssemblyViewport.View.SEGMENTS ? segments : appearance;
        graphics.renderOutline(selected.getX(), selected.getY(), selected.getWidth(), selected.getHeight(), WHITE);
    }
    private int drawStatus(GuiGraphics graphics, @Nullable Component placementError, int mouseX, int mouseY, float partialTick) {
        Component status = menu.message();
        int color = MUTED;
        if (placementError != null) {
            status = placementError;
            color = AssemblyColors.ERROR;
        } else if (inserting && (status == null || status == messageBeforeInsertion)) {
            status = text("insert_controls");
        }
        if (!viewport.solar(shownDesign).conflicts().isEmpty()) {
            var warning = text("solar_panel_obstructed").copy().withColor(AssemblyColors.WARNING & 0xFFFFFF);
            status = status == null ? warning : status.copy().append(" ").append(warning);
        }
        var diagnostic = diagnostics.isEmpty() ? null : diagnostics.get(selectedDiagnostic);
        if (diagnostic != null) {
            var message = diagnostic.message().copy().withColor((diagnostic.isError()
                    ? AssemblyColors.ERROR : AssemblyColors.WARNING) & 0xFFFFFF);
            if (status != null && !status.equals(diagnostic.message())) {
                message.append(" ").append(status.copy().withColor(color & 0xFFFFFF));
            }
            status = message;
        }
        if (status == null) {
            status = menu.isWorldAssembly() ? text("world_camera_tip")
                    : usesHullTools() ? text("hull_controls", blockOperationName()) : text("camera_tip");
        }
        previousDiagnostic.visible = nextDiagnostic.visible = diagnostics.size() > 1;
        locateDiagnostic.visible = viewport.canLocate();
        String position = previousDiagnostic.visible ? (selectedDiagnostic + 1) + "/" + diagnostics.size() : "";
        int countWidth = font.width(position);
        int controls = previousDiagnostic.visible ? previousDiagnostic.getWidth() + countWidth + nextDiagnostic.getWidth() + 12 : 0;
        if (locateDiagnostic.visible) {
            controls += locateDiagnostic.getWidth() + 4;
        }
        var lines = font.split(status, Math.max(40, width - 2 * LEFT - controls));
        int lineHeight = font.lineHeight;
        int statusBottom = menu.isWorldAssembly() ? height - LEFT - 21 : inventoryTop - 1;
        int statusHeight = Math.max(lines.size() * lineHeight, controls == 0 ? 0 : locateDiagnostic.getHeight());
        int top = Math.min(viewBottom + 2, statusBottom - statusHeight);
        int y = top;
        if (y <= viewBottom) {
            graphics.fill(LEFT, y - 1, width - LEFT, statusBottom, 0xF4111721);
        }
        for (var line : lines) {
            graphics.drawString(font, line, LEFT, y, color);
            y += lineHeight;
        }
        if (controls != 0) {
            int x = width - LEFT - controls + 4;
            if (previousDiagnostic.visible) {
                drawDiagnosticButton(previousDiagnostic, graphics, x, top, mouseX, mouseY, partialTick);
                x += previousDiagnostic.getWidth() + 4;
                graphics.drawString(font, position, x, top + 4, WHITE);
                x += countWidth + 4;
                drawDiagnosticButton(nextDiagnostic, graphics, x, top, mouseX, mouseY, partialTick);
                x += nextDiagnostic.getWidth() + 4;
            }
            if (locateDiagnostic.visible) {
                drawDiagnosticButton(locateDiagnostic, graphics, x, top, mouseX, mouseY, partialTick);
                if (viewport.locating()) {
                    graphics.renderOutline(x, top, locateDiagnostic.getWidth(), locateDiagnostic.getHeight(), WHITE);
                }
            }
        }
        if (!menu.isWorldAssembly() && y <= inventoryTop - 11) {
            graphics.drawString(font, text("inventory"), LEFT, inventoryTop - 11, MUTED);
        }
        return top;
    }

    private static void drawDiagnosticButton(Button button, GuiGraphics graphics, int x, int y, int mouseX, int mouseY,
            float partialTick) {
        button.setX(x);
        button.setY(y);
        button.render(graphics, mouseX, mouseY, partialTick);
    }

    private void updateStages(ShipDesign design) {
        shownDesign = design;
        wetMass = design.fullMass();
        fuelCapacity = design.fuelCapacity();
        electricCapacity = design.electricCapacity();
        generation = design.nodes().stream().mapToDouble(ShipDesign.Node::generatorPower).sum();
        double seatPower = ShipServerConfig.COMMAND_POD_WHEEL_POWER.get();
        wheelPower = design.nodes().stream().mapToDouble(node -> node.wheelPower(seatPower)).sum();
        powerCardHeight = POWER_CARD_HEIGHT + (viewport.solar(design).mounts().isEmpty() ? 0 : 20);
        var metrics = StagePerformance.calculate(design);
        var recoveries = RecoveryPlan.sections(design);
        var actions = ShipStageActions.calculate(design);
        List<StageCard> updated = new ArrayList<>();
        int y = powerCardHeight + 4;
        for (int stage = 0; stage < design.stageCount(); stage++) {
            var performance = metrics.get(stage);
            int stageIndex = stage;
            var assigned = actions.stages().get(stage);
            var ignition = new BitSet();
            var parachutes = new BitSet();
            for (var action : assigned) {
                switch (action.kind()) {
                    case IGNITION -> ignition.set(action.index());
                    case PARACHUTE -> parachutes.set(action.index());
                    default -> {}
                }
            }
            var stageActions = assigned.stream()
                    .map(action -> assemblyAction(design, stageIndex, action, ignition, parachutes)).toList();
            var descent = stageActions.stream().anyMatch(action -> action.action() == Action.MOVE_PARACHUTE)
                    ? parachuteDescent(performance) : null;
            boolean lowLaunchTwr = stage == actions.firstIgnitionStage() && performance.thrustToWeight() < 1;
            var rows = recoveries.stream().filter(section -> section.stage() == stageIndex)
                    .map(section -> new RecoveryRow(section, design)).toList();
            var card = new StageCard(stage, y, performance, descent, stageActions, lowLaunchTwr, rows);
            updated.add(card);
            y += card.height() + 4;
        }
        cards = updated;
        rcsCardTop = y;
        if (!menu.isWorldAssembly()) {
            var readings = ShipRcs.launchReadings(design, ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get());
            rcsForces = readings.translation();
            gimbalTorque = readings.gimbalTorque();
        }
        stageContentHeight = y + (rcsForces.length == 0 ? 0 : RCS_CARD_HEIGHT);
        if (gimbalTorque.lengthSquared() > 0) stageContentHeight += GIMBAL_CARD_HEIGHT + 4;
        stageScroll = Mth.clamp(stageScroll, 0, maxScroll());
    }

    private StageAction assemblyAction(ShipDesign design, int stage, ShipStageActions.Action action,
            BitSet ignition, BitSet parachutes) {
        int index = action.index();
        var related = new BitSet();
        return switch (action.kind()) {
            case FAIRING -> {
                var fairing = action.fairing();
                var id = canToggleFairings ? fairing.id() : null;
                var direction = id == null ? null : HullFairings.ejectionAxis(fairing.axis(), menu.fairingSeams().get(id));
                var lobes = new BitSet();
                fairing.nodes().forEach(lobes::set);
                related.or(lobes);
                related.set(fairing.support());
                yield new StageAction(Action.MOVE_SEPARATOR, index, stage, text("fairing_action"), id, direction,
                        related, new AssemblyViewport.Focus(lobes, -1));
            }
            case SEPARATION -> {
                var key = menu.interstageStatus(index) == null ? "separator_action" : "interstage_action";
                var link = design.links().get(index);
                related.set(link.first().node());
                related.set(link.second().node());
                yield new StageAction(Action.MOVE_SEPARATOR, index, stage, text(key, link.second().node() + 1), related,
                        new AssemblyViewport.Focus(AssemblySeparations.detachedNodes(design, index), index));
            }
            case IGNITION -> {
                related.set(index);
                yield new StageAction(Action.MOVE_ENGINE, index, stage, text("engine_action", index + 1), related,
                        new AssemblyViewport.Focus(ignition, -1));
            }
            case PARACHUTE -> {
                related.set(index);
                yield new StageAction(Action.MOVE_PARACHUTE, index, stage, text("parachute_action", index + 1), related,
                        new AssemblyViewport.Focus(parachutes, -1));
            }
        };
    }

    private Component parachuteDescent(StagePerformance performance) {
        double density = menu.seaLevelDensity();
        if (density == 0) {
            return text("parachute_no_atmosphere");
        }
        if (performance.parachuteArea() == 0) {
            return text("parachute_none_retained");
        }
        double speed = ParachutePerformance.terminalSpeed(performance.fullMass(), menu.surfaceGravity(),
                density, performance.parachuteArea());
        return text("parachute_descent", value(speed, 2));
    }

    private void drawStages(GuiGraphics graphics, int mouseX, int mouseY, int hoveredNode) {
        int right = width - LEFT;
        graphics.fill(stageLeft, viewTop, right, viewBottom, 0xFF101925);
        graphics.enableScissor(stageLeft, viewTop, right, viewBottom);
        int powerY = viewTop - stageScroll;
        graphics.fill(stageLeft, powerY, right, powerY + powerCardHeight, 0xFF24354B);
        graphics.drawString(font, text("electric_capacity", value(electricCapacity / 1_000, 1)), stageLeft + 5, powerY + 4, WHITE);
        graphics.drawString(font, text("generator_power", value(generation, 1)), stageLeft + 5, powerY + 14, MUTED);
        graphics.drawString(font, text("wheel_power", value(wheelPower, 1)), stageLeft + 5, powerY + 24, MUTED);
        var solar = viewport.solar(shownDesign);
        if (!solar.mounts().isEmpty()) {
            graphics.drawString(font, text("solar_panel_power", value(solar.ratedPower(), 1)), stageLeft + 5, powerY + 34, MUTED);
            graphics.drawString(font, text("solar_panel_best", value(solar.bestPower(), 1)), stageLeft + 5, powerY + 44, MUTED);
        }
        for (StageCard card : cards) {
            int y = viewTop + card.top() - stageScroll;
            boolean target = dragged != null && mouseY >= Math.max(viewTop, y) && mouseY < Math.min(viewBottom, y + card.height());
            graphics.fill(stageLeft, y, right, y + card.height(), target ? 0xFF365675 : 0xFF24354B);
            graphics.drawString(font, text("stage", card.stage() + 1), stageLeft + 5, y + 4, WHITE);
            graphics.drawString(font, text("delta_v", value(card.performance().deltaV(), 1)), stageLeft + 5, y + 15, 0xFFACDDFF);
            var thrustToWeight = Component.literal(value(card.performance().thrustToWeight(), 2));
            if (card.lowLaunchTwr()) {
                thrustToWeight.withColor(OVER_LIMIT & 0xFFFFFF);
            }
            graphics.drawString(font, text("stage_stats", thrustToWeight, value(card.performance().burnTime(), 1)),
                    stageLeft + 5, y + STAGE_STATS_Y, MUTED);
            graphics.drawString(font, text("stage_thrust_direction", thrustDirection(card.performance().thrust())),
                    stageLeft + 5, y + 36, MUTED);
            if (card.descent() != null) {
                graphics.drawString(font, card.descent(), stageLeft + 5, y + 46, 0xFFACDDFF);
            }
            y += card.statsHeight();
            for (StageAction action : card.actions()) {
                int background = switch (action.action()) {
                    case MOVE_ENGINE -> 0xFF365371;
                    case MOVE_PARACHUTE -> 0xFF3D6256;
                    default -> 0xFF714D39;
                };
                var interstage = interstage(action);
                boolean hasButton = action.fairing() != null || interstage != null;
                int actionRight = hasButton ? stageButtonLeft() - 2 : right - 3;
                graphics.fill(stageLeft + 3, y, actionRight, y + CHIP - 2, background);
                graphics.drawString(font, action.label(), stageLeft + 7, y + 2, WHITE);
                if (hoveredNode >= 0 && action.related().get(hoveredNode)) {
                    graphics.renderOutline(stageLeft + 3, y, actionRight - stageLeft - 3, CHIP - 2, AssemblyColors.TARGET);
                }
                if (hasButton) {
                    int left = stageButtonLeft();
                    boolean hovered = overStageButton(mouseX) && mouseY >= Math.max(y, viewTop)
                            && mouseY < Math.min(y + CHIP - 2, viewBottom);
                    boolean disabled = menu.hullUpdatePending() || interstage != null
                            && (!canToggleInterstages || !interstage.canToggle());
                    int color = disabled ? 0xFF2D3D50 : hovered ? 0xFF52759B : 0xFF3B526E;
                    graphics.fill(left, y, right - 3, y + CHIP - 2, color);
                    var label = interstage == null ? text("fairing_switch")
                            : text(interstage == Interstage.Status.ON ? "interstage_on" : "interstage_off");
                    graphics.drawCenteredString(font, label, left + FAIRING_BUTTON_WIDTH / 2, y + 2, disabled ? MUTED : WHITE);
                }
                y += CHIP;
            }
            for (var row : card.recoveries()) {
                boolean hover = !menu.readOnly() && !menu.hullUpdatePending() && mouseX >= stageLeft + 3 && mouseX < right - 3
                        && mouseY >= Math.max(y, viewTop) && mouseY < Math.min(y + RecoveryRow.HEIGHT - 2, viewBottom);
                graphics.fill(stageLeft + 3, y, right - 3, y + RecoveryRow.HEIGHT - 2, hover ? 0xFF357C83 : 0xFF285057);
                graphics.drawString(font, row.title(), stageLeft + 7, y + 2, WHITE);
                graphics.drawString(font, row.details(), stageLeft + 7, y + 13, 0xFFACDDFF);
                y += RecoveryRow.HEIGHT;
            }
        }
        int controlY = viewTop + rcsCardTop - stageScroll;
        if (rcsForces.length != 0) {
            drawRcs(graphics, controlY, right);
            controlY += RCS_CARD_HEIGHT + 4;
        }
        if (gimbalTorque.lengthSquared() > 0) {
            graphics.fill(stageLeft, controlY, right, controlY + GIMBAL_CARD_HEIGHT, 0xFF24354B);
            graphics.drawString(font, text("gimbal_torque"), stageLeft + 5, controlY + 4, WHITE);
            for (int axis = 0; axis < 3; axis++) {
                String label = "XYZ".charAt(axis) + "  " + value(gimbalTorque.get(axis), 1) + " N·m";
                graphics.drawString(font, label, stageLeft + 5, controlY + 16 + 10 * axis, 0xFFACDDFF);
            }
        }
        graphics.disableScissor();
        if (maxScroll() > 0) {
            int height = viewBottom - viewTop;
            int thumb = Math.max(8, height * height / stageContentHeight);
            int top = viewTop + (height - thumb) * stageScroll / maxScroll();
            graphics.fill(right - 2, top, right, top + thumb, 0xFF768AA4);
        }
    }

    private void drawStageTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        var card = stageAt(mouseX, mouseY);
        if (card != null && overStageButton(mouseX)) {
            var action = stageActionAt(card, mouseY);
            var interstage = action == null ? null : interstage(action);
            int wrapWidth = Math.min(240, width - 2 * LEFT);
            if (interstage != null) {
                var lines = new ArrayList<>(font.split(
                        text("interstage_" + interstage.name().toLowerCase(Locale.ROOT) + "_tip"), wrapWidth));
                var fallback = menu.interstageFallback(action.index());
                if (fallback != null && interstage == Interstage.Status.OFF) {
                    lines.addAll(font.split(text("interstage_wide_tip"), wrapWidth));
                }
                graphics.renderTooltip(font, lines, mouseX, mouseY);
                return;
            }
            if (action != null && action.direction() != null) {
                var lines = new ArrayList<>(font.split(text("fairing_switch_tip"), wrapWidth));
                lines.addAll(font.split(HullFairings.ejectionMessage(action.direction()), wrapWidth));
                graphics.renderTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }
        if (card != null && card.lowLaunchTwr()) {
            int y = viewTop + card.top() - stageScroll + STAGE_STATS_Y;
            if (mouseY >= y && mouseY < y + font.lineHeight) {
                var lines = font.split(text("low_launch_twr"), Math.min(240, width - 2 * LEFT));
                graphics.renderTooltip(font, lines, mouseX, mouseY);
            }
        }
    }

    @Nullable
    private Interstage.Status interstage(StageAction action) {
        return action.action() == Action.MOVE_SEPARATOR ? menu.interstageStatus(action.index()) : null;
    }

    private void drawRcs(GuiGraphics graphics, int y, int right) {
        graphics.fill(stageLeft, y, right, y + RCS_CARD_HEIGHT, 0xFF24354B);
        graphics.drawString(font, text("rcs_translation"), stageLeft + 5, y + 4, WHITE);
        int line = y + 16;
        for (Direction direction : Direction.values()) {
            String axis = (direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? "+" : "-")
                    + direction.getAxis().getName().toUpperCase(Locale.ROOT);
            double thrust = rcsForces[direction.ordinal()];
            var label = thrust > 0 ? text("rcs_thrust", axis, value(thrust, 1)) : text("rcs_unavailable", axis);
            graphics.drawString(font, label, stageLeft + 5, line, thrust > 0 ? 0xFFACDDFF : MUTED);
            line += 10;
        }
    }

    private static Component thrustDirection(Vector3dc thrust) {
        if (thrust.lengthSquared() == 0) {
            return Component.literal("—");
        }
        int axes = (thrust.x() != 0 ? 1 : 0) + (thrust.y() != 0 ? 1 : 0) + (thrust.z() != 0 ? 1 : 0);
        if (axes == 1) {
            Direction side = Direction.getNearest(thrust.x(), thrust.y(), thrust.z());
            return Component.translatable("direction.blockspaceprogram." + side.getName());
        }
        var unit = thrust.normalize(new Vector3d());
        return Component.literal("(" + value(unit.x, 2) + ", " + value(unit.y, 2) + ", " + value(unit.z, 2) + ")");
    }

    private int maxScroll() {
        return Math.max(0, stageContentHeight - (viewBottom - viewTop));
    }

    private void drawInventory(GuiGraphics graphics, int mouseX, int mouseY) {
        int hovered = slotAt(mouseX, mouseY);
        for (int i = 0; i < menu.slots.size(); i++) {
            int x = LEFT + i % INVENTORY_COLUMNS * SLOT;
            int y = inventoryTop + i / INVENTORY_COLUMNS * SLOT;
            ItemStack stack = menu.getSlot(i).getItem();
            boolean usable = stack.is(BlockSpaceProgram.PART.get()) || stack.is(BlockSpaceProgram.SHIP_BLUEPRINT.get());
            graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, usable ? 0xFF39516C : 0xFF243140);
            if (i == selectedSlot || i == hovered) {
                graphics.renderOutline(x, y, SLOT - 1, SLOT - 1, i == selectedSlot ? 0xFFF4CB79 : MUTED);
            }
            graphics.renderItem(stack, x + 1, y + 1);
            graphics.renderItemDecorations(font, stack, x + 1, y + 1);
        }
    }

    private int slotAt(double x, double y) {
        if (menu.isWorldAssembly() || x < LEFT || x >= LEFT + SLOT * INVENTORY_COLUMNS
                || y < inventoryTop || y >= inventoryTop + SLOT * 3) {
            return -1;
        }
        return ((int) y - inventoryTop) / SLOT * INVENTORY_COLUMNS + ((int) x - LEFT) / SLOT;
    }

    private ItemStack selectedStack() {
        return selectedSlot >= 0 ? menu.getSlot(selectedSlot).getItem() : ItemStack.EMPTY;
    }

    private void updateBlueprintButtons() {
        ItemStack selected = selectedStack();
        boolean blueprint = selected.is(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        boolean saved = blueprint && selected.has(BlockSpaceProgram.SHIP_DESIGN);
        boolean overwrite = saved && canEditHull;
        boolean confirm = overwrite && menu.confirmingOverwrite(selectedSlot);
        save.setMessage(text(confirm ? "confirm_overwrite" : overwrite ? "overwrite" : "save"));
        var tip = text(overwrite ? "overwrite_tip" : "save_tip").copy();
        if (ShipServerConfig.supplyPower()) tip.append("\n").append(text("world_power_tip"));
        if (ShipServerConfig.supplyFuel()) tip.append("\n").append(text("world_supply_tip"));
        save.setTooltip(Tooltip.create(tip));
        save.active = blueprint && (!saved || overwrite) && !menu.design().nodes().isEmpty() && !menu.hullUpdatePending()
                && !menu.hasAssemblyErrors();
        load.active = saved && !menu.hullUpdatePending();
        if (exportButton != null) {
            exportButton.active = !menu.design().nodes().isEmpty() && !menu.hullUpdatePending() && !menu.hasAssemblyErrors();
        }
        if (insert != null) {
            insert.active = load.active;
        }
    }

    private void openLibrary(boolean exporting) {
        stopInsertion();
        minecraft.setScreen(new BlueprintScreen(this, exporting));
    }

    void insertShared(int id, ShipDesign design) {
        sharedId = id;
        sharedRevision = menu.revision();
        sharedDesign = design;
        startInsertion();
    }

    private void startInsertion() {
        if (menu.design().nodes().isEmpty()) {
            edit(Action.LOAD, selectedSlot, -1);
        } else {
            inserting = true;
            insertionFace = Direction.UP;
            turns = 0;
            messageBeforeInsertion = menu.message();
        }
    }

    private void stopInsertion() {
        if (sharedDesign != null) {
            BlueprintNetworking.send(menu, sharedId, BlueprintNetworking.Action.CANCEL, null);
            sharedDesign = null;
        }
        inserting = false;
        insertionSource = null;
        checkedInsertion = null;
        messageBeforeInsertion = null;
    }

    @Nullable
    private BlueprintInsertion.Source selectedInsertion() {
        if (!inserting) {
            return null;
        }
        if (sharedDesign != null && sharedRevision != menu.revision()) {
            stopInsertion();
            return null;
        }
        var blueprint = sharedDesign != null ? sharedDesign : selectedStack().get(BlockSpaceProgram.SHIP_DESIGN);
        if (blueprint == null || menu.design().nodes().isEmpty()) {
            stopInsertion();
            return null;
        }
        if (insertionSource == null || insertionSource.design() != blueprint) {
            insertionSource = new BlueprintInsertion.Source(blueprint);
            checkedInsertion = null;
        }
        return insertionSource;
    }

    private InsertionAim insertionAim(ShipDesign design, @Nullable AssemblyViewport.Hit hit, AssemblyViewport.Frame frame,
            double mouseX, double mouseY) {
        boolean onHull = hit != null && design.nodes().get(hit.node()).hull() != null;
        var face = onHull ? hit.normal() : insertionFace.getOpposite();
        var target = onHull ? hit.block() : BlockPos.containing(viewport.mousePoint(frame, mouseX, mouseY)).relative(face.getOpposite());
        return new InsertionAim(new BlueprintInsertion.Request(target, face, insertionFace, turns, symmetry), onHull);
    }

    private AssemblyViewport.Insertion checkInsertion(BlueprintInsertion.Source source, InsertionAim aim) {
        int limit = BlockSpaceProgram.maxHullBlocks();
        int revision = menu.revision();
        if (checkedInsertion == null || checkedInsertion.revision() != revision || checkedInsertion.limit() != limit
                || !checkedInsertion.aim().equals(aim)) {
            var preview = BlueprintInsertion.preview(menu.hullGrid(), source, aim.request(), aim.onHull(), limit,
                    minecraft.level.registryAccess());
            checkedInsertion = new CheckedInsertion(revision, limit, aim, new AssemblyViewport.Insertion(source.design(), preview));
        }
        return checkedInsertion.ghost();
    }

    private void updateHistoryButtons() {
        var hints = menu.historyHints();
        if (hints == null || hints.equals(shownHistory)) {
            return;
        }
        shownHistory = hints;
        updateHistoryButton(undo, "undo_tip", hints.undo());
        updateHistoryButton(redo, "redo_tip", hints.redo());
    }

    private static void updateHistoryButton(Button button, String shortcut, String operation) {
        button.active = !operation.isEmpty();
        var tooltip = text(shortcut).copy();
        if (button.active) {
            tooltip.append("\n").append(text("history_" + operation));
        }
        button.setTooltip(Tooltip.create(tooltip));
    }

    @Nullable
    private Part selectedPart() {
        return selectedStack().get(BlockSpaceProgram.PART_DATA);
    }

    @Nullable
    private ShipPlacement.Source source(@Nullable Part part) {
        if (part == null) {
            return null;
        }
        var sources = ShipPlacement.sources(part, stackMode);
        return sources.isEmpty() ? null : sources.get(Math.floorMod(sourceIndex, sources.size()));
    }

    private boolean usesHullTools() {
        return canEditHull && hullTools;
    }

    private Component blockOperationName() {
        return text("hull_tool_" + blockOperation.name().toLowerCase(Locale.ROOT));
    }

    private void updatePlacementTools(boolean blockTools, @Nullable ShipPlacement.Source source) {
        if (inserting) {
            modeButton.setMessage(text("cancel_insert"));
            modeButton.setTooltip(Tooltip.create(text("cancel_insert_tip")));
            sourceButton.setMessage(Component.translatable("direction.blockspaceprogram.short." + insertionFace.getName()));
            sourceButton.setTooltip(Tooltip.create(text("insert_face_tip")));
            sourceButton.active = true;
            turnButton.setMessage(Component.literal(turns * 90 + "°"));
            turnButton.setTooltip(Tooltip.create(text("insert_turn_tip")));
            turnButton.active = true;
            symmetryButton.active = true;
        } else if (blockTools) {
            boolean paint = blockOperation == Operation.PAINT;
            boolean direction = blockOperation == Operation.ROTATE || blockOperation == Operation.PLACE || blockOperation == Operation.REPLACE;
            modeButton.setMessage(blockOperationName());
            modeButton.setTooltip(Tooltip.create(text("hull_mode_tip")));
            sourceButton.setMessage(blockScope.label());
            sourceButton.setTooltip(Tooltip.create(text("hull_scope_tip")));
            sourceButton.active = paint || blockOperation == Operation.ROTATE || blockOperation == Operation.SHAPE
                    || blockOperation == Operation.FUNCTION;
            turnButton.setMessage(paint ? Component.translatable("color.minecraft." + blockColor.getName())
                    : Component.translatable("direction.blockspaceprogram.short." + blockDirection.getName()));
            turnButton.setTooltip(Tooltip.create(text(paint ? "hull_color_tip" : "hull_direction_tip")));
            turnButton.active = paint || direction;
            symmetryButton.active = blockOperation == Operation.PLACE || blockOperation == Operation.REPLACE;
        } else {
            modeButton.setMessage(text(stackMode ? "stack" : "surface"));
            modeButton.setTooltip(Tooltip.create(text("mode_tip")));
            if (source == null) {
                sourceButton.setMessage(text("no_source"));
            } else {
                var direction = Component.translatable("direction.blockspaceprogram.short." + source.normal().getName());
                if (source.marker() >= 0) {
                    direction.append(" #" + (source.marker() + 1));
                }
                sourceButton.setMessage(direction);
            }
            sourceButton.setTooltip(Tooltip.create(text("source_tip")));
            sourceButton.active = source != null;
            turnButton.setMessage(Component.literal(turns * 90 + "°"));
            turnButton.setTooltip(Tooltip.create(text("turn_tip")));
            turnButton.active = true;
            symmetryButton.active = true;
        }
        symmetryButton.setMessage(Component.literal(symmetry + "×"));
    }

    @Nullable
    private AssemblyHullEditor.Request blockRequest(ShipDesign design, @Nullable AssemblyViewport.Hit hit) {
        if (hit == null || design.nodes().get(hit.node()).hull() == null) {
            return design.nodes().isEmpty() && blockOperation == Operation.PLACE
                    ? new AssemblyHullEditor.Request(blockOperation, BlockPos.ZERO, Direction.UP, blockDirection,
                            blockScope, blockColor, symmetry) : null;
        }
        return new AssemblyHullEditor.Request(blockOperation, hit.block(), hit.normal(), blockDirection, blockScope, blockColor, symmetry);
    }

    private boolean showsBlockPreview() {
        return blockOperation == Operation.PLACE || blockOperation == Operation.REPLACE || blockOperation == Operation.EXTRUDE;
    }

    private AssemblyHullEditor.Plan blockPreview(AssemblyHullEditor.Request request) {
        var brush = selectedStack();
        if (previewPlan == null || previewRevision != menu.revision() || !request.equals(previewRequest)
                || !ItemStack.isSameItemSameComponents(previewBrush, brush)) {
            previewRequest = request;
            previewRevision = menu.revision();
            previewBrush = brush.copy();
            previewPlan = menu.hullGrid().plan(request, brush, BlockSpaceProgram.maxHullBlocks());
        }
        return previewPlan;
    }

    @Nullable
    private ShipPlacement.Request request(ShipDesign design, @Nullable AssemblyViewport.Hit hit,
            @Nullable ShipPlacement.Source source, int marker) {
        if (design.nodes().isEmpty()) {
            return new ShipPlacement.Request(-1, -1, -1, Direction.UP, Direction.DOWN, Vec3.ZERO, 0, 1);
        }
        if (hit == null || source == null) {
            return null;
        }
        if (stackMode && marker < 0) {
            return null;
        }
        Vec3 contact = design.nodes().get(hit.node()).hull() == null ? hit.position()
                : Vec3.atCenterOf(hit.block()).relative(hit.normal(), 0.5);
        return new ShipPlacement.Request(hit.node(), marker, source.marker(), hit.normal(), source.normal(), contact, turns, symmetry);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_HOME) {
            viewport.resetView();
            return true;
        }
        if (inserting && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            stopInsertion();
            return true;
        }
        if (undo != null && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0
                && (keyCode == GLFW.GLFW_KEY_Z || keyCode == GLFW.GLFW_KEY_Y)) {
            updateHistoryButtons();
            boolean redoShortcut = keyCode == GLFW.GLFW_KEY_Y || (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            Button button = redoShortcut ? redo : undo;
            if (button.active) {
                button.onPress();
            }
            return true;
        }
        if (canEditHull && modifiers == 0 && keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_8) {
            stopInsertion();
            blockOperation = Operation.values()[keyCode - GLFW.GLFW_KEY_1];
            hullTools = true;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int slot = slotAt(x, y);
            if (slot >= 0) {
                stopInsertion();
                var previousItem = selectedStack().getItem();
                selectedSlot = slot;
                sourceIndex = 0;
                turns = 0;
                Part part = selectedPart();
                if (part != null) {
                    hullTools = false;
                    stackMode = part.connectors().stream().anyMatch(connector -> connector.kind().isStack());
                } else if (selectedStack().getItem() instanceof BlockItem blockItem) {
                    hullTools = true;
                    blockOperation = Operation.PLACE;
                    var block = blockItem.getBlock();
                    if (blockItem != previousItem && (block == BlockSpaceProgram.COMBUSTION_CHAMBER.get()
                            || block == BlockSpaceProgram.NOZZLE_SEGMENT.get())) {
                        blockDirection = Direction.DOWN;
                    }
                }
                updateBlueprintButtons();
                return true;
            }
            StageCard card = stageAt(x, y);
            if (card != null && !menu.readOnly()) {
                // A sync can replace the layout between drawing a row and clicking it.
                if (shownDesign != menu.design()) return true;
                int offset = (int) y - (viewTop + card.top() - stageScroll) - card.statsHeight() - card.actions().size() * CHIP;
                if (!menu.hullUpdatePending() && x >= stageLeft + 3 && x < width - LEFT - 3 && offset >= 0
                        && offset / RecoveryRow.HEIGHT < card.recoveries().size() && offset % RecoveryRow.HEIGHT < RecoveryRow.HEIGHT - 2) {
                    var row = card.recoveries().get(offset / RecoveryRow.HEIGHT);
                    minecraft.setScreen(new RecoverySettingsScreen(this, row.section()));
                    return true;
                }
                var action = stageActionAt(card, y);
                if (action != null && !menu.hullUpdatePending()) {
                    if (overStageButton(x)) {
                        if (action.fairing() != null) {
                            menu.requestFairingToggle(action.fairing());
                            return true;
                        }
                        var interstage = interstage(action);
                        if (interstage != null) {
                            if (canToggleInterstages && interstage.canToggle()) {
                                menu.requestInterstageToggle(action.index());
                            }
                            return true;
                        }
                    }
                    dragged = action;
                    dragRevision = menu.revision();
                }
                return true;
            }
        }
        if (overViewport(x, y)) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                orbiting = true;
                return true;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && !menu.isWorldAssembly()) {
                ShipDesign design = menu.design();
                refreshHull(design);
                var frame = viewport.frame(design);
                var hit = viewport.pick(frame, design, x, y);
                if (hit != null && !hasShiftDown() && !menu.hullUpdatePending() && !menu.readOnly()
                        && (hasControlDown() || selectedStack().isEmpty())
                        && JointSettingsScreen.open(this, hit.block())) return true;
                var blueprint = selectedInsertion();
                if (blueprint != null) {
                    var aim = insertionAim(design, hit, frame, x, y);
                    if (!menu.hullUpdatePending() && checkInsertion(blueprint, aim).preview().error() == null) {
                        if (sharedDesign == null) {
                            menu.requestBlueprintInsertion(selectedSlot, aim.request());
                        } else {
                            BlueprintNetworking.send(menu, sharedId, BlueprintNetworking.Action.INSERT, aim.request());
                            sharedDesign = null;
                            stopInsertion();
                        }
                    }
                } else if (hasShiftDown()) {
                    if (hit != null) {
                        edit(Action.REMOVE, hit.node(), -1);
                    }
                } else if (usesHullTools()) {
                    var request = blockRequest(design, hit);
                    if (request != null) {
                        menu.requestHullEdit(selectedSlot, request);
                    }
                } else {
                    Part part = selectedPart();
                    int marker = stackMode && hit != null ? viewport.stackMarker(design, hit, frame) : -1;
                    var request = request(design, hit, source(part), marker);
                    // Hull previews already explain invalid placements without a round trip.
                    if (part != null && request != null
                            && (!design.hasHull() || ShipPlacement.place(design, part, request).error() == null)) {
                        PacketDistributor.sendToServer(new AssemblyNetworking.Place(menu.containerId, menu.revision(), selectedSlot, request));
                    }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (orbiting) {
            viewport.orbit(dx, dy);
            return true;
        }
        return dragged != null || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && orbiting) {
            orbiting = false;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && dragged != null) {
            StageCard card = stageAt(x, y);
            if (card != null && card.stage() != dragged.stage() && menu.revision() == dragRevision) {
                edit(dragged.action(), dragged.index(), card.stage());
            }
            dragged = null;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= stageLeft && x < width - LEFT && y >= viewTop && y < viewBottom) {
            stageScroll = Mth.clamp(stageScroll - (int) (dy * 24), 0, maxScroll());
            return true;
        }
        if (overViewport(x, y)) {
            viewport.zoom(dy);
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Nullable
    private StageCard stageAt(double x, double y) {
        if (x >= stageLeft && x < width - LEFT && y >= viewTop && y < viewBottom) {
            double offset = y - viewTop + stageScroll;
            for (StageCard card : cards) {
                if (offset >= card.top() && offset < card.top() + card.height()) {
                    return card;
                }
            }
        }
        return null;
    }

    @Nullable
    private StageAction stageActionAt(StageCard card, double y) {
        int row = (int) y - (viewTop + card.top() - stageScroll) - card.statsHeight();
        return row >= 0 && row / CHIP < card.actions().size() && row % CHIP < CHIP - 2 ? card.actions().get(row / CHIP) : null;
    }

    private int stageButtonLeft() {
        return width - LEFT - 3 - FAIRING_BUTTON_WIDTH;
    }

    private boolean overStageButton(double x) {
        return x >= stageButtonLeft() && x < width - LEFT - 3;
    }

    @Override
    public void removed() {
        if (menu.stackPlane() != null) AssemblyViewport.setView(previousView);
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.player.closeContainer();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    void edit(Action action, int index, int stage) {
        if (menu.isHullPreview()) {
            menu.editHullStages(action, index, stage);
        } else if (!menu.hullUpdatePending()) {
            PacketDistributor.sendToServer(new AssemblyNetworking.Edit(menu.containerId, menu.revision(), action, index, stage));
        }
    }

    private void assemble() {
        if (menu.isHullPreview()) {
            if (!menu.hullUpdatePending()) {
                PacketDistributor.sendToServer(AssemblyNetworking.ConfirmHull.of(menu));
            }
        } else {
            edit(Action.ASSEMBLE, -1, -1);
        }
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram." + key, args);
    }

    private static String value(double value, int digits) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, digits == 1 ? "%.1f" : "%.2f", value) : "—";
    }

    private record InsertionAim(BlueprintInsertion.Request request, boolean onHull) {}

    private record CheckedInsertion(int revision, int limit, InsertionAim aim, AssemblyViewport.Insertion ghost) {}

    private record StageAction(Action action, int index, int stage, Component label, @Nullable BlockPos fairing,
            @Nullable Axis direction, BitSet related, AssemblyViewport.Focus focus) {
        StageAction(Action action, int index, int stage, Component label, BitSet related, AssemblyViewport.Focus focus) {
            this(action, index, stage, label, null, null, related, focus);
        }
    }

    private record RecoveryRow(RecoveryPlan.Section section, Component title, Component details) {
        static final int HEIGHT = 26;

        RecoveryRow(RecoveryPlan.Section section, ShipDesign design) {
            this(section, design, design.nodes().get(section.command()).recovery());
        }

        private RecoveryRow(RecoveryPlan.Section section, ShipDesign design, RecoveryPlan plan) {
            this(section, text("recovery.row", section.command() + 1, RecoverySettingsScreen.label(plan.target())),
                    plan.enabled() ? text("recovery.readout", plan.reserveKg(), Math.round(section.deltaV(design, plan.reserveKg())))
                            : text("recovery.edit"));
        }
    }

    private record StageCard(int stage, int top, StagePerformance performance, Component descent, List<StageAction> actions,
            boolean lowLaunchTwr, List<RecoveryRow> recoveries) {
        int statsHeight() {
            return STATS + (descent == null ? 0 : 11);
        }

        int height() {
            return statsHeight() + actions.size() * CHIP + recoveries.size() * RecoveryRow.HEIGHT + 2;
        }
    }
}
