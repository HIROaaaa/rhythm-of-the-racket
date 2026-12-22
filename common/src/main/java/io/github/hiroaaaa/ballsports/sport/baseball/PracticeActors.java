package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.WeakHashMap;

/** Short-lived server poses. Optional actors need no client or task types here. */
public final class PracticeActors {
	public static final Identifier POSE = BallSportsMod.id("practice_pose");
	private static final Map<LivingEntity, PracticeActors> ACTIVE = new WeakHashMap<>();
	private final Batting aim = new Batting();
	private Vec3d forward;
	private double swing = -100;
	private long seen;
	private int lastPitch = -1;
	private boolean hit;

	private static boolean waiting(LivingEntity e) {
		if (!e.isAlive() || !e.getMainHandStack().isOf(Baseball.BAT)) return false;
		boolean player = e instanceof PlayerEntity;
		PracticeActors actor = ACTIVE.get(e);
		return Practice.ready(player, player && BattingServer.active((PlayerEntity) e),
				actor != null && actor.lastPitch < 0 && e.getWorld().getTime() - actor.seen <= 2);
	}

	public static LivingEntity ready(ServerWorld world, Vec3d plate) {
		LivingEntity best = null;
		double nearest = 4;
		for (LivingEntity e : LoadedArea.entities(world, LivingEntity.class, new Box(plate, plate).expand(2), PracticeActors::waiting)) {
			double d = e.squaredDistanceTo(plate);
			if (d < nearest) {
				best = e;
				nearest = d;
			}
		}
		return best;
	}

	public static LivingEntity target(LivingEntity pitcher) {
		LivingEntity best = null;
		double nearest = 24*24;
		Vec3d look = Vec3d.fromPolar(0, pitcher.getYaw());
		for (LivingEntity e : LoadedArea.entities(pitcher.getWorld(), LivingEntity.class, pitcher.getBoundingBox().expand(24),
				v -> !v.isSpectator() && v.isAlive() && v.getMainHandStack().isOf(Baseball.BAT))) {
			double d = pitcher.squaredDistanceTo(e);
			if (d < 36 || d >= nearest || !pitcher.canSee(e) || e.getPos().subtract(pitcher.getPos()).dotProduct(look) <= 0) continue;
			if (!waiting(e)) continue;
			best = e;
			nearest = d;
		}
		return best;
	}

	public static Vec3d forward(LivingEntity e) {
		return e instanceof PlayerEntity ? BattingServer.forward((PlayerEntity) e) : ACTIVE.get(e).forward;
	}

	public static Vec3d zone(LivingEntity e) {
		Vec3d f = forward(e);
		return e.getPos().add(f.multiply(0.54)).add(f.crossProduct(new Vec3d(0,1,0)).multiply(0.72)).add(0,1.10,0);
	}

	public static void update(LivingEntity actor, Vec3d forward, float x, float y, double swing, int windup) {
		long now = actor.getWorld().getTime();
		PracticeActors pose = ACTIVE.computeIfAbsent(actor, key -> new PracticeActors());
		boolean changed = pose.swing != swing || pose.aim.aimX != x || pose.aim.aimY != y || pose.seen+1 != now;
		if (pose.swing != swing) pose.hit = false;
		pose.seen = now;
		pose.forward = forward;
		pose.aim.aimX = x;
		pose.aim.aimY = y;
		pose.swing = swing;
		boolean cue = windup == 1 || windup == Practice.WINDUP || (windup == 0 && pose.lastPitch != 0);
		pose.lastPitch = windup;
		if (!changed && !cue && now % 6 != 0) return;
		for (ServerPlayerEntity player : BallSportsServices.PLATFORM.trackingPlayers(actor)) {
			BallSportsServices.PLATFORM.sendToPlayer(player, POSE, buf -> {
				buf.writeUuid(actor.getUuid());
				buf.writeVarInt(actor.getId());
				buf.writeFloat(actor.bodyYaw);
				buf.writeFloat(x);
				buf.writeFloat(y);
				buf.writeDouble(swing);
				buf.writeFloat((float) (now - swing));
				buf.writeInt(windup);
			});
		}
	}

	public static void clear(LivingEntity actor) { ACTIVE.remove(actor); }

	public static boolean contact(BaseballEntity ball, Vec3d start, Vec3d delta, int step, BaseballPhysics.Flight flight) {
		for (Map.Entry<LivingEntity, PracticeActors> entry : ACTIVE.entrySet()) {
			LivingEntity actor = entry.getKey();
			PracticeActors pose = entry.getValue();
			if (actor == null || pose.hit || actor.getWorld() != ball.getWorld() || !waiting(actor)
					|| actor.squaredDistanceTo(ball) > 9) continue;
			double tick = actor.getWorld().getTime() - pose.swing + (double) step/BaseballPhysics.STEPS;
			Vec3d f = pose.forward, right = f.crossProduct(new Vec3d(0,1,0));
			Vec3d p = start.subtract(actor.getPos());
			V a = new V(p.dotProduct(right), p.y, p.dotProduct(f));
			V d = new V(delta.dotProduct(right), delta.y, delta.dotProduct(f));
			Batting.Contact c = pose.aim.sweep(a, a.add(d), tick, 1.0/BaseballPhysics.STEPS);
			if (c == null || !actor.canSee(ball)) continue;
			BaseballHitResult result = BaseballPhysics.hit(c.horizontal, c.height, c.timing, flight.velocity.length(),
					flight.spin.x*right.x + flight.spin.z*right.z, flight.spin.y);
			if (result.kind == BaseballHitResult.Kind.SWING_MISS) continue;
			pose.hit = true;
			ball.applyHit(actor, result, f);
			return true;
		}
		return false;
	}
}
