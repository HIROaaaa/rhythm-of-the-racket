package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Render both views from the same release. Network positions are interpolated and lag the simulation. */
final class PitchGuide {
	private static final Map<BaseballEntity, PitchGuide> CACHE = new WeakHashMap<>();
	private final Vec3d forward, right, feet;
	private final List<Vec3d> arc = new ArrayList<>();

	private PitchGuide(BaseballEntity ball, Vec3d f, Vec3d player) {
		forward = f;
		right = f.crossProduct(new Vec3d(0,1,0));
		feet = player;
		Vec3d origin = ball.releasePoint().subtract(feet);
		double distance = origin.dotProduct(f) - 0.54;
		for (V v : Practice.trace(ball.releaseFlight(), new V(-f.x,0,-f.z), distance))
			arc.add(origin.add(v.x,v.y,v.z));
	}

	static PitchGuide visible(BaseballEntity ball, float partial) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || ball.guideId() != mc.player.getId() || mc.currentScreen != null
				|| mc.options.hudHidden || !BattingClient.active()) return null;
		Batting state = BattingClient.view(mc.player).state;
		Vec3d f = Vec3d.fromPolar(0, state.bodyLockYaw - Batting.SIDE);
		Vec3d feet = mc.player.getPos();
		if (mc.player.getRotationVec(partial).dotProduct(f) < 0.5
				|| ball.getLerpedPos(partial).subtract(feet).dotProduct(f) <= 0.54) return null;
		PitchGuide guide = CACHE.get(ball);
		if (guide == null || !guide.forward.equals(f) || feet.squaredDistanceTo(guide.feet) > 0.0001) {
			guide = new PitchGuide(ball,f,feet);
			CACHE.put(ball, guide);
		}
		return guide.arc.isEmpty() ? null : guide;
	}

	void world(MatrixStack.Entry matrix, VertexConsumerProvider buffers, Vec3d position) {
		VertexConsumer lines = buffers.getBuffer(RenderLayer.getLines());
		Vec3d center = position.subtract(feet).add(0,0.09,0);
		Vec3d previous = Vec3d.ZERO;
		for (int i=1; i<arc.size(); i++) {
			Vec3d next = arc.get(i).subtract(center);
			if (next.dotProduct(forward) >= 0) continue;
			Vec3d tangent = next.subtract(previous).normalize();
			if (tangent.lengthSquared() == 0) continue;
			int alpha = 68 + 116*i/arc.size();
			for (Vec3d p : new Vec3d[]{previous,next}) {
				lines.vertex(matrix,(float)p.x,(float)p.y,(float)p.z).color(102,235,255,alpha)
						.normal(matrix,(float)tangent.x,(float)tangent.y,(float)tangent.z);
			}
			previous = next;
		}
	}

	void hud(DrawContext ctx, int cx, int cy, int rw, int rh) {
		int x = cx, y = cy;
		for (int i=0; i<arc.size(); i++) {
			Vec3d p = arc.get(i);
			double scale = 1 / (1 + 0.32*Math.max(0, p.dotProduct(forward)-0.54));
			int nx = cx + Math.round(rw*Batting.limit((float)((p.dotProduct(right)-0.72)*scale/Batting.WIDTH)));
			int ny = cy - Math.round(rh*Batting.limit((float)((p.y-1.10)*scale/Batting.HEIGHT)));
			int pixels = Math.max(Math.abs(nx-x),Math.abs(ny-y));
			if (i > 0) for (int j=1; j<=pixels; j++) {
				int px = x+(nx-x)*j/pixels, py = y+(ny-y)*j/pixels;
				ctx.fill(px,py,px+2,py+2,0x9967E8FF);
			}
			x = nx;
			y = ny;
		}
		for (int i=0; i<28; i++) {
			double angle = i*Math.PI/14;
			int px = x+(int)Math.round(5*Math.cos(angle)), py = y+(int)Math.round(5*Math.sin(angle));
			ctx.fill(px,py,px+2,py+2,0xFF67E8FF);
		}
	}
}
