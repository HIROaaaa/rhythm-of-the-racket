package io.github.hiroaaaa.ballsports.fabric;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.fabricmc.api.ModInitializer;

/** Fabric 端主入口。 */
public final class BallSportsFabric implements ModInitializer {

	@Override
	public void onInitialize() {
		BallSportsMod.init();
	}
}
