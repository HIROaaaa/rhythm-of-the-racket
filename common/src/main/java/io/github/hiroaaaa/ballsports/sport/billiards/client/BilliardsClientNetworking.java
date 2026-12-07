package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

/**
 * Client S2C receiver for remote billiards bridge stance and stroke playback.
 */
public final class BilliardsClientNetworking {

	private BilliardsClientNetworking() {
	}

	public static void register() {
		BallSportsServices.client().registerS2C(BilliardsNetwork.S2C_POSE_CHANNEL, buf -> {
			UUID actorUuid = buf.readUuid();
			int entityId = buf.readVarInt();
			BlockPos tablePos = buf.readBlockPos();
			boolean active = buf.readBoolean();
			float localYaw = buf.readFloat();
			float power = buf.readFloat();
			boolean usingRestCue = buf.readBoolean();
			boolean strokeTrigger = buf.readBoolean();
			MinecraftClient.getInstance().execute(() ->
					BilliardsClientAnimator.applyRemotePose(
							actorUuid, entityId, tablePos, active, localYaw, power, usingRestCue, strokeTrigger));
		});
	}
}
