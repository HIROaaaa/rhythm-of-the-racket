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
}
