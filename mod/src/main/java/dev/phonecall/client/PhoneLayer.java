package dev.phonecall.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Телефон в руке игрока, у которого включена камера: ладонь держит его за нижний край, экран смотрит на игрока,
 * задняя крышка с камерой наружу. Рисуется в системе координат руки, поэтому двигается вместе с ней.
 */
final class PhoneLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "textures/entity/phone.png");

    /**
     * Коробка 4 x 1 x 6 пикселей в координатах руки: по оси руки (Y) толщина, вверх (-Z) высота, поперёк (X) ширина.
     * Кулак кончается на Y = 10, телефон чуть заходит в него нижней частью (Z от -5 до 1), как будто его сжимают.
     */
    private static final ModelPart RIGHT = build(-3.0F);
    private static final ModelPart LEFT = build(-1.0F);

    PhoneLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
        super(renderer);
    }

    private static ModelPart build(float x0) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("phone",
                CubeListBuilder.create().texOffs(0, 0).addBox(x0, 9.4F, -5.0F, 4.0F, 1.0F, 6.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 32).bakeRoot();
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector nodes, int light, AvatarRenderState state, float yRot, float xRot) {
        if (state.isInvisible || !PhonePose.holdsPhone(state.id)) return;
        // в кадре своей фронтальной камеры телефон за объективом, его не видно
        if (FrontCamera.inPass && PhonePose.isLocal(state.id)) return;
        boolean right = PhonePose.phoneInRightHand(state);
        poseStack.pushPose();
        getParentModel().translateToHand(state, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, poseStack);
        nodes.submitModelPart(right ? RIGHT : LEFT, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, null);
        poseStack.popPose();
    }
}
