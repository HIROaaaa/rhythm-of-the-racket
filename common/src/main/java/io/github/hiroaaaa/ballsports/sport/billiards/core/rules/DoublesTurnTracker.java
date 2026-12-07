package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;

/**
 * Tracks active shooter seat rotation for both 1v1 Singles (0=P1, 1=P2)
 * and 2v2 Doubles (0=A1, 1=B1, 2=A2, 3=B2).
 */
public final class DoublesTurnTracker {

	private BilliardsMatchFormat format;
	private int teamASubIndex;
	private int teamBSubIndex;

	public DoublesTurnTracker(BilliardsMatchFormat format) {
		this.format = format != null ? format : BilliardsMatchFormat.SINGLES;
		this.teamASubIndex = 0;
		this.teamBSubIndex = 0;
	}

	public BilliardsMatchFormat format() {
		return this.format;
	}

	public void setFormat(BilliardsMatchFormat format) {
		this.format = format != null ? format : BilliardsMatchFormat.SINGLES;
		if (this.format == BilliardsMatchFormat.SINGLES) {
			this.teamASubIndex = 0;
			this.teamBSubIndex = 0;
		}
	}

	public void reset() {
		this.teamASubIndex = 0;
		this.teamBSubIndex = 0;
	}

	public int teamASubIndex() {
		return this.teamASubIndex;
	}

	public int teamBSubIndex() {
		return this.teamBSubIndex;
	}

	public void restoreSubIndices(int teamASub, int teamBSub) {
		this.teamASubIndex = (teamASub & 1);
		this.teamBSubIndex = (teamBSub & 1);
	}

	public int activeSeatIndex(PlayerSeat team) {
		boolean teamA = (team == null || team == PlayerSeat.PLAYER_ONE);
		if (this.format != BilliardsMatchFormat.DOUBLES) {
			return teamA ? 0 : 1;
		}
		if (teamA) {
			return this.teamASubIndex == 0 ? 0 : 2;
		}
		return this.teamBSubIndex == 0 ? 1 : 3;
	}

	/**
	 * Advances sub-index for the outgoing team when possession switches to the opposing team.
	 * Thus consecutive misses cycle A1(0) -> B1(1) -> A2(2) -> B2(3) -> A1(0),
	 * while potting keeps the same partner at the table.
	 */
	public void onTurnResolved(PlayerSeat previousTeam, PlayerSeat nextTeam, boolean turnContinues) {
		if (this.format != BilliardsMatchFormat.DOUBLES || turnContinues) {
			return;
		}
		if (previousTeam == null || nextTeam == null || previousTeam == nextTeam) {
			return;
		}
		if (previousTeam == PlayerSeat.PLAYER_ONE) {
			this.teamASubIndex ^= 1;
		} else {
			this.teamBSubIndex ^= 1;
		}
	}

	public static PlayerSeat teamOfSeat(int seatIndex) {
		return (seatIndex % 2 == 0) ? PlayerSeat.PLAYER_ONE : PlayerSeat.PLAYER_TWO;
	}
}
