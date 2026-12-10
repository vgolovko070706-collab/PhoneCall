package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Поза «держу телефон»: рабочая рука вытянута вперёд и вверх, а камера стоит на её продолжении,
 * как на моноподе. Камера считается по формуле руки, а в кадре селфи сама рука модели наводится точно
 * на кулак под объективом, поэтому рука и камера всегда вместе.
 */
public final class PhonePose {
    private static volatile Set<Integer> raised = Set.of();
    private static volatile int localId = Integer.MIN_VALUE;

    /** Модель игрока рисуется в масштабе 15/16: плечо на 22 пикселя выше ступней и на 5 пикселей в сторону. */
    private static final double SCALE = 0.9375;
    private static final double SHOULDER_Y = 22 / 16.0 * SCALE;
    private static final double SHOULDER_X = 5 / 16.0 * SCALE;
    /** Чужим игрокам рисуем руку как при настройке «средне». */
    private static final int REMOTE_ZOOM = 1;

    private PhonePose() {}

    /** Подъём руки над горизонтом (радианы) по настройке «Камера»: крупно, средне, широко. */
    private static float lift(int zoom) {
        return new float[]{0.10F, 0.08F, 0.18F}[Math.floorMod(zoom, 3)];
    }

    /** От плеча до камеры, блоков: крупно (лицо), средне (от головы до колен, как в FaceTime), широко (в полный рост). */
    static double reach(int zoom) {
        return new double[]{0.95, 2.20, 3.00}[Math.floorMod(zoom, 3)];
    }

    /** Раз в тик: у кого из игроков рядом сейчас поднят телефон. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean call = CallState.active() && !CallState.ending();
        // «Камера» с фронтальной камерой: телефон тоже поднят для селфи
        boolean app = mc.player != null && CameraApp.active() && CameraApp.frontNow();
        if (mc.level == null || mc.player == null || (!call && !app)) {
            if (!raised.isEmpty()) raised = Set.of();
            return;
        }
        localId = mc.player.getId();
        Set<Integer> ids = new HashSet<>();
        if ((call && CallState.camMode != CallState.CamMode.OFF) || app) {
            ids.add(mc.player.getId());
            // с телефоном в руке человек стоит к нему лицом: тело поворачиваем туда же, куда смотрит голова
            mc.player.setYBodyRot(mc.player.getYHeadRot());
        }
        for (AbstractClientPlayer p : mc.level.players()) {
            if (call && p != mc.player && CallState.camOn(p.getGameProfile().name())) ids.add(p.getId());
        }
        raised = ids.isEmpty() ? Set.of() : ids;
    }

    /**
     * Углы руки модели [xRot, yRot, zRot]. pitchDeg: наклон головы, headYawRad: поворот головы относительно тела.
     * Без качания при ходьбе и «дыхания»: рука держит телефон ровно, и видео не покачивается.
     */
    private static void armAngles(float pitchDeg, float headYawRad, boolean right, int zoom, float[] out) {
        out[0] = -(float) (Math.PI / 2) - lift(zoom) + pitchDeg * Mth.DEG_TO_RAD * 0.5F;
        out[1] = (right ? -0.16F : 0.16F) + headYawRad; // кисть чуть к центру
        out[2] = 0.0F;
    }

    /** У этого игрока сейчас телефон в руке (своя камера включена или собеседник с камерой). */
    public static boolean holdsPhone(int id) {
        Set<Integer> r = raised;
        return !r.isEmpty() && r.contains(id);
    }

    /** Это мы сами. */
    public static boolean isLocal(int id) {
        return id == localId;
    }

    /**
     * В какой руке телефон: у себя как в настройке «Телефон: слева/справа» (так же, как от первого лица),
     * у других игроков в рабочей руке (их настройку мы не знаем).
     */
    public static boolean phoneInRightHand(AvatarRenderState s) {
        return s.id == localId ? !Settings.left : s.mainArm == HumanoidArm.RIGHT;
    }

    /** На сколько блоков от плеча вытянута рука в кадре своей фронтальной камеры (её ставит FrontCamera). */
    static volatile double selfieReach = 0.0;
    /** Где в мире кулак с телефоном в кадре своей фронтальной камеры: под объективом (ставит FrontCamera). */
    static volatile Vec3 selfieHand = null;

    /** Из PlayerModel.setupAnim: поднимаем рабочую руку. */
    public static void apply(HumanoidModel<?> model, AvatarRenderState s) {
        Set<Integer> r = raised;
        if (r.isEmpty() || s.isSpectator || !r.contains(s.id)) return;
        boolean right = phoneInRightHand(s);
        ModelPart arm = right ? model.rightArm : model.leftArm;
        // В кадре своей фронтальной камеры рука наводится прямо на кулак под объективом и дотягивается до него,
        // поэтому она всегда идёт к камере, как на настоящем селфи, как бы игрок ни поворачивался.
        if (FrontCamera.inPass && s.id == localId) {
            Vec3 hand = selfieHand;
            if (hand != null && aimAt(arm, s, hand)) return;
        }
        int zoom = s.id == localId ? Settings.zoom : REMOTE_ZOOM;
        float[] a = new float[3];
        armAngles(s.xRot, s.yRot * Mth.DEG_TO_RAD, right, zoom, a);
        arm.xRot = a[0];
        arm.yRot = a[1];
        arm.zRot = a[2];
        // для всех остальных (и в обычном кадре) рука обычной длины, а телефон у неё в кулаке
        arm.yScale = 1.0F;
    }

    /**
     * Направить руку модели из её плеча в точку мира и вытянуть до неё. Обратный путь той же цепочки, что у
     * LivingEntityRenderer.submit: позиция, scale, поворот тела (180 - bodyRot), отражение (-1, -1, 1),
     * масштаб игрока 15/16 и сдвиг на 1.501 вниз. Рука в своих координатах смотрит по +Y (вниз), её поворот ZYX.
     */
    private static boolean aimAt(ModelPart arm, AvatarRenderState s, Vec3 world) {
        if (s.swimAmount > 0.0F || s.isFallFlying || s.hasPose(net.minecraft.world.entity.Pose.SLEEPING) || s.scale <= 0.0F) {
            return false;
        }
        double ox = 0.0, oy = s.isCrouching ? s.scale * -2.0 / 16.0 : 0.0, oz = 0.0;
        if (s.passengerOffset != null) {
            ox += s.passengerOffset.x;
            oy += s.passengerOffset.y;
            oz += s.passengerOffset.z;
        }
        double wx = (world.x - s.x - ox) / s.scale, wy = (world.y - s.y - oy) / s.scale, wz = (world.z - s.z - oz) / s.scale;
        double a = Math.toRadians(-(180.0 - s.bodyRot));
        double cos = Math.cos(a), sin = Math.sin(a);
        double rx = wx * cos + wz * sin, rz = -wx * sin + wz * cos;
        double px = -rx / SCALE, py = -wy / SCALE + 1.501, pz = rz / SCALE;
        double tx = px - arm.x / 16.0, ty = py - arm.y / 16.0, tz = pz - arm.z / 16.0;
        double len = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (len < 1.0E-3) return false;
        tx /= len;
        ty /= len;
        tz /= len;
        arm.xRot = (float) -Math.acos(Math.max(-1.0, Math.min(1.0, ty)));
        arm.yRot = (float) Math.atan2(-tx, -tz);
        arm.zRot = 0.0F;
        // от плеча до конца кулака у модели 10 пикселей
        arm.yScale = (float) Math.max(1.0, len / (10.0 / 16.0));
        return true;
    }

    /** Плечо, направление руки, «верх» телефона и направление к середине тела в мире (для камеры). */
    record Arm(Vec3 shoulder, Vec3 dir, Vec3 up, Vec3 inward) {}

    static Arm arm(LocalPlayer p, float pt) {
        boolean right = !Settings.left; // своя рука с телефоном, как от первого лица
        // те же величины, что берёт модель (LivingEntityRenderer): сглаженные повороты тела и головы и наклон головы.
        // Взгляд камеры поворачивается каждый кадр, а голова модели 20 раз в секунду, поэтому брать взгляд нельзя:
        // при быстром повороте рука уходила бы от телефона.
        float bodyYaw = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
        float headYaw = Mth.rotLerp(pt, p.yHeadRotO, p.yHeadRot);
        float headRel = Mth.wrapDegrees(headYaw - bodyYaw) * Mth.DEG_TO_RAD;
        float[] a = new float[3];
        armAngles(p.getXRot(pt), headRel, right, Settings.zoom, a);
        // xRot = -90° значит «вперёд», меньше — выше; yRot больше нуля поворачивает вправо
        double lift = -a[0] - Math.PI / 2;
        float yaw = bodyYaw + a[1] / Mth.DEG_TO_RAD;
        Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
        Vec3 dir = forward.scale(Math.cos(lift)).add(0.0, Math.sin(lift), 0.0);
        Vec3 rightV = Vec3.directionFromRotation(0.0F, bodyYaw + 90.0F);
        Vec3 side = rightV.scale(right ? SHOULDER_X : -SHOULDER_X);
        Vec3 shoulder = p.getPosition(pt).add(0.0, SHOULDER_Y - (p.isCrouching() ? 0.25 : 0.0), 0.0).add(side);
        // «верх» телефона: поперёк руки в вертикальной плоскости; к середине тела: от рабочей руки к другой
        Vec3 up = forward.scale(-Math.sin(lift)).add(0.0, Math.cos(lift), 0.0);
        Vec3 inward = rightV.scale(right ? -1.0 : 1.0);
        return new Arm(shoulder, dir, up, inward);
    }
}
