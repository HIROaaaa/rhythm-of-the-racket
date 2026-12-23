package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses rendering (model, shadow, held items, armor, nametag, and hitbox) of the
 * concealed Mole Roulette hider during HIDE_PHASE and ATTACK_PHASE.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {

    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private <E extends Entity> void ballsports$hideMoleRouletteHider(E entity, double x, double y, double z,
                                                                     float yaw, float tickDelta,
                                                                     MatrixStack matrices,
                                                                     VertexConsumerProvider vertexConsumers,
                                                                     int light, CallbackInfo ci) {
        if (MoleRouletteClient.isEntityHidden(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderer;render(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V"))
    private void ballsports$tailPull(Entity entity, double x, double y, double z, float yaw, float delta,
                                    MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        matrices.push();
        if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.seated(entity.getId())) {
            matrices.translate(0, -entity.getHeight()*.39, 0);
        }
        if (entity instanceof net.minecraft.entity.LivingEntity) {
            io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.transform(
                    (net.minecraft.entity.LivingEntity)entity, matrices, delta, buffers, light);
        }
        float angle = io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.inversion(entity.getId());
        if (angle > 0) {
            matrices.translate(0, entity.getHeight()*.51, 0);
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(angle));
            matrices.translate(0, -entity.getHeight()*.51, 0);
        }
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderer;render(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V", shift = At.Shift.AFTER))
    private void ballsports$restoreTail(Entity entity, double x, double y, double z, float yaw, float delta,
                                    MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        matrices.pop();
        io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.finishRender(entity.getId());
    }
}
