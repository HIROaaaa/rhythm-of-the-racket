package io.github.hiroaaaa.ballsports.compat.maid.billiards;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Deferred Touhou Little Maid bridge for billiards seat binding UI & server validation.
 */
public final class MaidBilliardsCompat implements BilliardsMaidBridge {

	private static volatile boolean initialized;
	private static volatile boolean available;
	private final TlmScanner scanner;

	private MaidBilliardsCompat(TlmScanner scanner) {
		this.scanner = scanner;
	}

	public static void initDeferred() {
		if (initialized) {
			return;
		}
		try {
			Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
			available = true;
			initialized = true;
			BilliardsMaidBridge.register(new MaidBilliardsCompat(new TlmScanner()));
		} catch (Throwable err) {
			available = false;
			initialized = true;
			BallSportsMod.LOGGER.debug("[ballsports] Optional Touhou Little Maid not detected for billiards binding: {}", err.toString());
		}
	}

	@Override
	public boolean isAvailable() {
		return initialized && available && this.scanner != null;
	}

	@Override
	public List<NearbyMaidInfo> findNearbyTamedMaids(ServerWorld world,
													 BlockPos tablePos,
													 double radius,
													 PlayerEntity requester) {
		if (!isAvailable()) {
			return Collections.emptyList();
		}
		return this.scanner.findNearby(world, tablePos, radius, requester);
	}

	@Override
	public String resolveMaidName(ServerWorld world, UUID maidUuid) {
		if (!isAvailable()) {
			return "";
		}
		return this.scanner.resolveName(world, maidUuid);
	}

	@Override
	public MaidBindStatus checkMaidStatus(ServerWorld world, UUID maidUuid) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return MaidBindStatus.UNLOADED;
		}
		return this.scanner.checkStatus(world, maidUuid);
	}

	@Override
	public NearbyMaidInfo resolveBindableMaid(ServerWorld world, UUID maidUuid, PlayerEntity requester) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return null;
		}
		return this.scanner.resolveBindable(world, maidUuid, requester);
	}

	@Override
	public void controlBilliards(ServerWorld world, UUID uuid, BlockPos table) {
		this.scanner.control(world, uuid, table);
	}

	@Override
	public void releaseMaidMovement(ServerWorld world, UUID maidUuid) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return;
		}
		this.scanner.releaseMovement(world, maidUuid);
	}

	@Override
	public boolean isMaidEntity(Entity entity) {
		return isAvailable() && entity instanceof EntityMaid;
	}

	@Override
	public double getMaidSeatYOffset(Entity entity) {
		return isAvailable() && entity instanceof EntityMaid ? io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.offset(entity, 0.020D) : 0.0D;
	}

	@Override
	public void prepareMaidForSeat(ServerWorld world, UUID maidUuid) {
		if (!isAvailable() || world == null || maidUuid == null) {
			return;
		}
		this.scanner.prepareForSeat(world, maidUuid);
	}

	@Override
	public boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester) {
		return isAvailable() && this.scanner.hasWrongTask(world, tablePos, radius, requester);
	}

	private static final class TlmScanner {
		List<NearbyMaidInfo> findNearby(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester) {
			if (world == null || tablePos == null || radius <= 0.0) {
				return Collections.emptyList();
			}
			Vec3d center = Vec3d.ofCenter(tablePos);
			Box box = new Box(
					center.x - radius, center.y - 8.0, center.z - radius,
					center.x + radius, center.y + 8.0, center.z + radius);
			List<EntityMaid> maids = LoadedArea.entities(world, EntityMaid.class, box, maid -> {
				if (maid == null || !maid.isAlive() || !maid.isTamed()
						|| !MaidSportsMovement.hasSportsTask(maid)) {
					return false;
				}
				if (requester == null || requester.isCreative()) {
					return true;
				}
				return requester.getUuid().equals(maid.getOwnerUuid());
			});
			Collections.sort(maids, new Comparator<EntityMaid>() {
				@Override
				public int compare(EntityMaid a, EntityMaid b) {
					return Double.compare(a.squaredDistanceTo(center), b.squaredDistanceTo(center));
				}
			});
			List<NearbyMaidInfo> out = new ArrayList<NearbyMaidInfo>(maids.size());
			for (int i = 0; i < maids.size(); i++) {
				EntityMaid m = maids.get(i);
				boolean cue = BilliardsCueItem.isCueStack(m.getMainHandStack())
						|| BilliardsCueItem.isCueStack(m.getOffHandStack());
				out.add(new NearbyMaidInfo(m.getUuid(), m.getDisplayName().getString(), cue));
			}
			return out;
		}

		void control(ServerWorld world, UUID uuid, BlockPos table) {
			Entity entity = world.getEntity(uuid);
			if (entity instanceof EntityMaid && entity.squaredDistanceTo(Vec3d.ofCenter(table)) <= 48 * 48) {
				EntityMaid maid = (EntityMaid) entity;
				if (MaidBilliardsBehavior.isValidState(maid)) MaidBilliardsBehavior.takeControl(maid);
			}
		}

		boolean hasWrongTask(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester) {
			if (world == null || tablePos == null || radius <= 0.0) {
				return false;
			}
			Vec3d center = Vec3d.ofCenter(tablePos);
			Box box = new Box(
					center.x - radius, center.y - 8.0, center.z - radius,
					center.x + radius, center.y + 8.0, center.z + radius);
			return !LoadedArea.entities(world, EntityMaid.class, box, maid ->
					maid != null && maid.isAlive() && maid.isTamed() && !maid.hasVehicle()
							&& !MaidSportsMovement.hasSportsTask(maid)
							&& (requester == null || requester.isCreative()
							|| requester.getUuid().equals(maid.getOwnerUuid()))).isEmpty();
		}

		String resolveName(ServerWorld world, UUID maidUuid) {
			if (world == null || maidUuid == null) {
				return "";
			}
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid && ent.isAlive()
					&& ((EntityMaid) ent).isTamed()
					&& MaidSportsMovement.hasSportsTask((EntityMaid) ent)) {
				return ent.getDisplayName().getString();
			}
			return "";
		}

		MaidBindStatus checkStatus(ServerWorld world, UUID maidUuid) {
			Entity ent = world.getEntity(maidUuid);
			if (ent == null) {
				return MaidBindStatus.UNLOADED;
			}
			if (!(ent instanceof EntityMaid)) {
				return MaidBindStatus.INVALID_OR_DEAD;
			}
			EntityMaid maid = (EntityMaid) ent;
			if (!maid.isAlive() || maid.isRemoved() || !maid.isTamed()) {
				return MaidBindStatus.INVALID_OR_DEAD;
			}
			if (!MaidSportsMovement.hasSportsTask(maid)) {
				return MaidBindStatus.WRONG_TASK;
			}
			return MaidBindStatus.VALID;
		}

		NearbyMaidInfo resolveBindable(ServerWorld world, UUID maidUuid, PlayerEntity requester) {
			Entity ent = world.getEntity(maidUuid);
			if (!(ent instanceof EntityMaid)) {
				return null;
			}
			EntityMaid maid = (EntityMaid) ent;
			if (!maid.isAlive() || maid.isRemoved() || !maid.isTamed()
					|| !MaidSportsMovement.hasSportsTask(maid)) {
				return null;
			}
			if (requester != null && !requester.isCreative() && !requester.getUuid().equals(maid.getOwnerUuid())) {
				return null;
			}
			boolean cue = BilliardsCueItem.isCueStack(maid.getMainHandStack())
					|| BilliardsCueItem.isCueStack(maid.getOffHandStack());
			return new NearbyMaidInfo(maid.getUuid(), maid.getDisplayName().getString(), cue);
		}

		void prepareForSeat(ServerWorld world, UUID maidUuid) {
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid) {
				EntityMaid maid = (EntityMaid) ent;
				maid.getNavigation().stop();
				maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
				maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
				if (maid.isMaidInSittingPose()) {
					maid.setInSittingPose(false);
				}
				MaidSportsMovement.playing(maid);
			}
		}

		void releaseMovement(ServerWorld world, UUID maidUuid) {
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid) {
				EntityMaid maid = (EntityMaid) ent;
				maid.getNavigation().stop();
				maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
				maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
				if (maid.isMaidInSittingPose()) {
					maid.setInSittingPose(false);
				}
				MaidSportsMovement.release(maid);
			}
		}
	}
}
