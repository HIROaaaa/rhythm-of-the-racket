package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.EntityMaidRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneFrame;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneAnimHelper;
import net.minecraft.entity.mob.MobEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.hiroaaaa.ballsports.compat.maid.client.YsmMaidPose;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityMaidRenderer.class)
public abstract class YsmMaidRenderMixin {
    @WrapMethod(method = "render(Lnet/minecraft/entity/mob/MobEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V")
    private void ballsports$maidFrame(MobEntity actor, float yaw, float delta, MatrixStack stack,
                                      VertexConsumerProvider buffers, int light, Operation<Void> draw) {
        if (MaidBoneAnimHelper.observe(actor)) {
            stack = io.github.hiroaaaa.ballsports.core.client.BallSportsAnimations.copyStack(stack);
            io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator.applyRoot(actor, stack, delta);
        }
        try (MaidBoneFrame ignored = new MaidBoneFrame(actor)) {
            draw.call(actor, yaw, delta, stack, buffers, light);
        }
    }

    @WrapOperation(method = "render(Lnet/minecraft/entity/mob/MobEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/geo/IGeoEntityRenderer;geoRender(Lnet/minecraft/entity/Entity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V", remap = false),
            require = 0)
    private void ballsports$renderSport(IGeoEntityRenderer<Entity> renderer, Entity actor, float yaw, float delta,
                                       MatrixStack stack, VertexConsumerProvider buffers, int light, Operation<Void> draw) {
        try (YsmMaidPose ignored = YsmMaidPose.begin(renderer, actor, delta)) {
            draw.call(renderer, actor, yaw, delta, stack, buffers, light);
        }
    }
}
