package dev.phonecall.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.phonecall.mixin.CameraAccessor;
import dev.phonecall.mixin.GameRendererAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Фронтальная камера, как у телефона в вытянутой руке.
 *
 * Перед обычным кадром (если пора снимать) камера игры ставится на конец руки перед лицом и смотрит на игрока,
 * мир рисуется ещё раз в тот же буфер, VideoLink забирает из него кадр, после чего камера возвращается на место
 * и игра рисует обычный кадр поверх. На экране игрока ничего не меняется: вид от первого лица остаётся.
 */
public final class FrontCamera {
    /** VideoLink просит кадр с фронтальной камеры. */
    static volatile boolean wanted = false;
    /** Идёт проход фронтальной камеры: VideoLink должен снять именно его. */
    static volatile boolean inPass = false;

    /** Сейчас рисуется кадр фронтальной камеры (для миксинов). */
    public static boolean inFrontPass() {
        return inPass;
    }
    private static boolean broken = false;

    private FrontCamera() {}

    static boolean available() {
        return !broken;
    }

    private record Pose(Vec3 pos, float yRot, float xRot, float fov) {}

    /** Объектив над кулаком: телефон держат за нижний край, камера у его верхнего края и ближе к середине тела. */
    private static final double LENS_UP = 0.26, LENS_IN = 0.10;

    /**
     * Где стоит телефон и куда он смотрит. Кулак на конце руки держит телефон за нижний край,
     * объектив у верхнего края телефона, поэтому камера двигается вместе с рукой.
     * Вблизи смотрит в лицо, издалека на игрока от головы до колен или целиком.
     */
    private static Pose pose(LocalPlayer p, float pt) {
        PhonePose.Arm arm = PhonePose.arm(p, pt);
        double reach = PhonePose.reach(Settings.zoom);
        Vec3 lens = arm.up().scale(LENS_UP).add(arm.inward().scale(LENS_IN));
        Vec3 wanted = arm.shoulder().add(arm.dir().scale(reach)).add(lens);

        // телефон не должен заходить в блоки: если по пути стена, держим его ближе (и рука в кадре короче)
        Vec3 from = p.getEyePosition(pt);
        Vec3 pos = wanted;
        double handReach = reach;
        var hit = p.level().clip(new ClipContext(from, wanted, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 dir = wanted.subtract(from);
            double len = dir.length();
            double d = Math.max(0.25, hit.getLocation().distanceTo(from) - 0.15);
            pos = len > 1.0E-4 ? from.add(dir.scale(d / len)) : from;
            handReach = reach * (len > 1.0E-4 ? d / len : 0.0);
        }
        PhonePose.selfieReach = handReach;
        // кулак с телефоном всегда под объективом: к нему модель направит руку в этом кадре
        PhonePose.selfieHand = pos.subtract(lens);

        // вблизи целимся чуть ниже глаз (голова и плечи); «средне» в грудь, как в FaceTime (от головы до колен);
        // «широко» в середину тела (весь рост). Если стена не пустила камеру, плавно переходим к «крупно».
        int zoom = Math.floorMod(Settings.zoom, 3);
        double farAim = new double[]{0.0, 1.15, 0.95}[zoom];
        float farFov = new float[]{90.0F, 66.0F, 70.0F}[zoom];
        double dist = handReach;
        double t = zoom == 0 ? 0.0 : Math.max(0.0, Math.min(1.0, (dist - 0.95) / (reach - 0.95)));
        Vec3 feet = p.getPosition(pt);
        double eyeY = p.getEyePosition(pt).y;
        double aimY = (eyeY - 0.18) * (1.0 - t) + (feet.y + farAim) * t;
        double dx = feet.x - pos.x, dy = aimY - pos.y, dz = feet.z - pos.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float yRot = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float xRot = (float) -Math.toDegrees(Math.atan2(dy, h));
        float fov = (float) (90.0 * (1.0 - t) + farFov * t);
        if (VideoLink.debugEnabled()) {
            PhoneCallClient.LOGGER.info(String.format(java.util.Locale.ROOT,
                    "PhoneCall front cam: zoom=%d reach=%.2f dist=%.2f clipped=%s camH=%.2f fwd=%.2f yRot=%.1f xRot=%.1f fov=%.0f bodyYaw=%.1f viewYaw=%.1f",
                    Settings.zoom, reach, dist, hit.getType() != HitResult.Type.MISS, pos.y - feet.y,
                    Math.sqrt((pos.x - feet.x) * (pos.x - feet.x) + (pos.z - feet.z) * (pos.z - feet.z)),
                    yRot, xRot, fov, p.yBodyRot, p.getViewYRot(pt)));
        }
        return new Pose(pos, yRot, xRot, fov);
    }

    /** Вызывается в начале GameRenderer.render(), до обычного кадра. */
    public static void beforeRender(GameRenderer gr) {
        if (!wanted || broken) return;
        wanted = false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        GameRenderState rs = gr.gameRenderState();
        if (!rs.shouldRenderLevel) return;
        Camera cam = gr.mainCamera();
        if (!cam.isInitialized()) return;

        CameraAccessor ca = (CameraAccessor) cam;
        GameRendererAccessor ga = (GameRendererAccessor) gr;
        DeltaTracker dt = mc.getDeltaTracker();
        float pt = dt.getGameTimeDeltaPartialTick(false);
        CameraType savedType = rs.optionsRenderState.cameraType;
        RenderTarget target = gr.mainRenderTarget();
        boolean moved = false;
        try {
            Pose pose = pose(player, cam.getCameraEntityPartialTicks(dt));
            moved = true;
            ca.phonecall$setPosition(pose.pos());
            ca.phonecall$setRotation(pose.yRot(), pose.xRot());
            ca.phonecall$setDetached(true); // так игра рисует и самого игрока
            ca.phonecall$setFov(pose.fov());
            ca.phonecall$prepareCullFrustum(cam.getViewRotationMatrix(new Matrix4f()), ca.phonecall$cullProjection(), pose.pos());
            ca.phonecall$setupPerspective(Camera.PROJECTION_Z_NEAR, ca.phonecall$depthFar(), pose.fov(), target.width, target.height);

            // без руки от первого лица, прицела и эффектов огня или воды на «объективе»
            rs.optionsRenderState.cameraType = CameraType.THIRD_PERSON_FRONT;
            ga.phonecall$extractCamera(dt, pt);
            mc.levelExtractor.extract(dt, cam, pt);
            LevelRenderState ls = rs.levelRenderState;
            ls.cameraRenderState.isFirstPerson = false;
            ls.playerRenderState.blockOverlay = null;
            ls.playerRenderState.waterOverlay = null;
            ls.playerRenderState.isOnFire = false;
            ls.playerRenderState.isEyeInWater = false;

            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    target.getColorTexture(), rs.guiRenderState.clearColorOverride, target.getDepthTexture(), 0.0);
            ga.phonecall$globals().update(
                    rs.windowRenderState.width,
                    rs.windowRenderState.height,
                    rs.optionsRenderState.glintStrength,
                    ls.gameTime,
                    ls.worldPartialTicks,
                    rs.optionsRenderState.menuBackgroundBlurriness,
                    ls.cameraRenderState.pos,
                    rs.optionsRenderState.textureFiltering == TextureFilteringMethod.RGSS);
            inPass = true;
            gr.renderLevel(); // внутри сработает LevelRenderEvents.END_MAIN, и VideoLink снимет кадр
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            PhoneCallClient.LOGGER.warn("PhoneCall: front camera failed, falling back to the main view", e);
            Toast.show("Фронтальная камера недоступна, включена основная");
            CallState.camMode = CallState.camMode == CallState.CamMode.FRONT ? CallState.CamMode.BACK : CallState.camMode;
        } finally {
            inPass = false;
            rs.optionsRenderState.cameraType = savedType;
            if (moved) {
                // камера и состояние мира снова как у игрока, дальше игра рисует обычный кадр
                cam.update(dt);
                ga.phonecall$extractCamera(dt, pt);
                mc.levelExtractor.extract(dt, cam, pt);
            }
        }
    }
}
