package dev.phonecall.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.phonecall.client.Phone3D;
import dev.phonecall.client.PhoneMirror;
import dev.phonecall.client.PhoneView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Во время звонка в руке со стороны телефона (настройка «слева/справа») от первого лица рисуется 3D-телефон со звонком,
 * рука держит его, как карту.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonPhoneMixin {
    @Shadow
    private void renderPlayerArm(PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords,
                                 float inverseArmHeight, float attackValue, HumanoidArm arm, PlayerRenderState playerState) {
    }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void phonecall$phoneInHand(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks,
                                       float xRot, InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight,
                                       PoseStack poseStack, SubmitNodeCollector nodes, int light, CallbackInfo ci) {
        if (state.isScoping || !PhoneView.shown()) return;
        AvatarRenderState avatar = playerState.avatarRenderState;
        if (avatar == null) return;
        // телефон в руке с той стороны экрана, где он стоит в настройках; другая рука держит свой предмет как обычно
        HumanoidArm arm = PhoneView.onLeft() ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        HumanoidArm thisArm = hand == InteractionHand.MAIN_HAND ? avatar.mainArm : avatar.mainArm.getOpposite();
        if (thisArm != arm) return;
        float invert = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;

        poseStack.pushPose();
        poseStack.translate(invert * 0.125F, -0.125F, 0.0F);
        if (!avatar.isInvisible) {
            poseStack.pushPose();
            // кулак под край телефона; когда меню открыто, телефон ближе и выше, и рука вместе с ним
            poseStack.translate(invert * (PhoneView.armDx() + PhoneView.x() - PhoneView.X),
                    PhoneView.armDy() + PhoneView.y() - PhoneView.Y, PhoneView.z() - PhoneView.Z);
            poseStack.rotateDegrees(Axis.ZP, invert * 10.0F);
            renderPlayerArm(poseStack, nodes, light, inverseArmHeight, attack, arm, playerState);
            poseStack.popPose();
        }

        // телефон в кисти, как карта, только ближе к центру и стоя; при ударе качается вместе с рукой
        float sqrtAttack = Mth.sqrt(attack);
        float xSwing = Mth.sin(sqrtAttack * (float) Math.PI);
        poseStack.translate(invert * (PhoneView.x() - 0.5F * xSwing),
                PhoneView.y() + inverseArmHeight * -1.2F + 0.4F * Mth.sin(sqrtAttack * (float) (Math.PI * 2)) - 0.3F * xSwing,
                PhoneView.z() - 0.3F * Mth.sin(attack * (float) Math.PI));
        poseStack.rotateDegrees(Axis.XP, xSwing * -45.0F + PhoneView.tiltX());
        poseStack.rotateDegrees(Axis.YP, invert * (xSwing * -30.0F + PhoneView.turnY()));
        poseStack.rotateDegrees(Axis.ZP, invert * PhoneView.rollZ());
        // горизонтально: телефон на боку (против часовой), картинка на экране повёрнута в обратную сторону
        if (PhoneView.landscape()) poseStack.rotateDegrees(Axis.ZP, 90.0F);
        float[] corners = new float[8];
        Phone3D.submit(poseStack, nodes, light, corners);
        if (PhoneMirror.ready()) PhoneMirror.setQuad(toGui(poseStack.last().pose(), corners));
        poseStack.popPose();
        ci.cancel();
    }

    /** Углы экрана 3D-телефона (в координатах позы руки) в точки на мониторе в координатах интерфейса. */
    private static float[] toGui(Matrix4f pose, float[] local) {
        Minecraft mc = Minecraft.getInstance();
        var state = mc.gameRenderer.gameRenderState();
        var cam = state.levelRenderState.cameraRenderState;
        var win = state.windowRenderState;
        // рука рисуется с моделью-видом viewRotation, а поза начинается с обратного поворота: остаётся viewRotation * pose
        Matrix4f view = new Matrix4f(cam.viewRotationMatrix).mul(pose);
        float f = 1.0F / (float) Math.tan(Math.toRadians(cam.hudFov) / 2.0);
        float aspect = win.width / (float) win.height;
        float gs = Math.max(1, win.guiScale);
        float[] out = new float[8];
        for (int i = 0; i < 4; i++) {
            Vector4f p = view.transform(new Vector4f(local[2 * i], local[2 * i + 1], Phone3D.screenZ(), 1.0F));
            float depth = Math.max(1.0E-4F, -p.z);
            float ndcX = f / aspect * p.x / depth, ndcY = f * p.y / depth;
            out[2 * i] = (ndcX + 1.0F) * 0.5F * win.width / gs;
            out[2 * i + 1] = (1.0F - ndcY) * 0.5F * win.height / gs;
        }
        return out;
    }
}
