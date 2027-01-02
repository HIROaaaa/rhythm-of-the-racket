package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.EntityMaidRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneAnimHelper;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneFrame;
import io.github.hiroaaaa.ballsports.compat.maid.client.YsmMaidPose;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityMaidRenderer.class)
public abstract class YsmMaidRenderMixin {
    @Shadow(remap = false)
    private IGeoEntityRenderer<Entity> ysmMaidRenderer;

    @Inject(method = "render(Lnet/minecraft/entity/mob/MobEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"))
    private void ballsports$maidFrameStart(MobEntity actor, float yaw, float delta, MatrixStack stack,
                                           VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        MatrixStack pushed = null;
        if (MaidBoneAnimHelper.observe(actor) && stack != null) {
            stack.push();
            pushed = stack;
            io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator.applyRoot(actor, stack, delta);
        }
        MaidBoneFrame.enter(actor, pushed);
    }

    @Inject(method = "render(Lnet/minecraft/entity/mob/MobEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/geo/IGeoEntityRenderer;geoRender(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
                    shift = At.Shift.BEFORE),
            require = 0)
    private void ballsports$beforeYsmGeoRender(MobEntity actor, float yaw, float delta, MatrixStack stack,
                                               VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        YsmMaidPose.enter(this.ysmMaidRenderer, actor, delta);
    }

    @Inject(method = "render(Lnet/minecraft/entity/mob/MobEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/geo/IGeoEntityRenderer;geoRender(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
                    shift = At.Shift.AFTER),
            require = 0)
    private void ballsports$afterYsmGeoRender(MobEntity actor, float yaw, float delta, MatrixStack stack,
                                              VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        YsmMaidPose.leaveIf(actor);
    }

    @Inject(method = "render(Lnet/minecraft/entity/mob/MobEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("RETURN"))
    private void ballsports$maidFrameEnd(MobEntity actor, float yaw, float delta, MatrixStack stack,
                                         VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        YsmMaidPose.leaveIf(actor);
        MaidBoneFrame.leave(actor);
    }
}
