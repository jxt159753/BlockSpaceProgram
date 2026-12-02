package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.point;
import static io.github.jxt159753.blockspaceprogram.client.FairingShapeCapture.translate;
import static io.github.jxt159753.blockspaceprogram.client.FairingShapeCapture.vec;

import io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.Scenario;
import io.github.jxt159753.blockspaceprogram.assembly.FairingShapeTrial.Trial;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Fixed-scale orthographic frames of the probe meshes, with no window or game graphics context. */
final class FairingShapeView {
    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1080;
    private static final double SCALE = 44;
    private static final double TARGET_Y = 4.65;
    private static final double TARGET_PIXEL = 540;
    private static final double AZIMUTH = Math.toRadians(40);
    private static final Vec3 LIGHT = new Vec3(-0.35, 0.75, 0.55).normalize();
    private static final int BACKGROUND = 0x142332;
    private static final Color GUIDES = new Color(0x2A3D4F);
    private static final Color LABEL = new Color(0xC9D7E3);
    private static final Material TANK = new Material(0xEEF3F4, 0x8FA2AA);
    private static final Material FAIRING = new Material(0xD2E3EB, 0xB3C4CE);
    private static final Material CARGO = new Material(0xF7B866, 0x9A6037);
    private static final Material SUPPORT = new Material(0x8498A9, 0x667A87);

    private final BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    private final int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    private final double[] depth = new double[WIDTH * HEIGHT];
    private final Camera camera;

    private FairingShapeView(double elevation) {
        camera = new Camera(elevation);
        Arrays.fill(pixels, BACKGROUND);
        Arrays.fill(depth, Double.NEGATIVE_INFINITY);
    }

    static void capture(Path output, Scenario scenario, Trial trial, List<List<Quad>> halves,
            List<List<Quad>> ejected, double base, double radius, double clearance) throws IOException {
        var tank = trial.tank().mesh(0, 2 * Math.PI, true).stream()
                .map(quad -> translate(quad, new Vec3(0, trial.tankBase(), 0))).toList();
        for (int angle : new int[]{0, 30}) {
            String view = angle == 0 ? "side" : "above";
            new FairingShapeView(angle).save(output.resolve(scenario.id() + "-" + view + ".png"),
                    trial, scenario.title(), angle, tank, halves, List.of(halves.getFirst()), false, base, radius, clearance);
            if (!ejected.isEmpty()) {
                new FairingShapeView(angle).save(output.resolve(scenario.id() + "-ejected-" + view + ".png"),
                        trial, scenario.title(), angle, tank, halves, ejected, true, base, radius, clearance);
            }
        }
    }

    private void save(Path file, Trial trial, String title, int angle, List<Quad> tank, List<List<Quad>> intact,
            List<List<Quad>> comparison, boolean ejected, double base, double radius, double clearance) throws IOException {
        var graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(GUIDES);
        graphics.drawLine(WIDTH / 2, 136, WIDTH / 2, 966);
        for (int center : new int[]{480, 1440}) {
            int deck = (int) camera.project(new Vec3(0, 0, 0), center).y();
            graphics.drawLine(center - 330, deck, center + 330, deck);
        }
        draw(trial, 480, tank, intact);
        draw(trial, 1440, tank, comparison);
        label(graphics, LABEL, 38, title, 66, 61);
        label(graphics, LABEL, 22, angle == 0 ? "Side view" : "30° above horizontal", 1590, 55);
        label(graphics, Color.WHITE, 22, "Assembled", 66, 112);
        label(graphics, Color.WHITE, 22, ejected ? "Each lobe displaced by 2 m" : "Front lobe hidden",
                1009, 112);
        String measures = String.format(Locale.ROOT, "Base radius %.3f m     Maximum radius %.3f m     Payload clearance %s%.3f m",
                base, radius, clearance < 1e-8 ? "= " : "≥ ", Math.floor(clearance * 1000 + 1e-7) / 1000);
        label(graphics, LABEL, 20, measures, 66, 1037);
        graphics.setColor(LABEL);
        graphics.drawLine(1720, 1026, 1720 + (int) (2 * SCALE), 1026);
        graphics.drawLine(1720, 1021, 1720, 1031);
        graphics.drawLine(1720 + (int) (2 * SCALE), 1021, 1720 + (int) (2 * SCALE), 1031);
        label(graphics, LABEL, 17, "2 m", 1748, 1052);
        graphics.dispose();
        ImageIO.write(image, "PNG", file.toFile());
    }

    private static void label(Graphics2D graphics, Color color, int size, String text, int x, int y) {
        graphics.setColor(color);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
        graphics.drawString(text, x, y);
    }

    private void draw(Trial trial, int center, List<Quad> tank, List<List<Quad>> halves) {
        mesh(tank, TANK, center);
        if (trial.panel() == null) {
            mesh(box(new AABB(-0.5, -1, -0.5, 0.5, 0, 0.5)), SUPPORT, center);
            if (trial.cargo().minY > 0) {
                mesh(box(new AABB(-0.5, 0, -0.5, 0.5, trial.cargo().minY, 0.5)), SUPPORT, center);
            }
        }
        mesh(box(trial.cargo()), CARGO, center);
        halves.forEach(half -> mesh(half, FAIRING, center));
    }

    private void mesh(List<Quad> quads, Material material, int center) {
        for (var q : quads) {
            var a = camera.project(q.a(), center);
            var b = camera.project(q.b(), center);
            var c = camera.project(q.c(), center);
            var d = camera.project(q.d(), center);
            triangle(a, b, c, material);
            triangle(a, c, d, material);
        }
    }

    private void triangle(Pixel a, Pixel b, Pixel c, Material material) {
        double area = (b.x() - a.x()) * (c.y() - a.y()) - (c.x() - a.x()) * (b.y() - a.y());
        if (Math.abs(area) < 1e-8) {
            return;
        }
        int minX = Math.max(0, (int) Math.floor(Math.min(a.x(), Math.min(b.x(), c.x()))));
        int maxX = Math.min(WIDTH - 1, (int) Math.ceil(Math.max(a.x(), Math.max(b.x(), c.x()))));
        int minY = Math.max(0, (int) Math.floor(Math.min(a.y(), Math.min(b.y(), c.y()))));
        int maxY = Math.min(HEIGHT - 1, (int) Math.ceil(Math.max(a.y(), Math.max(b.y(), c.y()))));
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                double dx = x + 0.5 - a.x();
                double dy = y + 0.5 - a.y();
                double u = (dx * (c.y() - a.y()) - dy * (c.x() - a.x())) / area;
                double v = ((b.x() - a.x()) * dy - (b.y() - a.y()) * dx) / area;
                if (u < -1e-9 || v < -1e-9 || u + v > 1 + 1e-9) {
                    continue;
                }
                double w = 1 - u - v;
                double z = w * a.depth() + u * b.depth() + v * c.depth();
                int index = y * WIDTH + x;
                if (z > depth[index]) {
                    depth[index] = z;
                    pixels[index] = material.shade(w * a.shade() + u * b.shade() + v * c.shade(),
                            w * a.worldY() + u * b.worldY() + v * c.worldY());
                }
            }
        }
    }

    private static List<Quad> box(AABB box) {
        var a = new Vec3(box.minX, box.minY, box.minZ);
        var b = new Vec3(box.maxX, box.minY, box.minZ);
        var c = new Vec3(box.maxX, box.minY, box.maxZ);
        var d = new Vec3(box.minX, box.minY, box.maxZ);
        double height = box.getYsize();
        var e = a.add(0, height, 0);
        var f = b.add(0, height, 0);
        var g = c.add(0, height, 0);
        var h = d.add(0, height, 0);
        return List.of(face(a, b, c, d), face(e, h, g, f), face(a, e, f, b), face(b, f, g, c),
                face(c, g, h, d), face(d, h, e, a));
    }

    private static Quad face(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        var normal = point(b.subtract(a).cross(d.subtract(a)).normalize());
        return new Quad(new Vertex(point(a), normal), new Vertex(point(b), normal),
                new Vertex(point(c), normal), new Vertex(point(d), normal));
    }

    private record Material(int rgb, int band) {
        int shade(double intensity, double y) {
            int color = this != FAIRING && Math.abs(Math.rint(y) - y) < 0.032 ? band : rgb;
            int r = (int) (((color >> 16) & 255) * intensity);
            int g = (int) (((color >> 8) & 255) * intensity);
            int b = (int) ((color & 255) * intensity);
            return r << 16 | g << 8 | b;
        }
    }

    private record Camera(Vec3 right, Vec3 up, Vec3 forward) {
        Camera(double elevation) {
            this(new Vec3(Math.cos(AZIMUTH), 0, -Math.sin(AZIMUTH)), forward(elevation));
        }

        private Camera(Vec3 right, Vec3 forward) {
            this(right, forward.cross(right), forward);
        }

        private static Vec3 forward(double elevation) {
            double pitch = Math.toRadians(elevation);
            return new Vec3(Math.sin(AZIMUTH) * Math.cos(pitch), Math.sin(pitch), Math.cos(AZIMUTH) * Math.cos(pitch));
        }

        private Pixel project(Vec3 point, int center) {
            return project(point, 1, center);
        }

        private Pixel project(Vertex vertex, int center) {
            var normal = vec(vertex.normal()).normalize();
            double shade = normal.dot(forward) >= 0
                    ? 0.44 + 0.56 * Math.max(0, normal.dot(LIGHT))
                    : 0.34 + 0.39 * Math.max(0, -normal.dot(LIGHT));
            return project(vec(vertex.position()), shade, center);
        }

        private Pixel project(Vec3 point, double shade, int center) {
            var local = point.add(0, -TARGET_Y, 0);
            return new Pixel(center + local.dot(right) * SCALE, TARGET_PIXEL - local.dot(up) * SCALE,
                    local.dot(forward), point.y, shade);
        }
    }

    private record Pixel(double x, double y, double depth, double worldY, double shade) {}
}
