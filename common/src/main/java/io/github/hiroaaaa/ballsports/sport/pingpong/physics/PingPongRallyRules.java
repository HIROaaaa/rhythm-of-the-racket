package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

import java.util.UUID;

/**
 * 纯 Java 乒乓球回合合法性、出台出界实时锁死与拦截犯规裁决器（零 Minecraft 依赖，支持 JUnit 直测）。
 *
 * <p>核心状态机：</p>
 * <ul>
 *   <li>{@code strikerSide}：最近一次合法击球方所在半台（{@code -1} 或 {@code +1}）；</li>
 *   <li>{@code receiverTableBounces}：本拍击出后已在对方半台（{@code -strikerSide}）有效弹跳的次数；</li>
 *   <li>{@code pointResolved}：回合死球锁（一旦判负结束，本球彻底锁死，严禁任何后续挥拍重置或取消失分）。</li>
 * </ul>
 */
public final class PingPongRallyRules {

	/** 只对尚在抛起或对拉的球调用。无球桌时，身边可击打的来球也锁定发球。 */
	public static <T> boolean blocksServe(UUID player, UUID server, UUID hitter,
			boolean sameMatch, T table, T ballTable, double distanceSquared) {
		return player.equals(server) || player.equals(hitter) || sameMatch
				|| (ballTable != null ? ballTable.equals(table) : distanceSquared <= 4.2 * 4.2);
	}

	public static boolean canRecover(UUID player, UUID server, boolean ended,
			boolean returning, boolean reserved) {
		return !reserved && (ended || returning) && player.equals(server);
	}

	/** 空中飞行出台检测结果 */
	public enum InFlightOutcome {
		/** 仍在合理飞行范围内，继续回合 */
		CONTINUE,
		/** 击球方尚未在对方半台弹跳即飞出台外（出台/出界）—— 判击球方输 1 分并锁死 */
		STRIKER_OOB_FAULT
	}

	/** 击球瞬间的合法性预裁决（必须在改写速度、lastHitter 与重置死球标记前调用） */
	public enum HitAttemptVerdict {
		/** 处于抛球待发状态，允许正常发球启动回合 */
		ALLOW_SERVE,
		/** 已在接球方半台合法弹跳 1 次，允许正常回击并反转回合 */
		ALLOW_RETURN,
		/** 回合已锁死结束（死球），静默拒绝一切改写 */
		REJECT_DEAD_BALL,
		/** 来球尚未在接球方半台弹跳且已处于台面 XZ 边界之外（出台被截击）—— 立即判击球方输 1 分 */
		FAULT_STRIKER_OOB,
		/** 来球尚未在接球方半台弹跳且仍在台面 XZ 上方被接球方凌空拦截 —— 立即判拦截方输 1 分 */
		FAULT_RECEIVER_VOLLEY,
		/** 接球方半台已弹跳 >= 2 次（已落地超时死球）—— 立即锁定接球方输 1 分，严禁滞后回击洗白 */
		FAULT_RECEIVER_DOUBLE_BOUNCE,
		/** 未过网或击球方在同一侧连续击球两次（连击犯规）—— 立即判击球方输 1 分 */
		FAULT_STRIKER_DOUBLE_HIT
	}

	private PingPongRallyRules() {
	}

	/** 判断球（含半径余量）当前投影是否仍位于球台 XZ 台面范围之内。 */
	public static boolean isWithinTableXZ(double relU, double relW,
										  double halfAlong, double halfAcross,
										  double marginXZ) {
		double m = Math.max(0.0, marginXZ);
		return Math.abs(relU) <= halfAlong + m
				&& Math.abs(relW) <= halfAcross + m;
	}

	/**
	 * 实时检测未弹跳飞出台外（不等待落到地面 block）。
	 *
	 * @param awaitingServe        是否处于待发抛球态
	 * @param pointResolved        是否已死球锁定
	 * @param strikerSide          击球方半台号（-1 / +1，0 表示无主状态）
	 * @param servePhase           0=对拉, 1=发球未落己台, 2=发球已落己台待过网
	 * @param receiverTableBounces 本拍在对方半台的弹跳次数
	 * @param relU                 球相对球台中心沿长轴坐标（+1 侧为正）
	 * @param relW                 球相对球台中心沿宽轴坐标
	 * @param ballY                球底 Y
	 * @param velU                 长轴速度
	 * @param velW                 宽轴速度
	 * @param tableTopY            台面 Y
	 * @param halfAlong            台面半长
	 * @param halfAcross           台面半宽
	 * @param ballRadius           球体半径
	 */
	public static InFlightOutcome evaluateInFlightOutOfBounds(
			boolean awaitingServe, boolean pointResolved,
			int strikerSide, int servePhase, int receiverTableBounces,
			double relU, double relW, double ballY,
			double velU, double velW,
			double tableTopY, double halfAlong, double halfAcross, double ballRadius) {
		return evaluateInFlightOutOfBounds(awaitingServe, pointResolved, strikerSide, servePhase, receiverTableBounces,
				relU, relW, ballY, velU, 0.0, velW, tableTopY, halfAlong, halfAcross, ballRadius);
	}

	public static InFlightOutcome evaluateInFlightOutOfBounds(
			boolean awaitingServe, boolean pointResolved,
			int strikerSide, int servePhase, int receiverTableBounces,
			double relU, double relW, double ballY,
			double velU, double velY, double velW,
			double tableTopY, double halfAlong, double halfAcross, double ballRadius) {
		if (awaitingServe || pointResolved || strikerSide == 0 || receiverTableBounces > 0) {
			return InFlightOutcome.CONTINUE;
		}
		int oppSign = -strikerSide;
		double uTowardOpp = relU * oppSign;
		double vTowardOpp = velU * oppSign;
		double endMargin = ballRadius + 0.08;
		double sideMargin = ballRadius + 0.14;

		// 1. 飞越对方底线之外且仍在向外飞或已低于台面
		if (uTowardOpp > halfAlong + endMargin
				&& (vTowardOpp >= -0.02 || ballY < tableTopY - 0.02)) {
			return InFlightOutcome.STRIKER_OOB_FAULT;
		}

		// 2. 非刚抛击阶段，若横越左右边线之外且仍向边线外飞或已低于台面
		boolean pastOwnEndline = uTowardOpp > -halfAlong;
		if ((servePhase != 1 || pastOwnEndline)
				&& Math.abs(relW) > halfAcross + sideMargin
				&& (relW * velW > 0.0 || ballY < tableTopY - 0.02)) {
			return InFlightOutcome.STRIKER_OOB_FAULT;
		}

		// 3. 发球或反拉时倒飞出本方端线外且继续外飞或低于台面
		if (servePhase != 1 && uTowardOpp < -(halfAlong + endMargin + 0.35)
				&& (vTowardOpp < -0.02 || ballY < tableTopY - 0.10)) {
			return InFlightOutcome.STRIKER_OOB_FAULT;
		}

		// 4. 己方非发球半场区间完全坠落至台面以下且位于台外（允许底线后低球弧圈/削球向上向前拉起）
		if (ballY < tableTopY - 0.18
				&& !isWithinTableXZ(relU, relW, halfAlong, halfAcross, ballRadius + 0.04)) {
			boolean risingLowReturnFromOwnEnd = uTowardOpp < -halfAlong
					&& vTowardOpp > 0.05
					&& velY > 0.02
					&& ballY >= tableTopY - 0.85;
			if (!risingLowReturnFromOwnEnd) {
				return InFlightOutcome.STRIKER_OOB_FAULT;
			}
		}

		return InFlightOutcome.CONTINUE;
	}

	/**
	 * 任意击球（玩家/女仆/随机挽救击球）触发前执行合法性裁决，杜绝出台截击或死球复活。
	 *
	 * @param hitterSide 击球者所处半台号（-1 或 +1；若无法区分则传 {@code -strikerSide}）
	 */
	public static HitAttemptVerdict judgePreHitAttempt(
			boolean awaitingServe, boolean pointResolved, boolean returning,
			int strikerSide, int hitterSide, int servePhase, int receiverTableBounces,
			double relU, double relW, double halfAlong, double halfAcross, double ballRadius) {
		if (pointResolved || returning) {
			return HitAttemptVerdict.REJECT_DEAD_BALL;
		}
		if (awaitingServe || strikerSide == 0) {
			return HitAttemptVerdict.ALLOW_SERVE;
		}
		if (receiverTableBounces >= 2) {
			return HitAttemptVerdict.FAULT_RECEIVER_DOUBLE_BOUNCE;
		}
		if (receiverTableBounces == 1) {
			if (hitterSide != 0 && hitterSide == strikerSide) {
				return HitAttemptVerdict.FAULT_STRIKER_DOUBLE_HIT;
			}
			return HitAttemptVerdict.ALLOW_RETURN;
		}
		// receiverTableBounces == 0：来球尚未在接球方半台有效弹跳
		if (hitterSide != 0 && hitterSide == strikerSide) {
			return HitAttemptVerdict.FAULT_STRIKER_DOUBLE_HIT;
		}
		// 判定球是否已经飞出球台 XZ 边界之外（包含端线/边线投影外，仅放宽发球首跳在本方半台未过网前不误杀，但此时 hitterSide == -strikerSide）
		boolean withinTable = isWithinTableXZ(relU, relW, halfAlong, halfAcross, ballRadius);
		if (!withinTable) {
			return HitAttemptVerdict.FAULT_STRIKER_OOB;
		}
		return HitAttemptVerdict.FAULT_RECEIVER_VOLLEY;
	}
}
