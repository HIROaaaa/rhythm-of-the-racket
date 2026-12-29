package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.block.BlockState;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

/**
 * 记分牌 3D 世界内实时数字渲染：直接在牌面正反两侧绘制当前局比分、大比分与发球标记。
 */
public class ScoreboardBlockEntityRenderer implements BlockEntityRenderer<ScoreboardBlockEntity> {

	private final TextRenderer textRenderer;
	private final java.util.Map<ScoreboardBlockEntity, AxisSample> axes = new java.util.WeakHashMap<>();

	static final class AxisSample {
		long tick;
		int delay;
		boolean badminton;
		Vec3d axis;

		boolean due(long now, boolean mode, BlockPos pos) {
			boolean first = delay == 0;
			if (first) {
				delay = 1 + (pos.hashCode() & 7);
			} else {
				if (badminton == mode && now >= tick && now - tick < delay) return false;
				delay = 20;
			}
			tick = now;
			badminton = mode;
			return !first;
		}
	}

	public ScoreboardBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {
		this.textRenderer = ctx.getTextRenderer();
	}

	@Override
	public void render(ScoreboardBlockEntity entity, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light, int overlay) {
		Direction facing = entity.getCachedState().contains(ScoreboardBlock.FACING)
				? entity.getCachedState().get(ScoreboardBlock.FACING)
				: Direction.NORTH;

		float baseYaw = switchFacingYaw(facing);
		Vec3d eye = net.minecraft.client.MinecraftClient.getInstance().gameRenderer.getCamera().getPos();
		double side = (eye.x - entity.getPos().getX() - 0.5) * facing.getOffsetX()
				+ (eye.z - entity.getPos().getZ() - 0.5) * facing.getOffsetZ();
		renderFace(entity, matrices, vertexConsumers, light, side >= 0 ? baseYaw : baseYaw + 180.0F);
	}

	private void renderFace(ScoreboardBlockEntity entity, MatrixStack matrices,
							VertexConsumerProvider vertexConsumers, int light, float yawDeg) {
		matrices.push();
		matrices.translate(0.5F, 0.50F, 0.5F);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawDeg));
		// 牌面厚度 z ∈ [5/16, 11/16]，向外偏 0.20F 保证贴在板前不 Z-fighting
		matrices.translate(0.0F, 0.0F, -0.20F);
		float scale = 0.0155F;
		matrices.scale(-scale, -scale, scale);

		// #2 按物理站位对齐记分牌左右两侧：换边（sideSignA 翻转）或从记分牌背面观看时，得分与发球箭头自动对应实际左右侧球台
		boolean aOnRight = isParticipantAOnRight(entity, yawDeg);
		int leftScore = aOnRight ? entity.getScoreB() : entity.getScoreA();
		int rightScore = aOnRight ? entity.getScoreA() : entity.getScoreB();
		int leftGames = aOnRight ? entity.getGamesB() : entity.getGamesA();
		int rightGames = aOnRight ? entity.getGamesA() : entity.getGamesB();

		boolean distant = io.github.hiroaaaa.ballsports.core.client.RenderDetail.distant(entity.getPos());
		if (!distant) {
			String titleStr = entity.getDisplayName().getString();
			matrices.push();
			matrices.translate(0.0F, -19.5F, 0.0F);
			matrices.scale(0.58F, 0.58F, 1.0F);
			int xTitle = -this.textRenderer.getWidth(titleStr) / 2;
			this.textRenderer.draw(titleStr, xTitle, 0, entity.isBadmintonMode() ? 0xFF7DD3FC : 0xFFFDE68A, false,
					matrices.peek().getPositionMatrix(), vertexConsumers,
					TextRenderer.TextLayerType.NORMAL, 0, light);
			matrices.pop();
		}
		String mainScore = entity.isBilliardsMode() ? leftGames + " : " + rightGames : leftScore + " : " + rightScore;
		if (!distant && entity.hasTeamLineup()) {
			String rosterLine = entity.getSoccerTeamCount(true) + "v" + entity.getSoccerTeamCount(false);
			matrices.push();
			matrices.translate(0.0F, -13.5F, 0.0F);
			matrices.scale(0.74F, 0.74F, 1.0F);
			int xRoster = -this.textRenderer.getWidth(rosterLine) / 2;
			this.textRenderer.draw(rosterLine, xRoster, 0, 0xFFCCCCCC, false,
					matrices.peek().getPositionMatrix(), vertexConsumers,
					TextRenderer.TextLayerType.NORMAL, 0, light);
			matrices.pop();
		} else if (!distant && entity.isNoRulesMode() && (entity.getTeamACount() > 2 || entity.getTeamBCount() > 2)) {
			int leftCount = aOnRight ? entity.getTeamBCount() : entity.getTeamACount();
			int rightCount = aOnRight ? entity.getTeamACount() : entity.getTeamBCount();
			String rosterLine = I18n.translate("gui.ballsports.scoreboard.roster_line", leftCount, rightCount);
			matrices.push();
			matrices.translate(0.0F, -13.5F, 0.0F);
			matrices.scale(0.74F, 0.74F, 1.0F);
			int xRoster = -this.textRenderer.getWidth(rosterLine) / 2;
			this.textRenderer.draw(rosterLine, xRoster, 0, 0xFFCCCCCC, false,
					matrices.peek().getPositionMatrix(), vertexConsumers,
					TextRenderer.TextLayerType.NORMAL, 0, light);
			matrices.pop();
		}
		int xMain = -this.textRenderer.getWidth(mainScore) / 2;
		this.textRenderer.draw(mainScore, xMain, -5, 0xFFFFFF, false,
				matrices.peek().getPositionMatrix(), vertexConsumers,
				TextRenderer.TextLayerType.NORMAL, 0, light);

		if (distant) {
			matrices.pop();
			return;
		}
		String gameLine = entity.isHockey() ? I18n.translate(entity.isHockeyFree()
				? "gui.ballsports.hockey.free" : "gui.ballsports.hockey.match") : entity.isBilliardsMode()
				? I18n.translate("gui.ballsports.scoreboard.billiards_race", (entity.getBestOf() + 1) / 2)
				: (entity.hasTeamLineup()
				? I18n.translate(entity.getMatchMode() == 2
						? "gui.ballsports.scoreboard.soccer_mode_penalty"
						: (entity.getMatchMode() == 1
								? "gui.ballsports.scoreboard.soccer_mode_5v5"
								: "gui.ballsports.scoreboard.soccer_mode_3v3"))
				: "(" + leftGames + " - " + rightGames + ")");
		int xGame = -this.textRenderer.getWidth(gameLine) / 2;
		this.textRenderer.draw(gameLine, xGame, 5, 0xFFD700, false,
				matrices.peek().getPositionMatrix(), vertexConsumers,
				TextRenderer.TextLayerType.NORMAL, 0, light);

		if (entity.getPhase() == ScoreboardBlockEntity.PHASE_INTERMISSION) {
			String sw = I18n.translate("gui.ballsports.scoreboard.intermission_short",
					entity.getIntermissionSecondsRemaining());
			int xSw = -this.textRenderer.getWidth(sw) / 2;
			this.textRenderer.draw(sw, xSw, 14, 0x38BDF8, false,
					matrices.peek().getPositionMatrix(), vertexConsumers,
					TextRenderer.TextLayerType.NORMAL, 0, light);
		} else if (entity.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
			if (entity.hasTeamLineup()) {
				int sec = Math.max(0, entity.getSoccerClockSeconds());
				String clk = entity.isHockey() ? I18n.translate("gui.ballsports.hockey.target", entity.getTargetPoints()) : entity.getMatchMode() == 2
						? I18n.translate("gui.ballsports.scoreboard.soccer_rounds", entity.getSoccerPenaltyRounds())
						: String.format("%02d:%02d", sec / 60, sec % 60);
				int xClk = -this.textRenderer.getWidth(clk) / 2;
				this.textRenderer.draw(clk, xClk, 14, 0x55FF55, false,
						matrices.peek().getPositionMatrix(), vertexConsumers,
						TextRenderer.TextLayerType.NORMAL, 0, light);
			} else {
				boolean serverIsA = (entity.getCurrentServerIndex() == 0);
				boolean serverIsRight = (serverIsA == aOnRight);
				String srv = entity.isBilliardsMode()
						? I18n.translate("gui.ballsports.scoreboard.billiards_turn", entity.getBilliardsShooter().getString())
						: I18n.translate(serverIsRight
						? "gui.ballsports.scoreboard.serve_right"
						: "gui.ballsports.scoreboard.serve_left");
				int xSrv = -this.textRenderer.getWidth(srv) / 2;
				this.textRenderer.draw(srv, xSrv, 14, 0x55FF55, false,
						matrices.peek().getPositionMatrix(), vertexConsumers,
						TextRenderer.TextLayerType.NORMAL, 0, light);
			}
		}
		matrices.pop();
	}

	private boolean isParticipantAOnRight(ScoreboardBlockEntity entity, float yawDeg) {
		if (entity.getWorld() == null || entity.isBilliardsMode() || entity.hasTeamLineup()) {
			return false;
		}
		long tick = entity.getWorld().getTime();
		AxisSample sample = axes.get(entity);
		// Spread the first neighbourhood scans across ticks while chunk meshes are uploading.
		if (sample == null) {
			sample = new AxisSample();
			axes.put(entity, sample);
		}
		if (sample.due(tick, entity.isBadmintonMode(), entity.getPos())) {
			sample.axis = findAxis(entity);
		}
		Vec3d uAxis = sample.axis;
		if (uAxis == null) {
			return false;
		}

		double rad = Math.toRadians(yawDeg);
		double dot = entity.getSideSignA() * (-uAxis.x * Math.cos(rad) + uAxis.z * Math.sin(rad));
		if (Math.abs(dot) > 0.25) {
			return dot > 0.0;
		}
		// 若记分牌垂直于长轴摆放，默认 A 在红方左侧
		return false;
	}

	private static Vec3d findAxis(ScoreboardBlockEntity entity) {
		Vec3d uAxis = null;
		if (entity.isBadmintonMode()) {
			BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(
					entity.getWorld(), Vec3d.ofCenter(entity.getPos()));
			if (court != null) {
				uAxis = court.uAxis();
			}
		}
		if (uAxis == null) {
			TableGeometry.TableSpec spec = TableGeometry.findTableSpec(entity.getWorld(), Vec3d.ofCenter(entity.getPos()));
			if (spec != null) {
				uAxis = spec.alongX ? new Vec3d(1.0, 0.0, 0.0) : new Vec3d(0.0, 0.0, 1.0);
			}
		}
		if (uAxis == null && !entity.isBadmintonMode()) {
			BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(
					entity.getWorld(), Vec3d.ofCenter(entity.getPos()));
			if (court != null) {
				uAxis = court.uAxis();
			}
		}
		return uAxis;
	}

	private static float switchFacingYaw(Direction facing) {
		switch (facing) {
			case SOUTH:
				return 180.0F;
			case WEST:
				return 90.0F;
			case EAST:
				return 270.0F;
			case NORTH:
			default:
				return 0.0F;
		}
	}
}
