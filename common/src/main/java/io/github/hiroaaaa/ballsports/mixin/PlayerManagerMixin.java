package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Strips empty or legacy mod-seat RootVehicle entries from loaded player NBT before
 * PlayerManager.onPlayerConnect attempts entity reattachment.
 */
@Mixin(PlayerManager.class)
public abstract class PlayerManagerMixin {

    @Inject(method = "loadPlayerData", at = @At("RETURN"))
    private void ballsports$stripLegacySeatRootVehicle(ServerPlayerEntity player,
                                                       CallbackInfoReturnable<Optional<NbtCompound>> cir) {
        Optional<NbtCompound> data = cir.getReturnValue();
        if (data != null && data.isPresent()) {
            SeatSafetyHelper.stripLegacySeatRootVehicle(data.get());
        }
    }
}
