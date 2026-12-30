package io.github.hiroaaaa.ballsports.compat.maid.baseball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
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
	private int tracked = -1, recipient = -1, lastPitchTypeOrdinal = -1;
	private final Batting bat = new Batting();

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
		return maid.isTamed() && !MaidSportsMovement.atCards(maid) && MaidSportsMovement.hasSportsTask(maid) && maid.isAlive() && !maid.isMaidInSittingPose()
				&& !maid.hasVehicle() && (maid.getMainHandStack().isOf(Baseball.BAT) || pitcher(maid));
	}

	@Override
	protected boolean shouldRun(ServerWorld world, EntityMaid maid) {
		if (MaidSportsMovement.atVolley(maid)) return false;
		return valid(maid) && super.shouldRun(world, maid);
	}

	@Override
	protected boolean shouldKeepRunning(ServerWorld world, EntityMaid maid, long time) {
		if (MaidSportsMovement.atVolley(maid)) return false;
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
			if (!world.isChunkLoaded(p) || !world.getBlockState(p).isOf(Blocks.QUARTZ_BLOCK)) continue;
			for (Direction d : Direction.Type.HORIZONTAL) {
				if (!world.isChunkLoaded(p.offset(d)) || !world.getBlockState(p.offset(d)).isOf(Blocks.YELLOW_CONCRETE)) continue;
				forward = Vec3d.of(d.rotateYClockwise().getVector());
				stand = Vec3d.ofBottomCenter(p.up()).subtract(right().multiply(0.72));
				return true;
			}
		}
		double distance = 25*25;
		for (LivingEntity e : LoadedArea.entities(world, LivingEntity.class, maid.getBoundingBox().expand(25),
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
		PracticeActors.update(maid,forward,bat.aimX,bat.aimY,swing,pitching ? motion.tick : -1);
	}

	private void pitch(ServerWorld world, EntityMaid maid, LivingEntity target, int tier) {
		double dx = Practice.corner(2*world.random.nextDouble()-1) + (2*world.random.nextDouble()-1)*Practice.pitchSpread(tier);
		double dy = Practice.corner(2*world.random.nextDouble()-1) + (2*world.random.nextDouble()-1)*Practice.pitchSpread(tier);
		Vec3d across = PracticeActors.forward(target).crossProduct(new Vec3d(0,1,0));
		Vec3d goal = PracticeActors.zone(target).add(across.multiply(dx*Batting.WIDTH)).add(0,dy*Batting.HEIGHT,0);
		Vec3d start = maid.getEyePos().add(0,0.18,0).add(right().multiply(0.28)).add(forward.multiply(0.44));
		BaseballPitchType[] pitchValues = BaseballPitchType.values();
		int chosenOrd = Practice.pitchType(tier, world.random.nextDouble());
		if (tier >= 2 && chosenOrd == this.lastPitchTypeOrdinal) {
			double mixProb = tier >= 4 ? 0.88 : (tier == 3 ? 0.78 : 0.62);
			if (world.random.nextDouble() < mixProb) {
				chosenOrd = Practice.pitchType(tier, world.random.nextDouble());
			}
		}
		this.lastPitchTypeOrdinal = chosenOrd;
		BaseballPitchType type = pitchValues[chosenOrd];
		if (!Practice.release(heldBall(maid),
				() -> BaseballEntity.fire(world,start,goal,type,Practice.pitchSpeed(tier),maid),
				slot -> consume(maid,slot))) return;
		if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && world.random.nextFloat() < 0.28F)
			MaidSpeech.say(world,maid.getBlockPos(),Game.BASEBALL,maid,Line.SERVE,false,null,
					java.util.Collections.singletonList(target.getUuid()));
	}

	private void track(ServerWorld world, EntityMaid maid, int tier) {
		BaseballEntity next = null;
		Practice.Crossing cross = null;
		for (BaseballEntity ball : LoadedArea.entities(world, BaseballEntity.class, maid.getBoundingBox().expand(26),
				b -> b.flight().velocity.length() > 7)) {
			double distance = ball.getPos().subtract(maid.getPos()).dotProduct(forward)-0.54;
			if (distance <= 0 || !maid.canSee(ball)) continue;
			Practice.Crossing c = Practice.predict(ball.flight(), new V(-forward.x,0,-forward.z),distance);
			if (c == null || c.ticks > 30 || cross != null && c.ticks >= cross.ticks) continue;
			if (tier >= 2) {
				double padW = tier == 4 ? 0.25 : (tier == 3 ? 0.48 : 0.85);
				double padH = tier == 4 ? 0.13 : (tier == 3 ? 0.30 : 0.60);
				Vec3d at = ball.getPos().add(c.point.x,c.point.y+0.09,c.point.z).subtract(maid.getPos());
				if (Math.abs(at.dotProduct(right())-0.72)>Batting.WIDTH+padW
						|| Math.abs(at.y-1.10)>Batting.HEIGHT+padH) continue;
			}
			cross = c;
			next = ball;
		}
		if (next == null) {
			bat.aimX *= 0.75F;
			bat.aimY *= 0.75F;
			if (Math.abs(bat.aimX)<0.005) bat.aimX = 0;
			if (Math.abs(bat.aimY)<0.005) bat.aimY = 0;
			return;
		}
		if (tracked != next.getId()) {
			tracked = next.getId();
			vertical = (world.random.nextDouble()*2-1)*Practice.aimError(tier);
			horizontal = (world.random.nextDouble()*2-1)*Practice.aimError(tier);
			delay = (world.random.nextDouble()*2-1)*Practice.timingError(tier);
		}
		Vec3d point = next.getPos().add(cross.point.x, cross.point.y+0.09, cross.point.z).subtract(maid.getPos());
		double until = Practice.track(bat,tier,point.dotProduct(right()),point.y,cross.ticks,
				next.advancedThisTick(),horizontal,vertical,delay);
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
		lastPitchTypeOrdinal = -1;
		bat.aimX = bat.aimY = 0;
	}
}
