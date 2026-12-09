package io.github.hiroaaaa.ballsports.neoforge;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsSettingsScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * NeoForge 1.21.1 客户端独立入口：仅在物理客户端加载，保证专用服务端不触碰任何客户端类。
 */
@Mod(value = BallSportsMod.MOD_ID, dist = Dist.CLIENT)
public final class BallSportsNeoForgeClient {

	public BallSportsNeoForgeClient(IEventBus modBus, ModContainer modContainer) {
		NeoForgeClientPlatformHelper.initModBus(modBus);
		modContainer.registerExtensionPoint(
				IConfigScreenFactory.class,
				(container, parent) -> new BallSportsSettingsScreen(parent)
		);
		BallSportsClient.init();
	}
}
