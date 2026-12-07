package io.github.hiroaaaa.pingpong.fabric;

import io.github.hiroaaaa.pingpong.PingPongMod;
import net.fabricmc.api.ModInitializer;

/** Fabric 端主入口。 */
public final class PingPongFabric implements ModInitializer {

	@Override
	public void onInitialize() {
		PingPongMod.init();
	}
}
