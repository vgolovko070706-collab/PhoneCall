package dev.phonecall.client;

import java.nio.ByteBuffer;

/**
 * «Объектив телефона»: превращает кусок кадра игры в кадр видеозвонка.
 *
 * Делает то, что делает камера смартфона:
 *  - лёгкая «бочка», как у широкоугольного объектива (у фронтальной камеры сильнее);
 *  - затемнение к краям (виньетка);
 *  - чуть больше контраста и насыщенности, у фронтальной камеры тёплый оттенок;
 *  - повышение резкости, чтобы маленький кадр не выглядел мыльным.
 * Уменьшение честное: каждый пиксель кадра это среднее нескольких пикселей экрана.
 */
final class PhoneLens {
    private PhoneLens() {}

    /**
     * data: пиксели srcW x srcH (по block байт, порядок R,G,B,A), строки снизу вверх, как их отдаёт видеокарта.
     * Возвращает outW x outH в формате 0xRRGGBB, строки сверху вниз.
     */
    static int[] process(ByteBuffer data, int srcW, int srcH, int block, int outW, int outH, boolean front) {
        float barrel = front ? 0.06f : 0.03f;
        float vignette = front ? 0.32f : 0.22f;
        float aspect = outW / (float) outH;
        float rMax2 = aspect * aspect + 1f;
        float norm = 1f / (1f + barrel * rMax2);
        float foot = srcW / (float) outW;            // сколько пикселей экрана приходится на пиксель кадра
        int n = Math.max(1, Math.min(4, Math.round(foot)));

        int size = outW * outH;
        float[] rr = new float[size], gg = new float[size], bb = new float[size];
        for (int j = 0; j < outH; j++) {
            float v = 2f * (j + 0.5f) / outH - 1f;
            for (int i = 0; i < outW; i++) {
                float u = 2f * (i + 0.5f) / outW - 1f;
                float r2 = (u * aspect) * (u * aspect) + v * v;
                float f = (1f + barrel * r2) * norm;
                float cx = (u * f + 1f) * 0.5f * srcW;
                float cy = (v * f + 1f) * 0.5f * srcH;
                float sr = 0, sg = 0, sb = 0;
                for (int sy = 0; sy < n; sy++) {
                    int y = clamp((int) (cy + ((sy + 0.5f) / n - 0.5f) * foot), 0, srcH - 1);
                    int row = srcH - 1 - y; // строки в буфере снизу вверх
                    for (int sx = 0; sx < n; sx++) {
                        int x = clamp((int) (cx + ((sx + 0.5f) / n - 0.5f) * foot), 0, srcW - 1);
                        int p = data.getInt((row * srcW + x) * block);
                        sr += p & 0xFF;
                        sg += (p >> 8) & 0xFF;
                        sb += (p >> 16) & 0xFF;
                    }
                }
                float inv = 1f / (n * n);
                float t = r2 / rMax2;
                float vig = 1f - vignette * t * (float) Math.sqrt(t);
                int k = j * outW + i;
                rr[k] = sr * inv * vig;
                gg[k] = sg * inv * vig;
                bb[k] = sb * inv * vig;
            }
        }

        // цвет: контраст, насыщенность, у селфи тёплый оттенок
        float contrast = 1.07f, saturation = front ? 1.12f : 1.08f;
        float warmR = front ? 1.03f : 1f, warmB = front ? 0.97f : 1f;
        for (int k = 0; k < size; k++) {
            float r = rr[k], g = gg[k], b = bb[k];
            float lum = 0.299f * r + 0.587f * g + 0.114f * b;
            r = lum + (r - lum) * saturation;
            g = lum + (g - lum) * saturation;
            b = lum + (b - lum) * saturation;
            rr[k] = ((r - 128f) * contrast + 128f) * warmR;
            gg[k] = (g - 128f) * contrast + 128f;
            bb[k] = ((b - 128f) * contrast + 128f) * warmB;
        }

        // резкость: пиксель минус среднее соседей
        float amount = 0.38f;
        int[] out = new int[size];
        for (int j = 0; j < outH; j++) {
            int up = Math.max(0, j - 1) * outW, dn = Math.min(outH - 1, j + 1) * outW, me = j * outW;
            for (int i = 0; i < outW; i++) {
                int lf = Math.max(0, i - 1), rt = Math.min(outW - 1, i + 1);
                int k = me + i;
                int r = sharpen(rr, k, up + i, dn + i, me + lf, me + rt, amount);
                int g = sharpen(gg, k, up + i, dn + i, me + lf, me + rt, amount);
                int b = sharpen(bb, k, up + i, dn + i, me + lf, me + rt, amount);
                out[k] = (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    private static int sharpen(float[] c, int k, int a, int b, int l, int r, float amount) {
        float avg = (c[a] + c[b] + c[l] + c[r]) * 0.25f;
        return clamp(Math.round(c[k] + (c[k] - avg) * amount), 0, 255);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
