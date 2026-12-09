package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongConfigContainer;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;

/**
 * Client-only Touhou Little Maid compatibility registration.
 * Isolated from common compat classes so dedicated servers never reference maid GUI classes.
 */
public final class MaidPingPongClientCompat {

	private MaidPingPongClientCompat() {
	}

	public static void registerClient() {
		BallSportsServices.client().registerHandledScreen(MaidPingPongConfigContainer.TYPE, MaidPingPongConfigGui::new);
	}
}
