package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.LandingLegStatus;
import io.github.jxt159753.blockspaceprogram.client.FlightInstrumentSnapshot.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import static io.github.jxt159753.blockspaceprogram.client.FlightInstrumentReadouts.*;

final class ShipFlightInstruments {
    private static final String TEXT = "flight.blockspaceprogram.instruments.";
    private static final int WIDTH = FlightInstrumentLayout.WIDTH;
    private static final int PAD = 5;
    private static final int RIGHT = WIDTH - PAD;
    private static final int DIAL_SIZE = 2 * ShipAttitudeHud.RADIUS;
    private static final int DIAL_X = 88;
    private static final int DIAL_Y = 58;
    private static final int BAR_TOP = 53;
    private static final int BAR_HEIGHT = 36;
    private static final int COLUMN_GAP = 4;
    private static final int COLUMN_WIDTH = (WIDTH - 2 * PAD - COLUMN_GAP) / 2;
    private static final int BACKGROUND = 0xBF142033;
    private static final int TRACK = 0xFF1B2B42;
    private static final int RCS = 0xFF69DFF7;
    private static final int DISABLED_THROTTLE = 0xFF78899E;
    private static final int ROW = 10;
    private static final int PANEL_GAP = 4;
    private static final int MANEUVER_HEIGHT = 18;
    private static final int BASE_HEIGHT = 135;
    private static final String[] ENGINE_ICON = {
            "  xxxxx", "  xxxxx", "   xxx", "   xxx", "  xxxxx", " xxxxxxx", " xxxxxxx", "   x x", "    x"
    };
    private static final String[] RCS_ICON = {
            "    x", "   xxx", "    x", " x  x  x", "xxxxxxxxx", " x  x  x", "    x", "   xxx", "    x"
    };
    private static final String[] LEG_ICON = {
            "   xxx", "   xxx", "    x", "   xxx", "   x x", "  x   x", "  x   x", " xx   xx", "xxx   xxx"
    };
    private static final String[] CHUTE_ICON = {
            "   xxx", " xxxxxxx", "xxxxxxxxx", "x   x   x", " x  x  x", "  x x x", "   xxx", "    x", "   xxx"
    };
    private static final String[] SEPARATION_ICON = {
            "    x    ", "   xxx   ", "    x    ", " xxxxxxx ", "         ", " xxxxxxx ", "    x    ", "   xxx   ", "    x    "
    };
    private static final String[] FAIRING_ICON = {
            "   x x   ", "  xx xx  ", " x x x x ", " x x x x ", "xx x x xx", "x  x x  x", "x  x x  x", "xxxx xxxx", "         "
    };
    private static final String[] SOLAR_ICON = {
            "         ", " xxxxxxx ", " x x x x ", " xxxxxxx ", " x x x x ", " xxxxxxx ", "    x    ", "   xxx   ", "         "
    };
    private static final String[] HEAT_ICON = {
            "    x", "    xx", "  x xx", "  xxxx x", " xxxxxxx", " xx xxxx", " xx x xx", "  x   x", "   xxx"
    };
    private static final String[] DAMAGE_ICON = {
            "    x", "    x", "   x x", "   xxx", "  x x x", "  x x x", " x     x", " x  x  x", "xxxxxxxxx"
    };

    private final GuiGraphics g;
    private final Font font;

    private ShipFlightInstruments(GuiGraphics graphics, Font font) {
        this.g = graphics;
        this.font = font;
    }

    static void render(GuiGraphics graphics, Font font, FlightInstrumentSnapshot data, int subtitleRows, int usableHeight,
            int chatHeight) {
        var instruments = new ShipFlightInstruments(graphics, font);
        if (data.staging() != null) {
            instruments.drawStaging(data.staging(), chatHeight);
        }
        instruments.draw(data, subtitleRows, usableHeight);
    }

    private void draw(FlightInstrumentSnapshot data, int subtitleRows, int usableHeight) {
        var status = data.status();
        var pilot = data.pilot();
        var maneuver = pilot == null ? null : pilot.maneuver();
        var components = maneuver == null ? null : maneuver.components();
        var hint = maneuver == null ? null : maneuver.hint();
        var rendezvous = data.rendezvous();
        var navigation = navigationRows(data);
        var landing = data.landing();
        // Keep the ball and the flight controls anchored to the panel's lower edge as rows appear.
        int navigationOffset = 2 * PAD + navigation.stream().mapToInt(NavigationRow::height).sum()
                + (landing == null ? 0 : ROW * landing.rows())
                - (DIAL_Y - ShipAttitudeHud.RADIUS);
        int referenceHeight = pilot != null && pilot.reference() != null ? ROW : 0;
        int maneuverHeight = maneuver == null ? 0 : MANEUVER_HEIGHT + (components == null ? 0 : ROW) + (hint == null ? 0 : ROW);
        int mainHeight = navigationOffset + BASE_HEIGHT + referenceHeight + maneuverHeight;
        int targetHeight = rendezvous == null ? 0
                : PAD * 2 + ROW * (1 + (rendezvous.target() == null ? 0 : 1) + (rendezvous.docking() == null ? 0 : 2));
        int mainTop = targetHeight == 0 ? 0 : targetHeight + PANEL_GAP;
        var layout = FlightInstrumentLayout.place(g.guiWidth(), usableHeight, subtitleRows, mainTop + mainHeight);
        if (layout.scale() == 0) {
            return;
        }

        var stack = g.pose();
        stack.pushPose();
        stack.translate(layout.x(), layout.y(), 0);
        stack.scale(layout.scale(), layout.scale(), 1);
        if (rendezvous != null) {
            drawRendezvous(rendezvous, targetHeight);
        }
        stack.translate(0, mainTop, 0);
        panel(WIDTH, mainHeight);
        drawNavigation(navigation, landing);
        stack.translate(0, navigationOffset, 0);
        long now = Util.getMillis();
        drawAlerts(status, 36, now);
        drawBars(data);
        drawStatus(status, 111, 124 + referenceHeight, now);
        if (pilot != null) {
            var target = rendezvous == null ? null : rendezvous.target();
            var angles = ShipAttitudeHud.render(g, font, DIAL_X, DIAL_Y, data.tracking(), pilot, target);
            if (angles != null) {
                centered(text("attitude_values", heading(angles.heading()), signedAngle(angles.pitch()), signedAngle(angles.roll())),
                        DIAL_X, DIAL_Y + ShipAttitudeHud.RADIUS + 4, 78, 0.74F, MAIN);
            }
            drawPilotMode(pilot, 116);
        }
        if (maneuver != null) {
            drawManeuver(maneuver, components, hint, BASE_HEIGHT + referenceHeight - 2);
        }
        g.flush();
        stack.popPose();
    }

    private void drawStaging(FlightStagingReadouts data, int chatHeight) {
        int width = FlightStagingLayout.WIDTH;
        var stages = data.stages();
        boolean hasFuel = Double.isFinite(data.totalFuel());
        boolean hasCurrentFuel = Double.isFinite(data.currentFuel());
        int header = FlightStagingLayout.HEADER_HEIGHT + (hasFuel ? FlightStagingLayout.READOUT_HEIGHT : 0);
        int[] rows = new int[stages.size()];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = FlightStagingLayout.ACTION_HEIGHT
                    + (stages.get(i).hasReadouts() ? FlightStagingLayout.READOUT_HEIGHT : 0)
                    + (i == 0 && hasCurrentFuel ? FlightStagingLayout.READOUT_HEIGHT : 0);
        }
        var layout = FlightStagingLayout.place(g.guiWidth(), g.guiHeight(), chatHeight, header, rows);
        if (layout.height() == 0) {
            return;
        }

        var stack = g.pose();
        stack.pushPose();
        stack.translate(FlightStagingLayout.X, FlightStagingLayout.Y, 0);
        panel(width, layout.height());
        left(text("staging.title"), PAD, PAD, 37, 0.89F, MAIN);
        if (hasFuel) {
            right(text("delta_v", rounded(data.totalDeltaV())), width - PAD, PAD, 56, 0.82F, MAIN);
            left(text("staging.fuel", rounded(data.totalFuel())), PAD, 14, width - 2 * PAD, 0.78F, MUTED);
        }

        int y = header;
        for (int i = 0; i < layout.shown(); i++) {
            var stage = stages.get(i);
            if (i == 0) {
                g.fill(3, y, width - 3, y + rows[i] - 1, INACTIVE);
                g.fill(3, y, 5, y + rows[i] - 1, MAIN);
            } else {
                g.fill(3, y, width - 3, y + 1, TRACK);
            }
            drawStageActions(stage, y, stage.index() == data.nextStage());
            int readoutY = y + FlightStagingLayout.ACTION_HEIGHT - 1;
            if (stage.hasReadouts()) {
                drawStageReadouts(stage, readoutY, data.gravity(), stage.index() == data.firstIgnitionStage());
                readoutY += FlightStagingLayout.READOUT_HEIGHT;
            }
            if (i == 0 && hasCurrentFuel) {
                left(text("staging.segment_fuel", rounded(data.currentFuel())), 7, readoutY, width - 14, 0.76F, MUTED);
            }
            y += rows[i];
        }
        if (layout.shown() < stages.size()) {
            left(text("staging.more", stages.size() - layout.shown()), PAD, y + 3, width - 2 * PAD, 0.78F, MUTED);
        }
        stack.popPose();
    }

    private void drawStageActions(FlightStagingReadouts.Stage stage, int y, boolean next) {
        int right = FlightStagingLayout.WIDTH - PAD;
        int iconWidth = 11;
        var count = text("staging.engine_count", stage.ignitions());
        int countWidth = (int) Math.ceil(font.width(count) * 0.74F);
        int actionsWidth = (stage.fairing() ? iconWidth : 0) + (stage.separation() ? iconWidth : 0)
                + (stage.ignitions() > 0 ? iconWidth + countWidth : 0) + (stage.parachute() ? iconWidth : 0);
        int x = right - actionsWidth;
        var label = Component.translatable("flight.blockspaceprogram.stage", stage.index() + 1);
        float labelSpace = x - 10;
        float labelWidth = Math.min(font.width(label) * 0.85F, next ? labelSpace * 0.66F : labelSpace);
        left(label, 7, y + 3, labelWidth, 0.85F, MAIN);
        if (next) {
            left(Component.keybind("key.jump"), 10 + labelWidth, y + 4, labelSpace - labelWidth, 0.68F, MUTED);
        }
        if (stage.fairing()) {
            icon(FAIRING_ICON, x, y + 2, MAIN);
            x += iconWidth;
        }
        if (stage.separation()) {
            icon(SEPARATION_ICON, x, y + 2, MAIN);
            x += iconWidth;
        }
        if (stage.ignitions() > 0) {
            icon(ENGINE_ICON, x, y + 2, MAIN);
            left(count, x + 9, y + 3, countWidth, 0.74F, MUTED);
            x += iconWidth + countWidth;
        }
        if (stage.parachute()) {
            icon(CHUTE_ICON, x, y + 2, MAIN);
        }
    }

    private void drawStageReadouts(FlightStagingReadouts.Stage stage, int y, double gravity, boolean firstIgnition) {
        var performance = stage.performance();
        double ratio = performance.thrustToWeight(gravity);
        left(text("delta_v", rounded(performance.deltaV())), 7, y, 38, 0.73F, MAIN);
        centered(scalar(burnDuration(performance.burnTime())), 56, y, 21, 0.73F, MAIN);
        right(text("staging.thrust_to_weight", thrustToWeight(ratio)), FlightStagingLayout.WIDTH - PAD, y, 31, 0.73F,
                firstIgnition && ratio < 1 ? WARNING : MAIN);
    }

    private static List<NavigationRow> navigationRows(FlightInstrumentSnapshot data) {
        var navigation = data.navigation();
        var rows = new ArrayList<NavigationRow>(6);
        rows.add(new NavigationRow(new Readout(text(navigation.orbital() ? "orbital_speed" : "surface_speed"),
                speed(data.tracking().velocity().length()), "meters_per_second", null),
                Double.isFinite(navigation.horizontalSpeed())
                        ? new Readout(text("horizontal_speed"), speed(navigation.horizontalSpeed()), "meters_per_second", null) : null));
        if (Double.isFinite(navigation.altitude()) || Double.isFinite(navigation.heightAboveGround())) {
            rows.add(new NavigationRow(distanceReadout(text("altitude"), navigation.altitude(), Double.POSITIVE_INFINITY),
                    Double.isFinite(navigation.heightAboveGround())
                            ? distanceReadout(text("height_above_ground"), navigation.heightAboveGround(), Double.POSITIVE_INFINITY) : null));
        }
        double vertical = data.tracking().verticalSpeed();
        double acceleration = navigation.acceleration();
        rows.add(new NavigationRow(new Readout(text("vertical_speed"), verticalSpeed(vertical),
                Double.isFinite(vertical) ? "meters_per_second" : null, null),
                new Readout(text("acceleration"), Double.isFinite(acceleration) ? decimal(acceleration) : "—", "g", null)));

        var orbit = navigation.orbit();
        if (orbit != null) {
            var apoapsis = Double.isFinite(orbit.apoapsis())
                    ? distanceReadout(Component.translatable("map.blockspaceprogram.marker_short.ap"), orbit.apoapsis(), orbit.times().apoapsis())
                    : null;
            var periapsis = distanceReadout(Component.translatable("map.blockspaceprogram.marker_short.pe"),
                    orbit.periapsis(), orbit.times().periapsis());
            rows.add(new NavigationRow(apoapsis, periapsis));
            if (Double.isFinite(orbit.period())) {
                rows.add(new NavigationRow(new Readout(text("inclination"), inclination(orbit.inclination()), "degrees", null),
                        new Readout(text("period"), OrbitalMapScreen.duration(orbit.period()), null, null)));
            }
        }
        if (Double.isFinite(navigation.dynamicPressure())) {
            rows.add(new NavigationRow(new Readout(text("dynamic_pressure"), decimal(navigation.dynamicPressure()), "kilopascals", null), null));
        }
        return rows;
    }

    private static Readout distanceReadout(Component label, double meters, double remaining) {
        var value = distance(meters);
        String unit = !Double.isFinite(meters) ? null : value.kilometers() ? "kilometers" : "meters";
        return new Readout(label, value.number(), unit, Double.isFinite(remaining) ? apsisCountdown(remaining) : null);
    }

    private void drawNavigation(List<NavigationRow> rows, @Nullable FlightInstrumentSnapshot.Landing landing) {
        int y = PAD;
        for (var row : rows) {
            drawReadout(row.left(), PAD, y);
            drawReadout(row.right(), PAD + COLUMN_WIDTH + COLUMN_GAP, y);
            y += row.height();
        }
        if (landing == null) return;
        var offset = landing.offset();
        if (offset != null) {
            double distance = offset.horizontalDistance();
            var direction = distance < 0.5 ? Component.empty() : text("compass." + bearing(offset.x, offset.z));
            landingLine("landing_target", text("landing_offset", rounded(distance), direction), y, false);
            y += ROW;
        }
        if (Double.isFinite(landing.seconds())) {
            String seconds = (landing.estimated() ? "≈" : "") + rounded(landing.seconds());
            landingLine("impact", text("impact_seconds", seconds), y, false);
            y += ROW;
        }
        var height = Double.isInfinite(landing.height()) ? text("insufficient_thrust") :
                Double.isNaN(landing.height()) ? scalar("—") : text("ignition_height", rounded(landing.height()));
        landingLine("landing_burn", height, y, landing.warning());
    }

    private void landingLine(String label, Component value, int y, boolean warning) {
        left(text(label), PAD, y + 1, COLUMN_WIDTH, 0.74F, warning ? WARNING : MUTED);
        right(value, RIGHT, y, COLUMN_WIDTH, 0.9F, warning ? WARNING : MAIN);
    }

    private void drawReadout(@Nullable Readout readout, int x, int y) {
        if (readout == null) {
            return;
        }
        float labelWidth = Math.min(32, font.width(readout.label()) * 0.7F);
        left(readout.label(), x, y + 1, labelWidth, 0.7F, MUTED);
        float valueRight = x + COLUMN_WIDTH;
        if (readout.unit() != null) {
            var unit = text(readout.unit());
            float unitWidth = font.width(unit) * 0.65F;
            valueRight -= unitWidth + 1;
            left(unit, valueRight + 1, y + 2, unitWidth, 0.65F, MUTED);
        }
        right(scalar(readout.number()), valueRight, y, valueRight - x - labelWidth - 2, 0.9F, MAIN);
        if (readout.countdown() != null) {
            right(scalar(readout.countdown()), x + COLUMN_WIDTH, y + ROW, COLUMN_WIDTH, 0.78F, MUTED);
        }
    }

    private void drawAlerts(Status status, int y, long now) {
        boolean hot = status.heat() > 0;
        if (hot) {
            int color = heatColor(status.heat(), now);
            icon(HEAT_ICON, PAD, y, color);
            right(text("percent", Math.round(status.heat() * 100)), 31, y + 1, 17, 0.82F, color);
        }
        if (status.damaged() > 0) {
            int x = hot ? 34 : PAD;
            icon(DAMAGE_ICON, x, y, WARNING);
            right(scalar(Integer.toString(status.damaged())), x + 17, y + 1, 8, 0.82F, WARNING);
        }
    }

    private void drawBars(FlightInstrumentSnapshot data) {
        var values = data.resources();
        boolean engines = data.status().engines();
        bar("throttle", 10, values.throttle(), engines ? MAIN : DISABLED_THROTTLE, !engines);
        bar("fuel", 25, values.fuel(), resourceColor(values.fuel(), AMBER), false);
        bar("electric", 40, values.electric(), resourceColor(values.electric(), ELECTRIC), false);
        double watts = values.netPower();
        right(text("net_power", signedWatts(watts)), 47, BAR_TOP + BAR_HEIGHT + 12, 42, 0.75F,
                watts < -1 ? WARNING : watts > 0 ? ELECTRIC : MUTED);
    }

    private void bar(String label, int x, double value, int color, boolean off) {
        centered(text(label), x, BAR_TOP - 7, 14, 0.68F, MUTED);
        int bottom = BAR_TOP + BAR_HEIGHT;
        g.fill(x - 3, BAR_TOP, x + 3, bottom, TRACK);
        if (Double.isFinite(value)) {
            int fill = (int) Math.round(BAR_HEIGHT * Math.clamp(value, 0, 1));
            if (fill > 0) {
                g.fill(x - 3, bottom - fill, x + 3, bottom, color);
            }
        }
        Component percentage = off ? text("off") : Double.isFinite(value) ? text("percent", Math.round(value * 100)) : scalar("—");
        right(percentage, x + 7, bottom + 3, 13, 0.73F, off ? WARNING : color);
    }

    private void drawPilotMode(FlightInstrumentSnapshot.Pilot pilot, int y) {
        var mode = pilot.mode();
        int color = FlightAttitudeMarkers.color(mode);
        var stack = g.pose();
        stack.pushPose();
        stack.translate(53, y + 4, 0);
        stack.scale(0.65F, 0.65F, 1);
        FlightAttitudeMarkers.draw(g.bufferSource().getBuffer(RenderType.gui()), stack.last().pose(), mode, 0, 0, color);
        g.flush();
        stack.popPose();
        left(Component.translatable("flight.blockspaceprogram.attitude." + mode.id()), 61, y, 70, 0.83F, MAIN);
        if (pilot.reference() != null) {
            left(text("control_reference", pilot.reference()), 61, y + ROW, 70, 0.81F, MUTED);
        }
    }

    private void drawManeuver(ClientManeuver.HudReading maneuver, @Nullable Component components, @Nullable Component hint, int y) {
        var guidance = maneuver.guidance();
        var phase = maneuver.phase();
        int color = switch (phase) {
            case BURNING, COMPLETE -> GREEN;
            case TAPERING, ENGINES_OFF, NO_THRUST, NEEDS_RCS -> ORANGE;
            case INTERRUPTED, MISSED, CANCELLED -> WARNING;
            case WAITING, ALIGNING, MANUAL_RCS -> AMBER;
            default -> FlightAttitudeMarkers.MANEUVER;
        };
        left(text("maneuver." + phase.id()), PAD, y + 1, 41, 0.78F, color);
        int barLeft = DIAL_X - ShipAttitudeHud.RADIUS;
        g.fill(barLeft, y + 2, barLeft + DIAL_SIZE, y + 6, TRACK);
        double fraction = phase == Phase.COMPLETE ? 1 : guidance == null ? 0 : guidance.fraction();
        int fill = (int) Math.round(DIAL_SIZE * fraction);
        if (fill > 0) {
            g.fill(barLeft, y + 2, barLeft + fill, y + 6, phase == Phase.COMPLETE ? GREEN : FlightAttitudeMarkers.MANEUVER);
        }
        double deltaV = maneuver.remaining();
        var remaining = Double.isFinite(deltaV) ? text("delta_v", String.format(Locale.ROOT, "%.2f", deltaV)) : scalar("—");
        right(remaining, 53, y + ROW, 48, 0.78F, MAIN);
        if (guidance != null) {
            right(scalar(guidance.countdown()), 106, y + ROW, 42, 0.78F, MAIN);
        }
        if (maneuver.automatic()) {
            left(text("automatic"), 55, y + ROW, 17, 0.65F, MUTED);
        }
        if (Double.isFinite(maneuver.angle())) {
            right(scalar(decimal(maneuver.angle()) + "°"), RIGHT, y + ROW, 24, 0.78F, MUTED);
        }
        if (components != null) {
            left(components, PAD, y + 2 * ROW, RIGHT - PAD, 0.78F, MAIN);
        }
        if (hint != null) {
            left(hint, PAD, y + (components == null ? 2 : 3) * ROW, RIGHT - PAD, 0.78F, ORANGE);
        }
    }

    private void drawStatus(Status status, int y, int textY, long now) {
        left(text("throttle_mode." + status.throttleMode().id()), PAD, textY, 44, 0.78F, MUTED);
        icon(ENGINE_ICON, PAD, y, status.engines() ? MAIN : WARNING);
        int engineCountWidth = 0;
        if (status.engineCount() != null) {
            var count = scalar(status.engineCount());
            engineCountWidth = Math.min(42, (int) Math.ceil(font.width(count) * 0.8)) + 2;
            left(count, 15, y + 1, engineCountWidth - 2, 0.8F, status.engines() ? MAIN : WARNING);
        }
        icon(RCS_ICON, 16 + engineCountWidth, y, status.rcs() ? RCS : INACTIVE);
        if (status.legs() != null) {
            boolean green = status.legs() == LandingLegStatus.DEPLOYED
                    || status.legs() == LandingLegStatus.MOVING && pulse(now);
            icon(LEG_ICON, 27 + engineCountWidth, y, green ? GREEN : INACTIVE);
        }
        if (status.parachutes() != null) {
            int color = switch (status.parachutes().fastest()) {
                case STOWED -> INACTIVE;
                case ARMED -> AMBER;
                case SEMI_OPEN -> ORANGE;
                case FULL_OPEN -> GREEN;
            };
            icon(CHUTE_ICON, 38 + engineCountWidth, y, color);
            if (status.parachutes().mixed()) {
                g.fill(45 + engineCountWidth, y + 7, 47 + engineCountWidth, y + 9, MAIN);
            }
        }
        if (status.solarPanels() != null) {
            int color = switch (status.solarPanels()) {
                case RETRACTED -> 0x66E6F0FF;
                case MOVING -> AMBER;
                case DEPLOYED -> GREEN;
            };
            icon(SOLAR_ICON, 49, y, color);
            if (status.brokenSolarPanels()) {
                g.fill(56, y + 7, 58, y + 9, WARNING);
            }
        }
        var stage = status.stage() < 0 ? text("stage_waiting")
                : Component.translatable("flight.blockspaceprogram.stage", status.stage() + 1);
        right(stage, RIGHT, textY, 38, 0.8F, status.stage() < 0 ? MUTED : MAIN);
    }

    private void drawRendezvous(ClientRendezvous.HudReading data, int height) {
        panel(WIDTH, height);
        int y = PAD;
        var target = data.target();
        if (target != null) {
            left(target.label(), PAD, y, data.capturing() ? 69 : 126, 0.87F, MAIN);
        }
        if (data.capturing()) {
            right(text("soft_capture"), RIGHT, y, 56, 0.78F, ChatFormatting.GREEN.getColor());
        }
        if (target == null) {
            return;
        }
        y += ROW;
        metric("distance", target.separation().length(), "meters", 0, y, MAIN);
        metric("relative", target.speed(), "meters_per_second", 1, y, MAIN);
        metric("closing", target.closingSpeed(), "meters_per_second", 2, y, MAIN);
        var docking = data.docking();
        if (docking != null) {
            var geometry = docking.geometry();
            y += ROW;
            metric("lateral_u", geometry.lateralU(), "meters", 0, y, dockingColor(docking.near(geometry.lateralU())));
            metric("lateral_v", geometry.lateralV(), "meters", 1, y, dockingColor(docking.near(geometry.lateralV())));
            metric("axial", geometry.axial(), "meters", 2, y, dockingColor(docking.near(geometry.axial())));
            y += ROW;
            metric("port_closing", geometry.closing(), "meters_per_second", 0, y, dockingColor(docking.slow()));
            metric("port_angle", geometry.angleDegrees(), "degrees", 2, y, dockingColor(docking.aligned()));
        }
    }

    private static int dockingColor(boolean withinLimit) {
        return (withinLimit ? ChatFormatting.GREEN : ChatFormatting.WHITE).getColor();
    }

    private void metric(String name, double value, String unit, int column, int y, int color) {
        int x = PAD + column * 43;
        var label = text(name);
        float labelScale = 0.65F;
        left(label, x, y + 1, 14, labelScale, MUTED);
        var units = text(unit);
        float unitWidth = font.width(units) * labelScale;
        float unitX = x + 40 - unitWidth;
        left(units, unitX, y + 1, 12, labelScale, MUTED);
        right(scalar(ClientRendezvous.number(value)), unitX - 1, y, unitX - x - 1 - Math.min(14, font.width(label) * labelScale),
                0.78F, color);
    }

    private void icon(String[] pixels, int x, int y, int color) {
        for (int row = 0; row < pixels.length; row++) {
            String line = pixels[row];
            for (int column = 0; column < line.length(); column++) {
                if (line.charAt(column) == 'x') {
                    g.fill(x + column, y + row, x + column + 1, y + row + 1, color);
                }
            }
        }
    }

    private void panel(int width, int height) {
        var vertices = g.bufferSource().getBuffer(RenderType.gui());
        var matrix = g.pose().last().pose();
        int steps = 5;
        int segments = 4 * steps;
        for (int i = 0; i < segments; i++) {
            int next = (i + 1) % segments;
            var outerA = corner(i, steps, width, height, 3);
            var outerB = corner(next, steps, width, height, 3);
            var innerA = corner(i, steps, width, height, 2);
            var innerB = corner(next, steps, width, height, 2);
            vertex(vertices, matrix, outerB, INACTIVE);
            vertex(vertices, matrix, outerA, INACTIVE);
            vertex(vertices, matrix, innerA, INACTIVE);
            vertex(vertices, matrix, innerB, INACTIVE);
            var center = new Point(width / 2F, height / 2F);
            vertex(vertices, matrix, innerB, BACKGROUND);
            vertex(vertices, matrix, innerA, BACKGROUND);
            vertex(vertices, matrix, center, BACKGROUND);
            vertex(vertices, matrix, center, BACKGROUND);
        }
        g.flush();
    }

    private static Point corner(int vertex, int steps, int width, int height, int radius) {
        int corner = vertex / steps;
        double angle = Math.PI + (corner + (vertex % steps) / (double) (steps - 1)) * Math.PI / 2;
        int x = corner == 0 || corner == 3 ? 3 : width - 3;
        int y = corner <= 1 ? 3 : height - 3;
        return new Point((float) (x + radius * Math.cos(angle)), (float) (y + radius * Math.sin(angle)));
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Point point, int color) {
        vertices.addVertex(matrix, point.x(), point.y(), 0).setColor(color);
    }

    private void left(Component value, float x, int y, float width, float scale, int color) {
        print(value, x, y, width, scale, color, 0);
    }

    private void right(Component value, float x, int y, float width, float scale, int color) {
        print(value, x, y, width, scale, color, 1);
    }

    private void centered(Component value, float x, int y, float width, float scale, int color) {
        print(value, x, y, width, scale, color, 0.5F);
    }

    private void print(Component value, float x, int y, float width, float scale, int color, float anchor) {
        int pixels = font.width(value);
        if (pixels == 0 || width <= 0) {
            return;
        }
        float factor = Math.min(scale, width / pixels);
        var stack = g.pose();
        stack.pushPose();
        stack.translate(x - pixels * factor * anchor, y, 0);
        stack.scale(factor, factor, 1);
        g.drawString(font, value, 0, 0, color, false);
        stack.popPose();
    }

    private static Component scalar(String value) {
        return Component.literal(value);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(TEXT + key, args);
    }

    private record Point(float x, float y) {}

    private record Readout(Component label, String number, @Nullable String unit, @Nullable String countdown) {}

    private record NavigationRow(@Nullable Readout left, @Nullable Readout right) {
        int height() {
            return (left != null && left.countdown() != null || right != null && right.countdown() != null) ? 2 * ROW : ROW;
        }
    }
}
