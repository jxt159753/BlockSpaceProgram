package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.LandingLegStatus;
import io.github.jxt159753.blockspaceprogram.client.FlightInstrumentSnapshot.Status;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import static io.github.jxt159753.blockspaceprogram.client.FlightInstrumentLayout.*;
import static io.github.jxt159753.blockspaceprogram.client.FlightInstrumentReadouts.*;

final class ShipFlightInstruments {
    private static final String TEXT = "flight.blockspaceprogram.instruments.";
    private static final int RIGHT = SYSTEMS_WIDTH - PAD;
    private static final int GUIDE_RIGHT = GUIDANCE_WIDTH - PAD;
    private static final int BACKGROUND = 0xB0101A21;
    private static final int RIM = 0xD6506067;
    private static final int SEAM = 0xCE35454D;
    private static final int TRACK = 0xEA0B1216;
    private static final int DISPLAY = 0xFFE1F7E9;
    private static final int RCS = 0xFF86D7F3;
    private static final int DISABLED_THROTTLE = 0xFF798A8E;
    private static final String[] ENGINE_ICON = {
            "  xxxxx", "   x x", "   xxx", "  x   x", "  x   x", " x     x", " xxxxxxx", "  x x x", "    x"
    };
    private static final String[] RCS_ICON = {
            "    x", "   xxx", "    x", " x  x  x", "xxxxxxxxx", " x  x  x", "    x", "   xxx", "    x"
    };
    private static final String[] LEG_ICON = {
            "   xxx", "   xxx", "    x", "   xxx", "   x x", "  x   x", "  x   x", " xx   xx", "xxx   xxx"
    };
    private static final String[] CHUTE_ICON = {
            "   xxx", " xx x xx", "x  x x  x", "xxxxxxxxx", " x  x  x", "  x x x", "   xxx", "    x", "   xxx"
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
    private final FlightHudDetail detail;

    private ShipFlightInstruments(GuiGraphics graphics, Font font, FlightHudDetail detail) {
        this.g = graphics;
        this.font = font;
        this.detail = detail;
    }

    static void render(GuiGraphics graphics, Font font, FlightInstrumentSnapshot data, FlightInstrumentLayout layout,
            int chatHeight, FlightHudDetail detail, FlightHudDetail.TapeRows rows) {
        var instruments = new ShipFlightInstruments(graphics, font, detail);
        if (detail == FlightHudDetail.MINIMAL) {
            instruments.drawWarnings(data, layout);
        } else {
            instruments.drawLeft(data, layout, chatHeight);
            instruments.drawSystems(data, layout);
        }
        instruments.drawTapes(data, layout, rows);
        if (detail.showsDial(data.pilot() != null) && layout.dial().scale() > 0) {
            instruments.drawDial(data, data.pilot(), layout.dial());
        }
        graphics.flush();
    }

    private void begin(Placement placement) {
        var stack = g.pose();
        stack.pushPose();
        stack.translate(placement.x(), placement.y(), 0);
        stack.scale(placement.scale(), placement.scale(), 1);
    }

    private void drawLeft(FlightInstrumentSnapshot data, FlightInstrumentLayout layout, int chatHeight) {
        var maneuver = data.pilot() == null ? null : data.pilot().maneuver();
        var components = maneuver == null ? null : maneuver.components();
        var hint = maneuver == null ? null : maneuver.hint();
        var rendezvous = data.rendezvous();
        int maneuverHeight = maneuver == null ? 0 : 24 + (components == null ? 0 : ROW) + (hint == null ? 0 : ROW);
        int targetHeight = rendezvous == null ? 0
                : PAD * 2 + ROW * (1 + (rendezvous.target() == null ? 0 : 1) + (rendezvous.docking() == null ? 0 : 2));
        int total = targetHeight + maneuverHeight + (targetHeight > 0 && maneuverHeight > 0 ? GAP : 0);
        int top = FlightStagingLayout.Y;
        if (detail == FlightHudDetail.FULL && data.staging() != null) {
            top += drawStaging(data.staging(), data.resources().totalFuel(), chatHeight,
                    layout.stagingBottom(total), layout.speed().scale()) + GAP;
        }
        if (total == 0) {
            return;
        }
        var placement = layout.guidance(top, total);
        if (placement.scale() == 0) {
            return;
        }
        begin(placement);
        if (rendezvous != null) {
            drawRendezvous(rendezvous, targetHeight);
            g.pose().translate(0, targetHeight + GAP, 0);
        }
        if (maneuver != null) {
            panel(GUIDANCE_WIDTH, maneuverHeight);
            drawManeuver(maneuver, components, hint);
        }
        g.pose().popPose();
    }

    private void drawDial(FlightInstrumentSnapshot data, FlightInstrumentSnapshot.Pilot pilot, Placement dial) {
        begin(dial);
        var target = data.rendezvous() == null ? null : data.rendezvous().target();
        // Scale just the sphere so the angle strip stays as legible as the other readouts.
        g.pose().pushPose();
        g.pose().scale(FACE_SCALE, FACE_SCALE, 1);
        var angles = ShipAttitudeHud.render(g, font, 0, 48, data.tracking(), pilot, target);
        g.pose().popPose();
        if (angles != null) {
            g.pose().translate(0, ANGLE_TOP, 0);
            for (int y = 2; y <= 14; y++) {
                int width = DIAL_HALF_WIDTH - (y - 2) / 2;
                fill(-width, y, width, y + 1, y == 2 ? RIM : y == 14 ? TRACK : BACKGROUND);
            }
            fill(-25, 0, 25, 16, RIM);
            fill(-27, 2, 27, 15, RIM);
            fill(-24, 1, 24, 17, TRACK);
            fill(-26, 3, 26, 15, TRACK);
            left(text("pitch"), -66, 6, 14, 0.75F, MUTED);
            right(scalar(signedAngle(angles.pitch())), -30, 5, 21, 0.875F, MAIN);
            left(text("heading"), -21, 6, 14, 0.75F, MUTED);
            right(scalar(heading(angles.heading())), 22, 4, 27, 1.125F, AMBER);
            left(text("roll"), 30, 6, 14, 0.75F, MUTED);
            right(scalar(signedAngle(angles.roll())), 67, 5, 22, 0.875F, MAIN);
        }
        g.pose().popPose();
    }

    private int drawStaging(FlightStagingReadouts data, double totalFuel, int chatHeight, int limit, float scale) {
        int width = FlightStagingLayout.WIDTH;
        var stages = data.stages();
        boolean hasFuel = Double.isFinite(data.totalDeltaV());
        boolean hasCurrentFuel = Double.isFinite(data.currentFuel());
        int header = FlightStagingLayout.HEADER_HEIGHT + (hasFuel ? FlightStagingLayout.READOUT_HEIGHT : 0);
        int[] rows = new int[stages.size()];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = FlightStagingLayout.ACTION_HEIGHT
                    + (stages.get(i).hasReadouts() ? FlightStagingLayout.READOUT_HEIGHT : 0)
                    + (i == 0 && hasCurrentFuel ? FlightStagingLayout.READOUT_HEIGHT * (1 + data.reserves().size()) : 0);
        }
        if (scale <= 0) {
            return 0;
        }
        int bottom = FlightStagingLayout.Y + (int) ((limit - FlightStagingLayout.Y) / scale);
        var layout = FlightStagingLayout.place(g.guiWidth(), Math.min(bottom, g.guiHeight() - 40 - chatHeight), header, rows);
        if (layout.height() == 0) {
            return 0;
        }

        var stack = g.pose();
        stack.pushPose();
        stack.translate(FlightStagingLayout.X, FlightStagingLayout.Y, 0);
        scale *= layout.scale();
        stack.scale(scale, scale, 1);
        panel(width, layout.height());
        fill(2, 2, width - 2, header, 0x6A081014);
        left(text("staging.title"), PAD, 4, 35, 0.875F, MAIN);
        if (hasFuel) {
            right(text("delta_v", rounded(data.totalDeltaV())), width - PAD, 4, 57, 1, DISPLAY);
            right(text("staging.fuel", rounded(totalFuel)), width - PAD, 14, width - 2 * PAD, 0.75F, MUTED);
        }

        int y = header;
        for (int i = 0; i < layout.shown(); i++) {
            var stage = stages.get(i);
            if (i == 0) {
                fill(2, y, width - 2, y + rows[i], 0x7937403F);
            }
            // Connect the action markers in firing order. The bright marker stays at the top.
            int center = y + 6;
            if (i + 1 < layout.shown()) {
                fill(6, center, 7, center + rows[i], RIM);
            }
            fill(4, center - 2, 9, center + 3, i == 0 ? AMBER : MUTED);
            if (i > 0) {
                fill(5, center - 1, 8, center + 2, TRACK);
            }
            drawStageActions(stage, y, i == 0, stage.index() == data.nextStage());
            int readoutY = y + FlightStagingLayout.ACTION_HEIGHT - 1;
            if (stage.hasReadouts()) {
                drawStageReadouts(stage, readoutY, data.gravity(), stage.index() == data.firstIgnitionStage());
                readoutY += FlightStagingLayout.READOUT_HEIGHT;
            }
            if (i == 0 && hasCurrentFuel) {
                left(text("staging.segment_fuel", rounded(data.currentFuel())), 12, readoutY, width - 17, 0.75F, MUTED);
                for (var reserve : data.reserves()) {
                    readoutY += FlightStagingLayout.READOUT_HEIGHT;
                    left(text("staging.reserve", reserve.segment()), 12, readoutY, 30, 0.75F, MUTED);
                    int x = 44, span = width - 5 - x;
                    int mark = x + (int) Math.round((span - 1) * reserve.threshold());
                    fill(x, readoutY + 1, x + span, readoutY + 6, TRACK);
                    fill(x, readoutY + 1, x + (int) Math.round(span * reserve.fuel()), readoutY + 6,
                            reserve.fuel() <= reserve.threshold() ? WARNING : AMBER);
                    fill(mark, readoutY, mark + 1, readoutY + 7, MAIN);
                }
            }
            y += rows[i];
        }
        if (layout.shown() < stages.size()) {
            left(text("staging.more", stages.size() - layout.shown()), PAD, y + 3, width - 2 * PAD, 0.78F, MUTED);
        }
        stack.popPose();
        return Math.round(layout.height() * scale);
    }

    private void drawStageActions(FlightStagingReadouts.Stage stage, int y, boolean current, boolean next) {
        int right = FlightStagingLayout.WIDTH - PAD;
        int iconWidth = 11;
        var count = text("staging.engine_count", stage.ignitions());
        int countWidth = Math.min(18, (int) Math.ceil(font.width(count) * 0.75F));
        int actionsWidth = (stage.fairing() ? iconWidth : 0) + (stage.separation() ? iconWidth : 0)
                + (stage.ignitions() > 0 ? iconWidth + countWidth : 0) + (stage.parachute() ? iconWidth : 0);
        int x = right - actionsWidth;
        var label = Component.translatable("flight.blockspaceprogram.stage", stage.index() + 1);
        int labelSpace = x - 14;
        int labelWidth = Math.min((int) Math.ceil(font.width(label) * 0.875F), next ? labelSpace / 2 : labelSpace);
        left(label, 12, y + 3, labelWidth, 0.875F, current ? AMBER : MAIN);
        if (next) {
            var binding = Component.keybind("key.jump");
            int keyX = 15 + labelWidth;
            int keyWidth = Math.min(x - keyX - 1, (int) Math.ceil(font.width(binding) * 0.67F) + 4);
            fill(keyX, y + 2, keyX + keyWidth, y + 11, TRACK);
            fill(keyX, y + 10, keyX + keyWidth, y + 11, RIM);
            left(binding, keyX + 2, y + 3, keyWidth - 4, 0.67F, MAIN);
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
        left(text("delta_v", rounded(performance.deltaV())), 12, y, 36, 0.75F, MAIN);
        centered(scalar(burnDuration(performance.burnTime())), 58, y, 17, 0.75F, MUTED);
        right(text("staging.thrust_to_weight", thrustToWeight(ratio)), FlightStagingLayout.WIDTH - PAD, y, 30, 0.75F,
                firstIgnition && ratio < 1 ? WARNING : MUTED);
    }

    private void drawTapes(FlightInstrumentSnapshot data, FlightInstrumentLayout layout, FlightHudDetail.TapeRows rows) {
        if (layout.speed().scale() == 0) {
            return;
        }
        var navigation = data.navigation();
        var tracking = data.tracking();
        double velocity = tracking.velocity().length();
        begin(layout.speed());
        tape(velocity, false, rows.speedHeight());
        left(text(navigation.orbital() ? "orbital_speed" : "surface_speed"), 15, 4, 42, 0.875F, MUTED);
        if (detail == FlightHudDetail.FULL && Double.isFinite(navigation.acceleration())) {
            right(scalar(decimal(navigation.acceleration()) + " g"), 94, 4, 35, 0.875F, MAIN);
        }
        primary(speed(velocity), "meters_per_second", false);
        if (rows.horizontal()) {
            secondary(15, "horizontal_speed", speed(navigation.horizontalSpeed()), "meters_per_second", 33);
        }
        if (rows.vertical()) {
            secondary(15, "vertical_speed", verticalSpeed(tracking.verticalSpeed()),
                    Double.isFinite(tracking.verticalSpeed()) ? "meters_per_second" : null, rows.horizontal() ? 45 : 33);
        }
        g.pose().popPose();

        begin(layout.altitude());
        double altitude = navigation.altitude();
        var distance = distance(altitude);
        tape(altitude, true, rows.altitudeHeight());
        right(text("altitude"), 85, 4, 60, 0.875F, MUTED);
        primary(distance.number(), distanceUnit(altitude, distance), true);
        if (rows.ground()) {
            var ground = distance(navigation.heightAboveGround());
            secondary(5, "height_above_ground", ground.number(), ground.kilometers() ? "kilometers" : "meters", 33);
        }
        if (rows.pressure()) {
            secondary(5, "dynamic_pressure", decimal(navigation.dynamicPressure()), "kilopascals", rows.ground() ? 45 : 33);
        }
        g.pose().popPose();
    }

    private static @Nullable String distanceUnit(double meters, Distance value) {
        return !Double.isFinite(meters) ? null : value.kilometers() ? "kilometers" : "meters";
    }

    // A moving scale at the outer edge passes a fixed index beside the large numeric readout.
    private void tape(double reading, boolean altitude, int height) {
        tapeRect(altitude, 0, 0, TAPE_WIDTH - 6, 30, BACKGROUND);
        for (int i = 0; i < 6; i++) {
            tapeRect(altitude, TAPE_WIDTH - 6 + i, i, TAPE_WIDTH - 5 + i, 30, BACKGROUND);
        }
        tapeRect(altitude, 0, 30, TAPE_WIDTH, height, 0x9E0C151D);
        tapeRect(altitude, 0, 0, 10, height, TRACK);
        tapeRect(altitude, 10, 0, 11, height, SEAM);
        double step = altitude ? 10.0 : 1.0;
        if (Double.isFinite(reading)) {
            double ticks = reading / step;
            long tick = (long) Math.floor(ticks);
            int offset = (int) Math.round((ticks - tick) * 4);
            for (int i = -9; i <= 5; i++) {
                int y = 20 + offset - i * 4;
                if (y < 1 || y >= height - 1 || !altitude && tick + i < 0) {
                    continue;
                }
                boolean major = (tick + i) % 5 == 0;
                tapeRect(altitude, major ? 1 : 5, y, 9, y + 1, major ? MAIN : RIM);
            }
        }
        for (int i = 0; i < 5; i++) {
            tapeRect(altitude, 6 + i, 20 - i, 7 + i, 21 + i, AMBER);
        }
    }

    private void tapeRect(boolean mirror, int x1, int y1, int x2, int y2, int color) {
        fill(mirror ? TAPE_WIDTH - x2 : x1, y1, mirror ? TAPE_WIDTH - x1 : x2, y2, color);
    }

    private void primary(String number, @Nullable String unit, boolean alignRight) {
        var units = unit == null ? Component.empty() : text(unit);
        int unitWidth = (int) Math.ceil(font.width(units) * 0.875F);
        var digits = scalar(number);
        int pixels = font.width(digits);
        float scale = Math.min(1.875F, (77F - unitWidth) / Math.max(1, pixels));
        float width = pixels * scale;
        float x = alignRight ? 85 - unitWidth - 2 - width : 15;
        left(digits, x, 27 - Math.round(7 * scale), width, scale, DISPLAY);
        left(units, x + width + 2, 21, unitWidth, 0.875F, MUTED);
    }

    private void secondary(int x, String label, String number, @Nullable String unit, int y) {
        var name = text(label);
        float labelWidth = Math.min(30, font.width(name) * 0.75F);
        left(name, x, y + 1, labelWidth, 0.75F, MUTED);
        float end = x + 80;
        if (unit != null) {
            var units = text(unit);
            float unitWidth = font.width(units) * 0.75F;
            right(units, end, y + 1, unitWidth, 0.75F, MUTED);
            end -= unitWidth + 2;
        }
        right(scalar(number), end, y, end - x - labelWidth - 2, 1, MAIN);
    }

    private void drawSystems(FlightInstrumentSnapshot data, FlightInstrumentLayout layout) {
        var pilot = data.pilot();
        var status = data.status();
        var orbit = detail == FlightHudDetail.FULL ? data.navigation().orbit() : null;
        int controls = SYSTEMS_HEIGHT + (pilot != null && pilot.reference() != null ? ROW : 0);
        int trajectory = orbit == null ? 0 : 32 + (Double.isFinite(orbit.period()) ? 13 : 0);
        var landing = data.landing();
        int descent = landing == null ? 0 : 2 * PAD + ROW * landing.rows();
        var pad = data.resources().pad();
        int fueling = pad == null ? 0 : 2 * PAD + 2 * ROW;
        int readings = Math.max(fueling, Math.max(trajectory, descent));
        var placement = layout.systems(controls + (readings == 0 ? 0 : GAP + readings));
        if (placement.scale() == 0) {
            return;
        }
        begin(placement);
        panel(SYSTEMS_WIDTH, controls);
        var values = data.resources();
        long now = Util.getMillis();
        drawThrottle(values.throttle(), status.engines());
        reservoir("fuel", values.fuel(), 5, AMBER);
        reservoir("electric", values.electric(), 25, ELECTRIC);
        drawAlerts(status, now, 30, 44, status.heat() > 0);
        double watts = values.netPower();
        right(text("net_power", signedWatts(watts)), RIGHT, 46, 32, 0.75F, watts < -1 ? WARNING : watts > 0 ? ELECTRIC : MUTED);
        drawStatus(status, 56, now);
        if (pilot != null) {
            drawPilotMode(pilot, 71);
        }
        if (readings > 0) g.pose().translate(0, controls + GAP, 0);
        if (orbit != null) {
            drawOrbit(orbit, trajectory);
        } else if (pad != null) {
            panel(SYSTEMS_WIDTH, fueling);
            var fuel = text("staging.pad", rounded(values.totalFuel()), rounded(pad.capacity()));
            var rate = pad.rate() < 0 ? text("staging.moving")
                    : pad.rate() > 0 ? text("staging.rate", String.format(Locale.ROOT, "%.2f", pad.rate()))
                    : text(values.totalFuel() >= pad.capacity() - 0.001 ? "staging.full" : "staging.no_source");
            left(fuel, PAD, PAD, SYSTEMS_WIDTH - 2 * PAD, 0.85F, MAIN);
            left(rate, PAD, PAD + ROW, SYSTEMS_WIDTH - 2 * PAD, 0.85F, pad.rate() > 0 ? DISPLAY : MUTED);
        } else if (landing != null) {
            panel(SYSTEMS_WIDTH, descent);
            drawLanding(landing);
        }
        g.pose().popPose();
    }

    private void drawLanding(FlightInstrumentSnapshot.Landing landing) {
        int y = PAD;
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
        left(text(label), PAD, y + 1, (SYSTEMS_WIDTH - 2 * PAD - 3) / 2, 0.74F, warning ? WARNING : MUTED);
        right(value, RIGHT, y, (SYSTEMS_WIDTH - 2 * PAD - 3) / 2, 0.9F, warning ? WARNING : MAIN);
    }

    private void drawThrottle(double value, boolean enabled) {
        int color = enabled ? MAIN : DISABLED_THROTTLE;
        centered(text("throttle"), 14, 5, 21, 0.75F, MUTED);
        fill(11, 14, 17, 43, TRACK);
        for (int tick = 0; tick <= 10; tick++) {
            int y = 41 - Math.round(tick * 2.6F);
            boolean major = tick % 5 == 0;
            int inset = major ? 4 : 7;
            fill(inset, y, 10, y + 1, major ? MAIN : RIM);
            fill(18, y, 28 - inset, y + 1, major ? MAIN : RIM);
        }
        if (Double.isFinite(value)) {
            int y = 41 - (int) Math.round(26 * Math.clamp(value, 0, 1));
            fill(13, y, 15, 42, color);
            fill(6, y - 3, 22, y + 3, TRACK);
            fill(7, y - 2, 21, y + 2, RIM);
            fill(7, y - 2, 21, y, color);
        }
        var percentage = !enabled ? text("off") : percent(value);
        centered(percentage, 14, 45, 23, 0.875F, enabled ? color : WARNING);
    }

    private void reservoir(String name, double value, int y, int fullColor) {
        int color = resourceColor(value, fullColor);
        left(text(name), 30, y, 44, 0.875F, MUTED);
        right(percent(value), RIGHT, y, 32, 0.875F, color);
        fill(30, y + 9, RIGHT, y + 16, TRACK);
        int level = Double.isFinite(value) ? (int) Math.round(80 * Math.clamp(value, 0, 1)) : 0;
        for (int i = 0; i < 10; i++) {
            int x = 31 + 8 * i;
            fill(x, y + 10, x + 7, y + 15, SEAM);
            int amount = Math.min(7, level - i * 8);
            if (amount > 0) {
                fill(x, y + 10, x + amount, y + 15, color);
                fill(x, y + 14, x + amount, y + 15, 0x44000000);
            }
        }
    }

    private static Component percent(double value) {
        return Double.isFinite(value) ? text("percent", Math.round(value * 100)) : scalar("—");
    }

    private void drawWarnings(FlightInstrumentSnapshot data, FlightInstrumentLayout layout) {
        var values = data.resources();
        var status = data.status();
        boolean fuel = lowResource(values.fuel());
        boolean electric = lowResource(values.electric());
        boolean heat = highHeat(status.heat());
        boolean damage = status.damaged() > 0;
        int lines = (fuel ? 1 : 0) + (electric ? 1 : 0) + (heat || damage ? 1 : 0);
        if (lines == 0) {
            return;
        }
        int width = 58;
        int height = 2 * PAD + lines * ROW;
        var placement = layout.systems(height);
        if (placement.scale() == 0) {
            return;
        }
        begin(placement);
        g.pose().translate(SYSTEMS_WIDTH - width, 0, 0);
        panel(width, height);
        int y = PAD;
        if (fuel) {
            left(text("fuel"), PAD, y, 24, 0.875F, MAIN);
            right(percent(values.fuel()), width - PAD, y, 22, 0.875F, WARNING);
            y += ROW;
        }
        if (electric) {
            left(text("electric"), PAD, y, 24, 0.875F, MAIN);
            right(percent(values.electric()), width - PAD, y, 22, 0.875F, WARNING);
            y += ROW;
        }
        drawAlerts(status, Util.getMillis(), PAD, y, heat);
        g.pose().popPose();
    }

    private void drawAlerts(Status status, long now, int x, int y, boolean showHeat) {
        if (showHeat) {
            int color = heatColor(status.heat(), now);
            icon(HEAT_ICON, x, y, color);
            left(percent(status.heat()), x + 10, y + 2, 16, 0.75F, color);
            x += 27;
        }
        if (status.damaged() > 0) {
            icon(DAMAGE_ICON, x, y, WARNING);
            left(scalar(Integer.toString(status.damaged())), x + 10, y + 2, 10, 0.75F, WARNING);
        }
    }

    private void drawOrbit(FlightInstrumentSnapshot.OrbitReadings orbit, int height) {
        fill(0, 0, SYSTEMS_WIDTH, height, BACKGROUND);
        fill(0, 0, 2, height, RIM);
        if (Double.isFinite(orbit.apoapsis())) {
            apsis("ap", orbit.apoapsis(), orbit.times().apoapsis(), 5);
        }
        apsis("pe", orbit.periapsis(), orbit.times().periapsis(), 18);
        if (Double.isFinite(orbit.period())) {
            left(text("inclination"), PAD, 32, 17, 0.75F, MUTED);
            left(scalar(inclination(orbit.inclination()) + "°"), 22, 31, 30, 0.875F, MAIN);
            left(text("period"), 55, 32, 16, 0.75F, MUTED);
            right(scalar(OrbitalMapScreen.duration(orbit.period())), RIGHT, 31, 39, 0.875F, MAIN);
        }
    }

    private void apsis(String point, double meters, double remaining, int y) {
        left(Component.translatable("map.blockspaceprogram.marker_short." + point), PAD, y, 16, 0.875F, RCS);
        var value = distance(meters);
        String unit = distanceUnit(meters, value);
        var reading = Component.literal(value.number());
        if (unit != null) {
            reading.append(" ").append(text(unit));
        }
        left(reading, 22, y, 39, 0.875F, MAIN);
        if (Double.isFinite(remaining)) {
            right(scalar(apsisCountdown(remaining)), RIGHT, y + 1, 48, 0.75F, MUTED);
        }
    }

    private void drawPilotMode(FlightInstrumentSnapshot.Pilot pilot, int y) {
        var mode = pilot.mode();
        int color = FlightAttitudeMarkers.color(mode);
        var stack = g.pose();
        stack.pushPose();
        var label = Component.translatable("flight.blockspaceprogram.attitude." + mode.id());
        float labelWidth = Math.min(font.width(label) * 0.875F, 53);
        stack.translate(RIGHT - labelWidth - 7, y + 4, 0);
        stack.scale(0.65F, 0.65F, 1);
        FlightAttitudeMarkers.draw(g.bufferSource().getBuffer(RenderType.gui()), stack.last().pose(), mode, 0, 0, color);
        g.flush();
        stack.popPose();
        right(label, RIGHT, y, labelWidth, 0.875F, MAIN);
        if (pilot.reference() != null) {
            right(text("control_reference", pilot.reference()), RIGHT, y + ROW, RIGHT - PAD, 0.75F, MUTED);
        }
    }

    private void drawManeuver(ClientManeuver.HudReading maneuver, @Nullable Component components, @Nullable Component hint) {
        int y = 4;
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
        int barLeft = 49;
        int barWidth = GUIDE_RIGHT - barLeft;
        fill(barLeft, y + 2, barLeft + barWidth, y + 6, TRACK);
        double fraction = phase == Phase.COMPLETE ? 1 : guidance == null ? 0 : guidance.fraction();
        int fill = (int) Math.round(barWidth * fraction);
        if (fill > 0) {
            fill(barLeft, y + 2, barLeft + fill, y + 6, phase == Phase.COMPLETE ? GREEN : FlightAttitudeMarkers.MANEUVER);
        }
        double deltaV = maneuver.remaining();
        var remaining = Double.isFinite(deltaV) ? text("delta_v", String.format(Locale.ROOT, "%.2f", deltaV)) : scalar("—");
        left(remaining, PAD, y + ROW, 46, 0.75F, MAIN);
        if (guidance != null) {
            right(scalar(guidance.countdown()), 105, y + ROW, maneuver.automatic() ? 35 : 52, 0.75F, MAIN);
        }
        if (maneuver.automatic()) {
            left(text("automatic"), 53, y + ROW, 15, 0.67F, MUTED);
        }
        if (Double.isFinite(maneuver.angle())) {
            right(scalar(decimal(maneuver.angle()) + "°"), GUIDE_RIGHT, y + ROW, 24, 0.78F, MUTED);
        }
        if (components != null) {
            left(components, PAD, y + 2 * ROW, GUIDE_RIGHT - PAD, 0.78F, MAIN);
        }
        if (hint != null) {
            left(hint, PAD, y + (components == null ? 2 : 3) * ROW, GUIDE_RIGHT - PAD, 0.78F, ORANGE);
        }
    }

    private void drawStatus(Status status, int top, long now) {
        seam(top);
        int y = top + 3;
        int engineColor = status.engines() ? MAIN : WARNING;
        icon(ENGINE_ICON, PAD, y, engineColor);
        int x = PAD + LAMP_STEP;
        if (status.engineCount() != null) {
            var count = scalar(status.engineCount());
            int width = engineCountWidth((int) Math.ceil(font.width(count) * 0.75F));
            left(count, x - 3, y + 2, width, 0.75F, engineColor);
            x += width;
        }
        icon(RCS_ICON, x, y, status.rcs() ? RCS : INACTIVE);
        if (status.legs() != null) {
            boolean green = status.legs() == LandingLegStatus.DEPLOYED
                    || status.legs() == LandingLegStatus.MOVING && pulse(now);
            x += LAMP_STEP;
            icon(LEG_ICON, x, y, green ? GREEN : INACTIVE);
        }
        if (status.parachutes() != null) {
            int color = switch (status.parachutes().fastest()) {
                case STOWED -> INACTIVE;
                case ARMED -> AMBER;
                case SEMI_OPEN -> ORANGE;
                case FULL_OPEN -> GREEN;
            };
            x += LAMP_STEP;
            icon(CHUTE_ICON, x, y, color);
            if (status.parachutes().mixed()) {
                fill(x + 7, y + 7, x + 9, y + 9, MAIN);
            }
        }
        if (status.solarPanels() != null) {
            int color = switch (status.solarPanels()) {
                case RETRACTED -> INACTIVE;
                case MOVING -> AMBER;
                case DEPLOYED -> GREEN;
            };
            x += LAMP_STEP;
            icon(SOLAR_ICON, x, y, color);
            if (status.brokenSolarPanels()) {
                fill(x + 7, y + 7, x + 9, y + 9, WARNING);
            }
        }
        var stage = status.stage() < 0 ? text("stage_waiting")
                : Component.translatable("flight.blockspaceprogram.stage", status.stage() + 1);
        right(stage, RIGHT, y + 1, STAGE_WIDTH, 0.875F, status.stage() < 0 ? MUTED : AMBER);
        left(text("throttle_mode." + status.throttleMode().id()), PAD, top + 15, 40, 0.75F, MUTED);
    }

    private void drawRendezvous(ClientRendezvous.HudReading data, int height) {
        panel(GUIDANCE_WIDTH, height);
        int y = PAD;
        var target = data.target();
        if (target != null) {
            left(target.label(), PAD, y, data.capturing() ? 69 : 126, 0.87F, MAIN);
        }
        if (data.capturing()) {
            right(text("soft_capture"), GUIDE_RIGHT, y, 56, 0.78F, GREEN);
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
        return withinLimit ? GREEN : MAIN;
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
            for (int start = line.indexOf('x'); start >= 0; ) {
                int end = line.indexOf(' ', start);
                if (end < 0) {
                    end = line.length();
                }
                fill(x + start, y + row, x + end, y + row + 1, color);
                start = line.indexOf('x', end);
            }
        }
    }

    private void panel(int width, int height) {
        // A stepped metal lip follows the GUI pixel grid, including at the four corners.
        fill(2, 0, width - 2, 1, RIM);
        fill(1, 1, width - 1, 2, SEAM);
        fill(0, 2, 1, height - 2, RIM);
        fill(1, 2, width - 1, height - 2, BACKGROUND);
        fill(width - 1, 2, width, height - 2, TRACK);
        fill(1, height - 2, width - 1, height - 1, SEAM);
        fill(2, height - 1, width - 2, height, TRACK);
    }

    private void seam(int y) {
        fill(2, y, SYSTEMS_WIDTH - 2, y + 1, TRACK);
        fill(2, y + 1, SYSTEMS_WIDTH - 2, y + 2, SEAM);
    }

    // Keep adjacent strokes in one GUI batch. GuiGraphics.fill flushes after each rectangle.
    private void fill(int left, int top, int right, int bottom, int color) {
        FlightAttitudeMarkers.rect(g.bufferSource().getBuffer(RenderType.gui()), g.pose().last().pose(),
                left, top, right, bottom, color);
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
}
