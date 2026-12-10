package dev.phonecall.client;

/**
 * Где 3D-телефон стоит в руке от первого лица (для FirstPersonPhoneMixin).
 * Координаты в блоках относительно глаз после сдвига руки, как у карты: X наружу (вправо для правой руки, влево для левой),
 * Y вверх, Z вперёд со знаком минус. Углы в градусах.
 */
public final class PhoneView {
    /**
     * Где телефон: одинаково во время звонка и с открытым меню (K), чтобы телефон не менял размер.
     * Поднят, близко и почти не наклонён: удобно нажимать, картинка на экране ровная и чёткая.
     */
    public static final float X = 0.16F, Y = 0.10F, Z = -0.46F;
    /** Сдвиг руки, чтобы кулак держал нижний край телефона. */
    public static final float ARM_DX = -0.15F, ARM_DY = -0.06F;
    /** Наклон верхом от себя, поворот экраном к центру, крен. */
    public static final float TILT_X = -4.0F, TURN_Y = -7.0F, ROLL_Z = 0.0F;

    /**
     * Сдвиг руки, когда телефон лежит горизонтально: кулак под серединой нижнего края (а не под краем,
     * как у вертикального). Положительное X уводит руку наружу, для обеих рук одинаково.
     */
    public static final float PIN_LAND_ARM_DX = -0.228F, PIN_LAND_ARM_DY = 0.09F;
    /** Горизонтально (с открытым меню и закреплённым): слева внизу и чуть меньше, прицел свободен. */
    public static final float PIN_LAND_X = 0.16F, PIN_LAND_Y = -0.02F, PIN_LAND_Z = -0.55F;


    private PhoneView() {}

    /** Телефон повёрнут горизонтально (браузер, меню открыто или телефон закреплён). */
    public static boolean landscape() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return PhoneScreen.landscapeActive() && (mc.gui.screen() instanceof PhoneScreen || PhonePin.showing());
    }

    // настройка «Положение телефона» (Опции): шаги сдвига вправо, вверх и «дальше» (меньше)
    static final float STEP_X = 0.02F, STEP_Y = 0.02F, STEP_DIST = 0.025F;

    /** Сдвиг из настройки в координатах телефона: X со знаком стороны (вправо по экрану для обеих рук). */
    private static float userX() {
        float dx = Settings.phoneDx * STEP_X;
        return Settings.left ? -dx : dx;
    }

    public static float x() {
        // горизонтально всегда слева внизу (и с открытым меню, и закреплённым): прицел свободен
        return (landscape() ? PIN_LAND_X : X) + userX();
    }

    public static float y() {
        return (landscape() ? PIN_LAND_Y : Y) + Settings.phoneDy * STEP_Y;
    }

    public static float z() {
        return (landscape() ? PIN_LAND_Z : Z) - Settings.phoneDist * STEP_DIST;
    }

    /** Сдвиг руки по горизонтали и вертикали с учётом положения телефона. */
    public static float armDx() {
        return ARM_DX + (landscape() ? PIN_LAND_ARM_DX : 0.0F);
    }

    public static float armDy() {
        return ARM_DY + (landscape() ? PIN_LAND_ARM_DY : 0.0F);
    }

    public static float turnY() {
        return landscape() ? 0.0F : TURN_Y;
    }

    public static float tiltX() {
        return landscape() ? 0.0F : TILT_X;
    }

    public static float rollZ() {
        return landscape() ? 0.0F : ROLL_Z;
    }

    /** С какой стороны экрана телефон: как в настройке «Телефон: слева/справа» (по умолчанию слева, левой рукой). */
    public static boolean onLeft() {
        return Settings.left;
    }

    /** Виден ли сейчас 3D-телефон: идёт звонок или открыто меню (вид от первого лица, настройка «в руке»). */
    public static boolean shown() {
        return PhoneDisplay.shown() || PhoneMirror.ready();
    }
}
