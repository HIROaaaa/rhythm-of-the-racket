package io.github.hiroaaaa.ballsports.core.match;

/** An opponent still holding a racket after a match is not a new invitation. */
public final class MaidPlayState {
	private boolean waitForNewPlay;

	public boolean update(boolean matchActive, boolean participant, boolean freeBall, boolean readyOpponent) {
		if (matchActive) {
			waitForNewPlay = true;
			return participant;
		}
		if (freeBall || !readyOpponent) {
			waitForNewPlay = false;
		}
		return freeBall || (readyOpponent && !waitForNewPlay);
	}
}
