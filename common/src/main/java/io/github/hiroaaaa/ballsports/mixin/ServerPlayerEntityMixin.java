package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.moleroulette.MoleHotbar;
import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures any player serialization (pause menu save, autosave, save-all, logout, crash recovery)
 * never persists RootVehicle or seated coordinates for tabletop/mahjong/xiangqi seats.
 */
@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerEntityMixin {

    @org.spongepowered.asm.mixin.Unique
    private int ballsports$borrowed;

    @org.spongepowered.asm.mixin.Unique
    private net.minecraft.entity.player.PlayerInventory ballsports$deathInventory;

    @Inject(method = "onDeath", at = @At("HEAD"))
    private void ballsports$clearBeforeDrops(CallbackInfo ci) {
        ServerPlayerEntity self = (ServerPlayerEntity)(Object)this;
        if (!MoleHotbar.active(self)) return;
        MoleHotbar.restore(self);
        ballsports$deathInventory = new net.minecraft.entity.player.PlayerInventory(self);
        ballsports$deathInventory.clone(self.getInventory());
        self.getInventory().clear();
        ballsports$borrowed = -1;
    }

    @Inject(method = "onDeath", at = @At("RETURN"))
    private void ballsports$restoreAfterDrops(CallbackInfo ci) {
        if (ballsports$deathInventory == null) return;
        ((ServerPlayerEntity)(Object)this).getInventory().clone(ballsports$deathInventory);
        ballsports$deathInventory = null;
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void ballsports$readBorrowed(NbtCompound nbt, CallbackInfo ci) {
        ballsports$borrowed = nbt.getInt("BallSportsBorrowedSlots");
    }

    @Inject(method = "copyFrom", at = @At("HEAD"))
    private void ballsports$restoreMoleHotbarBeforeCopy(ServerPlayerEntity old, boolean alive, CallbackInfo ci) {
        if (MoleHotbar.active(old)) {
            MoleHotbar.restore(old);
        }
    }

    @Inject(method = "copyFrom", at = @At("RETURN"))
    private void ballsports$returnOnRespawn(ServerPlayerEntity old, boolean alive, CallbackInfo ci) {
        ServerPlayerEntity self = (ServerPlayerEntity)(Object)this;
        int mask = ((ServerPlayerEntityMixin)(Object)old).ballsports$borrowed;
        if (mask == -1) {
            self.getInventory().clone(old.getInventory());
            old.getInventory().clear();
            self.playerScreenHandler.syncState();
            return;
        }
        io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay.respawn(mask,
                old.getInventory().main, self.getInventory().main, net.minecraft.item.ItemStack.EMPTY);
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void ballsports$clearSeatOnWriteCustomDataToNbt(NbtCompound nbt, CallbackInfo ci) {
        ServerPlayerEntity self = (ServerPlayerEntity) (Object) this;
        MoleHotbar.save(self, nbt);
        if (ballsports$borrowed != 0) nbt.putInt("BallSportsBorrowedSlots", ballsports$borrowed);
        Vec3d safePos = SeatSafetyHelper.resolveSafePosForSerializedSeatedPlayer(self);
        if (safePos != null) {
            SeatSafetyHelper.applySavedStandState(nbt, safePos.x, safePos.y, safePos.z);
        }
    }
}
