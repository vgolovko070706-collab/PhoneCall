package dev.phonecall.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ к закрытым частям камеры: фронтальная камера ставит её «на конец руки». */
@Mixin(Camera.class)
public interface CameraAccessor {
    @Invoker("setPosition")
    void phonecall$setPosition(Vec3 position);

    @Invoker("setRotation")
    void phonecall$setRotation(float yRot, float xRot);

    @Accessor("detached")
    void phonecall$setDetached(boolean detached);

    @Accessor("fov")
    void phonecall$setFov(float fov);

    @Accessor("depthFar")
    float phonecall$depthFar();

    @Invoker("setupPerspective")
    void phonecall$setupPerspective(float zNear, float zFar, float fov, float width, float height);

    @Invoker("createProjectionMatrixForCulling")
    Matrix4f phonecall$cullProjection();

    @Invoker("prepareCullFrustum")
    void phonecall$prepareCullFrustum(Matrix4fc modelViewMatrix, Matrix4f projectionMatrixForCulling, Vec3 cameraPos);
}
