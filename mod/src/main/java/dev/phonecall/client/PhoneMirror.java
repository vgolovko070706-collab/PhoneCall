package dev.phonecall.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

/**
 * Меню телефона (PhoneScreen) на экране 3D-телефона в руке.
 *
 * Игра рисует интерфейс в две части: сначала панель предметов, чат и прочее, потом открытое меню. PhoneScreen просит
 * такое деление (как перед размытием фона), а вторая часть, то есть сам плоский телефон, рисуется не в кадр, а в свою
 * невидимую цель того же размера (GuiRendererMixin). Поэтому на мониторе плоского телефона нет, ничего не нужно
 * стирать, а экран 3D-телефона берёт из этой цели прямоугольник экрана плоского телефона.
 * Мышь над 3D-экраном пересчитывается в точку на плоском телефоне (map), и все кнопки работают как раньше.
 */
public final class PhoneMirror {
    static final Identifier ID = Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "dynamic/phone_mirror");

    /** Текстура-обёртка над целью: картинку держит сама цель, поэтому close() её не трогает. */
    private static final class TargetTexture extends AbstractTexture {
        /** Без сглаживания: пиксельный шрифт и значки меню остаются чёткими. */
        void use(RenderTarget t) {
            this.texture = t.getColorTexture();
            this.textureView = t.getColorTextureView();
            this.sampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
        }

        @Override
        public void close() {
        }
    }

    // где плоский телефон (координаты интерфейса): сам экран
    private static int scrX, scrY, scrW, scrH;
    private static boolean sourceSet = false;

    // экран 3D-телефона на мониторе (координаты интерфейса): верх-лево, верх-право, низ-право, низ-лево
    private static final float[] QUAD = new float[8];
    private static volatile long quadAt = 0;

    private static TextureTarget target;
    private static TargetTexture texture;
    private static boolean armed = false, redirected = false, hasContent = false, failed = false;
    /** Где в цели экран плоского телефона (текстурные координаты: u слева направо, v снизу вверх). */
    static float u0, u1, vTop, vBottom;

    private PhoneMirror() {}

    /** Меню телефона открыто и показывается на 3D-телефоне (вид от первого лица, настройка «в руке»). */
    public static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        if (failed || mc.player == null || !Settings.hud || !Settings.hud3d || FrontCamera.inPass) return false;
        // меню телефона открыто (K) или телефон закреплён (J) и других окон нет
        return mc.options.getCameraType().isFirstPerson() && (mc.gui.screen() instanceof PhoneScreen || PhonePin.showing());
    }

    /** Картинка уже есть (после первого кадра) и её можно рисовать. */
    public static boolean ready() {
        return active() && hasContent && texture != null;
    }

    public static Identifier texture() {
        return ID;
    }

    /** Ширина экрана к высоте. */
    public static float aspect() {
        return scrH > 0 ? scrW / (float) scrH : 0.5F;
    }

    /** PhoneScreen каждый кадр сообщает, где его экран. */
    static void setSource(int sx, int sy, int sw, int sh) {
        scrX = sx;
        scrY = sy;
        scrW = sw;
        scrH = sh;
        sourceSet = true;
    }

    // ---------------------------------------------------------------- рисование (из миксинов)

    /** Перед интерфейсом: в этом кадре телефон рисуем в свою цель (если меню открыто). */
    public static void beforeGui() {
        redirected = false;
        armed = active() && sourceSet;
        if (!armed) hasContent = false;
    }

    /** Размытие фона за меню не нужно (мир за телефоном чёткий): пропускаем, пока телефон в руке. */
    public static boolean onBlur() {
        return armed;
    }

    /** Вторая часть интерфейса (меню) рисуется сюда, а не в кадр. */
    public static RenderTarget redirect(RenderTarget main) {
        if (!armed) return main;
        try {
            GpuTexture color = main.getColorTexture();
            if (color == null) return main;
            if (target == null) {
                GpuTexture depth = main.getDepthTexture();
                target = new TextureTarget("phonecall phone menu", main.width, main.height,
                        color.getFormat(), depth != null ? depth.getFormat() : null);
            } else if (target.width != main.width || target.height != main.height) {
                target.resize(main.width, main.height);
            }
            if (texture == null) {
                texture = new TargetTexture();
                Minecraft.getInstance().getTextureManager().register(ID, texture);
            }
            texture.use(target);
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            if (target.getDepthTexture() != null) {
                encoder.clearColorAndDepthTextures(target.getColorTexture(), new Vector4f(0.0F), target.getDepthTexture(), 0.0);
            } else {
                encoder.clearColorTexture(target.getColorTexture(), new Vector4f(0.0F));
            }
            redirected = true;
            return target;
        } catch (RuntimeException e) {
            fail(e);
            return main;
        }
    }

    /** После интерфейса: запоминаем, где в цели экран плоского телефона. */
    public static void afterGui() {
        armed = false;
        if (!redirected) return;
        redirected = false;
        float w = target.width, h = target.height;
        int gs = Math.max(1, Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.guiScale);
        u0 = scrX * gs / w;
        u1 = (scrX + scrW) * gs / w;
        vTop = 1.0F - scrY * gs / h;
        vBottom = 1.0F - (scrY + scrH) * gs / h;
        hasContent = true;
        if (debugDump) {
            debugDump = false;
            dumpTarget();
        }
    }

    /** Для самотеста: сохранить цель с плоским телефоном в phone-target.png (строки снизу вверх переворачиваются). */
    static volatile boolean debugDump = false;

    private static void dumpTarget() {
        GpuTexture tex = target.getColorTexture();
        int w = target.width, h = target.height, block = tex.getFormat().blockSize();
        var buf = RenderSystem.getDevice().createBuffer(() -> "phonecall dump",
                com.mojang.renderpearl.api.buffers.GpuBuffer.USAGE_MAP_READ | com.mojang.renderpearl.api.buffers.GpuBuffer.USAGE_COPY_DST,
                (long) w * h * block);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(tex, buf, 0L, () -> {
            try (var view = buf.map(true, false)) {
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                var data = view.data();
                for (int yy = 0; yy < h; yy++) {
                    for (int xx = 0; xx < w; xx++) {
                        int p = data.getInt((yy * w + xx) * block);
                        img.setRGB(xx, h - 1 - yy, (p & 0xFF000000) | ((p & 0xFF) << 16) | (p & 0xFF00) | ((p >> 16) & 0xFF));
                    }
                }
                javax.imageio.ImageIO.write(img, "png", Minecraft.getInstance().gameDirectory.toPath().resolve("phone-target.png").toFile());
            } catch (Exception e) {
                PhoneCallClient.LOGGER.warn("PhoneCall: dump failed", e);
            } finally {
                buf.close();
            }
        }, 0, 0, 0, w, h);
    }

    private static void fail(RuntimeException e) {
        failed = true;
        hasContent = false;
        PhoneCallClient.LOGGER.warn("PhoneCall: phone menu on the 3D phone failed, the flat phone is used", e);
    }

    // ---------------------------------------------------------------- мышь

    /** FirstPersonPhoneMixin сообщает, где на мониторе экран 3D-телефона (TL, TR, BR, BL в координатах интерфейса). */
    public static void setQuad(float[] guiCorners) {
        System.arraycopy(guiCorners, 0, QUAD, 0, 8);
        quadAt = System.currentTimeMillis();
    }

    /**
     * Точка мыши на мониторе в точку на плоском телефоне. null: телефон не на 3D-экране (обычные координаты);
     * {Float.NaN, NaN}: мышь мимо 3D-экрана.
     */
    static float[] map(double mx, double my) {
        if (!ready() || System.currentTimeMillis() - quadAt > 500) return null;
        float[] uv = unitSquare(QUAD, (float) mx, (float) my);
        if (uv == null || uv[0] < 0 || uv[0] > 1 || uv[1] < 0 || uv[1] > 1) return new float[]{Float.NaN, Float.NaN};
        return new float[]{scrX + uv[0] * scrW, scrY + uv[1] * scrH};
    }

    /** Для самотеста: куда попадает центр 3D-экрана на плоском телефоне и где центр его экрана на самом деле. */
    static float[] debugCenterCheck() {
        float cx = (QUAD[0] + QUAD[2] + QUAD[4] + QUAD[6]) / 4, cy = (QUAD[1] + QUAD[3] + QUAD[5] + QUAD[7]) / 4;
        float[] m = map(cx, cy);
        if (m == null || Float.isNaN(m[0])) return null;
        PhoneCallClient.LOGGER.info(String.format(java.util.Locale.ROOT,
                "PhoneCall autotest: 3D screen corners (gui) TL %.0f,%.0f TR %.0f,%.0f BR %.0f,%.0f BL %.0f,%.0f, uv %.3f..%.3f x %.3f..%.3f",
                QUAD[0], QUAD[1], QUAD[2], QUAD[3], QUAD[4], QUAD[5], QUAD[6], QUAD[7], u0, u1, vTop, vBottom));
        return new float[]{m[0], m[1], scrX + scrW / 2f, scrY + scrH / 2f};
    }

    /**
     * Обратное перспективное отображение: точка внутри четырёхугольника (TL, TR, BR, BL) в координаты (u, v)
     * единичного квадрата (Heckbert).
     */
    static float[] unitSquare(float[] q, float x, float y) {
        double x0 = q[0], y0 = q[1], x1 = q[2], y1 = q[3], x2 = q[4], y2 = q[5], x3 = q[6], y3 = q[7];
        double sx = x0 - x1 + x2 - x3, sy = y0 - y1 + y2 - y3;
        double a, b, c = x0, d, e, f = y0, g, h;
        if (Math.abs(sx) < 1e-9 && Math.abs(sy) < 1e-9) {
            a = x1 - x0;
            b = x3 - x0;
            d = y1 - y0;
            e = y3 - y0;
            g = 0;
            h = 0;
        } else {
            double dx1 = x1 - x2, dx2 = x3 - x2, dy1 = y1 - y2, dy2 = y3 - y2;
            double den = dx1 * dy2 - dx2 * dy1;
            if (Math.abs(den) < 1e-12) return null;
            g = (sx * dy2 - dx2 * sy) / den;
            h = (dx1 * sy - sx * dy1) / den;
            a = x1 - x0 + g * x1;
            b = x3 - x0 + h * x3;
            d = y1 - y0 + g * y1;
            e = y3 - y0 + h * y3;
        }
        // обратная матрица 3x3 для [[a b c] [d e f] [g h 1]]
        double A = e - f * h, B = c * h - b, C = b * f - c * e;
        double D = f * g - d, E = a - c * g, F = c * d - a * f;
        double G = d * h - e * g, H = b * g - a * h, I = a * e - b * d;
        double w = G * x + H * y + I;
        if (Math.abs(w) < 1e-12) return null;
        return new float[]{(float) ((A * x + B * y + C) / w), (float) ((D * x + E * y + F) / w)};
    }
}
