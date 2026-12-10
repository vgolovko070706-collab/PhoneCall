package dev.phonecall.client;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.sounds.SoundSource;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Свои рингтоны: файлы .ogg из .minecraft/phonecall/ringtones. Звук читает декодер самой игры (JOrbisAudioStream),
 * а играет Java Sound в отдельном потоке, с громкостью «Общая» из настроек звука игры.
 */
final class Ringtones {
    private static volatile Thread thread = null;
    private static volatile boolean stop = false;
    private static volatile boolean ringing = false;
    private static volatile Path playingFile = null;
    private static boolean warned = false;
    /** Файл, который не удалось проиграть: для звонка вместо него играет стандартная мелодия. */
    private static volatile Path failed = null;

    private Ringtones() {}

    private static List<Path> cache = List.of();
    private static long cachedAt = 0;

    /** Файлы .ogg (список перечитывается не чаще раза в секунду). */
    static List<Path> list() {
        long now = System.currentTimeMillis();
        if (now - cachedAt > 1000) {
            cachedAt = now;
            cache = PhoneFiles.list(PhoneFiles.ringtones(), ".ogg");
        }
        return cache;
    }

    /** Выбранный свой рингтон, если файл есть; null значит стандартная мелодия. */
    static Path selected() {
        String name = Settings.ringtone;
        if (name == null || name.isEmpty()) return null;
        Path f = PhoneFiles.root().resolve("ringtones").resolve(name);
        return Files.isRegularFile(f) ? f : null;
    }

    static String selectedName() {
        Path f = selected();
        return f == null ? "стандартный" : PhoneFiles.baseName(f);
    }

    /** Входящий звонок: играть рингтон по кругу, пока не ответят. false: файл не играет, нужна стандартная мелодия. */
    static boolean startRinging(Path file) {
        if (file.equals(failed)) return false;
        if (ringing && file.equals(playingFile) && thread != null) return true;
        play(file, true);
        ringing = true;
        return true;
    }

    static void stopRinging() {
        if (ringing) stop();
    }

    /** Послушать в опциях (один раз). */
    static void preview(Path file) {
        failed = null;
        play(file, false);
    }

    static boolean playing(Path file) {
        return thread != null && file.equals(playingFile);
    }

    static void stop() {
        stop = true;
        ringing = false;
        playingFile = null;
        thread = null;
    }

    private static void play(Path file, boolean loop) {
        stop();
        stop = false;
        playingFile = file;
        Thread t = new Thread(() -> run(file, loop), "phonecall-ringtone");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    private static float volume() {
        try {
            return Math.max(0f, Math.min(1f, Minecraft.getInstance().options.getFinalSoundSourceVolume(SoundSource.MASTER))) * 0.9f
                    * Settings.volume / 100f;
        } catch (RuntimeException e) {
            return 0.7f;
        }
    }

    private static void run(Path file, boolean loop) {
        Thread me = Thread.currentThread();
        try {
            do {
                try (InputStream in = new BufferedInputStream(Files.newInputStream(file));
                     JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
                    AudioFormat f = ogg.getFormat();
                    AudioFormat pcm = new AudioFormat(f.getSampleRate(), 16, f.getChannels(), true, false);
                    SourceDataLine line = AudioSystem.getSourceDataLine(pcm);
                    line.open(pcm, (int) (pcm.getSampleRate() * pcm.getFrameSize() / 4)); // буфер 1/4 с
                    line.start();
                    try {
                        byte[] buf = new byte[4096];
                        int[] pos = {0};
                        float[] vol = {volume()};
                        FloatConsumer out = sample -> {
                            int v = Math.round(sample * vol[0] * 32767f);
                            v = Math.max(-32768, Math.min(32767, v));
                            buf[pos[0]] = (byte) v;
                            buf[pos[0] + 1] = (byte) (v >> 8);
                            pos[0] += 2;
                            if (pos[0] == buf.length) {
                                line.write(buf, 0, pos[0]);
                                pos[0] = 0;
                            }
                        };
                        while (!stop && thread == me && ogg.readChunk(out)) {
                            vol[0] = volume();
                        }
                        if (pos[0] > 0 && !stop && thread == me) line.write(buf, 0, pos[0]);
                        if (!stop && thread == me) line.drain();
                    } finally {
                        line.stop();
                        line.flush();
                        line.close();
                    }
                }
            } while (loop && !stop && thread == me);
        } catch (Exception | LinkageError e) {
            failed = file;
            if (!warned) {
                warned = true;
                PhoneCallClient.LOGGER.warn("PhoneCall: cannot play ringtone " + file, e);
            }
            Minecraft.getInstance().execute(() -> Toast.show("Не удалось проиграть " + file.getFileName()));
        } finally {
            if (thread == me) {
                thread = null;
                playingFile = null;
            }
        }
    }
}
