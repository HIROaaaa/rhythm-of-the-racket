package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

public final class BattingServer {
	public static final Identifier INPUT = BallSportsMod.id("bat_input");
	public static final Identifier POSE = BallSportsMod.id("bat_pose");
	public static final int ENTER = 0, EXIT = 1, AIM = 2, SWING = 3;
	private static final Map<ServerPlayerEntity, BattingServer> PLAYERS = new HashMap<>();

	private final Batting state = new Batting();
	private final Vec3d anchor, forward, right;
	private final World world;
	private long swing = -100, lastUpdate = -100;
	private boolean resolved = true, dirty;

	private BattingServer(ServerPlayerEntity player) {
		state.enter(player.getYaw(), player.getInventory().selectedSlot);
		world = player.getWorld();
		anchor = player.getPos();
		forward = Vec3d.fromPolar(0, state.bodyLockYaw - Batting.SIDE);
		right = forward.crossProduct(new Vec3d(0, 1, 0));
	}

	public static Vec3d forward(PlayerEntity player) {
		BattingServer pose = PLAYERS.get(player);
		return pose == null ? Vec3d.fromPolar(0, player.getYaw()) : pose.forward;
	}

	public static boolean active(PlayerEntity player) {
		BattingServer stance = PLAYERS.get(player);
		return stance != null && player instanceof ServerPlayerEntity && stance.valid((ServerPlayerEntity) player);
	}

	public static boolean safe(PlayerEntity player) {
		return player.isAlive() && player.isOnGround() && !player.hasVehicle() && !player.isSneaking()
				&& !player.isSpectator() && !player.isSleeping() && !player.isTouchingWater()
				&& !player.isInLava() && !player.getAbilities().flying && player.hurtTime == 0
				&& player.getMainHandStack().isOf(Baseball.BAT);
	}

	private boolean valid(ServerPlayerEntity player) {
		return state.check(world == player.getWorld() && safe(player) && player.squaredDistanceTo(anchor) < 0.09,
				player.getInventory().selectedSlot);
	}

	public static void register() {
		BallSportsServices.PLATFORM.registerC2S(INPUT, (server, player, buf) -> {
			int op = buf.readUnsignedByte();
			float x = buf.readFloat(), y = buf.readFloat();
			server.execute(() -> handle(player, op, x, y));
		});
		BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> PLAYERS.remove(player));
		BallSportsServices.PLATFORM.registerEndServerTick(server -> {
			Iterator<Map.Entry<ServerPlayerEntity, BattingServer>> it = PLAYERS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<ServerPlayerEntity, BattingServer> entry = it.next();
				ServerPlayerEntity player = entry.getKey();
				BattingServer stance = entry.getValue();
				if (!stance.valid(player)) {
					it.remove();
					broadcast(player, null);
				} else stance.tick(player);
			}
		});
	}

	private static void handle(ServerPlayerEntity player, int op, float x, float y) {
		BattingServer stance = PLAYERS.get(player);
		if (op == EXIT || (stance != null && !stance.valid(player))) {
			PLAYERS.remove(player);
			broadcast(player, null);
			return;
		}
		if (op == ENTER) {
			if (stance == null && safe(player)) {
				stance = new BattingServer(player);
				PLAYERS.put(player, stance);
			}
			broadcast(player, stance);
			return;
		}
		if (stance == null || (op != AIM && op != SWING) || !Float.isFinite(x) || !Float.isFinite(y)) return;
		long now = stance.world.getTime();
		if (now - stance.swing < Batting.END) return;
		stance.state.aimX = Batting.limit(x);
		stance.state.aimY = Batting.limit(y);
		stance.dirty = true;
		if (op == SWING) {
			stance.swing = now;
			stance.resolved = false;
			broadcast(player, stance);
		}
	}

	private void tick(ServerPlayerEntity player) {
		player.setSprinting(false);
		player.setVelocity(0, player.getVelocity().y, 0);
		if (player.squaredDistanceTo(anchor) > 0.0001) player.requestTeleport(anchor.x, anchor.y, anchor.z);
		player.bodyYaw = player.prevBodyYaw = state.bodyLockYaw;
		player.setYaw(state.head(player.getYaw()));
		player.setHeadYaw(player.getYaw());
		long now = world.getTime();
		if (!resolved && now - swing >= 5) {
			resolved = true;
			feedback(player, BaseballHitResult.Kind.SWING_MISS);
		}
		if (dirty || now - lastUpdate >= 15) broadcast(player, this);
	}

	private static void broadcast(ServerPlayerEntity player, BattingServer stance) {
		send(player, player, stance);
		for (ServerPlayerEntity other : BallSportsServices.PLATFORM.trackingPlayers(player)) send(other, player, stance);
		if (stance != null) {
			stance.dirty = false;
			stance.lastUpdate = stance.world.getTime();
		}
	}

	private static void send(ServerPlayerEntity to, ServerPlayerEntity actor, BattingServer stance) {
		BallSportsServices.PLATFORM.sendToPlayer(to, POSE, buf -> {
			buf.writeUuid(actor.getUuid());
			buf.writeBoolean(stance != null);
			if (stance != null) {
				buf.writeFloat(stance.state.bodyLockYaw);
				buf.writeFloat(stance.state.aimX);
				buf.writeFloat(stance.state.aimY);
				buf.writeLong(stance.swing);
				buf.writeLong(stance.world.getTime());
			}
		});
	}

	public static boolean contact(BaseballEntity ball, Vec3d start, Vec3d delta, int step, BaseballPhysics.Flight flight) {
		for (Map.Entry<ServerPlayerEntity, BattingServer> entry : PLAYERS.entrySet()) {
			BattingServer stance = entry.getValue();
			ServerPlayerEntity player = entry.getKey();
			if (stance.resolved || stance.world != ball.getWorld() || ball.squaredDistanceTo(player) > 9
					|| !stance.valid(player)) continue;
			double tick = stance.world.getTime() - stance.swing + (double) step / BaseballPhysics.STEPS;
			V a = stance.local(start.subtract(stance.anchor));
			Batting.Contact hit = stance.state.sweep(a, a.add(stance.local(delta)), tick, 1.0 / BaseballPhysics.STEPS);
			if (hit == null || !player.canSee(ball)) continue;
			V spin = stance.local(new Vec3d(flight.spin.x, flight.spin.y, flight.spin.z));
			BaseballHitResult result = BaseballPhysics.hit(hit.horizontal, hit.height, hit.timing,
					flight.velocity.length(), spin.x, spin.y);
			if (result.kind == BaseballHitResult.Kind.SWING_MISS) continue;
			stance.resolved = true;
			ball.applyHit(player, result, stance.forward);
			if (result.kind == BaseballHitResult.Kind.HOME_RUN) {
				player.sendMessage(Text.translatable("baseball.ballsports.sweet").formatted(Formatting.GOLD),true);
			} else feedback(player, result.kind);
			return true;
		}
		return false;
	}

	private V local(Vec3d v) {
		return new V(v.dotProduct(right), v.y, v.dotProduct(forward));
	}

	private static void feedback(ServerPlayerEntity player, BaseballHitResult.Kind kind) {
		player.sendMessage(Text.translatable("baseball.ballsports.hit." + kind.name().toLowerCase(Locale.ROOT))
				.formatted(kind == BaseballHitResult.Kind.HOME_RUN ? Formatting.GOLD : Formatting.WHITE), true);
	}
}
