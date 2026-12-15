package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stabilizes seated table maids (Card, Mahjong) so competing vanilla/TLM look goals
 * do not fight tabletop gaze pitch or cause constant vertical head-nodding jitter.
 */
@Mixin(EntityMaid.class)
public abstract class MaidSeatedLookMixin {

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void ballsports$clearCompetingTableLookBeforeTick(CallbackInfo ci) {
        EntityMaid maid = (EntityMaid) (Object) this;
        if (maid.getWorld().isClient || !isSeatedAtGameTable(maid)) {
            return;
        }
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void ballsports$stabilizeSeatedTableGaze(CallbackInfo ci) {
        EntityMaid maid = (EntityMaid) (Object) this;
        if (maid.getWorld().isClient) {
            return;
        }
        Entity vehicle = maid.getVehicle();
        if (vehicle instanceof CardSeatEntity) {
            applyCardGaze(maid, (CardSeatEntity) vehicle);
        } else if (vehicle instanceof MahjongSeatEntity) {
            applyMahjongGaze(maid, (MahjongSeatEntity) vehicle);
        }
    }

    private static boolean isSeatedAtGameTable(EntityMaid maid) {
        Entity v = maid.getVehicle();
        return v instanceof CardSeatEntity || v instanceof MahjongSeatEntity;
    }

    private static void applyCardGaze(EntityMaid maid, CardSeatEntity seat) {
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        float seatYaw = seat.getYaw();
        float targetPitch = TableMaidLook.DEFAULT_TABLE_PITCH_DEG;
        CardTableBlockEntity table = seat.table();
        if (table != null && table.playing()) {
            int idx = table.seat(maid.getUuid());
            if (idx >= 0 && table.thinking(idx, 0) > 0) {
                targetPitch = TableMaidLook.ACTIVE_TABLE_PITCH_DEG;
            }
        }
        applySmoothGaze(maid, seatYaw, seatYaw, targetPitch);
    }

    private static void applyMahjongGaze(EntityMaid maid, MahjongSeatEntity seat) {
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        float seatYaw = MahjongSeatEntity.seatFacingYaw(seat.getSeatIndex());
        applySmoothGaze(maid, seatYaw, seatYaw, TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
    }

    private static void applySmoothGaze(EntityMaid maid, float seatYaw, float targetYaw, float targetPitch) {
        float nextYaw = TableMaidLook.stepYaw(maid.getHeadYaw(), targetYaw);
        float nextPitch = TableMaidLook.stepPitch(maid.getPitch(), targetPitch);
        maid.setYaw(seatYaw);
        maid.bodyYaw = seatYaw;
        maid.setHeadYaw(nextYaw);
        maid.setPitch(nextPitch);
    }
}
