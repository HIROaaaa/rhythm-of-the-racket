package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleHotbar;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slot.class)
public abstract class MoleSlotMixin {
    // Quick-move and drag also visit destination slots that were never clicked directly.
    @Inject(method = "canInsert", at = @At("HEAD"), cancellable = true)
    private void ballsports$reserved(ItemStack stack, CallbackInfoReturnable<Boolean> ci) {
        Slot slot = (Slot)(Object)this;
        if (!(slot.inventory instanceof PlayerInventory)) return;
        PlayerInventory inventory = (PlayerInventory)slot.inventory;
        if (inventory.player instanceof ServerPlayerEntity
                && MoleHotbar.reserved((ServerPlayerEntity)inventory.player, slot.getIndex())) ci.setReturnValue(false);
    }
}
