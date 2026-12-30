package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import net.minecraft.client.MinecraftClient;

/**
 * Client-only S2C receiver for mahjong table sync packets.
 * Isolated from {@link MahjongNetwork} so dedicated servers never load client classes.
 */
public final class MahjongClientNetworking {

	private MahjongClientNetworking() {
	}

	public static void register() {
		BallSportsServices.client().registerS2C(MahjongNetwork.MAHJONG_SYNC_CHANNEL, buf -> {
			S2CMahjongTableSyncPacket pkt = S2CMahjongTableSyncPacket.read(buf);
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.execute(() -> {
				SpiritFeedback.onSync(mc, pkt.getView());
				MahjongNetwork.onClientSyncReceived(pkt.getView(), pkt.isOpenScreen());
			});
		});
	}
}
