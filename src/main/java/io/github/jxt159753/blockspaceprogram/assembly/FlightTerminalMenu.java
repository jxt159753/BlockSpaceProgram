package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNameNetworking.Name;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class FlightTerminalMenu extends AbstractContainerMenu {
    private static final int MAX_TARGETS = 1024; // 24 bytes per target in the menu-open payload.
    private final List<Target> targets;
    private final DataSlot selection = DataSlot.standalone();
    private final Map<UUID, String> names = new HashMap<>();
    private ShipNames.Labels labels;
    private int nameSyncDelay;
    @Nullable
    private final FlightTerminalBlockEntity terminal;
    @Nullable
    private final ServerPlayer viewer;

    public FlightTerminalMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(id, data.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_TARGETS),
                buf -> new Target(buf.readUUID(), buf.readBlockPos())), null, null);
    }

    private FlightTerminalMenu(int id, List<Target> targets, @Nullable FlightTerminalBlockEntity terminal,
            @Nullable ServerPlayer viewer) {
        super(BlockSpaceProgram.FLIGHT_TERMINAL_MENU.get(), id);
        this.targets = targets;
        this.terminal = terminal;
        this.viewer = viewer;
        targets.forEach(target -> names.put(target.shipId(), ""));
        labels = new ShipNames.Labels(names);
        addDataSlot(selection);
        updateSelection();
    }

    static void open(ServerPlayer player, FlightTerminalBlockEntity terminal, Component title) {
        var position = Vec3.atLowerCornerOf(terminal.getBlockPos());
        var wrapping = WorldWrapping.in(player.serverLevel());
        var targets = AssembledShipEntity.ownedFlights(player.serverLevel(), player.getUUID()).stream()
                .map(ship -> new Target(ship.getUUID(), BlockPos.containing(ship.dimensionCenter())))
                .sorted(Comparator.comparingDouble((Target target) ->
                        wrapping.delta(position, Vec3.atLowerCornerOf(target.position())).lengthSqr()).thenComparing(Target::shipId))
                .limit(MAX_TARGETS)
                .toList();
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new FlightTerminalMenu(id, targets, terminal, player), title),
                buf -> buf.writeCollection(targets, (out, target) -> {
                    out.writeUUID(target.shipId());
                    out.writeBlockPos(target.position());
                }));
    }

    public List<Target> targets() {
        return targets;
    }

    public ShipNames.Label label(UUID ship) {
        return labels.get(ship);
    }

    void receiveNames(List<Name> updates) {
        updates.forEach(update -> names.replace(update.id(), update.text()));
        labels = new ShipNames.Labels(names);
    }

    /** Zero means unbound, -1 means the bound ship is absent, and a positive value selects a row. */
    public int selection() {
        return selection.get();
    }

    private void updateSelection() {
        if (terminal == null) {
            return;
        }
        UUID shipId = terminal.shipId();
        if (shipId == null) {
            selection.set(0);
            return;
        }
        for (int index = 0; index < targets.size(); index++) {
            if (shipId.equals(targets.get(index).shipId())) {
                selection.set(index + 1);
                return;
            }
        }
        selection.set(-1);
    }

    @Override
    public void broadcastChanges() {
        updateSelection();
        super.broadcastChanges();
        if (viewer != null && nameSyncDelay-- <= 0) {
            nameSyncDelay = 9;
            syncNames(viewer);
        }
    }

    private void syncNames(ServerPlayer player) {
        if (!ShipNameNetworking.supportsTerminalNames(player) || !stillValid(player)) {
            return;
        }
        var updates = new ArrayList<Name>();
        for (var target : targets) {
            UUID id = target.shipId();
            String name = player.serverLevel().getEntity(id) instanceof AssembledShipEntity ship
                    && player.getUUID().equals(ship.owner()) && ship.flightControl() != null
                    ? ShipNames.customName(ship.getCustomName()) : "";
            if (!name.equals(names.put(id, name))) {
                updates.add(new Name(id, name));
            }
        }
        ShipNameNetworking.sendTerminalNames(player, containerId, updates);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (terminal == null || id < 0 || id > targets.size()) {
            return false;
        }
        if (!terminal.bind(player, id == 0 ? null : targets.get(id - 1).shipId())) {
            player.displayClientMessage(Component.translatable("terminal.blockspaceprogram.unavailable"), true);
            return false;
        }
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return terminal == null || terminal.canConfigure(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    public record Target(UUID shipId, BlockPos position) {
        public String shortId() {
            return ShipNames.shortId(shipId);
        }
    }
}
