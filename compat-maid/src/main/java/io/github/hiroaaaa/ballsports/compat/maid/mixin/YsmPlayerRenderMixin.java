package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import io.github.hiroaaaa.ballsports.compat.maid.client.YsmPlayerPose;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only YSM 2.6.2 (Forge 1.20.1) third-person player renderer. Other renderers keep their own animation. */
@Pseudo
@Mixin(targets = "com.elfmcys.yesstevemodel.O0oO0oO0Ooo00000oOOo0oOO", remap = false)
public abstract class YsmPlayerRenderMixin {
    @Inject(method = "Ooo0oOo0oo0ooO0OO0oo000o(Lnet/minecraft/world/entity/player/Player;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void ballsports$playerStart(PlayerEntity player, float yaw, float delta, MatrixStack matrices,
                                        VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        YsmPlayerPose.enter(player, delta);
    }

    @Inject(method = "Ooo0oOo0oo0ooO0OO0oo000o(Lnet/minecraft/world/entity/player/Player;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN"), remap = false, require = 0)
    private void ballsports$playerEnd(PlayerEntity player, float yaw, float delta, MatrixStack matrices,
                                      VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        YsmPlayerPose.leave(player);
    }

    @Inject(method = "m_7523_(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V",
            at = @At("RETURN"), remap = false, require = 0)
    private void ballsports$posed(LivingEntity entity, MatrixStack matrices, float progress, float yaw,
                                  float delta, CallbackInfo ci) {
        YsmPlayerPose.afterAnimation(entity);
    }
}
