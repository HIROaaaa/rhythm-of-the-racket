import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Deterministic procedural texture generator for Chinese Chess (Xiangqi) board,
 * 14 carved wooden pieces, piece rim, table item icon, and parlor item icon.
 */
public class XiangqiAssetGen {

    private static final String[] FONT_CANDIDATES = {
            "simkai.ttf", "STKAITI.TTF", "SIMLI.TTF", "simsun.ttc", "msyhbd.ttc"
    };

    private static final Object[][] PIECES = {
            {"piece_red_general", "帥", true},
            {"piece_red_advisor", "仕", true},
            {"piece_red_elephant", "相", true},
            {"piece_red_chariot", "俥", true},
            {"piece_red_horse", "傌", true},
            {"piece_red_cannon", "炮", true},
            {"piece_red_soldier", "兵", true},
            {"piece_black_general", "將", false},
            {"piece_black_advisor", "士", false},
            {"piece_black_elephant", "象", false},
            {"piece_black_chariot", "車", false},
            {"piece_black_horse", "馬", false},
            {"piece_black_cannon", "砲", false},
            {"piece_black_soldier", "卒", false}
    };

    public static void main(String[] args) throws Exception {
        Path repoRoot = Paths.get("").toAbsolutePath();
        Path texRoot = repoRoot.resolve("common/src/main/resources/assets/ballsports/textures");
        Path xqDir = texRoot.resolve("xiangqi");
        Path itemDir = texRoot.resolve("item");
        Files.createDirectories(xqDir);
        Files.createDirectories(itemDir);

        Font baseFont = loadCalligraphyFont();
        generateBoard(xqDir.resolve("board.png"));
        for (Object[] entry : PIECES) {
            generatePieceFace(
                    xqDir.resolve(entry[0] + ".png"),
                    (String) entry[1],
                    ((Boolean) entry[2]).booleanValue(),
                    baseFont
            );
        }
        generatePieceSide(xqDir.resolve("piece_side.png"));
        generateTableIcon(itemDir.resolve("xiangqi_table.png"), baseFont);
        generateParlorIcon(itemDir.resolve("xiangqi_parlor.png"), baseFont);
        System.out.println("Generated Xiangqi textures successfully.");
    }

    private static Font loadCalligraphyFont() {
        String windir = System.getenv("WINDIR");
        if (windir == null || windir.isEmpty()) {
            windir = "C:\\Windows";
        }
        File fontDir = new File(windir, "Fonts");
        for (String name : FONT_CANDIDATES) {
            File f = new File(fontDir, name);
            if (f.isFile()) {
                try {
                    return Font.createFont(Font.TRUETYPE_FONT, f);
                } catch (Exception ignored) {
                }
            }
        }
        return new Font(Font.SERIF, Font.BOLD, 64);
    }

    private static void enableQuality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    private static void paintWoodGrain(BufferedImage img, long seed, int rBase, int gBase, int bBase, int variation, boolean vertical) {
        int w = img.getWidth();
        int h = img.getHeight();
        Random rng = new Random(seed);
        double phase1 = rng.nextDouble() * 6.28;
        double phase2 = rng.nextDouble() * 6.28;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double u = vertical ? (x / (double) w) : (y / (double) h);
                double v = vertical ? (y / (double) h) : (x / (double) w);
                double wave = Math.sin(u * 28.0 + Math.sin(v * 5.0 + phase1) * 1.8) * 0.55
                        + Math.sin(u * 67.0 + v * 3.0 + phase2) * 0.25
                        + (rng.nextDouble() - 0.5) * 0.25;
                int delta = (int) Math.round(wave * variation);
                int r = clamp(rBase + delta, 0, 255);
                int g = clamp(gBase + (int) Math.round(delta * 0.85), 0, 255);
                int b = clamp(bBase + (int) Math.round(delta * 0.65), 0, 255);
                img.setRGB(x, y, (0xFF << 24) | (r << 16) | (g << 8) | b);
            }
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static double colX(int col, int size) {
        return (col + 0.5) * (size / 9.0);
    }

    private static double rowY(int visualRowFromTop, int size) {
        return (visualRowFromTop + 0.5) * (size / 10.0);
    }

    private static void generateBoard(Path out) throws Exception {
        int size = 512;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        paintWoodGrain(img, 20260401L, 214, 168, 96, 10, false);

        Graphics2D g = img.createGraphics();
        enableQuality(g);

        // Warm vignette bevel near outer edge
        g.setColor(new Color(88, 50, 22, 56));
        g.setStroke(new BasicStroke(14.0F));
        g.drawRect(7, 7, size - 14, size - 14);

        double left = colX(0, size);
        double right = colX(8, size);
        double top = rowY(0, size);
        double bottom = rowY(9, size);
        double riverTop = rowY(4, size);
        double riverBottom = rowY(5, size);

        // High-contrast deep walnut/ink grid lines & outer double frame
        Color ink = new Color(43, 24, 11);
        g.setColor(ink);
        g.setStroke(new BasicStroke(8.5F));
        g.drawRect((int) Math.round(left - 11), (int) Math.round(top - 11),
                (int) Math.round(right - left + 22), (int) Math.round(bottom - top + 22));

        g.setStroke(new BasicStroke(4.5F));
        g.drawRect((int) Math.round(left), (int) Math.round(top),
                (int) Math.round(right - left), (int) Math.round(bottom - top));

        // Main grid lines
        for (int r = 0; r < 10; r++) {
            int y = (int) Math.round(rowY(r, size));
            g.drawLine((int) Math.round(left), y, (int) Math.round(right), y);
        }
        for (int c = 0; c < 9; c++) {
            int x = (int) Math.round(colX(c, size));
            if (c == 0 || c == 8) {
                g.drawLine(x, (int) Math.round(top), x, (int) Math.round(bottom));
            } else {
                g.drawLine(x, (int) Math.round(top), x, (int) Math.round(riverTop));
                g.drawLine(x, (int) Math.round(riverBottom), x, (int) Math.round(bottom));
            }
        }

        // Palace diagonals (top rows 0..2, bottom rows 7..9, cols 3..5)
        int x3 = (int) Math.round(colX(3, size));
        int x5 = (int) Math.round(colX(5, size));
        g.drawLine(x3, (int) Math.round(rowY(0, size)), x5, (int) Math.round(rowY(2, size)));
        g.drawLine(x5, (int) Math.round(rowY(0, size)), x3, (int) Math.round(rowY(2, size)));
        g.drawLine(x3, (int) Math.round(rowY(7, size)), x5, (int) Math.round(rowY(9, size)));
        g.drawLine(x5, (int) Math.round(rowY(7, size)), x3, (int) Math.round(rowY(9, size)));

        // Bold crosshairs on cannon and soldier home points
        int[][] marks = {
                {1, 2}, {7, 2}, {1, 7}, {7, 7},
                {0, 3}, {2, 3}, {4, 3}, {6, 3}, {8, 3},
                {0, 6}, {2, 6}, {4, 6}, {6, 6}, {8, 6}
        };
        for (int[] mk : marks) {
            drawStarMark(g, colX(mk[0], size), rowY(mk[1], size), mk[0] > 0, mk[0] < 8);
        }

        // Bold Chu River & Han Border typography centered vertically inside the river
        Font riverFont = loadCalligraphyFont().deriveFont(Font.BOLD, 40.0F);
        g.setFont(riverFont);
        FontMetrics rfm = g.getFontMetrics();
        g.setColor(ink);
        int midY = (int) Math.round((riverTop + riverBottom) * 0.5 + rfm.getAscent() * 0.36);
        drawCentered(g, "楚  河", (int) Math.round((colX(1, size) + colX(2, size)) * 0.5), midY);
        drawCentered(g, "漢  界", (int) Math.round((colX(6, size) + colX(7, size)) * 0.5), midY);

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }

    private static void drawStarMark(Graphics2D g, double cx, double cy, boolean leftSide, boolean rightSide) {
        int d = 6;
        int len = 9;
        g.setStroke(new BasicStroke(3.0F));
        if (leftSide) {
            drawCorner(g, (int) Math.round(cx - d), (int) Math.round(cy - d), -1, -1, len);
            drawCorner(g, (int) Math.round(cx - d), (int) Math.round(cy + d), -1, 1, len);
        }
        if (rightSide) {
            drawCorner(g, (int) Math.round(cx + d), (int) Math.round(cy - d), 1, -1, len);
            drawCorner(g, (int) Math.round(cx + d), (int) Math.round(cy + d), 1, 1, len);
        }
    }

    private static void drawCorner(Graphics2D g, int x, int y, int sx, int sy, int len) {
        g.drawLine(x, y, x + sx * len, y);
        g.drawLine(x, y, x, y + sy * len);
    }

    private static void drawCentered(Graphics2D g, String text, int cx, int baselineY) {
        FontMetrics fm = g.getFontMetrics();
        int w = fm.stringWidth(text);
        g.drawString(text, cx - w / 2, baselineY);
    }

    private static void generatePieceFace(Path out, String glyph, boolean isRed, Font baseFont) throws Exception {
        int size = 128;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        paintWoodGrain(img, 7000L + glyph.hashCode(), 244, 218, 168, 7, true);

        Graphics2D g = img.createGraphics();
        enableQuality(g);

        // Outer beveled wood rim shadow & highlight
        g.setColor(new Color(140, 94, 48));
        g.setStroke(new BasicStroke(5.5F));
        g.draw(new Ellipse2D.Double(4, 4, size - 8, size - 8));

        g.setPaint(new GradientPaint(16, 16, new Color(255, 248, 224, 145), size - 16, size - 16, new Color(185, 138, 80, 75)));
        g.fill(new Ellipse2D.Double(7, 7, size - 14, size - 14));

        Color sideColor = isRed ? new Color(184, 20, 20) : new Color(20, 20, 20);
        Color ringAccent = isRed ? new Color(184, 20, 20, 235) : new Color(20, 20, 20, 235);

        // Crisp double carved ring leaving generous room for large bold glyphs
        g.setColor(new Color(95, 62, 32, 135));
        g.setStroke(new BasicStroke(3.8F));
        g.draw(new Ellipse2D.Double(12, 12, size - 24, size - 24));

        g.setColor(ringAccent);
        g.setStroke(new BasicStroke(2.6F));
        g.draw(new Ellipse2D.Double(15, 15, size - 30, size - 30));

        // Large bold carved traditional calligraphy glyph (~74% of disc diameter)
        Font font = baseFont.deriveFont(Font.BOLD, 78.0F);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int tx = (size - fm.stringWidth(glyph)) / 2;
        int ty = (size - fm.getHeight()) / 2 + fm.getAscent() - 1;

        g.setColor(new Color(255, 244, 214, 150));
        g.drawString(glyph, tx + 1, ty + 2);
        g.setColor(new Color(44, 20, 12, 110));
        g.drawString(glyph, tx - 1, ty - 1);
        g.setColor(sideColor);
        g.drawString(glyph, tx, ty);

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }

    private static void generatePieceSide(Path out) throws Exception {
        int size = 64;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        paintWoodGrain(img, 9911L, 198, 152, 92, 12, false);
        Graphics2D g = img.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(245, 220, 170, 90), 0, size, new Color(96, 62, 28, 110)));
        g.fillRect(0, 0, size, size);
        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }

    private static void generateTableIcon(Path out, Font baseFont) throws Exception {
        int size = 64;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        enableQuality(g);

        // Isometric/top-down miniature walnut + golden wood Xiangqi table badge
        g.setColor(new Color(92, 46, 28));
        g.fillRoundRect(6, 10, 52, 44, 10, 10);
        g.setColor(new Color(233, 185, 100));
        g.setStroke(new BasicStroke(2.2F));
        g.drawRoundRect(7, 11, 50, 42, 9, 9);

        // Mini beech board inside
        g.setColor(new Color(224, 180, 108));
        g.fillRoundRect(12, 16, 40, 32, 4, 4);
        g.setColor(new Color(74, 42, 20));
        g.setStroke(new BasicStroke(1.1F));
        for (int i = 0; i <= 4; i++) {
            int x = 16 + i * 8;
            g.drawLine(x, 19, x, 45);
        }
        for (int j = 0; j <= 3; j++) {
            int y = 19 + j * 8;
            g.drawLine(16, y, 48, y);
        }

        // Two opposing round pieces ("帥" red & "將" black circles)
        g.setColor(new Color(242, 214, 162));
        g.fill(new Ellipse2D.Double(34, 28, 16, 16));
        g.setColor(new Color(178, 26, 20));
        g.setStroke(new BasicStroke(1.5F));
        g.draw(new Ellipse2D.Double(35, 29, 14, 14));
        g.setFont(baseFont.deriveFont(Font.BOLD, 10.5F));
        drawCentered(g, "帥", 42, 40);

        g.setColor(new Color(242, 214, 162));
        g.fill(new Ellipse2D.Double(14, 18, 15, 15));
        g.setColor(new Color(26, 38, 34));
        g.draw(new Ellipse2D.Double(15, 19, 13, 13));
        drawCentered(g, "將", 21, 29);

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }

    private static void generateParlorIcon(Path out, Font baseFont) throws Exception {
        int size = 64;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        enableQuality(g);

        // Scroll backing in warm ivory-gold & crimson trim
        g.setColor(new Color(120, 42, 30));
        g.fillRoundRect(10, 6, 44, 52, 8, 8);
        g.setColor(new Color(244, 224, 182));
        g.fillRoundRect(14, 12, 36, 40, 4, 4);
        g.setColor(new Color(233, 185, 100));
        g.fillRoundRect(7, 8, 50, 7, 3, 3);
        g.fillRoundRect(7, 49, 50, 7, 3, 3);

        // Central Xiangqi stamp
        g.setColor(new Color(178, 26, 20));
        g.setStroke(new BasicStroke(2.2F));
        g.draw(new Ellipse2D.Double(19, 19, 26, 26));
        g.setFont(baseFont.deriveFont(Font.BOLD, 18.0F));
        drawCentered(g, "象", 32, 38);

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }
}
