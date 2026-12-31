package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import io.github.hiroaaaa.ballsports.compat.maid.client.YsmMaidPose;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class YsmPoseTimingMixin {
    // YSM has joined its animation task by this point. Pre is too early and may be cancelled.
    @Inject(method = "setupTransforms", at = @At("RETURN"))
    private void ballsports$animate(LivingEntity entity, MatrixStack matrices, float progress,
                                    float yaw, float delta, float scale, CallbackInfo ci) {
        YsmMaidPose.afterAnimation(this, entity);
    }
}
