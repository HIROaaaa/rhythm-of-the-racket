package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.task.TaskConfigContainer;
import io.github.hiroaaaa.ballsports.compat.maid.billiards.MaidBilliardsBehavior;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.Property;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.server.world.ServerWorld;

/**
 * 女仆乒乓球模式的配置界面容器，允许玩家在女仆 GUI 内直接点击按钮切换对战难度。
 */
public class MaidPingPongConfigContainer extends TaskConfigContainer {

	public static final ScreenHandlerType<MaidPingPongConfigContainer> TYPE =
			BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
					(id, inv, data) -> new MaidPingPongConfigContainer(id, inv, data.readInt())
			);

	private final Property effectiveDifficulty = Property.create();
	private final Property tableOverride = Property.create();

	public MaidPingPongConfigContainer(int id, PlayerInventory inventory, int entityId) {
		super(TYPE, id, inventory, entityId);
		addProperty(this.effectiveDifficulty);
		addProperty(this.tableOverride);
		updateDifficulty();
	}

	public MaidPingPongDifficulty effectiveBilliardsDifficulty() {
		return MaidPingPongDifficulty.byId(this.effectiveDifficulty.get());
	}

	public boolean hasTableOverride() {
		return this.tableOverride.get() != 0;
	}

	@Override
	public void sendContentUpdates() {
		updateDifficulty();
		super.sendContentUpdates();
	}

	private void updateDifficulty() {
		EntityMaid maid = getMaid();
		if (maid == null || !(maid.getWorld() instanceof ServerWorld)) {
			return;
		}
		BilliardsTableBlockEntity table = MaidBilliardsBehavior.resolveTargetTableForMaid(
				(ServerWorld) maid.getWorld(), maid, 14.0);
		this.effectiveDifficulty.set(MaidBilliardsBehavior.effectiveDifficulty(maid, table).id);
		this.tableOverride.set(table != null && !table.isPractice() && table.getMaidDifficulty() >= 0 ? 1 : 0);
	}

	@Override
	public boolean canUse(PlayerEntity player) {
		EntityMaid maid = this.getMaid();
		return maid != null && maid.isAlive() && maid.distanceTo(player) <= 10.0F;
	}
}
