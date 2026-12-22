package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stabilizes seated table maids (Xiangqi, Card, Mahjong) so competing vanilla/TLM look goals
 * do not fight tabletop gaze pitch or cause constant vertical head-nodding jitter.
 */
@Mixin(value = EntityMaid.class, remap = false)
public abstract class MaidSeatedLookMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void ballsports$clearCompetingTableLookBeforeTick(CallbackInfo ci) {
        EntityMaid maid = (EntityMaid) (Object) this;
        if (maid.getWorld().isClient || !isSeatedAtGameTable(maid)) {
            return;
        }
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ballsports$stabilizeSeatedTableGaze(CallbackInfo ci) {
        EntityMaid maid = (EntityMaid) (Object) this;
        if (maid.getWorld().isClient) {
            return;
        }
        Entity vehicle = maid.getVehicle();
        if (vehicle instanceof XiangqiSeatEntity) {
            applyXiangqiGaze(maid, (XiangqiSeatEntity) vehicle);
        } else if (vehicle instanceof CardSeatEntity) {
            applyCardGaze(maid, (CardSeatEntity) vehicle);
        } else if (vehicle instanceof MahjongSeatEntity) {
            applyMahjongGaze(maid, (MahjongSeatEntity) vehicle);
        }
    }

    private static boolean isSeatedAtGameTable(EntityMaid maid) {
        Entity v = maid.getVehicle();
        return v instanceof XiangqiSeatEntity || v instanceof CardSeatEntity || v instanceof MahjongSeatEntity;
    }

    private static void applyXiangqiGaze(EntityMaid maid, XiangqiSeatEntity seat) {
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        BlockPos pos = seat.getTablePos();
        Direction facing = Direction.SOUTH;
        BlockEntity be = pos != null && maid.getWorld().isChunkLoaded(pos) ? maid.getWorld().getBlockEntity(pos) : null;
        if (be != null && be.getCachedState().contains(Properties.HORIZONTAL_FACING)) {
            facing = be.getCachedState().get(Properties.HORIZONTAL_FACING);
        }
        int seatIdx = seat.getSeatIndex();
        float seatYaw = XiangqiSeatEntity.seatFacingYaw(facing, seatIdx);
        float targetYaw = seatYaw;
        float targetPitch = TableMaidLook.DEFAULT_TABLE_PITCH_DEG;

        if (be instanceof XiangqiTableBlockEntity) {
            XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
            if (table.playing() && table.board().isOngoing() && table.board().turn().id == seatIdx) {
                targetPitch = TableMaidLook.ACTIVE_TABLE_PITCH_DEG;
                if (table.selectedSeat() == seatIdx && table.selectedCol() >= 0 && table.selectedRow() >= 0) {
                    double[] targetPos = XiangqiVfx.boardCellWorldPos(
                            pos.getX(), pos.getY(), pos.getZ(), facing, table.selectedCol(), table.selectedRow());
                    double dx = targetPos[0] - maid.getX();
                    double dz = targetPos[2] - maid.getZ();
                    if (dx * dx + dz * dz > 1.0E-4D) {
                        float lookYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                        targetYaw = TableMaidLook.clampSeatRelativeYaw(seatYaw, lookYaw, 18.0F);
                    }
                }
            }
        }
        applySmoothGaze(maid, seatYaw, targetYaw, targetPitch);
    }

    private static void applyCardGaze(EntityMaid maid, CardSeatEntity seat) {
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        float seatYaw = seat.getYaw();
        float targetPitch = TableMaidLook.DEFAULT_TABLE_PITCH_DEG;
        CardTableBlockEntity table = seat.table();
        if (table != null && table.playing()) {
            int idx = table.seatOf(maid.getUuid());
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
