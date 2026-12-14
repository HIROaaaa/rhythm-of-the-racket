package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiBindings;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Brain task keeping bound Touch Little Maid entities seated at their Xiangqi table
 * seat, gazing cleanly at the chessboard and releasing cleanly if unbound or switched off task.
 */
public final class MaidXiangqiBehavior extends MaidCheckRateTask {

    public MaidXiangqiBehavior() {
        super(ImmutableMap.of(), Integer.MAX_VALUE, Integer.MAX_VALUE);
        setMaxCheckRate(1);
    }

    @Override
    protected boolean isTimeLimitExceeded(long time) {
        return false;
    }

    @Override
    protected boolean shouldRun(ServerWorld world, EntityMaid maid) {
        return super.shouldRun(world, maid) && shouldKeepRunning(world, maid, world.getTime());
    }

    @Override
    protected boolean shouldKeepRunning(ServerWorld world, EntityMaid maid, long time) {
        return maid.isAlive() && MaidSportsMovement.hasSportsTask(maid) && MaidSportsMovement.atXiangqi(maid);
    }

    @Override
    protected void finishRunning(ServerWorld world, EntityMaid maid, long time) {
        setNextCheckTickCount(0);
        maid.getNavigation().stop();
        if (maid.getVehicle() instanceof XiangqiSeatEntity) {
            maid.stopRiding();
        }
        XiangqiTableBlockEntity table = XiangqiBindings.find(world, maid.getUuid());
        if (table != null && !table.playing()) {
            int seat = table.seatOf(maid.getUuid());
            if (seat >= 0 && table.isMaidSeat(seat)) {
                table.unbindMaid(seat);
            }
        }
        MaidSportsMovement.release(maid);
    }

    @Override
    protected void keepRunning(ServerWorld world, EntityMaid maid, long time) {
        XiangqiTableBlockEntity table = XiangqiBindings.find(world, maid.getUuid());
        if (table == null) {
            return;
        }
        int seat = table.seatOf(maid.getUuid());
        if (seat < 0) {
            return;
        }
        MaidSportsMovement.playing(maid);
        maid.getBrain().forget(MemoryModuleType.WALK_TARGET);

        BlockPos pos = table.getPos();
        if (maid.hasVehicle() && maid.getVehicle() instanceof XiangqiSeatEntity) {
            if (time % 6 == 0) {
                maid.getLookControl().lookAt(pos.getX() + 0.5D, pos.getY() + 0.98D, pos.getZ() + 0.5D);
            }
            return;
        }

        if (maid.isMaidInSittingPose()) {
            maid.setInSittingPose(false);
        }
        Vec3d chair = table.chairPos(seat);
        double distSq = maid.squaredDistanceTo(chair);
        if (distSq <= 1.6D) {
            maid.getNavigation().stop();
        } else if (time % 10 == 0 || maid.getNavigation().isIdle() && time % 4 == 0) {
            maid.getNavigation().startMovingTo(chair.x, chair.y, chair.z, 0.86D);
        }
    }
}
