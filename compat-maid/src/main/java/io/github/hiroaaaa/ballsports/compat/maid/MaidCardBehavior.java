package io.github.hiroaaaa.ballsports.compat.maid;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.card.CardBindings;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;

public final class MaidCardBehavior extends MaidCheckRateTask {
    private final CardLayout.Approach approach=new CardLayout.Approach();

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,EntityLeaveLevelEvent.class,event->{
            if (event.getLevel() instanceof ServerWorld && event.getEntity() instanceof EntityMaid
                    && event.getEntity().getRemovalReason()==Entity.RemovalReason.KILLED)
                CardBindings.died((ServerWorld)event.getLevel(),event.getEntity().getUuid());
        });
    }

    public MaidCardBehavior() {
        super(ImmutableMap.of(),Integer.MAX_VALUE,Integer.MAX_VALUE);
        setMaxCheckRate(1);
    }

    @Override protected boolean isTimeLimitExceeded(long time) { return false; }

    @Override protected boolean shouldRun(ServerWorld world,EntityMaid maid) {
        return super.shouldRun(world,maid) && shouldKeepRunning(world,maid,world.getTime());
    }

    @Override protected boolean shouldKeepRunning(ServerWorld world,EntityMaid maid,long time) {
        return maid.isAlive() && maid.isTamed() && MaidSportsMovement.hasSportsTask(maid)
                && MaidSportsMovement.atCards(maid);
    }

    @Override protected void finishRunning(ServerWorld world,EntityMaid maid,long time) {
        setNextCheckTickCount(0);
        approach.reset();
        maid.getNavigation().stop();
        if (maid.getVehicle() instanceof CardSeatEntity) {
            maid.stopRiding();
        }
        MaidSportsMovement.release(maid);
    }

    @Override protected void keepRunning(ServerWorld world,EntityMaid maid,long time) {
        CardTableBlockEntity table=CardBindings.find(world,maid.getUuid());
        if (table==null) return;
        MaidSportsMovement.playing(maid);
        maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
        maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
        if (maid.getVehicle() instanceof CardSeatEntity) {
            maid.getNavigation().stop();
            approach.reset();
            return;
        }
        Vec3d goal=table.chairPos(maid.getUuid());
        if (goal==null) return;
        if (maid.isMaidInSittingPose()) maid.setInSittingPose(false);
        Vec3d center=Vec3d.ofBottomCenter(table.getPos());
        Vec3d here=maid.getPos().subtract(center);
        double distance=maid.getPos().distanceTo(goal);
        if (distance<.85) {
            maid.getNavigation().stop();
            float yaw=(float)Math.toDegrees(Math.atan2(here.x,-here.z));
            maid.setYaw(yaw);
            maid.bodyYaw=yaw;
            maid.setHeadYaw(yaw);
            maid.getLookControl().lookAt(center.x,center.y+1,center.z);
            approach.reset();
            return;
        }
        // Approach along the outside of the chair backs before closing the last gap.
        double angle=Math.atan2(here.x,-here.z);
        Vec3d offset=goal.subtract(center);
        double delta=Math.IEEEremainder(Math.atan2(offset.x,-offset.z)-angle,2*Math.PI);
        Vec3d target=goal;
        if (Math.abs(delta)>.34 && here.horizontalLength()<4) {
            double step=angle+Math.copySign(.48,delta);
            target=center.add(3.15*Math.sin(step),0,-3.15*Math.cos(step));
        }
        if (maid.getPos().distanceTo(target)<1.55) {
            maid.getNavigation().stop();
            maid.getMoveControl().moveTo(target.x,target.y,target.z,.54);
        } else if (time%10==0 || maid.getNavigation().isIdle() && time%4==0) {
            maid.getNavigation().startMovingTo(target.x,target.y,target.z,.86);
        }
        if (approach.needsRecovery(distance)) {
            BlockPos floor=BlockPos.ofFloored(goal).down();
            if (world.isChunkLoaded(floor) && world.getBlockState(floor).isSolidBlock(world,floor)
                    && world.getWorldBorder().contains(floor) && world.getFluidState(floor.up()).isEmpty()
                    && LoadedArea.space(world, maid,maid.getBoundingBox().offset(goal.subtract(maid.getPos())))) {
                maid.getNavigation().stop();
                maid.requestTeleport(goal.x,goal.y,goal.z);
            }
        }
    }
}
