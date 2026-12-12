package io.github.hiroaaaa.ballsports.compat.maid.billiards;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import net.minecraft.entity.Entity;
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

	private static final class TlmScanner {
		List<NearbyMaidInfo> findNearby(ServerWorld world, BlockPos tablePos, double radius, PlayerEntity requester) {
			if (world == null || tablePos == null || radius <= 0.0) {
				return Collections.emptyList();
			}
			Vec3d center = Vec3d.ofCenter(tablePos);
			Box box = new Box(
					center.x - radius, center.y - 4.0, center.z - radius,
					center.x + radius, center.y + 4.0, center.z + radius);
			List<EntityMaid> maids = world.getEntitiesByClass(EntityMaid.class, box, maid -> {
				if (maid == null || !maid.isAlive() || !maid.isTamed()) {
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

		String resolveName(ServerWorld world, UUID maidUuid) {
			if (world == null || maidUuid == null) {
				return "";
			}
			Entity ent = world.getEntity(maidUuid);
			if (ent instanceof EntityMaid && ent.isAlive() && ((EntityMaid) ent).isTamed()) {
				return ent.getDisplayName().getString();
			}
			return "";
		}
	}
}
