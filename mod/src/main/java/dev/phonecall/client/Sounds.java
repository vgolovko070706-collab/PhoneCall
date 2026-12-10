package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Звуки телефона: мелодия входящего, гудки, «соединено», «отбой». Выключаются в опциях. */
final class Sounds {
    private static int ringTick = 0;
    private static int beepTick = 0;

    private Sounds() {}

    private static void play(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float pitch, float volume) {
        float k = Settings.volume / 100f; // «Громкость → Звонок и звуки»
        if (!Settings.sounds || k <= 0f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound.value(), pitch, volume * k));
    }

    /** Каждый тик клиента: мелодия входящего и гудки, пока вам не ответили. */
    static void tick() {
        if (Incoming.pending() != null) {
            // свой рингтон из папки ringtones (.ogg), если выбран и играет
            java.nio.file.Path custom = Settings.sounds ? Ringtones.selected() : null;
            if (custom != null && Ringtones.startRinging(custom)) return;
            // мелодия: три ноты каждые 2 секунды
            int t = ringTick++ % 40;
            if (t == 0) play(SoundEvents.NOTE_BLOCK_PLING, 1.19f, 0.55f);
            else if (t == 4) play(SoundEvents.NOTE_BLOCK_PLING, 1.5f, 0.55f);
            else if (t == 8) play(SoundEvents.NOTE_BLOCK_PLING, 1.78f, 0.55f);
        } else {
            ringTick = 0;
            Ringtones.stopRinging();
        }
        boolean waiting = CallState.active() && !CallState.ending() && CallState.outgoing && CallState.connectedMs == 0;
        if (waiting) {
            // длинный гудок каждые 3 секунды
            if (beepTick++ % 60 == 0) play(SoundEvents.NOTE_BLOCK_BELL, 0.75f, 0.35f);
        } else {
            beepTick = 0;
        }
    }

    static void connected() {
        play(SoundEvents.NOTE_BLOCK_CHIME, 1.3f, 0.5f);
    }

    static void hangup() {
        play(SoundEvents.NOTE_BLOCK_BELL, 0.6f, 0.4f);
    }

    /** Затвор камеры. */
    static void shutter() {
        play(SoundEvents.UI_BUTTON_CLICK, 1.8f, 0.5f);
        play(SoundEvents.UI_BUTTON_CLICK, 1.3f, 0.35f);
    }

    /** «Проверить» в опциях громкости: свой рингтон (если выбран) или три ноты стандартной мелодии. */
    static void test() {
        java.nio.file.Path custom = Ringtones.selected();
        if (custom != null) {
            Ringtones.preview(custom);
            return;
        }
        play(SoundEvents.NOTE_BLOCK_PLING, 1.19f, 0.55f);
        play(SoundEvents.NOTE_BLOCK_PLING, 1.5f, 0.45f);
        play(SoundEvents.NOTE_BLOCK_PLING, 1.78f, 0.4f);
    }

    static void click() {
        play(SoundEvents.UI_BUTTON_CLICK, 1.0f, 0.25f);
    }
}
