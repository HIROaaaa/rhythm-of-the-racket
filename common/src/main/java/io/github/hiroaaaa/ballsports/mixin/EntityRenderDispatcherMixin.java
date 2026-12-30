package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.TailPoseGuard;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerPlayerAnimator;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses rendering of the concealed Mole Roulette hider during HIDE_PHASE and ATTACK_PHASE,
 * and applies balanced MatrixStack/PoseStack transforms for Mole Roulette resolve animations.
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
        if (MoleRouletteClient.isEntityHidden(entity)
                && !MoleRouletteClient.isSpectatingMachineOf(entity)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "shouldRender(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Frustum;DDD)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private <E extends Entity> void ballsports$keepAnimatingEntityVisible(E entity,
                                                                           Frustum frustum,
                                                                           double x, double y, double z,
                                                                           CallbackInfoReturnable<Boolean> cir) {
        if (entity != null && MoleRouletteClientAnimator.performing(entity.getId())) {
            cir.setReturnValue(true);
        }
    }

    @ModifyVariable(
            method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private int ballsports$holeOpenAirLight(int light, Entity entity) {
        return MoleRouletteClientAnimator.overrideLight(entity, light);
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderer;render(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V"))
    private void ballsports$tailPull(Entity entity, double x, double y, double z, float yaw, float delta,
                                     MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        if (entity == null || matrices == null) {
            return;
        }
        final int entityId = entity.getId();
        boolean holdingStick = entity instanceof LivingEntity && ((LivingEntity) entity).getMainHandStack().getItem()
                instanceof io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
        if (holdingStick && entity instanceof net.minecraft.client.network.AbstractClientPlayerEntity) {
            io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator.captureFrame(entityId, matrices);
        }
        final SoccerAnimationState.Pose pose = holdingStick ? null : SoccerPlayerAnimator.rootPose(entity, delta);
        final boolean shouldPush = pose != null || MoleRouletteClientAnimator.tracked(entityId);
        TailPoseGuard.enter(
                entityId,
                matrices,
                shouldPush,
                matrices::push,
                matrices::pop,
                () -> {
                    if (pose != null) {
                        SoccerPlayerAnimator.applyRoot((LivingEntity) entity, matrices, pose);
                        return;
                    }
                    if (MoleRouletteClientAnimator.seated(entityId)) {
                        matrices.translate(0, -entity.getHeight() * 0.39, 0);
                    }
                    if (entity instanceof LivingEntity) {
                        MoleRouletteClientAnimator.transform(
                                (LivingEntity) entity, matrices, delta, buffers, light);
                    }
                },
                () -> MoleRouletteClientAnimator.finishRender(entityId));
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderer;render(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V", shift = At.Shift.AFTER))
    private void ballsports$restoreTail(Entity entity, double x, double y, double z, float yaw, float delta,
                                        MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        if (entity == null || matrices == null) {
            return;
        }
        final int entityId = entity.getId();
        io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator.releaseFrame(entityId);
        TailPoseGuard.exit(entityId, matrices, () -> MoleRouletteClientAnimator.finishRender(entityId));
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("RETURN"))
    private void ballsports$unwindTailOnReturn(Entity entity, double x, double y, double z, float yaw, float delta,
                                               MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        if (entity == null || matrices == null) {
            return;
        }
        TailPoseGuard.unwindIfOpen(entity.getId(), matrices);
    }
}
