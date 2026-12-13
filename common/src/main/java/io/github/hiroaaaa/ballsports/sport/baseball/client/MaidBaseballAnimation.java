package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.PracticeActors;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MaidBaseballAnimation {
	private static final Map<UUID, MaidBaseballAnimation> POSES = new HashMap<>();
	private long received;
	private int entityId;
	private float yaw;
	private float x, y;
	private Practice.SwingClock swing;
	private int pitch;

	public static void register() {
		BallSportsServices.client().registerS2C(PracticeActors.POSE, buf -> {
			UUID id = buf.readUuid();
			MaidBaseballAnimation frame = new MaidBaseballAnimation();
			frame.entityId = buf.readVarInt();
			frame.yaw = buf.readFloat();
			frame.x = buf.readFloat();
			frame.y = buf.readFloat();
			double start = buf.readDouble();
			float elapsed = buf.readFloat();
			frame.pitch = buf.readInt();
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.execute(() -> {
				if (mc.world == null) return;
				frame.received = mc.world.getTime();
				MaidBaseballAnimation previous = POSES.get(id);
				frame.swing = previous == null || previous.entityId != frame.entityId ? new Practice.SwingClock() : previous.swing;
				frame.swing.sync(start, elapsed, frame.received);
				POSES.put(id,frame);
			});
		});
		BallSportsServices.client().registerClientDisconnect(POSES::clear);
		BallSportsServices.client().registerEndClientTick(mc -> {
			if (mc.world == null) return;
			POSES.entrySet().removeIf(entry -> {
				MaidBaseballAnimation frame = entry.getValue();
				if (mc.world.getTime()-frame.received > Batting.END + 6) return true;
				net.minecraft.entity.Entity actor = mc.world.getEntityById(frame.entityId);
				if (actor instanceof LivingEntity && actor.getUuid().equals(entry.getKey()) && frame.pitch < 0
						&& ((LivingEntity) actor).getMainHandStack().isOf(Baseball.BAT)) {
					LivingEntity batter = (LivingEntity) actor;
					batter.bodyYaw = batter.prevBodyYaw = frame.yaw;
				}
				return false;
			});
		});
	}

	private float age(LivingEntity entity) {
		return entity.getWorld().getTime()-received + MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
	}

	private static boolean holdingBall(LivingEntity e) {
		return e.getMainHandStack().isOf(Baseball.BALL) || e.getOffHandStack().isOf(Baseball.BALL);
	}

	private double load(LivingEntity e) {
		double t = pitch + age(e);
		return Batting.smooth(t/14) * (1-Batting.smooth((t-17)/7));
	}

	public static float leg(LivingEntity e) {
		MaidBaseballAnimation a = POSES.get(e.getUuid());
		return a == null || a.pitch <= 0 || !holdingBall(e) ? 0 : (float) a.load(e)*1.05F;
	}

	public static BonePose sample(LivingEntity e) {
		MaidBaseballAnimation a = POSES.get(e.getUuid());
		if (a == null) return null;
		BonePose p = new BonePose();
		if (a.pitch >= 0) {
			if (!holdingBall(e) || a.pitch == 0) return null;
			double t = a.pitch + a.age(e);
			float load = (float) a.load(e);
			float throwArm = (float) (Batting.smooth((t-17)/6)*(1-Batting.smooth((t-23)/Practice.RECOVERY)));
			p.rightArmRotX = 0.65F*load - 2.62F*throwArm;
			p.rightArmRotZ = 1.72F*load + 0.32F*throwArm;
			p.rightForeArmRotX = -1.32F*load;
			p.leftArmRotX = -1.45F*load;
			p.leftForeArmRotX = -0.58F*load;
			p.bodyRotY = 0.63F*load - 0.55F*throwArm;
			p.bodyRotX = 0.36F*throwArm;
			return p;
		}
		if (!e.getMainHandStack().isOf(Baseball.BAT)) return null;
		double t = a.swing.elapsed(a.received + (double) a.age(e));
		Batting.Pose pose = Batting.pose(a.x,a.y,t,1);
		float sweep = (float) pose.pivot;
		float reach = (float) (Batting.smooth((t-1)/2)*(1-Batting.smooth((t-3)/3)));
		float height = (float) (pose.grip.y-1.30);
		p.bodyRotY = (float) Math.toRadians(pose.turn);
		p.bodyRotX = (float) pose.crouch*1.8F;
		p.rightArmRotX = -1.22F-height*1.2F-0.40F*sweep;
		p.leftArmRotX = -1.35F-height*1.2F-0.38F*sweep;
		// Keep the hands together and turn through the ball with the shoulders.
		float handYaw = 0.53F - 1.42F*sweep - 0.20F*a.x;
		p.rightArmRotY = handYaw - 0.42F;
		p.leftArmRotY = handYaw + 0.42F;
		p.rightArmRotZ = 0.48F-0.83F*sweep;
		p.leftArmRotZ = 0.16F-0.78F*sweep;
		p.rightForeArmRotX = -1.15F+0.93F*reach+0.12F*a.x;
		p.leftForeArmRotX = -0.85F+0.65F*reach;
		p.hasHeadOverride = true;
		p.headWorldRotY = MathHelper.clamp((float) Math.toRadians(-Batting.SIDE),-1.48F,1.48F);
		return p;
	}
}
