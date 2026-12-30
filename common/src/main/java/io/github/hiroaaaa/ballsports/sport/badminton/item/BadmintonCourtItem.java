package io.github.hiroaaaa.ballsports.sport.badminton.item;

import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.List;

/**
 * Standard 13x25 badminton court builder using the unified Card &amp; Board Game Room interaction pattern.
 */
public class BadmintonCourtItem extends BlockItem {

	private static final int HALF_WIDTH = BadmintonCourtBlock.WIDTH / 2;
	private static final int DEPTH = BadmintonCourtBlock.LENGTH;
	private static final int CENTER_DEPTH = BadmintonCourtBlock.CENTER_U + 1;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, HALF_WIDTH, 1, 3, CENTER_DEPTH, 2, 1,
			36, 4.5, 1.0, 4.5, 0.75F, 1.15F, 0.70F, 1.28F);

	public BadmintonCourtItem(Block block, Settings settings) {
		super(block, settings);
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("item.ballsports.badminton_court.tip1").formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("item.ballsports.badminton_court.tip2").formatted(Formatting.GRAY));
		super.appendTooltip(stack, context, tooltip, type);
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext context) {
		// Delegate to use() so right-clicking a block or air behaves identically.
		return ActionResult.PASS;
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, player, hand, SPEC,
				Text.translatable("message.ballsports.badminton_court.out_of_bounds"),
				Text.translatable("message.ballsports.card_parlor_blocked"),
				Text.translatable("message.ballsports.badminton_court.placed"),
				false, null,
				null,
				(serverWorld, user, base, forward, right) -> {
					boolean alongX = forward.getAxis() == Direction.Axis.X;
					BlockPos corePos = base.offset(forward, CENTER_DEPTH).up();
					BlockPos origin = BadmintonCourtBlock.originFromCenter(corePos, alongX);
					for (int d = 1; d <= DEPTH; d++) {
						for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
							for (int y = 2; y <= 3; y++) {
								StructureBuilderHelper.setBlockIfBreakable(
										serverWorld,
										StructureBuilderHelper.offset(base, forward, right, d, w, y),
										net.minecraft.block.Blocks.AIR.getDefaultState(),
										Block.NOTIFY_ALL);
							}
						}
					}
					BadmintonCourtBlock.placeWholeCourt(serverWorld, corePos, alongX, Block.NOTIFY_ALL);
					int sizeX = alongX ? BadmintonCourtBlock.LENGTH : BadmintonCourtBlock.WIDTH;
					int sizeZ = alongX ? BadmintonCourtBlock.WIDTH : BadmintonCourtBlock.LENGTH;
					if (user.getX() >= origin.getX() - 0.35 && user.getX() <= origin.getX() + sizeX + 0.35
							&& user.getZ() >= origin.getZ() - 0.35 && user.getZ() <= origin.getZ() + sizeZ + 0.35
							&& user.getY() >= origin.getY() - 0.15 && user.getY() < origin.getY() + 1.0) {
						user.requestTeleport(user.getX(), origin.getY() + 1.02, user.getZ());
					}
					return true;
				},
				"place_table");
	}
}
