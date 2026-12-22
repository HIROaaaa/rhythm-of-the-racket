package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;

/**
 * Third-person seated Xiangqi arm reach & piece-placement poses for both players and maids.
 */
public final class XiangqiClientAnimator {

    private XiangqiClientAnimator() {
    }

    public static boolean posePlayer(PlayerEntity player, PlayerEntityModel<?> model, float tickDelta) {
        if (player == null || model == null || !(player.getVehicle() instanceof XiangqiSeatEntity)) {
            return false;
        }
        XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) player.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        if (tablePos == null || player.getWorld() == null) {
            return false;
        }
        BlockEntity be = LoadedBlocks.entity(player.getWorld(), tablePos);
        if (!(be instanceof XiangqiTableBlockEntity)) {
            return false;
        }
        XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
        int seat = table.seatOf(player.getUuid());
        if (seat < 0) {
            return false;
        }
        long now = player.getWorld().getTime();
        float reach = computeReachWeight(table, seat, now, tickDelta);
        float placeDip = computePlaceDip(table, seat, now, tickDelta);
        float lateral = computeLateralAim(table, seat);

        // Relaxed seated hands near lap, extending smoothly toward the board when lifting or placing a piece
        model.leftArm.pitch = -0.62F + 0.02F * (float) Math.sin((player.age + tickDelta) * 0.09D);
        model.leftArm.yaw = 0.18F;
        model.rightArm.pitch = -0.64F - 0.56F * reach + 0.28F * placeDip;
        model.rightArm.yaw = -0.18F + lateral * (0.28F * reach);
        model.body.pitch = 0.06F + 0.07F * reach;
        return true;
    }

    public static EntityAnimCache.BonePose sampleMaid(LivingEntity entity) {
        if (entity == null || !(entity.getVehicle() instanceof XiangqiSeatEntity) || entity.getWorld() == null) {
            return null;
        }
        XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) entity.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        if (tablePos == null) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(entity.getWorld(), tablePos);
        if (!(be instanceof XiangqiTableBlockEntity)) {
            return null;
        }
        XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
        int seat = table.seatOf(entity.getUuid());
        if (seat < 0) {
            return null;
        }
        long now = entity.getWorld().getTime();
        float reach = computeReachWeight(table, seat, now, 0.5F);
        float placeDip = computePlaceDip(table, seat, now, 0.5F);
        float lateral = computeLateralAim(table, seat);
        if (reach <= 0.02F && placeDip <= 0.02F) {
            return null;
        }
        EntityAnimCache.BonePose pose = new EntityAnimCache.BonePose();
        pose.rightArmRotX = -0.58F * reach + 0.30F * placeDip;
        pose.rightArmRotY = lateral * 0.25F * reach;
        pose.rightArmRotZ = 0.08F * reach;
        pose.rightForeArmRotX = -0.25F * reach + 0.18F * placeDip;
        pose.leftArmRotX = -0.14F * reach;
        pose.bodyRotX = 0.06F * reach;
        return pose;
    }

    private static float computeReachWeight(XiangqiTableBlockEntity table, int seat, long now, float tickDelta) {
        if (table.selectedSeat() == seat && table.selectedCol() >= 0) {
            float t = table.selectLiftProgress(now, tickDelta);
            return t * t * (3.0F - 2.0F * t);
        }
        if (table.gestureSeat() == seat && table.gesturePlacing()) {
            float p = table.gestureProgress(now, tickDelta);
            if (p < 1.0F) {
                return 1.0F - p * p;
            }
        }
        return 0.0F;
    }

    private static float computePlaceDip(XiangqiTableBlockEntity table, int seat, long now, float tickDelta) {
        if (table.gestureSeat() == seat && table.gesturePlacing()) {
            float p = table.gestureProgress(now, tickDelta);
            if (p < 1.0F) {
                return (float) Math.sin(p * Math.PI);
            }
        }
        return 0.0F;
    }

    private static float computeLateralAim(XiangqiTableBlockEntity table, int seat) {
        int col = table.selectedSeat() == seat && table.selectedCol() >= 0
                ? table.selectedCol()
                : (table.gestureSeat() == seat ? table.gestureCol() : 4);
        if (col < 0) {
            return 0.0F;
        }
        float norm = (col - 4.0F) / 4.0F;
        return seat == 0 ? norm : -norm;
    }
}
