package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class MolePickupMixin {
    @Inject(method = "collideWithEntity", at = @At("HEAD"), cancellable = true)
    private void ballsports$skipContact(Entity other, CallbackInfo ci) {
        if (MoleRouletteServer.concealed((Entity)(Object)this) || MoleRouletteServer.concealed(other)) ci.cancel();
    }
}
