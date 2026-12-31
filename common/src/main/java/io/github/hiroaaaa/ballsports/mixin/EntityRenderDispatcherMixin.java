package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.TailPoseGuard;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import io.github.hiroaaaa.ballsports.core.util.YsmBridge;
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
        if (entity == null || matrices == null || ballsports$missingRenderer(entity)) {
            ci.cancel();
            return;
        }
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
        if (entity == null || ballsports$missingRenderer(entity)) {
            cir.setReturnValue(false);
        } else if (MoleRouletteClientAnimator.performing(entity.getId())) {
            cir.setReturnValue(true);
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean ballsports$missingRenderer(Entity entity) {
        Object dispatcher = this;
        return dispatcher instanceof EntityRenderDispatcher
                && ((EntityRenderDispatcher) dispatcher).getRenderer(entity) == null;
    }

    // Run before any conditional replacement of EntityRenderer.render. The caller's
    // stack is never pushed, even if another mod cancels and skips all RETURN hooks.
    @ModifyVariable(
            method = "render(Lnet/minecraft/entity/Entity;DDDFFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private MatrixStack ballsports$sportsFrame(MatrixStack source, Entity entity,
                                                double x, double y, double z, float yaw, float delta) {
        if (source == null || !(entity instanceof LivingEntity) || entity.getWorld() == null) return source;
        LivingEntity actor = (LivingEntity)entity;
        boolean stick = actor.getMainHandStack().getItem()
                instanceof io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
        if (stick && !YsmBridge.usesSportsRoot(actor)) {
            return actor instanceof net.minecraft.client.network.AbstractClientPlayerEntity
                    ? HockeyPlayerAnimator.stickFrame(source, actor.getId(), x, y, z) : source;
        }
        SoccerAnimationState.Pose pose = stick ? null : SoccerPlayerAnimator.rootPose(actor, delta);
        if (!stick && pose == null) return source;
        MatrixStack frame = stick ? HockeyPlayerAnimator.stickFrame(source, actor.getId(), x, y, z)
                : io.github.hiroaaaa.ballsports.core.client.BallSportsAnimations.copyStack(source);
        frame.translate(x, y, z);
        if (stick) HockeyPlayerAnimator.applyRoot(actor, frame, delta);
        else SoccerPlayerAnimator.applyRoot(actor, frame, pose);
        frame.translate(-x, -y, -z);
        return frame;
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
        final boolean shouldPush = MoleRouletteClientAnimator.tracked(entityId);
        TailPoseGuard.enter(
                entityId,
                matrices,
                shouldPush,
                matrices::push,
                matrices::pop,
                () -> {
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
