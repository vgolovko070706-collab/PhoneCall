package dev.phonecall.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Картинки из файлов (фото, свои обои) в текстурах: файл читается и уменьшается в фоне,
 * текстура создаётся в основном потоке. Пока картинка грузится, get() возвращает null.
 */
final class Pictures {
    record Pic(Identifier id, int w, int h) {}

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "phonecall-pictures");
        t.setDaemon(true);
        return t;
    });

    /** Текстура с плавным масштабированием. */
    private static final class LinearTexture extends DynamicTexture {
        LinearTexture(String label, int w, int h) {
            super(() -> label, w, h, true);
            this.sampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
        }
    }

    private static final Map<String, Pic> CACHE = new HashMap<>();
    private static final Set<String> LOADING = new HashSet<>();
    private static final Set<String> FAILED = new HashSet<>();
    private static int counter = 0;

    private Pictures() {}

    private static String key(Path file, int maxSide) {
        return file.toAbsolutePath().normalize() + "#" + maxSide;
    }

    /** Картинка, уменьшенная так, чтобы большая сторона была не больше maxSide; null, пока грузится или если файл битый. */
    static Pic get(Path file, int maxSide) {
        String k = key(file, maxSide);
        Pic p = CACHE.get(k);
        if (p != null || FAILED.contains(k) || LOADING.contains(k)) return p;
        LOADING.add(k);
        WORKER.execute(() -> {
            int[] argb = null;
            int w = 0, h = 0;
            try {
                BufferedImage src = Files.exists(file) ? ImageIO.read(file.toFile()) : null;
                if (src != null) {
                    float s = Math.min(1f, maxSide / (float) Math.max(src.getWidth(), src.getHeight()));
                    w = Math.max(1, Math.round(src.getWidth() * s));
                    h = Math.max(1, Math.round(src.getHeight() * s));
                    BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = dst.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g.drawImage(src, 0, 0, w, h, null);
                    g.dispose();
                    argb = dst.getRGB(0, 0, w, h, null, 0, w);
                }
            } catch (Exception | OutOfMemoryError e) {
                PhoneCallClient.LOGGER.warn("PhoneCall: cannot read picture " + file, e);
            }
            final int[] px = argb;
            final int fw = w, fh = h;
            Minecraft.getInstance().execute(() -> finish(k, file, px, fw, fh));
        });
        return null;
    }

    private static void finish(String k, Path file, int[] argb, int w, int h) {
        LOADING.remove(k);
        if (argb == null) {
            FAILED.add(k);
            return;
        }
        try {
            LinearTexture t = new LinearTexture("phonecall picture " + file.getFileName(), w, h);
            NativeImage img = t.getPixels();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) img.setPixel(x, y, argb[y * w + x]);
            }
            t.upload();
            Identifier id = Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "picture/" + (counter++));
            Minecraft.getInstance().getTextureManager().register(id, t);
            CACHE.put(k, new Pic(id, w, h));
        } catch (RuntimeException e) {
            FAILED.add(k);
            PhoneCallClient.LOGGER.warn("PhoneCall: cannot upload picture " + file, e);
        }
    }

    /** Забыть все текстуры этого файла (после удаления или замены). */
    static void forget(Path file) {
        String prefix = file.toAbsolutePath().normalize() + "#";
        Minecraft mc = Minecraft.getInstance();
        for (Iterator<Map.Entry<String, Pic>> it = CACHE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Pic> e = it.next();
            if (e.getKey().startsWith(prefix)) {
                mc.getTextureManager().release(e.getValue().id());
                it.remove();
            }
        }
        FAILED.removeIf(k -> k.startsWith(prefix));
    }

    /** Размер картинки без полного чтения: {ширина, высота} или null. */
    static int[] size(Path file) {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            if (in == null) return null;
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader r = readers.next();
            try {
                r.setInput(in);
                return new int[]{r.getWidth(0), r.getHeight(0)};
            } finally {
                r.dispose();
            }
        } catch (Exception e) {
            return null;
        }
    }
}
