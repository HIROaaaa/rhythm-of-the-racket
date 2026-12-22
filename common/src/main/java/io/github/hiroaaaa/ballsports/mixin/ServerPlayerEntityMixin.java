package io.github.hiroaaaa.ballsports.mixin;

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

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void ballsports$clearSeatOnWriteCustomDataToNbt(NbtCompound nbt, CallbackInfo ci) {
        ServerPlayerEntity self = (ServerPlayerEntity) (Object) this;
        Vec3d safePos = SeatSafetyHelper.resolveSafePosForSerializedSeatedPlayer(self);
        if (safePos != null) {
            SeatSafetyHelper.applySavedStandState(nbt, safePos.x, safePos.y, safePos.z);
        }
    }
}
