package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleHotbar;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerInventory.class)
public abstract class MolePlayerInventoryMixin {
    // Crafting remainders, closed menus and automatic grants bypass Slot.canInsert.
    @Inject(method = "getEmptySlot", at = @At("HEAD"), cancellable = true)
    private void ballsports$emptySlot(CallbackInfoReturnable<Integer> ci) {
        PlayerInventory inventory = (PlayerInventory)(Object)this;
        if (!(inventory.player instanceof ServerPlayerEntity)
                || !MoleHotbar.active((ServerPlayerEntity)inventory.player)) return;
        for (int i = MoleRouletteEngine.HOTBAR_SIZE; i < inventory.main.size(); i++) {
            if (inventory.main.get(i).isEmpty()) {
                ci.setReturnValue(i);
                return;
            }
        }
        ci.setReturnValue(-1);
    }
}
