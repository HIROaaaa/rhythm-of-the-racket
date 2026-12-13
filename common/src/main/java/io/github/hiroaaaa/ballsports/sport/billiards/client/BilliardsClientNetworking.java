package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Phase;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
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
			float tipX = buf.isReadable() ? buf.readFloat() : 0.0F;
			float tipY = buf.isReadable() ? buf.readFloat() : 0.0F;
			boolean hasOrigin = buf.isReadable() && buf.readBoolean();
			double originX = (buf.readableBytes() >= Double.BYTES) ? buf.readDouble() : 0.0;
			double originZ = (buf.readableBytes() >= Double.BYTES) ? buf.readDouble() : 0.0;
			float anchorYaw = buf.readableBytes() >= Float.BYTES ? buf.readFloat() : localYaw;
			float elevation = buf.readableBytes() >= Float.BYTES ? buf.readFloat() : 0.0F;
			int stage = buf.readableBytes() >= 10 ? buf.readUnsignedByte() : -1;
			Phase phase = stage >= 0 && stage < Phase.values().length ? Phase.values()[stage] : null;
			int tick = phase == null ? 0 : buf.readUnsignedByte();
			float feetX = phase == null ? 0 : buf.readFloat();
			float feetZ = phase == null ? 0 : buf.readFloat();
			MinecraftClient.getInstance().execute(() ->
					BilliardsClientAnimator.applyRemotePose(
							actorUuid, entityId, tablePos, active, localYaw, power,
							usingRestCue, strokeTrigger, tipX, tipY, hasOrigin, originX, originZ, anchorYaw, elevation,
							phase, tick, feetX, feetZ));
		});

		BallSportsServices.client().registerS2C(BilliardsNetwork.S2C_OPEN_SETTINGS_CHANNEL, buf -> {
			BlockPos tablePos = buf.readBlockPos();
			boolean snookerTable = buf.readBoolean();
			BilliardsGameMode gameMode = BilliardsGameMode.byId(buf.readVarInt());
			BilliardsMatchFormat matchFormat = BilliardsMatchFormat.byId(buf.readVarInt());
			int maidDiff = buf.readVarInt();
			UUID[] boundUuids = new UUID[4];
			String[] boundNames = new String[4];
			for (int i = 0; i < 4; i++) {
				boundNames[i] = "";
				if (buf.readBoolean()) {
					boundUuids[i] = buf.readUuid();
					boundNames[i] = buf.readString(64);
				}
			}
			int nearbyCount = buf.readVarInt();
			List<BilliardsMaidBridge.NearbyMaidInfo> nearby = new ArrayList<BilliardsMaidBridge.NearbyMaidInfo>(Math.max(0, nearbyCount));
			for (int i = 0; i < nearbyCount; i++) {
				UUID u = buf.readUuid();
				String name = buf.readString(64);
				boolean holdingCue = buf.readBoolean();
				nearby.add(new BilliardsMaidBridge.NearbyMaidInfo(u, name, holdingCue));
			}
			int globalDifficulty = buf.isReadable() ? buf.readVarInt() : 1;
			boolean canEditGlobal = buf.isReadable() && buf.readBoolean();
			boolean seriesLocked = buf.isReadable() && buf.readBoolean();
			boolean practice = buf.isReadable() && buf.readBoolean();
			int shotClockSeconds = buf.isReadable() ? buf.readVarInt() : 0;
			boolean open = !buf.isReadable() || buf.readBoolean();
			BilliardsSettingsScreen.TableSnapshot snapshot = new BilliardsSettingsScreen.TableSnapshot(
					tablePos, snookerTable, gameMode, matchFormat, maidDiff, boundUuids, boundNames, nearby, globalDifficulty, canEditGlobal,
					seriesLocked, practice, shotClockSeconds);
			MinecraftClient.getInstance().execute(() -> {
				MinecraftClient client = MinecraftClient.getInstance();
				if (client.currentScreen instanceof BilliardsSettingsScreen) {
					BilliardsSettingsScreen screen = (BilliardsSettingsScreen) client.currentScreen;
					if (screen.matchesTable(tablePos)) {
						screen.applySnapshot(snapshot);
						return;
					}
				}
				if (open) {
					client.setScreen(new BilliardsSettingsScreen(client.currentScreen, snapshot));
				}
			});
		});
	}
}
