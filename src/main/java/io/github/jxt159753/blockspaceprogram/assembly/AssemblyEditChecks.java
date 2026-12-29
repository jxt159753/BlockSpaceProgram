package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.facility.FacilityLimit;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Decisions made before changing the table's design, history or blueprint. */
final class AssemblyEditChecks {
    private AssemblyEditChecks() {}

    record Rejection(String message, @Nullable Component notice, List<AssemblyDiagnostic> diagnostics) {
        Rejection(String message) {
            this(message, null, List.of());
        }
    }

    @Nullable
    static Rejection placement(ShipPlacement.Result candidate, RegistryAccess registries) {
        if (candidate.obstruction() != null) {
            return new Rejection("", candidate.obstruction().message(), List.of());
        }
        if (candidate.error() != null) {
            return new Rejection(candidate.error());
        }
        if (!candidate.design().withinAssemblyLimits()) {
            return new Rejection("part_limit");
        }
        return layout(candidate.design(), registries);
    }

    @Nullable
    static Rejection hull(AssemblyHullEditor.Result candidate, RegistryAccess registries) {
        // An editable draft can have errors that block saving a blueprint.
        return candidate.design() == null ? hullFailure(candidate) : layout(candidate.design(), registries);
    }

    static Rejection hullFailure(AssemblyHullEditor.Result candidate) {
        if (candidate.diagnostics().stream().anyMatch(value -> !value.cells().isEmpty() || !value.faces().isEmpty())) {
            return new Rejection("", null, candidate.diagnostics());
        }
        return new Rejection("", candidate.error(), List.of());
    }

    @Nullable
    static Rejection load(@Nullable ShipDesign blueprint, RegistryAccess registries) {
        // Older blueprints can have obstructions that the player can repair after loading.
        return blueprint == null || !blueprint.hasBlueprintLayout()
                ? new Rejection("load_requires_blueprint") : layout(blueprint, registries);
    }

    @Nullable
    static Rejection layout(ShipDesign design, RegistryAccess registries) {
        return design.hasHull() && design.flightLayoutBytes(registries) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES
                ? new Rejection("hull_layout_limit") : null;
    }

    @Nullable
    static Rejection save(ShipDesign design, AssemblyDraft.Editor editor,
            Supplier<FacilityLimit> parts, Supplier<FacilityLimit> hullBlocks) {
        var unpaired = design.unpairedHalf();
        if (unpaired != null) {
            return new Rejection("", null, List.of(AssemblyDiagnostic.unpairedHalf(unpaired)));
        }
        var current = editor.withCurrentShellObstructions(design);
        if (current.layoutError() != null) {
            return new Rejection("", null, current.diagnostics());
        }
        if (!design.hasBlueprintLayout()) {
            return new Rejection("save_invalid_layout");
        }
        var reason = ShipFacilityLimits.checkParts(parts.get(), design);
        if (reason == null) {
            reason = ShipFacilityLimits.checkHullBlocks(hullBlocks.get(), design);
        }
        return reason == null ? null : new Rejection("", reason, List.of());
    }
}
