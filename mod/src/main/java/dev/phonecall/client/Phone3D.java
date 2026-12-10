package dev.phonecall.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

/**
 * 3D-модель телефона для вида от первого лица: скруглённая «коробка» с толщиной. Металлическая рамка обходит
 * весь корпус (и углы), освещена сверху слева (светлее сверху, темнее снизу), спереди тонкий металлический ободок
 * и чёрное стекло, на стекле экран со скруглёнными углами. Центр в начале координат, экран смотрит на +Z (к игроку).
 */
public final class Phone3D {
    /** Половина ширины экрана, половина толщины корпуса, чёрная рамка вокруг экрана, металлический ободок (в блоках). */
    static final float SCREEN_HW = 0.1015F, HT = 0.0125F, BEZEL = 0.0062F, RIM = 0.0034F;
    /** Скругление углов корпуса (доля половины ширины) и число отрезков на угол. */
    private static final float ROUND = 0.36F;
    private static final int SEGS = 8;

    private static final int GLASS = 0xFF07080A, BACK = 0xFF24272D;

    private Phone3D() {}

    /** Цвет рамки: зелёная во время звонка (как у плоского телефона), иначе серебристая. */
    private static int rimColor() {
        return CallState.active() && !CallState.ending() ? 0xFF2F9A5C : 0xFFB4BBC6;
    }

    /** Что сейчас на экране: меню телефона (если открыто) или звонок. */
    public static void submit(PoseStack poseStack, SubmitNodeCollector nodes, int light, float[] outQuad) {
        if (PhoneMirror.ready()) {
            // меню из невидимой цели: только прямоугольник экрана плоского телефона
            submit(poseStack, nodes, light, PhoneMirror.texture(), PhoneMirror.aspect(),
                    PhoneMirror.u0, PhoneMirror.vTop, PhoneMirror.u1, PhoneMirror.vBottom, outQuad);
        } else {
            submit(poseStack, nodes, light, PhoneDisplay.texture(), PhoneDisplay.W / (float) PhoneDisplay.H,
                    0.0F, 0.0F, 1.0F, 1.0F, outQuad);
        }
    }

    /** Половина высоты экрана при данных пропорциях. */
    static float screenHalfHeight(float aspect) {
        return SCREEN_HW / Math.max(0.2F, aspect);
    }

    /** Глубина плоскости экрана (для пересчёта мыши). */
    public static float screenZ() {
        return HT + 0.0008F;
    }

    /**
     * Нарисовать телефон. screen: текстура экрана, aspect: ширина к высоте, uLeft/vTop/uRight/vBottom: какой кусок
     * текстуры на экране. outQuad (8 чисел или null): углы экрана в координатах позы (TL, TR, BR, BL) по x, y.
     */
    static void submit(PoseStack poseStack, SubmitNodeCollector nodes, int light, Identifier screen, float aspect,
                       float uLeft, float vTop, float uRight, float vBottom, float[] outQuad) {
        final float sw = SCREEN_HW, sh = screenHalfHeight(aspect);
        final float gw = sw + BEZEL, gh = sh + BEZEL;          // чёрное стекло
        final float hw = gw + RIM, hh = gh + RIM;              // корпус по внешнему краю
        final float r = hw * ROUND;                            // скругление корпуса
        final float gr = Math.max(0.002F, r - RIM);            // скругление стекла
        final float sr = Math.max(0.002F, gr - BEZEL);         // скругление экрана
        final int rim = rimColor();
        final float[] outer = outline(hw, hh, r), glass = outline(gw, gh, gr);

        nodes.submitCustomGeometry(poseStack, RenderTypes.text(Tex.id("phone_shape")), (pose, buf) -> {
            // боковая металлическая рамка по всему контуру (и в углах), с освещением
            int n = outer.length / 2;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float x0 = outer[2 * i], y0 = outer[2 * i + 1], x1 = outer[2 * j], y1 = outer[2 * j + 1];
                float nx = y1 - y0, ny = -(x1 - x0);           // наружная нормаль (контур против часовой)
                float len = (float) Math.sqrt(nx * nx + ny * ny);
                int c = shade(rim, nx / len, ny / len);
                solidQuad(buf, pose, x0, y0, HT, x0, y0, -HT, x1, y1, -HT, x1, y1, HT, c, light);
            }
            // передний металлический ободок между краем корпуса и стеклом: блестящая кромка
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float nx = outer[2 * j + 1] - outer[2 * i + 1], ny = -(outer[2 * j] - outer[2 * i]);
                float len = (float) Math.sqrt(nx * nx + ny * ny);
                int c = shade(lighten(rim, 28), nx / len, ny / len);
                solidQuad(buf, pose, glass[2 * i], glass[2 * i + 1], HT, outer[2 * i], outer[2 * i + 1], HT,
                        outer[2 * j], outer[2 * j + 1], HT, glass[2 * j], glass[2 * j + 1], HT, c, light);
            }
            // чёрное стекло спереди и задняя крышка
            fan(buf, pose, glass, HT + 0.0002F, GLASS, light, true);
            fan(buf, pose, outer, -HT, BACK, light, false);
            // кнопки на боках: громкость слева, питание справа (чуть выступают из рамки)
            float bx = hw + 0.0026F, bt = HT * 0.5F;
            int btn = shade(rim, -1.0F, 0.0F);
            for (float[] y : new float[][]{{hh * 0.30F, hh * 0.50F}, {hh * 0.06F, hh * 0.26F}}) {
                solidQuad(buf, pose, -bx, y[0], -bt, -bx, y[0], bt, -bx, y[1], bt, -bx, y[1], -bt, btn, light);
                solidQuad(buf, pose, -bx, y[0], bt, -hw, y[0], bt, -hw, y[1], bt, -bx, y[1], bt, lighten(btn, 20), light);
                solidQuad(buf, pose, -bx, y[1], bt, -hw, y[1], bt, -hw, y[1], -bt, -bx, y[1], -bt, lighten(btn, 30), light);
            }
            int pwr = shade(rim, 1.0F, 0.0F);
            float p0 = hh * 0.12F, p1 = hh * 0.40F;
            solidQuad(buf, pose, bx, p0, bt, bx, p0, -bt, bx, p1, -bt, bx, p1, bt, pwr, light);
            solidQuad(buf, pose, hw, p0, bt, bx, p0, bt, bx, p1, bt, hw, p1, bt, lighten(pwr, 20), light);
            solidQuad(buf, pose, hw, p1, bt, bx, p1, bt, bx, p1, -bt, hw, p1, -bt, lighten(pwr, 30), light);
        });

        // экран со скруглёнными углами: текстура натягивается по координатам точки
        final float[] scr = outline(sw, sh, sr);
        nodes.submitCustomGeometry(poseStack, RenderTypes.text(screen), (pose, buf) -> {
            float z = screenZ();
            int full = LightCoordsUtil.FULL_BRIGHT;
            int n = scr.length / 2;
            float cu = (uLeft + uRight) / 2, cv = (vTop + vBottom) / 2;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float x0 = scr[2 * i], y0 = scr[2 * i + 1], x1 = scr[2 * j], y1 = scr[2 * j + 1];
                float u0 = uLeft + (x0 + sw) / (2 * sw) * (uRight - uLeft), v0 = vTop + (sh - y0) / (2 * sh) * (vBottom - vTop);
                float u1 = uLeft + (x1 + sw) / (2 * sw) * (uRight - uLeft), v1 = vTop + (sh - y1) / (2 * sh) * (vBottom - vTop);
                buf.addVertex(pose, 0.0F, 0.0F, z).setColor(-1).setUv(cu, cv).setLight(full);
                buf.addVertex(pose, x0, y0, z).setColor(-1).setUv(u0, v0).setLight(full);
                buf.addVertex(pose, x1, y1, z).setColor(-1).setUv(u1, v1).setLight(full);
                buf.addVertex(pose, x1, y1, z).setColor(-1).setUv(u1, v1).setLight(full);
            }
        });
        if (outQuad != null) {
            outQuad[0] = -sw; outQuad[1] = sh;   // верх-лево
            outQuad[2] = sw;  outQuad[3] = sh;   // верх-право
            outQuad[4] = sw;  outQuad[5] = -sh;  // низ-право
            outQuad[6] = -sw; outQuad[7] = -sh;  // низ-лево
        }
    }

    /** Контур скруглённого прямоугольника против часовой стрелки (если смотреть с +Z): x, y по очереди. */
    private static float[] outline(float hw, float hh, float r) {
        float[] out = new float[4 * (SEGS + 1) * 2];
        float[][] centers = {{hw - r, hh - r}, {-(hw - r), hh - r}, {-(hw - r), -(hh - r)}, {hw - r, -(hh - r)}};
        int k = 0;
        for (int c = 0; c < 4; c++) {
            double start = c * Math.PI / 2;
            for (int s = 0; s <= SEGS; s++) {
                double a = start + s * (Math.PI / 2) / SEGS;
                out[k++] = centers[c][0] + (float) (Math.cos(a) * r);
                out[k++] = centers[c][1] + (float) (Math.sin(a) * r);
            }
        }
        return out;
    }

    /** Многоугольник веером из центра (каждый треугольник как четырёхугольник с повтором вершины). */
    private static void fan(VertexConsumer buf, PoseStack.Pose pose, float[] pts, float z, int color, int light, boolean front) {
        int n = pts.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            int a = front ? i : j, b = front ? j : i;
            solidQuad(buf, pose, 0.0F, 0.0F, z, pts[2 * a], pts[2 * a + 1], z, pts[2 * b], pts[2 * b + 1], z,
                    pts[2 * b], pts[2 * b + 1], z, color, light);
        }
    }

    /** Сплошной цветной четырёхугольник (берётся белая середина текстуры формы). */
    private static void solidQuad(VertexConsumer buf, PoseStack.Pose pose,
                                  float x1, float y1, float z1, float x2, float y2, float z2,
                                  float x3, float y3, float z3, float x4, float y4, float z4, int color, int light) {
        buf.addVertex(pose, x1, y1, z1).setColor(color).setUv(0.5F, 0.5F).setLight(light);
        buf.addVertex(pose, x2, y2, z2).setColor(color).setUv(0.5F, 0.5F).setLight(light);
        buf.addVertex(pose, x3, y3, z3).setColor(color).setUv(0.5F, 0.5F).setLight(light);
        buf.addVertex(pose, x4, y4, z4).setColor(color).setUv(0.5F, 0.5F).setLight(light);
    }

    /** Освещение грани с наружной нормалью (nx, ny): свет сверху слева, плюс блик на верхней кромке. */
    private static int shade(int color, float nx, float ny) {
        float lx = -0.45F, ly = 0.89F;
        float d = nx * lx + ny * ly;                       // -1..1
        float k = 0.62F + 0.38F * Math.max(0.0F, d) - 0.12F * Math.max(0.0F, -d);
        if (d > 0.92F) k += 0.12F;                         // узкий блик
        return scale(color, k);
    }

    private static int scale(int c, float k) {
        int r = Math.min(255, Math.round(((c >> 16) & 0xFF) * k));
        int g = Math.min(255, Math.round(((c >> 8) & 0xFF) * k));
        int b = Math.min(255, Math.round((c & 0xFF) * k));
        return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int lighten(int c, int add) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + add);
        int g = Math.min(255, ((c >> 8) & 0xFF) + add);
        int b = Math.min(255, (c & 0xFF) + add);
        return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
