package io.github.hiroaaaa.ballsports.compat.maid.baseball;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.PracticeActors;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.block.Blocks;
import net.minecraft.util.Hand;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public final class MaidBaseballBehavior extends MaidCheckRateTask {
	private final Practice.Motion motion = new Practice.Motion();
	private Vec3d stand, forward;
	private boolean pitching, placed;
	private double swing = -100, vertical, horizontal, delay;
	private int tracked = -1, recipient = -1;
	private float x, y;

	public MaidBaseballBehavior() {
		super(ImmutableMap.of(), 2400, 2400);
		setMaxCheckRate(1);
	}

	private static Hand hand(int slot) { return slot == 0 ? Hand.MAIN_HAND : Hand.OFF_HAND; }

	private static int heldBall(EntityMaid maid) {
		return Practice.stock(2, i -> maid.getStackInHand(hand(i)).isOf(Baseball.BALL));
	}

	private static boolean pitcher(EntityMaid maid) {
		return (maid.getMainHandStack().isEmpty() || maid.getMainHandStack().isOf(Baseball.BALL)) && heldBall(maid) >= 0;
	}

	private static void consume(EntityMaid maid, int slot) {
		Hand used = hand(slot);
		maid.getStackInHand(used).decrement(1);
		if (heldBall(maid) >= 0) return;
		CombinedInvWrapper bag = maid.getAvailableBackpackInv();
		int next = Practice.stock(bag.getSlots(), i -> bag.getStackInSlot(i).isOf(Baseball.BALL));
		if (next >= 0) maid.setStackInHand(used, bag.extractItem(next, bag.getStackInSlot(next).getCount(), false));
	}

	private static boolean valid(EntityMaid maid) {
		return MaidSportsMovement.hasSportsTask(maid) && maid.isAlive() && !maid.isMaidInSittingPose()
				&& !maid.hasVehicle() && (maid.getMainHandStack().isOf(Baseball.BAT) || pitcher(maid));
	}

	@Override
	protected boolean shouldRun(ServerWorld world, EntityMaid maid) {
		return valid(maid) && super.shouldRun(world, maid);
	}

	@Override
	protected boolean shouldKeepRunning(ServerWorld world, EntityMaid maid, long time) {
		return valid(maid) && pitcher(maid) == pitching;
	}

	@Override
	protected void run(ServerWorld world, EntityMaid maid, long time) {
		pitching = pitcher(maid);
		recipient = -1;
		stand = maid.getPos();
		forward = Vec3d.fromPolar(0, maid.getYaw());
		placed = pitching || locate(world, maid);
	}

	private boolean locate(ServerWorld world, EntityMaid maid) {
		BaseballPitchingMachineBlockEntity machine = BaseballPitchingMachineBlockEntity.nearest(world, maid.getPos());
		if (machine != null) {
			forward = Vec3d.of(machine.facing().getOpposite().getVector());
			stand = machine.plate().subtract(right().multiply(0.72));
			return true;
		}
		// A quartz plate with a yellow batter marker also works away from machines.
		BlockPos feet = maid.getBlockPos();
		for (BlockPos p : BlockPos.iterate(feet.add(-5,-2,-5),feet.add(5,0,5))) {
			if (!world.getBlockState(p).isOf(Blocks.QUARTZ_BLOCK)) continue;
			for (Direction d : Direction.Type.HORIZONTAL) {
				if (!world.getBlockState(p.offset(d)).isOf(Blocks.YELLOW_CONCRETE)) continue;
				forward = Vec3d.of(d.rotateYClockwise().getVector());
				stand = Vec3d.ofBottomCenter(p.up()).subtract(right().multiply(0.72));
				return true;
			}
		}
		double distance = 25*25;
		for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, maid.getBoundingBox().expand(25),
				v -> v.getMainHandStack().isOf(Baseball.BALL))) {
			if (maid.squaredDistanceTo(e) >= distance || !maid.canSee(e)) continue;
			Vec3d toward = e.getPos().subtract(maid.getPos());
			if (toward.horizontalLength() < 3) continue;
			distance = maid.squaredDistanceTo(e);
			forward = new Vec3d(toward.x,0,toward.z).normalize();
			stand = maid.getPos().subtract(right().multiply(0.72));
		}
		return distance < 25*25;
	}

	private Vec3d right() { return forward.crossProduct(new Vec3d(0,1,0)); }

	@Override
	protected void keepRunning(ServerWorld world, EntityMaid maid, long time) {
		MaidSportsMovement.playing(maid);
		int tier = maid.getOrCreateData(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT).difficulty().id;
		maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
		if (stand == null || maid.squaredDistanceTo(stand) > 196) run(world,maid,time);
		if (!placed && time%20 == 0 && time-swing >= Batting.END) placed = locate(world,maid);
		double distance = maid.squaredDistanceTo(stand);
		if (distance > 0.04) {
			motion.advance(false,pitching,false,tier);
			if (distance > 1.2) {
				if (maid.getNavigation().isIdle() || time%15 == 0)
					maid.getNavigation().startMovingTo(stand.x,stand.y,stand.z,0.85);
			} else {
				maid.getNavigation().stop();
				maid.getMoveControl().moveTo(stand.x,stand.y,stand.z,0.38);
			}
			return;
		}
		maid.getNavigation().stop();
		maid.getMoveControl().moveTo(maid.getX(),maid.getY(),maid.getZ(),0);
		LivingEntity target = pitching ? PracticeActors.target(maid) : null;
		int next = target == null ? -1 : target.getId();
		if (next != recipient) {
			motion.advance(true, pitching, false, tier);
			recipient = next;
		}
		Practice.Motion.Phase phase = motion.advance(maid.isOnGround(), pitching, target != null, tier);
		if (phase == Practice.Motion.Phase.WALK) return;
		if (target != null) {
			Vec3d toward = PracticeActors.zone(target).subtract(maid.getPos());
			forward = new Vec3d(toward.x,0,toward.z).normalize();
		}
		float yaw = (float) Math.toDegrees(Math.atan2(-forward.x,forward.z));
		maid.setYaw(yaw);
		maid.setHeadYaw(yaw);
		maid.bodyYaw = yaw + (pitching ? 0 : Batting.SIDE);
		if (pitching && phase == Practice.Motion.Phase.RELEASE) pitch(world,maid,target,tier);
		if (!pitching && world.getTime()-swing >= Batting.END) track(world,maid,tier);
		PracticeActors.update(maid,forward,x,y,swing,pitching ? motion.tick : -1);
	}

	private void pitch(ServerWorld world, EntityMaid maid, LivingEntity target, int tier) {
		double dx = (2*world.random.nextDouble()-1)*Practice.pitchSpread(tier);
		double dy = (2*world.random.nextDouble()-1)*Practice.pitchSpread(tier);
		Vec3d goal = PracticeActors.zone(target).add(right().multiply(dx*Batting.WIDTH)).add(0,dy*Batting.HEIGHT,0);
		Vec3d start = maid.getEyePos().add(0,0.18,0).add(right().multiply(0.28)).add(forward.multiply(0.44));
		BaseballPitchType type = BaseballPitchType.values()[Practice.pitchType(tier,world.random.nextDouble())];
		if (!Practice.release(heldBall(maid),
				() -> BaseballEntity.fire(world,start,goal,type,Practice.pitchSpeed(tier),false,maid,null,null),
				slot -> consume(maid,slot))) return;
		if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && world.random.nextFloat() < 0.28F)
			MaidSpeech.say(world,maid.getBlockPos(),Game.BASEBALL,maid,Line.SERVE,false);
	}

	private void track(ServerWorld world, EntityMaid maid, int tier) {
		BaseballEntity next = null;
		Practice.Crossing cross = null;
		for (BaseballEntity ball : world.getEntitiesByClass(BaseballEntity.class, maid.getBoundingBox().expand(26),
				b -> b.flight().velocity.length() > 7)) {
			double distance = ball.getPos().subtract(maid.getPos()).dotProduct(forward)-0.54;
			if (distance <= 0 || !maid.canSee(ball)) continue;
			Practice.Crossing c = Practice.predict(ball.flight(), new V(-forward.x,0,-forward.z),distance);
			if (c == null || c.ticks > 30 || cross != null && c.ticks >= cross.ticks) continue;
			cross = c;
			next = ball;
		}
		if (next == null) {
			x *= 0.75F;
			y *= 0.75F;
			if (Math.abs(x)<0.005) x = 0;
			if (Math.abs(y)<0.005) y = 0;
			return;
		}
		if (tracked != next.getId()) {
			tracked = next.getId();
			vertical = (world.random.nextDouble()*2-1)*Practice.aimError(tier);
			horizontal = (world.random.nextDouble()*2-1)*Practice.aimError(tier);
			delay = (world.random.nextDouble()*2-1)*Practice.timingError(tier);
		}
		Vec3d point = next.getPos().add(cross.point.x, cross.point.y+0.09, cross.point.z).subtract(maid.getPos());
		double tx = (point.dotProduct(right())-0.72)/Batting.WIDTH + horizontal;
		double ty = (point.y-1.10-0.014*tier)/Batting.HEIGHT + vertical;
		x += (Batting.limit((float)tx)-x)*(0.38F+0.14F*tier);
		y += (Batting.limit((float)ty)-y)*(0.38F+0.14F*tier);
		double until = cross.ticks + (next.advancedThisTick() ? 1 : 0) - Batting.CONTACT + delay;
		if (until < 1) swing = world.getTime()+until;
	}

	@Override
	protected void finishRunning(ServerWorld world, EntityMaid maid, long time) {
		PracticeActors.clear(maid);
		MaidSportsMovement.release(maid);
		motion.advance(false,false,false,0);
		stand = null;
		swing = -100;
		tracked = -1;
		x = y = 0;
	}
}
