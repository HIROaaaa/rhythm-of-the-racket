package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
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

/** Only YSM's actual third-person renderer. Other renderers keep their own animation. */
@Pseudo
@Mixin(targets = "com.elfmcys.yesstevemodel.Oo00o00OOooooO0OooooOooO", remap = false)
public abstract class YsmPlayerRenderMixin {
    @WrapMethod(method = "oOo0OO0O0o000OO0O000oo0o(Lnet/minecraft/world/entity/player/Player;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            remap = false, require = 0)
    private void ballsports$player(PlayerEntity player, float yaw, float delta, MatrixStack matrices,
                                   VertexConsumerProvider buffers, int light, Operation<Void> draw) {
        try (YsmPlayerPose scope = new YsmPlayerPose(player, delta)) {
            draw.call(player, yaw, delta, matrices, buffers, light);
        }
    }

    @Inject(method = "setupRotations", at = @At("RETURN"), remap = false, require = 0)
    private void ballsports$posed(LivingEntity entity, MatrixStack matrices, float progress, float yaw,
                                  float delta, float scale, CallbackInfo ci) {
        YsmPlayerPose.afterAnimation(entity);
    }
}
