package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleHotbar;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import net.minecraft.network.packet.c2s.play.CreativeInventoryActionC2SPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PickFromInventoryC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayNetworkHandler.class)
public abstract class MoleInventoryMixin {
    @Shadow public ServerPlayerEntity player;
    @Shadow private int floatingTicks;
    @Shadow private boolean floating;

    @Inject(method = "tick", at = @At("HEAD"))
    private void ballsports$resetFlight(CallbackInfo ci) {
        if (MoleRouletteServer.isProtected(player.getUuid())) {
            floating = false;
            floatingTicks = 0;
            player.fallDistance = 0;
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean ballsports$active() {
        return player.getServerWorld().getServer().isOnThread() && MoleHotbar.active(player);
    }

    @org.spongepowered.asm.mixin.Unique
    private void ballsports$reject(CallbackInfo ci) {
        player.currentScreenHandler.syncState();
        ci.cancel();
    }

    @Inject(method = "onClickSlot", at = @At("HEAD"), cancellable = true)
    private void ballsports$click(ClickSlotC2SPacket packet, CallbackInfo ci) {
        if (!ballsports$active()) return;
        int id = packet.getSlot();
        Slot slot = id >= 0 && id < player.currentScreenHandler.slots.size()
                ? player.currentScreenHandler.getSlot(id) : null;
        if ((slot != null && (MoleHotbar.marked(slot.getStack())
                || (slot.inventory == player.getInventory() && MoleHotbar.reserved(player, slot.getIndex()))))
                || MoleHotbar.marked(player.currentScreenHandler.getCursorStack())
                || (packet.getActionType() == SlotActionType.SWAP && MoleHotbar.reserved(player, packet.getButton()))) {
            ballsports$reject(ci);
        }
    }

    @Inject(method = "onPlayerAction", at = @At("HEAD"), cancellable = true)
    private void ballsports$action(PlayerActionC2SPacket packet, CallbackInfo ci) {
        if (!ballsports$active()) return;
        switch (packet.getAction()) {
            case SWAP_ITEM_WITH_OFFHAND:
                if (MoleHotbar.reserved(player, player.getInventory().selectedSlot)
                        || MoleHotbar.marked(player.getOffHandStack())) ballsports$reject(ci);
                break;
            case DROP_ITEM:
            case DROP_ALL_ITEMS:
                if (MoleHotbar.marked(player.getMainHandStack())) ballsports$reject(ci);
                break;
            default:
                break;
        }
    }

    @Inject(method = "onPickFromInventory", at = @At("HEAD"), cancellable = true)
    private void ballsports$pick(PickFromInventoryC2SPacket packet, CallbackInfo ci) {
        if (ballsports$active() && (MoleHotbar.reserved(player, packet.getSlot())
                || MoleHotbar.reserved(player, player.getInventory().getSwappableHotbarSlot()))) ballsports$reject(ci);
    }

    @Inject(method = {"onPlayerInteractEntity", "onPlayerInteractBlock", "onPlayerInteractItem"},
            at = @At("HEAD"), cancellable = true)
    private void ballsports$lockProps(CallbackInfo ci) {
        if (ballsports$active() && MoleHotbar.marked(player.getMainHandStack())) ballsports$reject(ci);
    }

    @Inject(method = "onCreativeInventoryAction", at = @At("HEAD"), cancellable = true)
    private void ballsports$rejectCopies(CreativeInventoryActionC2SPacket packet, CallbackInfo ci) {
        if (!player.getServerWorld().getServer().isOnThread()) return;
        if (MoleHotbar.reserved(player, packet.getSlot() - 36) || MoleHotbar.marked(packet.getItemStack())) ballsports$reject(ci);
    }
}
