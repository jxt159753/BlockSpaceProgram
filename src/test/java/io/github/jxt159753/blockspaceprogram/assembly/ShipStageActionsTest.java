package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipStageActions.Kind;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.util.ArrayList;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture.*;
import static org.junit.Assert.*;

public class ShipStageActionsTest {
    @BeforeClass
    public static void initialize() {
        bootstrap();
    }

    @Test
    public void collectsIgnitionSeparationAndChutesInStageOrder() {
        var actions = ShipStageActions.calculate(rocket());
        assertEquals(0, actions.firstIgnitionStage());
        assertEquals(List.of(1, 2, 3), actions.stages().get(0).stream().map(ShipStageActions.Action::index).toList());
        assertEquals(List.of(Kind.SEPARATION, Kind.SEPARATION), kinds(actions, 1));
        assertEquals(List.of(Kind.SEPARATION, Kind.IGNITION), kinds(actions, 2));
        assertEquals(List.of(Kind.PARACHUTE), kinds(actions, 3));
    }

    @Test
    public void treatsBothFairingLobesAsOneAction() {
        var design = rocket();
        var profile = RevolvedProfile.fairing(2, List.of(), 1).profile();
        var shell = RevolvedShell.fairing(profile, ShellMaterial.get(ShellMaterial.Kind.FAIRING), Style.OGIVE, 1);
        var lobe = ShipDesign.Node.shell(shell, design.nodes().getFirst().pose().position());
        var nodes = new ArrayList<>(design.nodes());
        nodes.add(lobe);
        nodes.add(lobe);
        var links = new ArrayList<>(design.links());
        links.add(link(0, 4, 1));
        links.add(link(0, 5, 1));
        var actions = ShipStageActions.calculate(new ShipDesign(nodes, links, design.stageCount()));
        assertEquals(List.of(Kind.FAIRING, Kind.SEPARATION, Kind.SEPARATION), kinds(actions, 1));
        assertEquals(List.of(3, 4), actions.stages().get(1).getFirst().fairing().links());
    }

    private static List<Kind> kinds(ShipStageActions actions, int stage) {
        return actions.stages().get(stage).stream().map(ShipStageActions.Action::kind).toList();
    }
}
