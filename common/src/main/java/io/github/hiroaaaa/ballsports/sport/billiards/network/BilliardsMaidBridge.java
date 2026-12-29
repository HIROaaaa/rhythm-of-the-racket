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

	enum MaidBindStatus {
		VALID,
		UNLOADED,
		WRONG_TASK,
		INVALID_OR_DEAD
	}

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

	MaidBindStatus checkMaidStatus(ServerWorld world, UUID maidUuid);

	NearbyMaidInfo resolveBindableMaid(ServerWorld world, UUID maidUuid, PlayerEntity requester);

	default void controlBilliards(ServerWorld world, UUID uuid, BlockPos table) {}

	static void tryControlBilliards(ServerWorld world, UUID uuid, BlockPos table) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable()) b.controlBilliards(world, uuid, table);
	}

	void releaseMaidMovement(ServerWorld world, UUID maidUuid);

	default boolean isMaidEntity(net.minecraft.entity.Entity entity) {
		return false;
	}

	default double getMaidSeatYOffset(net.minecraft.entity.Entity entity) {
		return 0.0D;
	}

	default void prepareMaidForSeat(ServerWorld world, UUID maidUuid) {
	}

	default boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester) {
		return false;
	}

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

	static MaidBindStatus tryCheckMaidStatus(ServerWorld world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			return b.checkMaidStatus(world, maidUuid);
		}
		return MaidBindStatus.UNLOADED;
	}

	static NearbyMaidInfo tryResolveBindableMaid(ServerWorld world, UUID maidUuid, PlayerEntity requester) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			return b.resolveBindableMaid(world, maidUuid, requester);
		}
		return null;
	}

	static void tryReleaseMaidMovement(ServerWorld world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			b.releaseMaidMovement(world, maidUuid);
		}
	}

	static boolean tryIsMaid(net.minecraft.entity.Entity entity) {
		BilliardsMaidBridge b = Registry.bridge;
		return b != null && b.isAvailable() && entity != null && b.isMaidEntity(entity);
	}

	static double tryGetMaidSeatYOffset(net.minecraft.entity.Entity entity) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && entity != null) {
			return b.getMaidSeatYOffset(entity);
		}
		return 0.0D;
	}

	static void tryPrepareMaidForSeat(ServerWorld world, UUID maidUuid) {
		BilliardsMaidBridge b = Registry.bridge;
		if (b != null && b.isAvailable() && world != null && maidUuid != null) {
			b.prepareMaidForSeat(world, maidUuid);
		}
	}

	static boolean tryHasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester) {
		BilliardsMaidBridge b = Registry.bridge;
		return b != null && b.isAvailable() && world != null && tablePos != null
				&& b.hasNearbyWrongTaskMaid(world, tablePos, radius, requester);
	}
}
