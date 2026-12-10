import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Генератор текстур интерфейса телефона. Все картинки рисуются кодом со сглаживанием.
 *
 * Запуск из корня проекта:
 *   java tools/TextureGen.java mod/src/main/resources/assets/phonecall/textures/gui
 *
 * Имена и порядок значков должны совпадать с Icons.java в моде.
 */
public class TextureGen {
    static File out;

    public static void main(String[] args) throws Exception {
        out = new File(args.length > 0 ? args[0] : "mod/src/main/resources/assets/phonecall/textures/gui");
        out.mkdirs();
        rounds();
        shadow();
        squircle(96, "squircle_hi.png");
        squircle(48, "squircle_lo.png");
        glyphs(32, "glyphs_hi.png");
        glyphs(16, "glyphs_lo.png");
        phoneFrame();
        phoneItem();
        phoneShape();
        wallpapers();
        modIcon();
        System.out.println("Textures written to " + out.getAbsolutePath());
    }

    /** Значок мода (assets/phonecall/icon.png, 256x256): зелёный «сквиркл», белый телефон с трубкой на экране. */
    static void modIcon() throws Exception {
        int S = 256;
        BufferedImage im = img(S, S);
        Graphics2D g = g(im);
        Shape sq = new RoundRectangle2D.Double(8, 8, S - 16, S - 16, 112, 112);
        g.setPaint(new GradientPaint(0, 8, new Color(0x4CD964), 0, S - 8, new Color(0x1E9E46)));
        g.fill(sq);
        // корпус телефона
        Area phone = new Area(new RoundRectangle2D.Double(78, 34, 100, 188, 34, 34));
        phone.subtract(new Area(new RoundRectangle2D.Double(88, 44, 80, 168, 24, 24)));
        g.setColor(Color.WHITE);
        g.fill(phone);
        g.fill(new RoundRectangle2D.Double(110, 52, 36, 9, 9, 9)); // «чёлка»
        // трубка на экране
        Graphics2D h = (Graphics2D) g.create();
        h.translate(128 - 2.4 * 12, 128 - 2.4 * 12 + 6);
        h.scale(2.4, 2.4);
        h.fill(handset());
        h.dispose();
        g.dispose();
        File dir = out.getParentFile().getParentFile();
        ImageIO.write(im, "png", new File(dir, "icon.png"));
    }

    // ------------------------------------------------------------------ общие

    static BufferedImage img(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    static Graphics2D g(BufferedImage im) {
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        return g;
    }

    static void save(BufferedImage im, String name) throws Exception {
        ImageIO.write(im, "png", new File(out, name));
        // плавное масштабирование (LINEAR) и без повторения по краям: нужно для 9-slice и мелких значков
        java.nio.file.Files.writeString(new File(out, name + ".mcmeta").toPath(),
                "{\n  \"texture\": {\n    \"blur\": true,\n    \"clamp\": true\n  }\n}\n");
    }

    /** Форма корпуса 3D-телефона от первого лица: белый скруглённый прямоугольник 1:2 (красится цветом вершин). */
    static void phoneShape() throws Exception {
        BufferedImage im = img(100, 200);
        Graphics2D g = g(im);
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Double(0, 0, 100, 200, 32, 32));
        g.dispose();
        save(im, "phone_shape.png");
    }

    // ------------------------------------------------------------------ телефон в руке игрока

    /**
     * Текстура модели телефона в руке (32x32, пиксельная, без сглаживания): коробка 4x1x6 пикселей,
     * развёртка как у кубов Minecraft (texOffs 0,0). Одна большая грань экран, другая задняя крышка с камерой.
     * Кладётся в assets/phonecall/textures/entity/phone.png.
     */
    static void phoneItem() throws Exception {
        // коробка w=4, h=1, d=6: грани 4x6 лежат в (6..9, 0..5) и (10..13, 0..5), бока в строке 6
        BufferedImage im = img(32, 32);
        int edge = 0xFF8A919C, edge2 = 0xFF767D88;
        for (int x = 0; x < 20; x++) im.setRGB(x, 6, (x % 2 == 0) ? edge : edge2);
        // грань к игроку (6..9): экран в чёрной рамке, сверху «чёлка» с фронтальной камерой
        for (int y = 0; y < 6; y++) for (int x = 6; x < 10; x++) im.setRGB(x, y, 0xFF16181C);
        int[] screen = {0xFF6FA8FF, 0xFF5B8DEF, 0xFF4E7BD8, 0xFF3DBE78};
        for (int y = 1; y < 5; y++) for (int x = 7; x < 9; x++) im.setRGB(x, y, screen[y - 1]);
        im.setRGB(7, 0, 0xFF050506); im.setRGB(8, 0, 0xFF050506);
        // грань наружу (10..13): графитовая крышка, блок камер в верхнем углу (верх у этой грани в строке 5), логотип
        for (int y = 0; y < 6; y++) for (int x = 10; x < 14; x++) im.setRGB(x, y, 0xFF3A3F47);
        im.setRGB(10, 5, 0xFF15171A); im.setRGB(11, 5, 0xFF15171A); im.setRGB(10, 4, 0xFF15171A); im.setRGB(11, 4, 0xFF15171A);
        im.setRGB(10, 5, 0xFF5B7FB8);                      // объектив
        im.setRGB(12, 2, 0xFFB8BEC8);                      // логотип
        File dir = new File(out.getParentFile(), "entity");
        dir.mkdirs();
        ImageIO.write(im, "png", new File(dir, "phone.png"));
    }

    static Color c(int argb) {
        return new Color(argb, true);
    }

    // ------------------------------------------------------------------ скругления (9-slice)

    /** Белые скруглённые прямоугольники с радиусом 4, 8, 16 и 32 пикселя: углы и края для любых размеров. */
    static void rounds() throws Exception {
        for (int r : new int[]{4, 8, 16, 32}) {
            int s = r * 2 + 2;
            BufferedImage im = img(s, s);
            Graphics2D g = g(im);
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Double(0, 0, s, s, r * 2, r * 2));
            g.dispose();
            save(im, "round" + r + ".png");
        }
    }

    /** Мягкая тень: размытый чёрный скруглённый прямоугольник. Углы 24 px. */
    static void shadow() throws Exception {
        int s = 50;
        BufferedImage im = img(s, s);
        float[] acc = new float[s * s];
        // размытие перебором: прозрачность растёт к центру
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                double dx = Math.max(0, Math.max(16 - x, x - (s - 17)));
                double dy = Math.max(0, Math.max(16 - y, y - (s - 17)));
                double d = Math.sqrt(dx * dx + dy * dy); // 0 внутри, до ~22 в углу
                double a = Math.max(0, 1 - d / 16.0);
                a = a * a * (3 - 2 * a);
                acc[y * s + x] = (float) a;
            }
        }
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int a = Math.round(acc[y * s + x] * 255);
                im.setRGB(x, y, a << 24);
            }
        }
        save(im, "shadow.png");
    }

    /** Подложка значка приложения: «сквиркл» с мягким градиентом и бликом. Красится цветом приложения. */
    static void squircle(int s, String name) throws Exception {
        BufferedImage im = img(s, s);
        Graphics2D g = g(im);
        Shape shape = superellipse(0.5, 0.5, s - 1, s - 1, 4.6);
        g.setPaint(new GradientPaint(0, 0, c(0xFFFFFFFF), 0, s, c(0xFFB8B8B8)));
        g.fill(shape);
        // блик сверху
        g.setClip(shape);
        g.setPaint(new GradientPaint(0, 0, c(0x55FFFFFF), 0, s * 0.5f, c(0x00FFFFFF)));
        g.fill(new Ellipse2D.Double(-s * 0.2, -s * 0.55, s * 1.4, s * 1.0));
        // тонкая тёмная кромка снизу
        g.setClip(null);
        g.setStroke(new BasicStroke(Math.max(1f, s / 48f)));
        g.setColor(c(0x30000000));
        g.draw(superellipse(0.5, 0.5, s - 1, s - 1, 4.6));
        g.dispose();
        save(im, name);
    }

    static Shape superellipse(double x, double y, double w, double h, double n) {
        Path2D p = new Path2D.Double();
        int steps = 180;
        double cx = x + w / 2, cy = y + h / 2, a = w / 2, b = h / 2;
        for (int i = 0; i <= steps; i++) {
            double t = i * 2 * Math.PI / steps;
            double ct = Math.cos(t), st = Math.sin(t);
            double px = cx + a * Math.signum(ct) * Math.pow(Math.abs(ct), 2 / n);
            double py = cy + b * Math.signum(st) * Math.pow(Math.abs(st), 2 / n);
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }

    // ------------------------------------------------------------------ значки

    /** Порядок важен: индекс значка в атласе (8 в ряд). Должен совпадать с Icons.NAMES. */
    static final String[] GLYPHS = {
            "call", "hangup", "contacts", "group", "recents", "settings", "online", "journal",
            "camera", "plus", "cross", "pencil", "back", "up", "down", "check",
            "star", "mic", "mic_off", "bell", "chat", "speaker", "pill", "dot",
            "flip", "video", "missed", "incoming", "outgoing", "search", "trash", "info",
            "photo_cam", "notes", "photos", "folder", "music", "image", "right", "play",
            "compass", "home", "lock", "pin", "rotate"
    };

    static void glyphs(int cell, String name) throws Exception {
        int cols = 8, rows = (GLYPHS.length + cols - 1) / cols;
        BufferedImage im = img(cols * cell, rows * cell);
        Map<String, Consumer<Graphics2D>> d = glyphDrawers();
        for (int i = 0; i < GLYPHS.length; i++) {
            BufferedImage one = img(cell, cell);
            Graphics2D g = g(one);
            g.scale(cell / 24.0, cell / 24.0); // рисуем в квадрате 24x24
            g.setColor(Color.WHITE);
            Consumer<Graphics2D> fn = d.get(GLYPHS[i]);
            if (fn == null) throw new IllegalStateException("no glyph " + GLYPHS[i]);
            fn.accept(g);
            g.dispose();
            Graphics2D ga = im.createGraphics();
            ga.drawImage(one, (i % cols) * cell, (i / cols) * cell, null);
            ga.dispose();
        }
        save(im, name);
    }

    static BasicStroke stroke(double w) {
        return new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    static Shape handset() {
        Area a = new Area();
        CubicCurve2D curve = new CubicCurve2D.Double(6.2, 5.2, 3.4, 12.5, 11.5, 20.6, 18.8, 17.8);
        a.add(new Area(stroke(3.6).createStrokedShape(curve)));
        a.add(new Area(endPiece(6.2, 5.2, 3.4 - 6.2, 12.5 - 5.2)));
        a.add(new Area(endPiece(18.8, 17.8, 11.5 - 18.8, 20.6 - 17.8)));
        return a;
    }

    /** Наушник или микрофон трубки: скруглённый брусок вдоль касательной на конце дуги. */
    static Shape endPiece(double x, double y, double tx, double ty) {
        double len = Math.hypot(tx, ty);
        double ux = tx / len, uy = ty / len;
        double ang = Math.atan2(uy, ux);
        RoundRectangle2D r = new RoundRectangle2D.Double(-3.2, -2.9, 6.2, 5.8, 3.2, 3.2);
        AffineTransform t = new AffineTransform();
        t.translate(x - ux * 0.6, y - uy * 0.6);
        t.rotate(ang);
        return t.createTransformedShape(r);
    }

    static Shape person(double cx, double top, double scale) {
        Area a = new Area(new Ellipse2D.Double(cx - 4.2 * scale, top, 8.4 * scale, 8.4 * scale));
        double by = top + 10 * scale;
        Area body = new Area(new RoundRectangle2D.Double(cx - 7.8 * scale, by, 15.6 * scale, 11 * scale, 11 * scale, 11 * scale));
        body.intersect(new Area(new Rectangle2D.Double(cx - 9 * scale, by, 18 * scale, 7.5 * scale)));
        a.add(body);
        return a;
    }

    static Shape star(double cx, double cy, double ro, double ri) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? ro : ri;
            double ang = -Math.PI / 2 + i * Math.PI / 5;
            double x = cx + Math.cos(ang) * r, y = cy + Math.sin(ang) * r;
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.closePath();
        return p;
    }

    static Map<String, Consumer<Graphics2D>> glyphDrawers() {
        Map<String, Consumer<Graphics2D>> m = new LinkedHashMap<>();
        m.put("call", g -> g.fill(handset()));
        m.put("hangup", g -> {
            AffineTransform t = AffineTransform.getRotateInstance(Math.toRadians(135), 12, 12.6);
            g.fill(t.createTransformedShape(handset()));
        });
        m.put("contacts", g -> g.fill(person(12, 3.2, 1.0)));
        m.put("group", g -> {
            Area back = new Area(person(16.3, 3.5, 0.78));
            Area front = new Area(person(9.2, 5.2, 0.9));
            Area halo = new Area(new Ellipse2D.Double(9.2 - 5.4, 5.2 - 1.2, 10.8, 10.8));
            halo.add(new Area(new RoundRectangle2D.Double(9.2 - 8.6, 13.0, 17.2, 12, 12, 12)));
            back.subtract(halo);
            g.fill(back);
            g.fill(front);
        });
        m.put("recents", g -> {
            g.setStroke(stroke(2.3));
            g.draw(new Ellipse2D.Double(3.2, 3.2, 17.6, 17.6));
            g.setStroke(stroke(2.2));
            g.draw(new Line2D.Double(12, 12, 12, 6.8));
            g.draw(new Line2D.Double(12, 12, 15.8, 14.4));
        });
        m.put("settings", g -> {
            Area gear = new Area(new Ellipse2D.Double(4.6, 4.6, 14.8, 14.8));
            for (int i = 0; i < 8; i++) {
                RoundRectangle2D tooth = new RoundRectangle2D.Double(10.1, 1.6, 3.8, 5, 1.4, 1.4);
                gear.add(new Area(AffineTransform.getRotateInstance(i * Math.PI / 4, 12, 12).createTransformedShape(tooth)));
            }
            gear.subtract(new Area(new Ellipse2D.Double(8.6, 8.6, 6.8, 6.8)));
            g.fill(gear);
        });
        m.put("online", g -> {
            g.setStroke(stroke(2.0));
            g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
            g.draw(new Ellipse2D.Double(8.2, 3.5, 7.6, 17));
            g.draw(new Line2D.Double(4.2, 9.5, 19.8, 9.5));
            g.draw(new Line2D.Double(4.2, 14.5, 19.8, 14.5));
        });
        m.put("journal", g -> {
            Area doc = new Area(new RoundRectangle2D.Double(4.5, 2.5, 15, 19, 4, 4));
            doc.subtract(new Area(new RoundRectangle2D.Double(6.6, 4.6, 10.8, 14.8, 2, 2)));
            g.fill(doc);
            g.setStroke(stroke(1.8));
            g.draw(new Line2D.Double(9, 8.5, 15, 8.5));
            g.draw(new Line2D.Double(9, 12, 15, 12));
            g.draw(new Line2D.Double(9, 15.5, 13, 15.5));
        });
        m.put("camera", g -> {
            g.fill(new RoundRectangle2D.Double(2.5, 6.5, 13, 11, 4, 4));
            Path2D tri = new Path2D.Double();
            tri.moveTo(16.5, 10.6);
            tri.lineTo(21.5, 7.4);
            tri.lineTo(21.5, 16.6);
            tri.lineTo(16.5, 13.4);
            tri.closePath();
            g.fill(new Area(stroke(1.2).createStrokedShape(tri)) {{ add(new Area(tri)); }});
        });
        m.put("plus", g -> {
            g.setStroke(stroke(3.0));
            g.draw(new Line2D.Double(12, 4.5, 12, 19.5));
            g.draw(new Line2D.Double(4.5, 12, 19.5, 12));
        });
        m.put("cross", g -> {
            g.setStroke(stroke(3.0));
            g.draw(new Line2D.Double(6, 6, 18, 18));
            g.draw(new Line2D.Double(18, 6, 6, 18));
        });
        m.put("pencil", g -> {
            Path2D p = new Path2D.Double();
            p.moveTo(15.5, 3.8);
            p.lineTo(20.2, 8.5);
            p.lineTo(8.6, 20.1);
            p.lineTo(3.4, 20.6);
            p.lineTo(3.9, 15.4);
            p.closePath();
            Area a = new Area(new Area(stroke(1.0).createStrokedShape(p)));
            a.add(new Area(p));
            a.subtract(new Area(stroke(1.3).createStrokedShape(new Line2D.Double(13.2, 6.1, 17.9, 10.8))));
            g.fill(a);
        });
        m.put("back", g -> {
            g.setStroke(stroke(2.8));
            g.draw(new Line2D.Double(19, 12, 5.5, 12));
            Path2D p = new Path2D.Double();
            p.moveTo(11.5, 5.5);
            p.lineTo(5, 12);
            p.lineTo(11.5, 18.5);
            g.draw(p);
        });
        m.put("up", g -> {
            g.setStroke(stroke(3.0));
            Path2D p = new Path2D.Double();
            p.moveTo(5, 15.5);
            p.lineTo(12, 8.5);
            p.lineTo(19, 15.5);
            g.draw(p);
        });
        m.put("down", g -> {
            g.setStroke(stroke(3.0));
            Path2D p = new Path2D.Double();
            p.moveTo(5, 8.5);
            p.lineTo(12, 15.5);
            p.lineTo(19, 8.5);
            g.draw(p);
        });
        m.put("check", g -> {
            g.setStroke(stroke(3.2));
            Path2D p = new Path2D.Double();
            p.moveTo(4.5, 12.5);
            p.lineTo(9.8, 17.8);
            p.lineTo(19.5, 6.5);
            g.draw(p);
        });
        m.put("star", g -> {
            Shape s = star(12, 12.8, 10.2, 4.4);
            g.fill(s);
            g.setStroke(stroke(1.6));
            g.draw(s);
        });
        m.put("mic", g -> {
            g.fill(new RoundRectangle2D.Double(8.4, 2.5, 7.2, 12.5, 7.2, 7.2));
            g.setStroke(stroke(2.0));
            g.draw(new Arc2D.Double(5, 5.5, 14, 13, 180, 180, Arc2D.OPEN));
            g.draw(new Line2D.Double(12, 18.6, 12, 21.2));
            g.draw(new Line2D.Double(8.5, 21.2, 15.5, 21.2));
        });
        m.put("mic_off", g -> {
            Area a = new Area(new RoundRectangle2D.Double(8.4, 2.5, 7.2, 12.5, 7.2, 7.2));
            a.add(new Area(stroke(2.0).createStrokedShape(new Arc2D.Double(5, 5.5, 14, 13, 180, 180, Arc2D.OPEN))));
            a.add(new Area(stroke(2.0).createStrokedShape(new Line2D.Double(12, 18.6, 12, 21.2))));
            a.add(new Area(stroke(2.0).createStrokedShape(new Line2D.Double(8.5, 21.2, 15.5, 21.2))));
            a.subtract(new Area(stroke(4.4).createStrokedShape(new Line2D.Double(3.5, 3.5, 20.5, 20.5))));
            a.add(new Area(stroke(2.2).createStrokedShape(new Line2D.Double(3.5, 3.5, 20.5, 20.5))));
            g.fill(a);
        });
        m.put("bell", g -> {
            Path2D p = new Path2D.Double();
            p.moveTo(4, 17.5);
            p.lineTo(20, 17.5);
            p.lineTo(18, 14.5);
            p.lineTo(18, 10);
            p.curveTo(18, 6.2, 15.4, 3.6, 12, 3.6);
            p.curveTo(8.6, 3.6, 6, 6.2, 6, 10);
            p.lineTo(6, 14.5);
            p.closePath();
            g.fill(p);
            g.fill(new Ellipse2D.Double(9.6, 18.2, 4.8, 4.0));
        });
        m.put("chat", g -> {
            Area a = new Area(new RoundRectangle2D.Double(3, 4, 18, 13, 6, 6));
            Path2D tail = new Path2D.Double();
            tail.moveTo(7, 15);
            tail.lineTo(6, 21);
            tail.lineTo(12.5, 16);
            tail.closePath();
            a.add(new Area(tail));
            g.fill(a);
        });
        m.put("speaker", g -> {
            Path2D p = new Path2D.Double();
            p.moveTo(3.5, 9);
            p.lineTo(7.5, 9);
            p.lineTo(12.5, 4.5);
            p.lineTo(12.5, 19.5);
            p.lineTo(7.5, 15);
            p.lineTo(3.5, 15);
            p.closePath();
            g.fill(p);
            g.setStroke(stroke(2.0));
            g.draw(new Arc2D.Double(10, 7.5, 7, 9, -50, 100, Arc2D.OPEN));
            g.draw(new Arc2D.Double(10, 4.5, 11, 15, -50, 100, Arc2D.OPEN));
        });
        m.put("pill", g -> g.fill(new RoundRectangle2D.Double(1, 7, 22, 10, 10, 10)));
        m.put("dot", g -> g.fill(new Ellipse2D.Double(3, 3, 18, 18)));
        m.put("flip", g -> {
            g.setStroke(stroke(2.2));
            g.draw(new Arc2D.Double(4, 4, 16, 16, 20, 150, Arc2D.OPEN));
            g.draw(new Arc2D.Double(4, 4, 16, 16, 200, 150, Arc2D.OPEN));
            Path2D a1 = new Path2D.Double();
            a1.moveTo(16.5, 2.8);
            a1.lineTo(19.6, 6.7);
            a1.lineTo(14.8, 7.6);
            a1.closePath();
            g.fill(a1);
            g.fill(AffineTransform.getRotateInstance(Math.PI, 12, 12).createTransformedShape(a1));
        });
        m.put("video", g -> {
            g.setStroke(stroke(2.0));
            g.draw(new RoundRectangle2D.Double(3, 5, 18, 14, 5, 5));
            Path2D tri = new Path2D.Double();
            tri.moveTo(10, 8.8);
            tri.lineTo(15.5, 12);
            tri.lineTo(10, 15.2);
            tri.closePath();
            g.fill(tri);
        });
        m.put("missed", g -> {
            AffineTransform t = new AffineTransform();
            t.translate(1.5, 4.5);
            t.scale(0.62, 0.62);
            g.fill(t.createTransformedShape(handset()));
            g.setStroke(stroke(2.2));
            Path2D p = new Path2D.Double();
            p.moveTo(12, 3);
            p.lineTo(16.5, 8);
            p.lineTo(21, 3);
            g.draw(p);
        });
        m.put("incoming", g -> {
            AffineTransform t = new AffineTransform();
            t.translate(1.5, 6.5);
            t.scale(0.62, 0.62);
            g.fill(t.createTransformedShape(handset()));
            g.setStroke(stroke(2.2));
            g.draw(new Line2D.Double(20.5, 2.5, 14, 9));
            Path2D p = new Path2D.Double();
            p.moveTo(14, 4.5);
            p.lineTo(14, 9);
            p.lineTo(18.5, 9);
            g.draw(p);
        });
        m.put("outgoing", g -> {
            AffineTransform t = new AffineTransform();
            t.translate(1.5, 6.5);
            t.scale(0.62, 0.62);
            g.fill(t.createTransformedShape(handset()));
            g.setStroke(stroke(2.2));
            g.draw(new Line2D.Double(14, 9, 20.5, 2.5));
            Path2D p = new Path2D.Double();
            p.moveTo(16, 2.5);
            p.lineTo(20.5, 2.5);
            p.lineTo(20.5, 7);
            g.draw(p);
        });
        m.put("search", g -> {
            g.setStroke(stroke(2.4));
            g.draw(new Ellipse2D.Double(4, 4, 11.5, 11.5));
            g.setStroke(stroke(3.0));
            g.draw(new Line2D.Double(14, 14, 19.5, 19.5));
        });
        m.put("trash", g -> {
            g.fill(new RoundRectangle2D.Double(4, 5, 16, 2.6, 2, 2));
            g.fill(new RoundRectangle2D.Double(9.2, 2.6, 5.6, 3.4, 2, 2));
            Area can = new Area(new RoundRectangle2D.Double(5.6, 8.4, 12.8, 13, 3, 3));
            for (double x : new double[]{9, 12, 15}) {
                can.subtract(new Area(new RoundRectangle2D.Double(x - 0.7, 11, 1.4, 7.6, 1.4, 1.4)));
            }
            g.fill(can);
        });
        // фотоаппарат: корпус с выступом и объективом
        m.put("photo_cam", g -> {
            Area a = new Area(new RoundRectangle2D.Double(2.5, 7, 19, 13.5, 4.5, 4.5));
            a.add(new Area(new RoundRectangle2D.Double(8, 4.2, 8, 4.4, 2.4, 2.4)));
            a.subtract(new Area(new Ellipse2D.Double(6.9, 8.4, 10.2, 10.2)));
            a.add(new Area(new Ellipse2D.Double(9.3, 10.8, 5.4, 5.4)));
            g.fill(a);
        });
        // заметки: лист с линиями
        m.put("notes", g -> {
            Area a = new Area(new RoundRectangle2D.Double(4.5, 2.5, 15, 19, 4.5, 4.5));
            for (double y : new double[]{8, 12, 16}) {
                a.subtract(new Area(new RoundRectangle2D.Double(7.5, y - 0.9, y > 15 ? 6 : 9, 1.8, 1.8, 1.8)));
            }
            g.fill(a);
        });
        // галерея: цветок из лепестков
        m.put("photos", g -> {
            Area a = new Area();
            for (int k = 0; k < 6; k++) {
                double ang = k * Math.PI / 3;
                double cx = 12 + 5.2 * Math.cos(ang), cy = 12 + 5.2 * Math.sin(ang);
                a.add(new Area(new Ellipse2D.Double(cx - 3.6, cy - 3.6, 7.2, 7.2)));
            }
            a.subtract(new Area(new Ellipse2D.Double(9.6, 9.6, 4.8, 4.8)));
            g.fill(a);
        });
        m.put("folder", g -> {
            Area a = new Area(new RoundRectangle2D.Double(2.5, 7, 19, 13, 3.5, 3.5));
            a.add(new Area(new RoundRectangle2D.Double(2.5, 4.5, 8.5, 5, 3, 3)));
            g.fill(a);
        });
        // нота
        m.put("music", g -> {
            g.fill(new Ellipse2D.Double(4.6, 14.2, 7.6, 6));
            g.fill(new RoundRectangle2D.Double(10.4, 3.6, 2.4, 14, 1.2, 1.2));
            Path2D flag = new Path2D.Double();
            flag.moveTo(11.4, 3.6);
            flag.lineTo(19.4, 5.8);
            flag.lineTo(19.4, 9.6);
            flag.lineTo(11.4, 7.4);
            flag.closePath();
            g.fill(flag);
        });
        // картинка: рамка, гора и солнце
        m.put("image", g -> {
            Area a = new Area(new RoundRectangle2D.Double(2.5, 4, 19, 16, 4, 4));
            a.subtract(new Area(new RoundRectangle2D.Double(4.6, 6.1, 14.8, 11.8, 2.4, 2.4)));
            g.fill(a);
            Path2D hill = new Path2D.Double();
            hill.moveTo(4.6, 17.9);
            hill.lineTo(10, 11);
            hill.lineTo(13.4, 15);
            hill.lineTo(15.4, 12.8);
            hill.lineTo(19.4, 17.9);
            hill.closePath();
            g.fill(hill);
            g.fill(new Ellipse2D.Double(14.2, 7.6, 3.4, 3.4));
        });
        m.put("right", g -> {
            g.setStroke(stroke(3.0));
            Path2D p = new Path2D.Double();
            p.moveTo(9.5, 5);
            p.lineTo(16.5, 12);
            p.lineTo(9.5, 19);
            g.draw(p);
        });
        m.put("play", g -> {
            Path2D p = new Path2D.Double();
            p.moveTo(7.5, 4.5);
            p.lineTo(19.5, 12);
            p.lineTo(7.5, 19.5);
            p.closePath();
            g.fill(new Area(stroke(2.0).createStrokedShape(p)) {{ add(new Area(p)); }});
        });
        // компас браузера: кольцо и стрелка
        m.put("compass", g -> {
            Area a = new Area(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            a.subtract(new Area(new Ellipse2D.Double(4.6, 4.6, 14.8, 14.8)));
            Path2D n = new Path2D.Double();
            n.moveTo(16.8, 7.2);
            n.lineTo(13.4, 13.4);
            n.lineTo(7.2, 16.8);
            n.lineTo(10.6, 10.6);
            n.closePath();
            a.add(new Area(n));
            a.subtract(new Area(new Ellipse2D.Double(11.1, 11.1, 1.8, 1.8)));
            g.fill(a);
        });
        // домик
        m.put("home", g -> {
            Path2D roof = new Path2D.Double();
            roof.moveTo(12, 3.2);
            roof.lineTo(21.5, 11.6);
            roof.lineTo(19, 11.6);
            roof.lineTo(19, 20.5);
            roof.lineTo(5, 20.5);
            roof.lineTo(5, 11.6);
            roof.lineTo(2.5, 11.6);
            roof.closePath();
            Area a = new Area(roof);
            a.subtract(new Area(new RoundRectangle2D.Double(10, 14, 4, 6.6, 1.5, 1.5)));
            g.fill(a);
        });
        // булавка: закрепить телефон на экране
        m.put("pin", g -> {
            Area a = new Area(new RoundRectangle2D.Double(8, 2.5, 8, 4, 2, 2));
            Path2D body = new Path2D.Double();
            body.moveTo(9.4, 6);
            body.lineTo(14.6, 6);
            body.lineTo(15.6, 12.2);
            body.lineTo(18.4, 14.6);
            body.lineTo(5.6, 14.6);
            body.lineTo(8.4, 12.2);
            body.closePath();
            a.add(new Area(body));
            a.add(new Area(new RoundRectangle2D.Double(11, 14, 2, 8, 2, 2)));
            g.fill(a);
        });
        // повернуть телефон: лежачий телефон и дуга-стрелка
        m.put("rotate", g -> {
            Area ph = new Area(new RoundRectangle2D.Double(3, 9, 15, 9.5, 3, 3));
            ph.subtract(new Area(new RoundRectangle2D.Double(5, 11, 11, 5.5, 1.5, 1.5)));
            g.fill(ph);
            g.setStroke(stroke(2.0));
            g.draw(new Arc2D.Double(10, 2.5, 11, 11, 20, 140, Arc2D.OPEN));
            Path2D head = new Path2D.Double();
            head.moveTo(20.8, 4.2);
            head.lineTo(21.6, 9.4);
            head.lineTo(16.6, 8.0);
            head.closePath();
            g.fill(head);
        });
        // замок (защищённое соединение)
        m.put("lock", g -> {
            g.setStroke(stroke(2.4));
            g.draw(new Arc2D.Double(7.5, 3.5, 9, 10, 0, 180, Arc2D.OPEN));
            g.draw(new Line2D.Double(7.5, 8.5, 7.5, 11));
            g.draw(new Line2D.Double(16.5, 8.5, 16.5, 11));
            g.fill(new RoundRectangle2D.Double(5, 10.5, 14, 11, 3, 3));
        });
        m.put("info", g -> {
            Area a = new Area(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            a.subtract(new Area(new RoundRectangle2D.Double(10.7, 10, 2.6, 7.8, 2.6, 2.6)));
            a.subtract(new Area(new Ellipse2D.Double(10.5, 5.8, 3, 3)));
            g.fill(a);
        });
        return m;
    }

    // ------------------------------------------------------------------ корпус телефона

    /**
     * Корпус для 9-slice, 4 пикселя на единицу интерфейса, квадрат 48x48 единиц (192 px), углы 16 единиц.
     * phone_rim: металлическая кромка (оттенки серого, красится цветом рамки).
     * phone_bezel: чёрная рамка вокруг экрана, середина прозрачная.
     */
    static void phoneFrame() throws Exception {
        int k = 4, s = 48 * k;
        // кромка: кольцо между внешним контуром (радиус 12) и рамкой (отступ 2, радиус 10)
        BufferedImage rim = img(s, s);
        Graphics2D g = g(rim);
        Area ring = new Area(new RoundRectangle2D.Double(0, 0, s, s, 24 * k, 24 * k));
        ring.subtract(new Area(new RoundRectangle2D.Double(2 * k, 2 * k, s - 4 * k, s - 4 * k, 20 * k, 20 * k)));
        g.setPaint(new LinearGradientPaint(new Point2D.Double(0, 0), new Point2D.Double(s, s),
                new float[]{0f, 0.45f, 1f}, new Color[]{c(0xFFFFFFFF), c(0xFFD9D9D9), c(0xFF8E8E8E)}));
        g.fill(ring);
        // тонкий блик по внешнему краю сверху и тёмная линия снизу
        g.setClip(ring);
        g.setStroke(new BasicStroke(k * 0.6f));
        g.setPaint(new GradientPaint(0, 0, c(0xCCFFFFFF), 0, s * 0.5f, c(0x00FFFFFF)));
        g.draw(new RoundRectangle2D.Double(k * 0.3, k * 0.3, s - k * 0.6, s - k * 0.6, 24 * k, 24 * k));
        g.setPaint(new GradientPaint(0, s * 0.5f, c(0x00000000), 0, s, c(0x66000000)));
        g.draw(new RoundRectangle2D.Double(k * 0.3, k * 0.3, s - k * 0.6, s - k * 0.6, 24 * k, 24 * k));
        g.dispose();
        save(rim, "phone_rim.png");

        // рамка экрана: от отступа 2 (радиус 10) до экрана с отступом 7 (радиус 7)
        BufferedImage bez = img(s, s);
        g = g(bez);
        Area frame = new Area(new RoundRectangle2D.Double(2 * k, 2 * k, s - 4 * k, s - 4 * k, 20 * k, 20 * k));
        Area screen = new Area(new RoundRectangle2D.Double(7 * k, 7 * k, s - 14 * k, s - 14 * k, 14 * k, 14 * k));
        frame.subtract(screen);
        g.setColor(c(0xFF0A0B0D));
        g.fill(frame);
        g.setClip(frame);
        g.setStroke(new BasicStroke(k * 0.8f));
        g.setColor(c(0x26FFFFFF));
        g.draw(new RoundRectangle2D.Double(2 * k + k * 0.4, 2 * k + k * 0.4, s - 4.8 * k, s - 4.8 * k, 19 * k, 19 * k));
        g.setColor(c(0x40000000));
        g.draw(new RoundRectangle2D.Double(7 * k - k * 0.4, 7 * k - k * 0.4, s - 13.2 * k, s - 13.2 * k, 15 * k, 15 * k));
        g.dispose();
        save(bez, "phone_bezel.png");
    }

    // ------------------------------------------------------------------ обои

    static final int WW = 280, WH = 540;

    static void wallpapers() throws Exception {
        BufferedImage[] all = {sunset(), ocean(), night(), forest()};
        for (int i = 0; i < all.length; i++) save(all[i], "wallpaper" + i + ".png");
        // миниатюры со скруглёнными углами: 4 в ряд, 60x90
        int tw = 60, th = 90;
        BufferedImage thumbs = img(tw * all.length, th);
        Graphics2D g = g(thumbs);
        for (int i = 0; i < all.length; i++) {
            Shape clip = new RoundRectangle2D.Double(i * tw + 1, 1, tw - 2, th - 2, 16, 16);
            g.setClip(clip);
            double sc = Math.max((tw - 2) / (double) WW, (th - 2) / (double) WH);
            int dw = (int) Math.ceil(WW * sc), dh = (int) Math.ceil(WH * sc);
            g.drawImage(all[i].getScaledInstance(dw, dh, java.awt.Image.SCALE_SMOOTH),
                    i * tw + 1 + (tw - 2 - dw) / 2, 1 + (th - 2 - dh) / 2, null);
        }
        g.dispose();
        save(thumbs, "wallthumbs.png");
    }

    static void vertical(Graphics2D g, float[] stops, int[] cols) {
        Color[] cs = new Color[cols.length];
        for (int i = 0; i < cols.length; i++) cs[i] = c(cols[i]);
        g.setPaint(new LinearGradientPaint(0, 0, 0, WH, stops, cs));
        g.fillRect(0, 0, WW, WH);
    }

    static void glow(Graphics2D g, double cx, double cy, double r, int color) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) r, new float[]{0f, 1f},
                new Color[]{c(color), c(color & 0x00FFFFFF)}));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
    }

    static Shape ridge(Random rnd, double base, double amp, double freq, double phase) {
        Path2D p = new Path2D.Double();
        p.moveTo(0, WH);
        for (int x = 0; x <= WW; x += 4) {
            double y = base - amp * (0.55 * Math.sin(x * freq + phase) + 0.3 * Math.sin(x * freq * 2.3 + phase * 1.7)
                    + 0.15 * Math.sin(x * freq * 5.1 + phase * 0.3));
            p.lineTo(x, y);
        }
        p.lineTo(WW, WH);
        p.closePath();
        return p;
    }

    static BufferedImage sunset() {
        BufferedImage im = img(WW, WH);
        Graphics2D g = g(im);
        vertical(g, new float[]{0f, 0.45f, 0.75f, 1f}, new int[]{0xFF241046, 0xFF8E2A6B, 0xFFE8505B, 0xFFFFA45B});
        glow(g, WW * 0.62, WH * 0.66, 150, 0x88FFC371);
        g.setColor(c(0xFFFFE0A3));
        g.fill(new Ellipse2D.Double(WW * 0.62 - 34, WH * 0.66 - 34, 68, 68));
        Random r = new Random(1);
        g.setColor(c(0xCC5A1E5C));
        g.fill(ridge(r, WH * 0.74, 40, 0.021, 0.4));
        g.setColor(c(0xE6381646));
        g.fill(ridge(r, WH * 0.82, 34, 0.028, 2.1));
        g.setColor(c(0xFF1F0B2B));
        g.fill(ridge(r, WH * 0.9, 22, 0.035, 4.0));
        g.dispose();
        return im;
    }

    static BufferedImage ocean() {
        BufferedImage im = img(WW, WH);
        Graphics2D g = g(im);
        vertical(g, new float[]{0f, 0.38f, 0.42f, 1f}, new int[]{0xFF7FD3E6, 0xFFBFEFF0, 0xFF2A9D8F, 0xFF0B2E4A});
        glow(g, WW * 0.3, WH * 0.2, 120, 0x66FFFFFF);
        for (int i = 0; i < 14; i++) {
            double y = WH * 0.43 + i * i * 2.2 + i * 6;
            double amp = 2 + i * 0.6;
            Path2D p = new Path2D.Double();
            p.moveTo(0, y);
            for (int x = 0; x <= WW; x += 4) p.lineTo(x, y + Math.sin(x * 0.05 + i * 1.3) * amp);
            g.setStroke(new BasicStroke(1.2f + i * 0.12f));
            g.setColor(c(((0x30 - i) & 0xFF) << 24 | 0xFFFFFF));
            g.draw(p);
        }
        g.dispose();
        return im;
    }

    static BufferedImage night() {
        BufferedImage im = img(WW, WH);
        Graphics2D g = g(im);
        vertical(g, new float[]{0f, 0.6f, 1f}, new int[]{0xFF070A1F, 0xFF15184A, 0xFF35215F});
        glow(g, WW * 0.25, WH * 0.55, 160, 0x334B3BBF);
        glow(g, WW * 0.8, WH * 0.75, 140, 0x33B03BA6);
        Random r = new Random(7);
        for (int i = 0; i < 140; i++) {
            double x = r.nextDouble() * WW, y = r.nextDouble() * WH * 0.95;
            double s = r.nextDouble() < 0.12 ? 2.4 : (r.nextDouble() < 0.4 ? 1.5 : 1.0);
            int a = 120 + r.nextInt(135);
            if (s > 2) glow(g, x, y, 6, 0x55FFFFFF);
            g.setColor(new Color(255, 255, 255, a));
            g.fill(new Ellipse2D.Double(x - s / 2, y - s / 2, s, s));
        }
        // месяц
        Area moon = new Area(new Ellipse2D.Double(WW * 0.68, WH * 0.12, 46, 46));
        moon.subtract(new Area(new Ellipse2D.Double(WW * 0.68 + 14, WH * 0.12 - 6, 46, 46)));
        glow(g, WW * 0.68 + 18, WH * 0.12 + 23, 60, 0x40FFF4C8);
        g.setColor(c(0xFFFFF4C8));
        g.fill(moon);
        g.dispose();
        return im;
    }

    static BufferedImage forest() {
        BufferedImage im = img(WW, WH);
        Graphics2D g = g(im);
        vertical(g, new float[]{0f, 0.5f, 1f}, new int[]{0xFF9AD7C3, 0xFF3E8E6A, 0xFF0F3D2E});
        glow(g, WW * 0.5, WH * 0.3, 170, 0x55FFF8D0);
        Random r = new Random(3);
        int[] layers = {0x9A2F6E52, 0xC0215A42, 0xE6164432, 0xFF0B2A20};
        for (int l = 0; l < layers.length; l++) {
            g.setColor(c(layers[l]));
            double base = WH * (0.55 + l * 0.11);
            double h = 70 + l * 25;
            for (double x = -20 + r.nextDouble() * 20; x < WW + 20; x += 22 + l * 6 + r.nextDouble() * 14) {
                double th = h * (0.7 + r.nextDouble() * 0.5);
                double tw = th * 0.42;
                Path2D tree = new Path2D.Double();
                tree.moveTo(x, base - th);
                for (int t = 1; t <= 3; t++) {
                    double yy = base - th + th * t / 3.0;
                    double ww = tw * (0.45 + 0.2 * t);
                    tree.lineTo(x + ww / 2, yy);
                    tree.lineTo(x + ww / 5, yy);
                }
                for (int t = 3; t >= 1; t--) {
                    double yy = base - th + th * t / 3.0;
                    double ww = tw * (0.45 + 0.2 * t);
                    tree.lineTo(x - ww / 5, yy);
                    tree.lineTo(x - ww / 2, yy);
                }
                tree.closePath();
                g.fill(tree);
            }
            g.fill(new Rectangle2D.Double(0, base - 2, WW, WH - base + 2));
        }
        g.dispose();
        return im;
    }

    @SuppressWarnings("unused")
    static void composite(Graphics2D g, float a) {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
    }
}
