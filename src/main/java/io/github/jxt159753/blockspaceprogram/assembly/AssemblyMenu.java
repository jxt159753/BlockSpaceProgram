package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Action;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;

public final class AssemblyMenu extends AbstractContainerMenu {
    private static final long DRAFT_WRITE_INTERVAL = TimeUnit.SECONDS.toNanos(5);
    private static final long OVERWRITE_INTERVAL = TimeUnit.SECONDS.toNanos(3);

    private final ContainerLevelAccess access;
    private final Inventory inventory;
    private final int maximumParts;
    private final double maximumMass;
    private final int maximumHullBlocks;
    @Nullable
    private final PlacedPartEntity worldPod;
    @Nullable
    private final AssembledShipEntity flightShip;
    private final boolean readOnly;
    @Nullable
    private final AssemblyHistory history;
    @Nullable
    private AssemblyNetworking.History historyHints;
    @Nullable
    private ShellMaterial tankMaterial;
    @Nullable
    private WorldAssembly.Inspection worldView;
    @Nullable
    private HullAssembly.Target hullTarget;
    @Nullable
    private HullAssembly.Snapshot hullSnapshot;
    @Nullable private PadStacking stack;
    @Nullable private Integer stackPlane;
    private double recoveredFuel;
    private Map<BlockPos, Axis> clientFairingSeams = Map.of();
    private boolean hullUpdatePending;
    private final Set<BlockPos> disabledInterstages = new HashSet<>();
    private Map<Integer, Interstage.Status> interstages = Map.of();
    private Map<Integer, BlockPos> interstageFallbacks = Map.of();
    private List<AssemblyDiagnostic> diagnostics = List.of();
    private ShipDesign design = ShipDesign.EMPTY;
    private int revision;
    private AssemblyDraft.Editor editor = AssemblyDraft.Editor.EMPTY;
    @Nullable private AssemblyHullEditor.Grid hullGrid;
    @Nullable private ShipDesign gridDesign;
    @Nullable private AssemblyDesignPatch pendingPatch;
    private int lastSentRevision = -1;
    private boolean draftDirty;
    private final BlueprintTransfer transfer = new BlueprintTransfer();
    private long nextDraftWrite;
    @Nullable private OverwritePrompt overwrite;
    private int clientOverwriteSlot = -1;
    private long clientOverwriteDeadline;
    private double seaLevelDensity;
    private double surfaceGravity;
    @Nullable
    private Component message;

    AssemblyMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        this(id, inventory, BlockSpaceProgram.ASSEMBLY_MENU.get(), access, null, null, false, 0, 0, 0);
    }

    AssemblyMenu(int id, Inventory inventory, PlacedPartEntity part, boolean readOnly) {
        this(id, inventory, BlockSpaceProgram.WORLD_ASSEMBLY_MENU.get(), ContainerLevelAccess.NULL, part, null, readOnly, 0, 0, 0);
    }

    static void openFlight(ServerPlayer player, AssembledShipEntity ship) {
        openPodMenu(player, (id, inventory, owner) -> new AssemblyMenu(id, inventory,
                BlockSpaceProgram.WORLD_ASSEMBLY_MENU.get(), ContainerLevelAccess.NULL, null, ship, true, 0, 0, 0), true);
    }

    static void openPodMenu(ServerPlayer player, MenuConstructor menu, boolean readOnly) {
        openWorldMenu(player, menu, readOnly, "pod");
    }

    static void openHull(ServerPlayer player, HullAssembly.Target target, HullAssembly.Snapshot snapshot) {
        openHull(player, target, snapshot, null);
    }

    static void openHull(ServerPlayer player, HullAssembly.Target target, HullAssembly.Snapshot snapshot,
            @Nullable PadStacking stack) {
        var opened = player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> {
            var menu = new AssemblyMenu(id, inventory, BlockSpaceProgram.HULL_PREVIEW_MENU.get(),
                    ContainerLevelAccess.NULL, null, null, false, 0, 0, 0);
            menu.stack = stack;
            menu.hullTarget = target;
            menu.hullSnapshot = snapshot;
            menu.setHullDesign(snapshot.design());
            menu.revision = 1;
            return menu;
        }, Component.translatable("assembly.blockspaceprogram.hull_preview")), buffer -> {
            writeOpenData(buffer, player, false);
            if (stack != null) {
                buffer.writeVarInt(stack.plane());
                buffer.writeDouble(stack.recoveredFuel());
            }
        });
        if (opened.isPresent() && player.containerMenu instanceof AssemblyMenu menu && menu.hullTarget == target) {
            menu.sync(player, menu.hullExhaustWarning(target, snapshot));
        }
    }

    @Nullable
    private Component hullExhaustWarning(HullAssembly.Target target, HullAssembly.Snapshot snapshot) {
        return ExhaustWarning.blockedHull(snapshot.design(), snapshot.blocks().keySet(),
                stack == null ? target.start() : BlockPos.ZERO)
                ? Component.translatable("assembly.blockspaceprogram." + ExhaustWarning.MESSAGE).withStyle(ChatFormatting.GOLD)
                : null;
    }

    private static OptionalInt openWorldMenu(ServerPlayer player, MenuConstructor menu, boolean readOnly, String title) {
        return player.openMenu(new SimpleMenuProvider(menu, Component.translatable("assembly.blockspaceprogram." + title)),
                buffer -> writeOpenData(buffer, player, readOnly));
    }

    static void writeOpenData(RegistryFriendlyByteBuf buffer, ServerPlayer player, boolean readOnly) {
        buffer.writeVarInt((int) ShipFacilityLimits.parts(player).maximum());
        buffer.writeDouble(ShipFacilityLimits.mass(player).maximum());
        buffer.writeBoolean(readOnly);
        buffer.writeVarInt((int) ShipFacilityLimits.hullBlocks(player).maximum());
    }

    public static AssemblyMenu tableClient(int id, Inventory inventory, @Nullable RegistryFriendlyByteBuf data) {
        return client(id, inventory, BlockSpaceProgram.ASSEMBLY_MENU.get(), data);
    }

    public static AssemblyMenu worldClient(int id, Inventory inventory, @Nullable RegistryFriendlyByteBuf data) {
        return client(id, inventory, BlockSpaceProgram.WORLD_ASSEMBLY_MENU.get(), data);
    }

    public static AssemblyMenu hullClient(int id, Inventory inventory, @Nullable RegistryFriendlyByteBuf data) {
        var menu = client(id, inventory, BlockSpaceProgram.HULL_PREVIEW_MENU.get(), data);
        if (data != null && data.isReadable()) {
            menu.stackPlane = data.readVarInt();
            if (data.readableBytes() >= Double.BYTES) menu.recoveredFuel = data.readDouble();
        }
        return menu;
    }

    @Nullable
    public Integer stackPlane() {
        return stackPlane;
    }

    public double recoveredFuel() {
        return recoveredFuel;
    }

    private static AssemblyMenu client(int id, Inventory inventory, MenuType<AssemblyMenu> type,
            @Nullable RegistryFriendlyByteBuf data) {
        int parts = data != null && data.isReadable() ? data.readVarInt() : 0;
        double mass = data != null && data.isReadable() ? data.readDouble() : 0;
        boolean readOnly = data != null && data.isReadable() && data.readBoolean();
        int hullBlocks = data != null && data.isReadable() ? data.readVarInt() : 0;
        return new AssemblyMenu(id, inventory, type, ContainerLevelAccess.NULL, null, null, readOnly, parts, mass, hullBlocks);
    }

    private AssemblyMenu(int id, Inventory inventory, MenuType<AssemblyMenu> type, ContainerLevelAccess access,
            @Nullable PlacedPartEntity worldPod, @Nullable AssembledShipEntity flightShip, boolean readOnly,
            int maximumParts, double maximumMass, int maximumHullBlocks) {
        super(type, id);
        this.access = access;
        this.inventory = inventory;
        this.worldPod = worldPod;
        this.flightShip = flightShip;
        this.readOnly = readOnly;
        this.maximumParts = maximumParts;
        this.maximumMass = maximumMass;
        this.maximumHullBlocks = maximumHullBlocks;
        if (isWorldAssembly()) {
            history = null;
            return;
        }
        history = inventory.player instanceof ServerPlayer ? new AssemblyHistory() : null;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            addSlot(new Slot(inventory, slot, 0, 0) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }

                @Override
                public boolean mayPickup(Player player) {
                    return false;
                }
            });
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        cancelShare();
        if (history != null && player instanceof ServerPlayer serverPlayer) {
            flushDraft(serverPlayer);
            history.clear();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (hullTarget != null) {
            return hullTarget.canUse(player);
        }
        if (flightShip != null) {
            return flightShip.isAlive() && flightShip.level() == player.level() && player.canInteractWithEntity(flightShip, 0);
        }
        if (isWorldAssembly()) {
            return worldPod == null || WorldAssembly.canUse(player, worldPod);
        }
        return player.getAbilities().mayBuild && stillValid(access, player, BlockSpaceProgram.ASSEMBLY_TABLE.get())
                && access.evaluate((level, pos) -> level.mayInteract(player, pos), true);
    }

    public boolean isWorldAssembly() {
        return isHullPreview() || getType() == BlockSpaceProgram.WORLD_ASSEMBLY_MENU.get();
    }

    public boolean isHullPreview() {
        return getType() == BlockSpaceProgram.HULL_PREVIEW_MENU.get();
    }

    public boolean readOnly() {
        return readOnly;
    }

    @Nullable
    public ShellMaterial tankMaterial() {
        return tankMaterial;
    }

    void receiveTankMaterial(ShellMaterial material) {
        tankMaterial = material;
    }

    void generateTank(ServerPlayer player, AssemblyNetworking.GenerateTank request) {
        if (!ProceduralTank.validDimensions(request.bottom(), request.top(), request.length())
                || request.color() < 0 || request.color() >= DyeColor.values().length) {
            return;
        }
        var tank = ProceduralTank.create(request.bottom(), request.top(), request.length(), DyeColor.byId(request.color()));
        var material = ShellMaterial.get(ShellMaterial.Kind.TANK);
        var stats = tank.stats(material);
        if (!stats.finite()) {
            sync(player, "tank_material_invalid", 0);
            return;
        }
        var ingredient = BlockSpaceProgram.FUEL_TANK.get().asItem();
        boolean creative = player.hasInfiniteMaterials();
        if (!creative && inventory.countItem(ingredient) < stats.cost()) {
            sync(player, "tank_material_insufficient", stats.cost());
            return;
        }
        var output = new ItemStack(BlockSpaceProgram.PART.get());
        output.set(BlockSpaceProgram.PART_DATA, tank.bake(material));
        if (!creative) {
            ContainerHelper.clearOrCountMatchingItems(inventory, stack -> stack.is(ingredient), stats.cost(), false);
            inventory.setChanged();
        }
        inventory.placeItemBackInInventory(output);
    }

    void loadDraft(ServerPlayer player) {
        var draft = player.getData(BlockSpaceProgram.ASSEMBLY_DRAFT);
        design = draft.design();
        editor = draft.editor();
        if (design.hasHull() && editor.settings().anchor() == null) {
            editor = new AssemblyDraft.Editor(AssemblyHullEditor.Settings.fromBlueprint(hullGrid()), editor.diagnostics());
        }
        if (editor.layoutError() != null) {
            var preview = MarkerShellAssembly.withUnsupportedPreviews(design, hullGrid().blocks());
            if (preview != design && AssemblyEditChecks.layout(preview, player.registryAccess()) == null) {
                design = preview;
            }
        }
        editor = editor.withCurrentShellObstructions(design);
        hullGrid().faceConnected();
        refreshTableOptions();
        if (draft.loadFailed()) {
            player.removeData(BlockSpaceProgram.ASSEMBLY_DRAFT);
            sync(player, "draft_load_failed", 0);
        } else {
            if (!design.equals(ShipDesign.EMPTY)) {
                revision++;
            }
            sync(player, "", 0);
        }
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        transfer.expire(revision);
        if (draftDirty && System.nanoTime() - nextDraftWrite >= 0 && inventory.player instanceof ServerPlayer player) {
            flushDraft(player);
        }
        if (worldPod != null && inventory.player instanceof ServerPlayer player && stillValid(player)) {
            refreshWorld(player);
        } else if (flightShip != null && inventory.player instanceof ServerPlayer player && stillValid(player)) {
            ShipDesign layout = flightShip.design();
            if (layout != null && !layout.equals(design)) {
                design = layout;
                revision++;
                sync(player, "", 0);
            }
        }
    }

    boolean accepts(ServerPlayer player, int expectedRevision) {
        if (!stillValid(player)) {
            return false;
        }
        if (worldPod != null) {
            refreshWorld(player);
        }
        return expectedRevision == revision;
    }

    private void refreshWorld(ServerPlayer player) {
        var level = player.serverLevel();
        var current = WorldAssembly.get(level).inspect(level, worldPod, readOnly);
        if (!current.equals(worldView)) {
            worldView = current;
            design = current.snapshot() == null ? ShipDesign.EMPTY : current.snapshot().design();
            revision++;
            sync(player, current.error(), 0);
        }
    }

    public ShipDesign design() {
        return design;
    }

    public Map<BlockPos, Axis> fairingSeams() {
        return hullSnapshot != null ? hullSnapshot.fairingSeams()
                : history == null ? clientFairingSeams : editor.settings().seams();
    }

    public boolean hullUpdatePending() {
        return hullUpdatePending;
    }

    public void requestFairingToggle(BlockPos fairing) {
        if (!hullUpdatePending) {
            hullUpdatePending = true;
            PacketDistributor.sendToServer(new AssemblyNetworking.ToggleFairing(fairing, AssemblyNetworking.ConfirmHull.of(this)));
        }
    }

    public List<AssemblyDiagnostic> diagnostics() {
        return diagnostics;
    }

    public boolean hasAssemblyErrors() {
        return history != null ? editor.layoutError() != null : AssemblyDiagnostic.firstError(diagnostics) != null;
    }

    @Nullable
    public Interstage.Status interstageStatus(int link) {
        return interstages.get(link);
    }

    @Nullable
    public BlockPos interstageFallback(int link) {
        return interstageFallbacks.get(link);
    }

    public void requestInterstageToggle(int link) {
        if (!hullUpdatePending) {
            hullUpdatePending = true;
            PacketDistributor.sendToServer(new AssemblyNetworking.ToggleInterstage(link, AssemblyNetworking.ConfirmHull.of(this)));
        }
    }

    public int revision() {
        return revision;
    }

    public AssemblyHullEditor.Grid hullGrid() {
        if (gridDesign != design) {
            gridDesign = design;
            hullGrid = new AssemblyHullEditor.Grid(design);
        }
        return hullGrid;
    }

    public void requestHullEdit(int slot, AssemblyHullEditor.Request request) {
        if (!hullUpdatePending) {
            hullUpdatePending = true;
            PacketDistributor.sendToServer(new AssemblyNetworking.HullEdit(containerId, revision, slot, request));
        }
    }

    public void requestBlueprintInsertion(int slot, BlueprintInsertion.Request request) {
        if (!hullUpdatePending) {
            hullUpdatePending = true;
            PacketDistributor.sendToServer(new AssemblyNetworking.BlueprintInsert(containerId, revision, slot, request));
        }
    }

    public boolean confirmingOverwrite(int slot) {
        return slot >= 0 && clientOverwriteSlot == slot && System.nanoTime() - clientOverwriteDeadline < 0;
    }

    public double seaLevelDensity() {
        return seaLevelDensity;
    }

    public double surfaceGravity() {
        return surfaceGravity;
    }

    public int maximumParts() {
        return maximumParts == 0 ? ShipDesign.MAX_PARTS : Math.min(maximumParts, ShipDesign.MAX_PARTS);
    }

    public double maximumMass() {
        return maximumMass;
    }

    public int maximumHullBlocks() {
        return maximumHullBlocks;
    }

    @Nullable
    public Component message() {
        return message;
    }

    @Nullable
    public AssemblyNetworking.History historyHints() {
        return historyHints;
    }

    void receive(AssemblyNetworking.History hints) {
        historyHints = hints;
    }

    void receive(AssemblyNetworking.State state) {
        receive(state, true);
    }

    void receive(AssemblyNetworking.TableState state) {
        if (state.baseRevision() >= 0 && state.baseRevision() != revision) {
            hullUpdatePending = false;
            return;
        }
        if (state.patch() != null) {
            design = state.patch().apply(design);
        }
        clientOverwriteSlot = state.overwriteSlot();
        clientOverwriteDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(state.overwriteMillis());
        receive(state.state(), state.baseRevision() < 0);
    }

    private void receive(AssemblyNetworking.State state, boolean fullDesign) {
        if (fullDesign && (!isHullPreview() || revision != state.revision())) {
            design = state.design();
        }
        revision = state.revision();
        clientFairingSeams = state.fairingSeams();
        interstages = state.interstages();
        interstageFallbacks = state.interstageFallbacks();
        diagnostics = state.diagnostics();
        hullUpdatePending = false;
        seaLevelDensity = state.seaLevelDensity();
        surfaceGravity = state.surfaceGravity();
        message = state.notice();
        if (message == null && !state.message().isEmpty()) {
            message = Component.translatable("assembly.blockspaceprogram." + state.message(), state.count());
        }
    }

    void place(ServerPlayer player, AssemblyNetworking.Place payload) {
        if (isWorldAssembly()) {
            return;
        }
        ItemStack stack = inventorySlot(payload.slot());
        var part = stack.is(BlockSpaceProgram.PART.get()) ? stack.get(BlockSpaceProgram.PART_DATA) : null;
        if (part == null) {
            sync(player, "select_part", 0);
            return;
        }
        var result = ShipPlacement.place(design, part, payload.request());
        var rejection = AssemblyEditChecks.placement(result, player.registryAccess());
        if (rejection != null) {
            reject(player, rejection);
            return;
        }
        boolean blocked = ExhaustWarning.blocked(result.design(), design.nodes().size());
        ShipDesign before = design;
        var beforeEditor = editor;
        design = result.design();
        editor = editor.withCurrentShellObstructions(design);
        recordEdit(player, before, beforeEditor, "place");
        if (blocked) {
            var warning = Component.translatable("assembly.blockspaceprogram." + ExhaustWarning.MESSAGE);
            if (result.skippedMirrors() > 0) {
                warning.append(" ").append(Component.translatable("assembly.blockspaceprogram.mirrors_skipped", result.skippedMirrors()));
            }
            sync(player, warning.withStyle(ChatFormatting.GOLD));
        } else {
            sync(player, result.skippedMirrors() == 0 ? "" : "mirrors_skipped", result.skippedMirrors());
        }
    }

    void editJoint(ServerPlayer player, JointNetworking.Settings settings) {
        if (isWorldAssembly() || readOnly || history == null || !accepts(player, settings.revision())) return;
        var before = design;
        design = JointControl.settings(before, settings.number(), settings.target(), settings.speed(),
                settings.group(), settings.rpm());
        if (before != design) {
            recordEdit(player, before, editor, "joint");
            sync(player, "", 0);
        }
    }

    void editHull(ServerPlayer player, int slot, AssemblyHullEditor.Request request) {
        if (history == null) {
            return;
        }
        int limit = ShipServerConfig.MAX_HULL_BLOCKS.get();
        var plan = hullGrid().plan(request, inventorySlot(slot), limit);
        if (plan.error() != null) {
            sync(player, plan.error());
        } else if (!plan.blocks().isEmpty()) {
            editHullLayout(player, editor.settings(), plan.blocks(), "hull_" + request.operation().name().toLowerCase(Locale.ROOT));
        } else {
            sync(player, "", 0);
        }
    }

    private void editHullLayout(ServerPlayer player, AssemblyHullEditor.Settings settings, Map<BlockPos, BlockState> edits,
            String action) {
        var result = AssemblyHullEditor.apply(hullGrid(), settings, edits, ShipServerConfig.MAX_HULL_BLOCKS.get());
        var rejection = AssemblyEditChecks.hull(result, player.registryAccess());
        if (rejection != null) {
            reject(player, rejection);
            return;
        }
        applyHullResult(player, result, action);
    }

    void cancelShare() {
        transfer.clear();
    }

    void share(ServerPlayer player, BlueprintNetworking.Request request) {
        if (history != null) transfer.handle(this, player, request);
    }

    void applyShared(ServerPlayer player, ShipDesign blueprint, @Nullable BlueprintInsertion.Request placement) {
        if (placement != null && !design.nodes().isEmpty()) {
            insertDesign(player, blueprint, placement);
            return;
        }
        var before = design;
        var previousEditor = editor;
        loadDesign(blueprint);
        recordEdit(player, before, previousEditor, "load");
        sync(player, "loaded", 0);
    }

    private void loadDesign(ShipDesign blueprint) {
        design = blueprint;
        editor = AssemblyDraft.Editor.fromBlueprint(hullGrid());
        hullGrid().faceConnected();
        refreshTableOptions();
    }

    void insertBlueprint(ServerPlayer player, int slot, BlueprintInsertion.Request request) {
        if (history == null) {
            return;
        }
        if (design.nodes().isEmpty()) {
            edit(player, new AssemblyNetworking.Edit(containerId, revision, Action.LOAD, slot, -1));
            return;
        }
        var blueprint = blueprintInSlot(slot);
        if (blueprint == null || !blueprint.isSaveableBlueprint()) {
            sync(player, "load_requires_blueprint", 0);
            return;
        }
        insertDesign(player, blueprint, request);
    }

    private void insertDesign(ServerPlayer player, ShipDesign blueprint, BlueprintInsertion.Request request) {
        var result = BlueprintInsertion.insert(hullGrid(), editor.settings(), new BlueprintInsertion.Source(blueprint),
                request, ShipServerConfig.MAX_HULL_BLOCKS.get(), player.registryAccess());
        if (result.design() == null) {
            reject(player, AssemblyEditChecks.hullFailure(result));
            return;
        }
        applyHullResult(player, result, "insert");
    }

    private void applyHullResult(ServerPlayer player, AssemblyHullEditor.Result result, String action) {
        var before = design;
        var beforeEditor = editor;
        design = result.design();
        editor = new AssemblyDraft.Editor(result.settings(), result.diagnostics());
        refreshTableOptions(result.interstages());
        recordEdit(player, before, beforeEditor, action);
        sync(player, "", 0);
    }

    private void reject(ServerPlayer player, AssemblyEditChecks.Rejection rejection) {
        sync(player, rejection.message(), 0, rejection.notice(),
                rejection.diagnostics().isEmpty() ? editor.diagnostics() : rejection.diagnostics());
    }

    private void refreshTableOptions() {
        refreshTableOptions(AssemblyHullEditor.interstages(hullGrid()));
    }

    private void refreshTableOptions(List<Interstage.Option> options) {
        var statuses = new HashMap<Integer, Interstage.Status>();
        var fallbacks = new HashMap<Integer, BlockPos>();
        for (var option : options) {
            if (option.shell() != null) {
                statuses.put(option.link(), AssemblyHullEditor.hasInterstage(design, option) ? Interstage.Status.ON : Interstage.Status.OFF);
                if (option.fallbackBlock() != null) {
                    fallbacks.put(option.link(), option.fallbackBlock());
                }
            } else {
                statuses.put(option.link(), option.status());
            }
        }
        interstages = Map.copyOf(statuses);
        interstageFallbacks = Map.copyOf(fallbacks);
    }

    void edit(ServerPlayer player, AssemblyNetworking.Edit payload) {
        if (readOnly || isHullPreview()) {
            return;
        }
        var snapshot = worldView == null ? null : worldView.snapshot();
        if (worldPod != null) {
            switch (payload.action()) {
                case ASSEMBLE -> {
                    var error = WorldAssembly.assemble(player, worldPod);
                    if (error == null) {
                        player.closeContainer();
                    } else {
                        sync(player, error);
                    }
                    return;
                }
                case REMOVE, SAVE, LOAD, UNDO, REDO, OVERWRITE -> {
                    return;
                }
                default -> {
                    if (snapshot == null || !snapshot.canEdit(player)) {
                        sync(player, snapshot == null ? worldView.error() : "world_permission", 0);
                        return;
                    }
                }
            }
        }
        int index = payload.index();
        int stage = payload.stage();
        ShipDesign before = design;
        var beforeEditor = editor;
        String feedback = "";
        switch (payload.action()) {
            case REMOVE -> {
                if (index >= 0 && index < design.nodes().size()) {
                    var node = design.nodes().get(index);
                    if (index != 0 && node.hull() != null) {
                        var edits = new HashMap<BlockPos, BlockState>();
                        node.hull().forEachBlock((pos, state) -> edits.put(node.hullOrigin().offset(pos), Blocks.AIR.defaultBlockState()));
                        editHullLayout(player, editor.settings(), edits, "remove");
                        return;
                    }
                    design = design.remove(index);
                    var anchor = editor.settings().anchor();
                    if (anchor != null && !hullGrid().contains(anchor)) {
                        design = ShipDesign.EMPTY;
                    }
                    editor = design.nodes().isEmpty() ? AssemblyDraft.Editor.EMPTY : editor.withCurrentShellObstructions(design);
                    refreshTableOptions();
                }
            }
            case ADD_STAGE, REMOVE_STAGE, MOVE_ENGINE, MOVE_PARACHUTE, MOVE_SEPARATOR,
                    RECOVERY_NONE, RECOVERY_HOME, RECOVERY_DOWNRANGE ->
                    design = editStages(design, payload.action(), index, stage);
            case SAVE, OVERWRITE -> {
                saveBlueprint(player, index, payload.action() == Action.OVERWRITE);
                return;
            }
            case LOAD -> {
                var blueprint = blueprintInSlot(index);
                var rejection = AssemblyEditChecks.load(blueprint, player.registryAccess());
                if (rejection != null) {
                    reject(player, rejection);
                    return;
                }
                loadDesign(blueprint);
                feedback = "loaded";
            }
            case UNDO, REDO -> {
                if (history != null) {
                    var change = payload.action() == Action.UNDO ? history.undo() : history.redo();
                    if (change != null) {
                        design = change.patch().apply(design);
                        editor = change.editor().withCurrentShellObstructions(design);
                        pendingPatch = change.patch();
                        refreshTableOptions();
                        saveDraft(player);
                    }
                    sync(player, "", 0);
                }
                return;
            }
            case ASSEMBLE -> {
                return;
            }
        }
        if (before != design) {
            if (snapshot != null) {
                var level = player.serverLevel();
                WorldAssembly.get(level).saveStages(level, snapshot, design);
                refreshWorld(player);
                return;
            }
            recordEdit(player, before, beforeEditor, payload.action().name().toLowerCase(Locale.ROOT));
        }
        sync(player, feedback, 0);
    }

    void clear(ServerPlayer player) {
        if (history == null || design.equals(ShipDesign.EMPTY)) {
            return;
        }
        ShipDesign before = design;
        var beforeEditor = editor;
        design = ShipDesign.EMPTY;
        editor = AssemblyDraft.Editor.EMPTY;
        refreshTableOptions();
        recordEdit(player, before, beforeEditor, "clear");
        sync(player, "", 0);
    }

    private void saveBlueprint(ServerPlayer player, int slot, boolean confirmed) {
        ItemStack stack = inventorySlot(slot);
        if (!stack.is(BlockSpaceProgram.SHIP_BLUEPRINT.get())) {
            sync(player, "save_requires_blank", 0);
            return;
        }
        boolean written = stack.has(BlockSpaceProgram.SHIP_DESIGN);
        if (written && !NetworkRegistry.hasChannel(player.connection, AssemblyNetworking.TableState.TYPE.id())) {
            sync(player, "save_requires_blank", 0);
            return;
        }
        if (written && !confirmed) {
            overwrite = new OverwritePrompt(slot, stack.copy(), System.nanoTime() + OVERWRITE_INTERVAL);
            sync(player, "", 0);
            return;
        }
        if (confirmed && (!written || overwrite == null || !overwrite.matches(slot, stack))) {
            overwrite = null;
            sync(player, "overwrite_expired", 0);
            return;
        }
        overwrite = null;
        var rejection = AssemblyEditChecks.save(design, editor,
                () -> ShipFacilityLimits.parts(player), () -> ShipFacilityLimits.hullBlocks(player));
        if (rejection != null) {
            reject(player, rejection);
            return;
        }
        stack.set(BlockSpaceProgram.SHIP_DESIGN, design);
        player.getInventory().setChanged();
        sync(player, written ? "overwritten" : "saved", 0);
    }

    private void recordEdit(ServerPlayer player, ShipDesign before, AssemblyDraft.Editor beforeEditor, String operation) {
        design = RecoveryPlan.fit(design);
        if (history != null) {
            pendingPatch = history.record(before, design, beforeEditor, editor, operation);
            if (pendingPatch != null) {
                saveDraft(player);
            }
        }
    }

    private void saveDraft(ServerPlayer player) {
        player.setData(BlockSpaceProgram.ASSEMBLY_DRAFT, new AssemblyDraft(design, false, editor));
        if (!draftDirty) {
            draftDirty = true;
            if (nextDraftWrite == 0) {
                nextDraftWrite = System.nanoTime() + DRAFT_WRITE_INTERVAL;
            }
        }
        overwrite = null;
        revision++;
    }

    void flushDraft(ServerPlayer player) {
        if (draftDirty) {
            player.serverLevel().getServer().playerDataStorage.save(player);
            nextDraftWrite = System.nanoTime() + DRAFT_WRITE_INTERVAL;
            draftDirty = false;
        }
    }

    private record OverwritePrompt(int slot, ItemStack stack, long deadline) {
        boolean matches(int index, ItemStack current) {
            return slot == index && System.nanoTime() - deadline < 0 && ItemStack.matches(stack, current);
        }

        int remainingMillis() {
            return (int) TimeUnit.NANOSECONDS.toMillis(Math.max(0, deadline - System.nanoTime()));
        }
    }

    public void editHullStages(Action action, int index, int stage) {
        if (isHullPreview() && !design.nodes().isEmpty() && !hullUpdatePending) {
            design = editStages(design, action, index, stage);
        }
    }

    private static ShipDesign editStages(ShipDesign design, Action action, int index, int stage) {
        boolean validStage = stage >= 0 && stage < design.stageCount();
        boolean validNode = validStage && index >= 0 && index < design.nodes().size();
        return switch (action) {
            case RECOVERY_NONE, RECOVERY_HOME, RECOVERY_DOWNRANGE -> {
                // A recovery edit carries the command node and the reserve in kilograms.
                var plan = switch (action) {
                    case RECOVERY_HOME -> new RecoveryPlan(RecoveryPlan.Target.HOME, stage);
                    case RECOVERY_DOWNRANGE -> new RecoveryPlan(RecoveryPlan.Target.DOWNRANGE, stage);
                    default -> RecoveryPlan.NONE;
                };
                yield RecoveryPlan.sections(design).stream().filter(section -> section.command() == index).findFirst()
                        .map(section -> section.apply(design, plan)).orElse(design);
            }
            case ADD_STAGE -> design.stageCount() < ShipDesign.MAX_STAGES
                    ? new ShipDesign(design.nodes(), design.links(), design.stageCount() + 1) : design;
            case REMOVE_STAGE -> design.stageCount() > 1 && design.lastStageEmpty()
                    ? new ShipDesign(design.nodes(), design.links(), design.stageCount() - 1) : design;
            case MOVE_ENGINE -> validNode && design.nodes().get(index).engineStage() >= 0
                    ? design.moveEngine(index, stage) : design;
            case MOVE_PARACHUTE -> validNode && design.nodes().get(index).parachuteStage() >= 0
                    ? design.moveParachute(index, stage) : design;
            case MOVE_SEPARATOR -> validStage && index >= 0 && index < design.links().size()
                    && design.links().get(index).separable() ? design.moveSeparator(index, stage) : design;
            default -> design;
        };
    }

    @Nullable
    private HullAssembly.Inspection unchangedHull(ServerPlayer player, Map<BlockPos, Axis> fairingSeams) {
        if (hullTarget == null) {
            return null;
        }
        var current = stack == null ? HullAssembly.inspect(hullTarget, fairingSeams) : stack.inspect(player, fairingSeams);
        var snapshot = current.snapshot();
        if (!Objects.equals(hullSnapshot, snapshot)) {
            hullSnapshot = snapshot;
            setHullDesign(hullSnapshot == null ? ShipDesign.EMPTY : hullSnapshot.design());
            revision++;
            var notice = Component.translatable("assembly.blockspaceprogram.hull_structure_changed");
            var detail = snapshot == null ? current.error() : hullExhaustWarning(hullTarget, snapshot);
            if (detail != null) {
                notice.append(" ").append(detail);
                if (snapshot == null) {
                    player.displayClientMessage(detail, true);
                }
            }
            sync(player, notice.withStyle(ChatFormatting.GOLD));
            return null;
        }
        return current;
    }

    void toggleFairing(ServerPlayer player, BlockPos id, AssemblyNetworking.ConfirmHull request) {
        if (history != null) {
            var fairing = findFairing(design, id);
            if (fairing == null) {
                sync(player, "hull_invalid_stages", 0);
                return;
            }
            var settings = editor.settings();
            var seams = new HashMap<>(settings.seams());
            var next = HullFairings.ejectionAxis(fairing.axis(), seams.get(id));
            if (next == HullFairings.seam(fairing.axis(), null)) {
                seams.remove(id);
            } else {
                seams.put(id, next);
            }
            editHullLayout(player, new AssemblyHullEditor.Settings(settings.anchor(), seams, settings.disabledInterstages()),
                    Map.of(), "hull_fairing");
            return;
        }
        var current = unchangedHull(player, fairingSeams());
        if (current == null || current.snapshot() == null) {
            return;
        }
        var snapshot = current.snapshot();
        var fairing = findFairing(snapshot.design(), id);
        var staged = request.apply(snapshot.design());
        if (fairing == null || staged == null) {
            sync(player, "hull_invalid_stages", 0);
            return;
        }
        var seams = new HashMap<>(snapshot.fairingSeams());
        Axis nextSeam = HullFairings.ejectionAxis(fairing.axis(), seams.get(id));
        if (nextSeam == HullFairings.seam(fairing.axis(), null)) {
            seams.remove(id);
        } else {
            seams.put(id, nextSeam);
        }
        var updated = stack == null ? HullAssembly.inspect(hullTarget, seams) : stack.inspect(player, seams);
        var rebuilt = updated.snapshot();
        var next = rebuilt == null ? null : findFairing(rebuilt.design(), id);
        if (next == null) {
            var error = updated.error();
            if (error != null) {
                player.displayClientMessage(error, true);
            }
            sync(player, "", 0, error);
            return;
        }
        hullSnapshot = rebuilt;
        setHullDesign(HullFairings.retainStages(staged, rebuilt.design(), fairing, next));
        revision++;
        var direction = HullFairings.ejectionMessage(HullFairings.ejectionAxis(next.axis(), nextSeam));
        player.displayClientMessage(direction, true);
        var detail = hullExhaustWarning(hullTarget, rebuilt);
        sync(player, detail == null ? direction : direction.copy().append(" ").append(detail));
    }

    private void setHullDesign(ShipDesign staged) {
        if (hullSnapshot == null || hullSnapshot.interstages().isEmpty()) {
            design = staged;
            interstages = Map.of();
            return;
        }
        var preview = Interstage.preview(staged, hullSnapshot.interstages(), disabledInterstages);
        if (preview.design().nodes().size() != staged.nodes().size()
                && preview.design().flightLayoutBytes(hullTarget.level().registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            var statuses = new HashMap<>(preview.statuses());
            statuses.replaceAll((link, status) -> status == Interstage.Status.ON ? Interstage.Status.LAYOUT_LIMIT : status);
            design = staged;
            interstages = Map.copyOf(statuses);
        } else {
            design = preview.design();
            interstages = preview.statuses();
        }
    }

    void toggleInterstage(ServerPlayer player, int link, AssemblyNetworking.ConfirmHull request) {
        if (history != null) {
            var status = interstageStatus(link);
            var option = AssemblyHullEditor.interstages(hullGrid()).stream().filter(candidate -> candidate.link() == link)
                    .findFirst().orElse(null);
            if (status == null || !status.canToggle() || option == null) {
                sync(player, "hull_invalid_stages", 0);
                return;
            }
            var settings = editor.settings();
            var disabled = new HashSet<>(settings.disabledInterstages());
            if (status == Interstage.Status.ON) {
                disabled.add(option.id());
            } else {
                disabled.remove(option.id());
            }
            editHullLayout(player, new AssemblyHullEditor.Settings(settings.anchor(), settings.seams(), disabled),
                    Map.of(), "hull_interstage");
            return;
        }
        var current = unchangedHull(player, fairingSeams());
        if (current == null || current.snapshot() == null) {
            return;
        }
        var snapshot = current.snapshot();
        var status = interstages.get(link);
        var staged = request.apply(snapshot.design());
        if (staged == null || status == null || !status.canToggle()) {
            sync(player, "hull_invalid_stages", 0);
            return;
        }
        var option = snapshot.interstages().stream().filter(candidate -> candidate.link() == link).findFirst().orElseThrow();
        if (!disabledInterstages.remove(option.id())) {
            disabledInterstages.add(option.id());
        }
        setHullDesign(staged);
        revision++;
        sync(player, hullExhaustWarning(hullTarget, snapshot));
    }

    @Nullable
    private static HullFairings.Group findFairing(ShipDesign design, BlockPos id) {
        return HullFairings.groups(design).stream().filter(group -> group.id().equals(id))
                .findFirst().orElse(null);
    }

    void confirmHull(ServerPlayer player, AssemblyNetworking.ConfirmHull request) {
        var current = unchangedHull(player, request.fairingSeams());
        if (current == null) {
            return;
        }
        var snapshot = current.snapshot();
        if (current.error() != null || snapshot == null) {
            sync(player, "", 0);
            return;
        }
        var staged = request.apply(snapshot.design());
        if (staged == null) {
            sync(player, "hull_invalid_stages", 0);
            return;
        }
        setHullDesign(staged);
        var error = stack == null ? HullAssembly.assemble(player, hullTarget, snapshot, design) : stack.assemble(player, design);
        if (error == null) {
            player.closeContainer();
        } else {
            sync(player, error);
        }
    }

    private ItemStack inventorySlot(int index) {
        return index >= 0 && index < slots.size() ? getSlot(index).getItem() : ItemStack.EMPTY;
    }

    @Nullable
    private ShipDesign blueprintInSlot(int index) {
        var stack = inventorySlot(index);
        return stack.is(BlockSpaceProgram.SHIP_BLUEPRINT.get()) ? stack.get(BlockSpaceProgram.SHIP_DESIGN) : null;
    }

    private void sync(ServerPlayer player, String feedback, int count) {
        sync(player, feedback, count, null);
    }

    private void sync(ServerPlayer player, @Nullable Component notice) {
        sync(player, "", 0, notice);
    }

    private void sync(ServerPlayer player, String feedback, int count, @Nullable Component notice) {
        sync(player, feedback, count, notice, hullSnapshot == null ? editor.diagnostics() : hullSnapshot.diagnostics());
    }

    private void sync(ServerPlayer player, String feedback, int count, @Nullable Component notice,
            List<AssemblyDiagnostic> diagnostics) {
        if (flightShip == null && ShipLandingLeg.tooHigh(design)) {
            var warning = Component.translatable("assembly.blockspaceprogram." + ShipLandingLeg.SHORT_LEG_MESSAGE)
                    .withStyle(ChatFormatting.GOLD);
            if (notice != null) {
                notice = notice.copy().append(" ").append(warning);
            } else if (!feedback.isEmpty()) {
                notice = Component.translatable("assembly.blockspaceprogram." + feedback, count).append(" ").append(warning);
            } else {
                notice = warning;
            }
        }
        double density = 0;
        double gravity = 0;
        if (design.nodes().stream().anyMatch(node -> node.parachuteStage() >= 0)) {
            var level = player.serverLevel();
            var planet = PlanetFlightProperties.in(level);
            if (planet != null && planet.hasAtmosphere()) {
                density = planet.seaLevelDensity();
                gravity = planet.surfaceGravity();
            } else if (planet == null && ModList.get().isLoaded("sable")) {
                density = SableShipFlight.referenceAirDensity(level);
                gravity = SableShipFlight.referenceGravity(level);
            }
        }
        var fallbacks = new HashMap<Integer, BlockPos>();
        if (hullSnapshot != null) {
            for (var option : hullSnapshot.interstages()) {
                var status = interstages.get(option.link());
                if (option.fallbackBlock() != null && status != null && status.canToggle()) {
                    fallbacks.put(option.link(), stack == null ? option.fallbackBlock().subtract(hullTarget.start()) : option.fallbackBlock());
                }
            }
        }
        boolean incremental = history != null && NetworkRegistry.hasChannel(player.connection, AssemblyNetworking.TableState.TYPE.id());
        boolean full = !incremental || lastSentRevision < 0;
        var state = new AssemblyNetworking.State(containerId, revision, full ? design : ShipDesign.EMPTY, feedback, count,
                notice, density, gravity, fairingSeams(), interstages, diagnostics,
                history == null ? fallbacks : interstageFallbacks);
        if (incremental) {
            int remaining = overwrite == null ? 0 : overwrite.remainingMillis();
            PacketDistributor.sendToPlayer(player, new AssemblyNetworking.TableState(lastSentRevision, full ? null : pendingPatch,
                    remaining == 0 ? -1 : overwrite.slot(), remaining, state));
        } else {
            PacketDistributor.sendToPlayer(player, state);
        }
        lastSentRevision = revision;
        pendingPatch = null;
        if (history != null) {
            AssemblyNetworking.sendHistory(player, containerId, history.nextUndo(), history.nextRedo());
        }
    }
}
