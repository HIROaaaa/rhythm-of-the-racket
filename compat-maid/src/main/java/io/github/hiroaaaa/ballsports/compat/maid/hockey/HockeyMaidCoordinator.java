package io.github.hiroaaaa.ballsports.compat.maid.hockey;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.HockeyMatchController;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.WeakHashMap;

public final class HockeyMaidCoordinator implements HockeyMatchController.MaidBridge {
    private static final Map<EntityMaid, ItemStack> ACTIVE = new WeakHashMap<>();

    public static void register() { HockeyMatchController.maids = new HockeyMaidCoordinator(); }
    public static boolean controls(EntityMaid maid) { return ACTIVE.containsKey(maid); }

    public boolean eligible(LivingEntity e) {
        if (!(e instanceof EntityMaid)) return false;
        EntityMaid maid = (EntityMaid) e;
        if (!maid.isAlive() || !maid.isTamed() || maid.getOwnerUuid() == null
                || maid.hasVehicle() || maid.isMaidInSittingPose() || !MaidSportsMovement.hasSportsTask(maid)
                || MaidSportsMovement.isInActiveMatch(maid)) return false;
        return maid.getMainHandStack().isEmpty() || maid.getMainHandStack().isOf(Hockey.STICK_ITEM);
    }

    public void join(LivingEntity entity) {
        EntityMaid maid = (EntityMaid) entity;
        ItemStack loan = maid.getMainHandStack().isEmpty() ? new ItemStack(Hockey.STICK_ITEM) : ItemStack.EMPTY;
        ACTIVE.put(maid, loan);
        if (!loan.isEmpty()) maid.setStackInHand(Hand.MAIN_HAND, loan);
        maid.getNavigation().stop();
    }

    public void leave(LivingEntity entity) {
        EntityMaid maid = (EntityMaid) entity;
        ItemStack loan = ACTIVE.remove(maid);
        if (loan != null && !loan.isEmpty() && maid.getMainHandStack() == loan)
            maid.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        maid.setVelocity(Vec3d.ZERO);
        maid.setSneaking(false);
    }

    public void think(HockeyMatchState state, long now) {
        HockeySkatingAI.tick(state, now);
    }

    public void move(LivingEntity e, HockeyMatchState.Skater p, HockeyRinkSpec r) {
        EntityMaid maid = (EntityMaid) e;
        maid.getNavigation().stop();
        maid.setSneaking(p.braking);
        // Integration already happened in rink space. Do not apply vanilla ice drag a second time.
        maid.setVelocity(Vec3d.ZERO);
        maid.setPosition(r.toWorldX(p.u, p.w), r.originY, r.toWorldZ(p.u, p.w));
        maid.setOnGround(true);
        maid.fallDistance = 0;
        float yaw = (float) Math.toDegrees(Math.atan2(-r.vecToWorldX(p.fu, p.fw), r.vecToWorldZ(p.fu, p.fw)));
        maid.setYaw(yaw);
        maid.setBodyYaw(yaw);
        maid.setHeadYaw(yaw);
    }
}
