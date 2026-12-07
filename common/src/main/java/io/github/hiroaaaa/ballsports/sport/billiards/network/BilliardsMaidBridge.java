package io.github.hiroaaaa.ballsports.sport.billiards.network;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Optional soft-dependency bridge for scanning and resolving nearby tamed Touhou Little Maids
 * for billiards seat binding (zero hard references to optional mod classes).
 */
public interface BilliardsMaidBridge {

	final class NearbyMaidInfo {
		public final UUID uuid;
		public final String name;
		public final boolean holdingCue;

		public NearbyMaidInfo(UUID uuid, String name, boolean holdingCue) {
			this.uuid = uuid;
			this.name = name != null ? name : "";
			this.holdingCue = holdingCue;
		}
	}

	boolean isAvailable();

	List<NearbyMaidInfo> findNearbyTamedMaids(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester);

	String resolveMaidName(ServerWorld world, UUID maidUuid);

	final class Registry {
		private static volatile BilliardsMaidBridge bridge;

		private Registry() {
		}
	}

	static void register(BilliardsMaidBridge bridge) {
		Registry.bridge = bridge;
	}

	static boolean isMaidSupportAvailable() {
		BilliardsMaidBridge b = Registry.bridge;
		return b != null && b.isAvailable();
	}

	static List<NearbyMaidInfo> tryFindNearbyTamedMaids(ServerWorld world,
														BlockPos tablePos,
														double radius,
														PlayerEntity requester) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && tablePos != null) {
			return b.findNearbyTamedMaids(world, tablePos, radius, requester);
		}
		return Collections.emptyList();
	}

	static String tryResolveMaidName(ServerWorld world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			return b.resolveMaidName(world, maidUuid);
		}
		return "";
	}
}
