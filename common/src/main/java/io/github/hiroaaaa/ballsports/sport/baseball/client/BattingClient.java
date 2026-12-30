package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BattingServer;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.Input;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class BattingClient {
	private static final Map<UUID, BattingClient> VIEWS = new HashMap<>();
	private static boolean held;
	private java.util.List<BaseballEntity> nearby = java.util.Collections.emptyList();
	final Batting state = new Batting();
	private long swing = -100, lastSwing = -100, received;
	private float oldX, oldY, weight, oldWeight;

	private BattingClient() {}

	public static void register() {
		PitchingScreen.register();
		PitchGuide.register();
		MaidBaseballAnimation.register();
		BallSportsServices.client().registerS2C(BattingServer.POSE, buf -> {
			UUID id = buf.readUuid();
			boolean active = buf.readBoolean();
			float yaw = active ? buf.readFloat() : 0;
			float x = active ? buf.readFloat() : 0;
			float y = active ? buf.readFloat() : 0;
			long start = active ? buf.readLong() : -100;
			long now = active ? buf.readLong() : 0;
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.execute(() -> {
				if (mc.world == null || mc.player == null) return;
				boolean self = id.equals(mc.player.getUuid());
				BattingClient view = VIEWS.computeIfAbsent(id, key -> new BattingClient());
				if (!active) {
					view.state.active = false;
					return;
				}
				if (self && !view.state.active) return;
				view.received = mc.world.getTime();
				view.state.active = true;
				view.state.bodyLockYaw = yaw;
				if (!self) {
					view.state.aimX = x;
					view.state.aimY = y;
				}
				if (view.lastSwing != start && now - start < Batting.END) {
					view.lastSwing = start;
					if (!self || view.received - view.swing >= Batting.END) view.swing = view.received - (now - start);
				}
			});
		});
		BallSportsServices.client().registerEndClientTick(BattingClient::tick);
		BallSportsServices.client().registerHudRender(BattingClient::hud);
		BallSportsServices.client().registerClientDisconnect(() -> {
			VIEWS.clear();
			PitchingScreen.cancelRequest();
			held = false;
		});
	}

	static BattingClient view(PlayerEntity player) {
		return VIEWS.get(player.getUuid());
	}

	private static BattingClient local() {
		PlayerEntity p = MinecraftClient.getInstance().player;
		BattingClient v = p == null ? null : view(p);
		return v != null && v.state.active ? v : null;
	}

	public static boolean active() { return local() != null; }

	public static void leaveForMenu(MinecraftClient mc) {
		BattingClient v = local();
		if (v != null && v.state.leaveForMenu(true, mc.currentScreen != null)) v.send(BattingServer.EXIT);
	}

	public static boolean use(MinecraftClient mc) {
		if (mc.player == null || mc.currentScreen != null) return false;
		if (!active() && PitchingScreen.request(mc)) return false;
		if (!mc.player.getMainHandStack().isOf(Baseball.BAT)) return false;
		if (held) return true;
		held = true;
		if (active()) local().exit();
		else if (BattingServer.safe(mc.player)) {
			BattingClient v = new BattingClient();
			v.state.enter(mc.player.getYaw(), mc.player.getInventory().selectedSlot);
			v.received = mc.world.getTime();
			VIEWS.put(mc.player.getUuid(), v);
			v.send(BattingServer.ENTER);
		}
		return true;
	}

	private void send(int op) {
		BallSportsServices.PLATFORM.sendToServer(BattingServer.INPUT, buf -> {
			buf.writeByte(op);
			buf.writeFloat(state.aimX);
			buf.writeFloat(state.aimY);
		});
	}

	private void exit() {
		state.active = false;
		send(BattingServer.EXIT);
	}

	public static boolean attack(MinecraftClient mc) {
		BattingClient v = local();
		if (v == null) return false;
		if (mc.world.getTime() - v.swing >= Batting.END) {
			v.swing = mc.world.getTime();
			v.send(BattingServer.SWING);
		}
		return true;
	}

	public static void keyboard(Input input) {
		BattingClient v = local();
		if (v == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (input.sneaking || mc.currentScreen != null) {
			v.exit();
			return;
		}
		if (mc.world.getTime() - v.swing >= Batting.END) {
			float x = v.state.aimX, y = v.state.aimY;
			v.state.steer((input.pressingRight ? 1 : 0) - (input.pressingLeft ? 1 : 0),
					(input.pressingForward ? 1 : 0) - (input.pressingBack ? 1 : 0));
			if (x != v.state.aimX || y != v.state.aimY) v.send(BattingServer.AIM);
		}
		input.movementForward = input.movementSideways = 0;
		input.pressingRight = input.pressingLeft = input.pressingForward = input.pressingBack = input.jumping = false;
	}

	public static void clampLook() {
		BattingClient v = local();
		if (v == null) return;
		PlayerEntity p = MinecraftClient.getInstance().player;
		float yaw = v.state.head(p.getYaw());
		p.setYaw(yaw);
		p.prevYaw = v.state.head(p.prevYaw);
		p.setHeadYaw(yaw);
		p.setPitch(MathHelper.clamp(p.getPitch(), -55, 60));
	}

	private static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) return;
		if (!mc.options.useKey.isPressed()) held = false;
		BattingClient self = local();
		if (self != null) {
			if (!self.state.check(BattingServer.safe(mc.player) && mc.currentScreen == null,
					mc.player.getInventory().selectedSlot)) self.exit();
			else {
				clampLook();
				if (!mc.options.hudHidden) {
					self.nearby = LoadedArea.entities(mc.world, BaseballEntity.class,
							mc.player.getBoundingBox().expand(24), ball -> true);
					for (BaseballEntity ball : self.nearby) PitchGuide.prepare(ball, mc);
				} else {
					self.nearby = java.util.Collections.emptyList();
				}
				mc.player.setVelocity(0, mc.player.getVelocity().y, 0);
			}
		}
		VIEWS.entrySet().removeIf(entry -> {
			BattingClient v = entry.getValue();
			PlayerEntity p = mc.world.getPlayerByUuid(entry.getKey());
			if (mc.world.getTime() - v.received > 45 && v.state.active) {
				if (p == mc.player) v.exit();
				else v.state.active = false;
			}
			v.oldWeight = v.weight;
			v.weight = MathHelper.clamp(v.weight + (v.state.active ? 0.25F : -0.2F), 0, 1);
			if (p != null && v.weight > 0) {
				float yaw = v.state.bodyLockYaw;
				p.prevBodyYaw = v.state.active ? yaw : MathHelper.lerpAngleDegrees(v.oldWeight, p.getYaw(), yaw);
				p.bodyYaw = v.state.active ? yaw : MathHelper.lerpAngleDegrees(v.weight, p.getYaw(), yaw);
			}
			v.oldX += (v.state.aimX - v.oldX) * 0.7F;
			v.oldY += (v.state.aimY - v.oldY) * 0.7F;
			return !v.state.active && v.weight == 0;
		});
	}

	Batting.Pose pose(PlayerEntity player, float partial) {
		double tick = player.getWorld().getTime() - swing + partial;
		float lerp = tick >= 0 && tick < Batting.END ? 1 : partial;
		return Batting.pose(MathHelper.lerp(lerp, oldX, state.aimX), MathHelper.lerp(lerp, oldY, state.aimY),
				tick, state.active && tick >= 0 && tick <= 5 ? Math.max(blend(partial), Batting.smooth(tick)) : blend(partial));
	}

	double blend(float partial) { return Batting.smooth(MathHelper.lerp(partial, oldWeight, weight)); }

	private static void hud(DrawContext ctx, float partial) {
		MinecraftClient mc = MinecraftClient.getInstance();
		BattingClient v = local();
		if (v == null || mc.options.hudHidden || mc.currentScreen != null) return;
		int h = mc.getWindow().getScaledHeight(), w = mc.getWindow().getScaledWidth();
		int rh = Math.min(46, Math.min((h - 96) / 3, w / 10));
		if (rh < 8) return;
		int rw = Math.round(rh * 0.81F), cx = w / 4, cy = Math.min(h / 2, h - 80 - rh);
		ctx.fill(cx-rw, cy-rh, cx+rw, cy+rh, 0x45100819);
		ctx.drawBorder(cx-rw, cy-rh, rw*2+1, rh*2+1, 0xCBFFFFFF);
		ctx.fill(cx-rw-2, cy-rh, cx-rw+1, cy-rh+rh/2, 0xFFFF304C);
		ctx.fill(cx+rw-1, cy+rh-rh/2, cx+rw+2, cy+rh, 0xFFFF304C);
		ctx.fill(cx-rw, cy, cx+rw, cy+1, 0x44FFFFFF);
		ctx.fill(cx, cy-rh, cx+1, cy+rh, 0x44FFFFFF);
		Vec3d f = Vec3d.fromPolar(0, v.state.bodyLockYaw - Batting.SIDE);
		Vec3d r = f.crossProduct(new Vec3d(0, 1, 0));
		PitchGuide.preview(ctx,cx,cy,rw,rh);
		for (int i = 0; i < v.nearby.size(); i++) {
			BaseballEntity ball = v.nearby.get(i);
			if (ball.isRemoved() || ball.getWorld() != mc.world || ball.getVelocity().dotProduct(f) >= 0) continue;
			Vec3d rel = ball.getLerpedPos(partial).subtract(mc.player.getPos()).add(0, 0.09, 0);
			double z = rel.dotProduct(f);
			if (z < 0 || Math.abs(rel.dotProduct(r) - 0.72) > 2) continue;
			int bx = cx + Math.round(rw * Batting.limit((float) ((rel.dotProduct(r) - 0.72) / Batting.WIDTH)));
			int by = cy - Math.round(rh * Batting.limit((float) ((rel.y - 1.1) / Batting.HEIGHT)));
			int size = z < 5 ? 3 : 2;
			ctx.fill(bx-size, by-size, bx+size+1, by+size+1, z < 5 ? 0xFFFFD456 : 0xFFFFFFFF);
		}
		int x = cx + Math.round(rw * v.state.aimX), y = cy - Math.round(rh * v.state.aimY);
		ctx.drawBorder(x-5, y-4, 11, 9, 0xFFFA2647);
		ctx.fill(x-7, y, x-2, y+1, 0xFFFFFFFF);
		ctx.fill(x+3, y, x+8, y+1, 0xFFFFFFFF);
	}
}
