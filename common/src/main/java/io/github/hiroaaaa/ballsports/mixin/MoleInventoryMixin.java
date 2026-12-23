package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleHotbar;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import net.minecraft.network.packet.c2s.play.CreativeInventoryActionC2SPacket;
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

    @Inject(method = {"onClickSlot", "onPlayerAction", "onPickFromInventory", "onCraftRequest",
            "onPlayerInteractEntity", "onPlayerInteractBlock", "onPlayerInteractItem"},
            at = @At("HEAD"), cancellable = true)
    private void ballsports$lockProps(CallbackInfo ci) {
        if (player.getServerWorld().getServer().isOnThread() && MoleRouletteServer.isProtected(player.getUuid())) {
            player.currentScreenHandler.syncState();
            ci.cancel();
        }
    }

    @Inject(method = "onCreativeInventoryAction", at = @At("HEAD"), cancellable = true)
    private void ballsports$rejectCopies(CreativeInventoryActionC2SPacket packet, CallbackInfo ci) {
        if (!player.getServerWorld().getServer().isOnThread()) return;
        if (MoleRouletteServer.isProtected(player.getUuid()) || MoleHotbar.marked(packet.stack())) {
            player.currentScreenHandler.syncState();
            ci.cancel();
        }
    }
}
