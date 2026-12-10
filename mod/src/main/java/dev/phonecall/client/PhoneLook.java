package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLMouse;

/**
 * Поворот камеры при открытом меню телефона: пока зажата правая кнопка мыши, движение мыши поворачивает голову,
 * как в игре (та же чувствительность и инверсия). Курсор на это время прячется (относительный режим мыши SDL),
 * поэтому не упирается в край окна; после отпускания возвращается туда, где нажали.
 */
public final class PhoneLook {
    private static boolean active = false;

    private PhoneLook() {}

    public static boolean active() {
        return active;
    }

    static void start() {
        Minecraft mc = Minecraft.getInstance();
        if (active || mc.player == null || !mc.isWindowActive()) return;
        active = true;
        try {
            SDLMouse.SDL_SetWindowRelativeMouseMode(mc.getWindow().handle(), true);
        } catch (Throwable ignored) {
        }
    }

    static void stop() {
        if (!active) return;
        active = false;
        Minecraft mc = Minecraft.getInstance();
        try {
            long h = mc.getWindow().handle();
            SDLMouse.SDL_SetWindowRelativeMouseMode(h, false);
            // курсор туда, где была нажата кнопка (позицию игры мы не трогали)
            SDLMouse.SDL_WarpMouseInWindow(h, (float) mc.mouseHandler.xpos(), (float) mc.mouseHandler.ypos());
        } catch (Throwable ignored) {
        }
    }

    /** Из MouseHandler.onMove (миксин): относительное движение мыши поворачивает игрока. */
    public static void onMove(double xrel, double yrel) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        double ss = mc.options.sensitivity().get() * 0.6 + 0.2;
        double sens = ss * ss * ss * 8.0;
        double xo = xrel * sens, yo = yrel * sens;
        mc.player.turn(mc.options.invertMouseX().get() ? -xo : xo, mc.options.invertMouseY().get() ? -yo : yo);
    }

    /** Каждый тик: если меню закрыли или окно потеряло фокус, вернуть обычную мышь. */
    static void tick(Minecraft mc) {
        if (active && (!(mc.gui.screen() instanceof PhoneScreen) || !mc.isWindowActive())) stop();
    }
}
