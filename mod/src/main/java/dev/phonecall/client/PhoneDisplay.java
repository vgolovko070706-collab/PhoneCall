package dev.phonecall.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Экран 3D-телефона в руке: картинка звонка, которая рисуется на процессоре (Java2D) и загружается в текстуру.
 * Видео собеседника на весь экран, сверху часы, имя и время, справа окно «вы», внизу кнопки, как в FaceTime.
 */
final class PhoneDisplay {
    /** Те же пропорции, что у экрана телефона в меню (140 x 270 у PhoneScreen): 3D-телефон в звонке и в меню одного размера. */
    static final int W = 252, H = 486;
    /** Картинка рисуется в полтора раза подробнее (вёрстка в координатах W x H), чтобы экран был чётким. */
    private static final float S = 1.5F;
    static final int TW = 378, TH = 729;


    static final Identifier ID = Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "dynamic/phone_screen");

    private static final class ScreenTexture extends DynamicTexture {
        ScreenTexture() {
            super(() -> "phonecall phone screen", TW, TH, true);
            this.sampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
        }

        void put(int[] argb) {
            NativeImage img = getPixels();
            for (int y = 0; y < TH; y++) {
                int row = y * TW;
                for (int x = 0; x < TW; x++) img.setPixel(x, y, argb[row + x]);
            }
            upload();
        }
    }

    private static ScreenTexture texture;
    private static final BufferedImage CANVAS = new BufferedImage(TW, TH, BufferedImage.TYPE_INT_ARGB);
    private static final int[] PIXELS = new int[TW * TH];
    private static long lastDraw = 0;
    private static boolean failed = false;

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final String FONT = pickFont();
    private static BufferedImage glyphs;
    private static final Map<String, BufferedImage> TINTED = new HashMap<>();

    private PhoneDisplay() {}

    /** Показывать ли 3D-телефон в руке: идёт звонок, вид от первого лица, настройка включена, меню не открыто. */
    static boolean shown() {
        Minecraft mc = Minecraft.getInstance();
        if (failed || mc.player == null || !CallState.active() || !Settings.hud || !Settings.hud3d) return false;
        if (!mc.options.getCameraType().isFirstPerson()) return false;
        var screen = mc.gui.screen();
        return screen == null || screen instanceof ChatScreen;
    }

    /** Текстура экрана (создаётся при первом обращении). */
    static Identifier texture() {
        if (texture == null) {
            texture = new ScreenTexture();
            Minecraft.getInstance().getTextureManager().register(ID, texture);
            draw();
        }
        return ID;
    }

    /** Каждый тик: перерисовать экран, если телефон виден. */
    static void tick() {
        if (!shown() || texture == null) return;
        long now = System.currentTimeMillis();
        if (now - lastDraw < 45) return;
        lastDraw = now;
        draw();
    }

    static void reset() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(ID);
            texture = null;
        }
    }

    // ---------------------------------------------------------------- рисование

    private static void draw() {
        try {
            Graphics2D g = CANVAS.createGraphics();
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0, 0, TW, TH);
            g.setComposite(AlphaComposite.SrcOver);
            g.scale(S, S); // вёрстка в координатах W x H, картинка в полтора раза подробнее
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            // углы скругляет сама геометрия экрана в Phone3D, здесь прямоугольник
            g.setClip(0, 0, W, H);
            paint(g);
            g.dispose();
            CANVAS.getRGB(0, 0, TW, TH, PIXELS, 0, TW);
            texture.put(PIXELS);
        } catch (RuntimeException | Error e) {
            failed = true;
            PhoneCallClient.LOGGER.warn("PhoneCall: 3D phone screen failed, falling back to the flat window", e);
        }
    }

    private static void paint(Graphics2D g) {
        List<CallState.Member> others = new ArrayList<>(CallState.otherMembers());
        boolean direct = CallState.type == CallState.Type.DIRECT && others.size() == 1;
        CallState.Member peer = direct ? others.get(0) : null;

        // фон: видео собеседника на весь экран или тёмный градиент с аватаром
        VideoLink.Frame remote = peer != null ? VideoLink.remoteFrame(peer.nick) : null;
        if (remote != null) {
            cover(g, remote, 0, 0, W, H);
        } else {
            g.setPaint(new GradientPaint(0, 0, new Color(0x26303F), 0, H, new Color(0x07090C)));
            g.fillRect(0, 0, W, H);
            if (direct) {
                avatar(g, peer.nick, W / 2, 228, 92);
            } else {
                groupTiles(g, others);
            }
        }

        // затемнение сверху и снизу, чтобы текст читался на любом видео
        g.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 175), 0, 150, new Color(0, 0, 0, 0)));
        g.fillRect(0, 0, W, 150);
        g.setPaint(new GradientPaint(0, H - 190, new Color(0, 0, 0, 0), 0, H, new Color(0, 0, 0, 190)));
        g.fillRect(0, H - 190, W, 190);

        statusBar(g);

        // имя и состояние
        String title = direct ? Contacts.displayName(peer.nick) : "Групповой звонок";
        text(g, title, W / 2, 82, 25, Font.BOLD, Color.WHITE, W - 36);
        String status;
        Color statusColor;
        if (CallState.ending()) {
            status = CallState.endText;
            statusColor = new Color(0xFF8A8A);
        } else if (direct) {
            switch (peer.st) {
                case RINGING -> {
                    status = "Набираем" + ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
                    statusColor = new Color(0xFFD66B);
                }
                case IN_CALL -> {
                    status = CallState.elapsed() + (remote == null && peer.cam ? " · видео..." : "");
                    statusColor = new Color(0xD8F5E0);
                }
                default -> {
                    status = CallState.statusLine(peer);
                    statusColor = new Color(0xC8CDD5);
                }
            }
        } else {
            status = CallState.elapsed() + " · " + (others.size() + 1) + " участн.";
            statusColor = new Color(0xD8F5E0);
        }
        text(g, status, W / 2, 108, 16, Font.PLAIN, statusColor, W - 36);

        // окно «вы» справа сверху
        if (CallState.camMode != CallState.CamMode.OFF && !CallState.ending()) {
            int sw = 74, sh = 100, sx = W - sw - 14, sy = 128;
            float arc = 22;
            // мягкая тень: несколько полупрозрачных слоёв, чуть ниже окна
            for (int i = 7; i >= 1; i--) {
                g.setColor(new Color(0, 0, 0, 12));
                g.fill(new RoundRectangle2D.Float(sx - i * 0.8f, sy + 3 - i * 0.8f, sw + i * 1.6f, sh + i * 1.6f,
                        arc + i * 1.6f, arc + i * 1.6f));
            }
            RoundRectangle2D box = new RoundRectangle2D.Float(sx, sy, sw, sh, arc, arc);
            VideoLink.Frame self = VideoLink.localFrame();
            g.drawImage(roundedVideo(self, sw, sh, arc), sx, sy, sw, sh, null);
            g.setStroke(new BasicStroke(2.0f));
            g.setColor(new Color(255, 255, 255, 225));
            g.draw(box);
            if (CallSync.videoAvailable()) {
                g.setColor(new Color(0xED4245));
                g.fill(new Ellipse2D.Float(sx + sw - 16, sy + 8, 8, 8));
            }
        }

        if (CallState.ending()) return;

        // кнопки внизу на полупрозрачной подложке
        boolean camOn = CallState.camMode != CallState.CamMode.OFF;
        g.setColor(new Color(0, 0, 0, 105));
        g.fill(new RoundRectangle2D.Float(18, H - 104, W - 36, 66, 66, 66));
        List<String[]> buttons = new ArrayList<>();
        buttons.add(new String[]{"camera", camOn ? "3BA55D" : "3A3D44"});
        if (camOn) buttons.add(new String[]{"flip", "5865F2"});
        buttons.add(new String[]{"hangup", "ED4245"});
        int step = (W - 36) / buttons.size();
        for (int i = 0; i < buttons.size(); i++) {
            int cx = 18 + step * i + step / 2, cy = H - 71;
            g.setColor(new Color(Integer.parseInt(buttons.get(i)[1], 16)));
            g.fill(new Ellipse2D.Float(cx - 24, cy - 24, 48, 48));
            icon(g, buttons.get(i)[0], cx - 13, cy - 13, 26);
        }
        text(g, "K  открыть телефон", W / 2, H - 116, 13, Font.PLAIN, new Color(255, 255, 255, 190), W - 40);

        // полоска «домой»
        g.setColor(new Color(255, 255, 255, 220));
        g.fill(new RoundRectangle2D.Float(W / 2f - 52, H - 16, 104, 6, 6, 6));
    }

    private static void statusBar(Graphics2D g) {
        g.setFont(new Font(FONT, Font.BOLD, 16));
        g.setColor(Color.WHITE);
        g.drawString(LocalTime.now().format(HM), 30, 34);
        // «чёлка»
        g.setColor(Color.BLACK);
        g.fill(new RoundRectangle2D.Float(W / 2f - 42, 14, 84, 26, 26, 26));
        g.setColor(new Color(0x1B2A4A));
        g.fill(new Ellipse2D.Float(W / 2f + 22, 21, 11, 11));
        // сеть и батарея
        for (int i = 0; i < 4; i++) {
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Float(W - 86 + i * 6, 34 - (i + 1) * 4, 4, (i + 1) * 4, 2, 2));
        }
        g.setColor(new Color(255, 255, 255, 140));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(new RoundRectangle2D.Float(W - 54, 21, 26, 13, 5, 5));
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(W - 52, 23, 19, 9, 3, 3));
        g.fill(new RoundRectangle2D.Float(W - 27, 25, 2.5f, 5, 1, 1));
    }

    /** Плитки участников группового звонка (без видео): кружок с буквой, имя и состояние. */
    private static void groupTiles(Graphics2D g, List<CallState.Member> others) {
        int cols = 2, tw = 104, gap = 12, y0 = 150;
        int rows = Math.max(1, (Math.min(6, others.size()) + 1) / 2);
        int th = Math.max(60, Math.min(118, (H - 112 - y0 - gap * (rows - 1)) / rows)); // над кнопками
        int x0 = (W - cols * tw - gap) / 2;
        for (int i = 0; i < Math.min(6, others.size()); i++) {
            CallState.Member m = others.get(i);
            int x = x0 + (i % cols) * (tw + gap), y = y0 + (i / cols) * (th + gap);
            RoundRectangle2D tile = new RoundRectangle2D.Float(x, y, tw, th, 24, 24);
            g.setColor(new Color(255, 255, 255, 28));
            g.fill(tile);
            VideoLink.Frame f = VideoLink.remoteFrame(m.nick);
            if (f != null) {
                g.drawImage(roundedVideo(f, tw, th, 24), x, y, tw, th, null);
            } else {
                avatar(g, m.nick, x + tw / 2, y + 46, 54);
            }
            text(g, Contacts.displayName(m.nick), x + tw / 2, y + th - 24, 14, Font.BOLD, Color.WHITE, tw - 10);
            text(g, m.st == CallState.St.IN_CALL ? "в звонке" : CallState.statusLine(m), x + tw / 2, y + th - 8, 12,
                    Font.PLAIN, new Color(0xC8CDD5), tw - 10);
        }
    }

    // ---------------------------------------------------------------- помощники

    /** Кадр видео заполняет прямоугольник целиком (лишнее обрезается), с плавным масштабированием. */
    private static void cover(Graphics2D g, VideoLink.Frame f, int x, int y, int w, int h) {
        BufferedImage img = new BufferedImage(f.w(), f.h(), BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, f.w(), f.h(), f.rgb(), 0, f.w());
        float s = Math.max(w / (float) f.w(), h / (float) f.h());
        int sw = Math.round(w / s), sh = Math.round(h / s);
        int sx1 = (f.w() - sw) / 2, sy1 = (f.h() - sh) / 2;
        int sx2 = sx1 + sw;
        if (f.mirrored()) {
            int t = sx1;
            sx1 = sx2;
            sx2 = t;
        }
        g.drawImage(img, x, y, x + w, y + h, sx1, sy1, sx2, sy1 + sh, null);
    }

    /**
     * Окно «вы» со сглаженными скруглёнными углами: кадр рисуется в отдельную картинку в пикселях текстуры
     * через маску (AlphaComposite.SrcIn), поэтому края углов плавные и видео не торчит за рамку.
     */
    private static BufferedImage roundedVideo(VideoLink.Frame f, int w, int h, float arc) {
        int pw = Math.round(w * S), ph = Math.round(h * S);
        BufferedImage out = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
        Graphics2D t = out.createGraphics();
        t.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        t.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        t.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        t.setColor(new Color(0x0F2A3A));
        t.fill(new RoundRectangle2D.Float(0, 0, pw, ph, arc * S, arc * S));
        if (f != null) {
            t.setComposite(AlphaComposite.SrcAtop);
            t.scale(S, S);
            cover(t, f, 0, 0, w, h);
        }
        t.dispose();
        return out;
    }

    private static final int[] AVATAR_COLORS = {0x5865F2, 0x3BA55D, 0xED4245, 0xFAA61A, 0x9B59B6, 0x1ABC9C, 0xE67E22};

    /** Кружок с первой буквой ника, как у контактов в телефоне. */
    private static void avatar(Graphics2D g, String nick, int cx, int cy, int d) {
        int color = AVATAR_COLORS[Math.floorMod(nick.toLowerCase().hashCode(), AVATAR_COLORS.length)];
        g.setColor(new Color(color));
        g.fill(new Ellipse2D.Float(cx - d / 2f, cy - d / 2f, d, d));
        String letter = nick.isEmpty() ? "?" : nick.substring(0, 1).toUpperCase();
        text(g, letter, cx, cy + d * 0.18f, Math.round(d * 0.5f), Font.BOLD, Color.WHITE, d);
    }

    /** Строка по центру (baseline y), не шире maxW: лишнее заменяется на «…». */
    private static void text(Graphics2D g, String s, float cx, float y, int size, int style, Color color, int maxW) {
        g.setFont(new Font(FONT, style, size));
        FontMetrics fm = g.getFontMetrics();
        String t = s;
        if (fm.stringWidth(t) > maxW) {
            while (t.length() > 1 && fm.stringWidth(t + "…") > maxW) t = t.substring(0, t.length() - 1);
            t = t + "…";
        }
        g.setColor(new Color(0, 0, 0, 90));
        g.drawString(t, cx - fm.stringWidth(t) / 2f + 1, y + 1);
        g.setColor(color);
        g.drawString(t, cx - fm.stringWidth(t) / 2f, y);
    }

    /** Белый значок из атласа glyphs_hi.png (порядок как в Icons.NAMES). */
    private static void icon(Graphics2D g, String name, int x, int y, int size) {
        BufferedImage tinted = TINTED.computeIfAbsent(name, PhoneDisplay::loadIcon);
        if (tinted != null) g.drawImage(tinted, x, y, size, size, null);
    }

    private static BufferedImage loadIcon(String name) {
        try {
            if (glyphs == null) {
                try (InputStream in = PhoneDisplay.class.getResourceAsStream("/assets/phonecall/textures/gui/glyphs_hi.png")) {
                    if (in == null) return null;
                    glyphs = ImageIO.read(in);
                }
            }
            int index = Arrays.asList(Icons.NAMES).indexOf(name);
            if (index < 0) return null;
            int cell = glyphs.getWidth() / 8;
            BufferedImage src = glyphs.getSubimage((index % 8) * cell, (index / 8) * cell, cell, cell);
            BufferedImage out = new BufferedImage(cell, cell, BufferedImage.TYPE_INT_ARGB);
            for (int yy = 0; yy < cell; yy++) {
                for (int xx = 0; xx < cell; xx++) {
                    int a = (src.getRGB(xx, yy) >>> 24) & 0xFF;
                    out.setRGB(xx, yy, (a << 24) | 0xFFFFFF);
                }
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static String pickFont() {
        try {
            List<String> have = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
            for (String f : new String[]{"Segoe UI", "Arial", "Helvetica"}) {
                if (have.contains(f)) return f;
            }
        } catch (Throwable ignored) {
        }
        return Font.SANS_SERIF;
    }
}
