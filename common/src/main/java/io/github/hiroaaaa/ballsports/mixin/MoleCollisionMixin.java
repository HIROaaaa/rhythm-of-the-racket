package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class MoleCollisionMixin {
    @Inject(method = {"canHit", "isPushable"}, at = @At("HEAD"), cancellable = true)
    private void ballsports$conceal(CallbackInfoReturnable<Boolean> ci) {
        if (MoleRouletteServer.concealed((Entity)(Object)this)) ci.setReturnValue(false);
    }

    @Inject(method = "isInsideWall", at = @At("HEAD"), cancellable = true)
    private void ballsports$skipSuffocation(CallbackInfoReturnable<Boolean> ci) {
        if (MoleRouletteServer.noSuffocation((Entity)(Object)this)) ci.setReturnValue(false);
    }

    @Inject(method = {"pushAway", "pushAwayFrom"}, at = @At("HEAD"), cancellable = true)
    private void ballsports$skipPush(Entity other, CallbackInfo ci) {
        Entity self = (Entity)(Object)this;
        // Only suppress actor contact. Both logical sides still resolve the same static block shapes.
        if (MoleRouletteServer.concealed(self) || MoleRouletteServer.concealed(other)) ci.cancel();
    }
}
