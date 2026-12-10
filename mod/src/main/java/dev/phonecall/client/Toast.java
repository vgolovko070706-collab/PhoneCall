package dev.phonecall.client;

/** Короткое сообщение внизу телефона (и в окне звонка в игре), исчезает через несколько секунд. */
final class Toast {
    private static String text = "";
    private static long until = 0;

    private Toast() {}

    static void show(String s) {
        text = s == null ? "" : s;
        until = System.currentTimeMillis() + 4500;
    }

    static String current() {
        return System.currentTimeMillis() < until && !text.isEmpty() ? text : null;
    }

    static void clear() {
        until = 0;
    }
}
