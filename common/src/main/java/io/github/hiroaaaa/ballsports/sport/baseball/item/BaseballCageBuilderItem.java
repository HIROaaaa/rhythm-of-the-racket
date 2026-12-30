package io.github.hiroaaaa.ballsports.sport.baseball.item;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.List;

public final class BaseballCageBuilderItem extends Item {
	private static final int DEPTH = Practice.WALL - Practice.BACK + 1;
	private static final int CENTER_DEPTH = 1 + (Practice.WALL - Practice.BACK) / 2;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, Practice.HALF, 1, Practice.ROOF + 1, CENTER_DEPTH, 3, 1,
			48, 5.0, 2.0, 6.0, 0.80F, 1.12F, 0.72F, 1.25F);

	public BaseballCageBuilderItem() { super(new Settings().maxCount(1)); }

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("item.ballsports.baseball_cage.tip1").formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("item.ballsports.baseball_cage.tip2").formatted(Formatting.GRAY));
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext ctx) {
		// Delegate to use() so right-clicking a block or air behaves identically.
		return ActionResult.PASS;
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, player, hand, SPEC,
				Text.translatable("message.ballsports.hall_out_of_bounds"),
				Text.translatable("message.ballsports.card_parlor_blocked"),
				Text.translatable("baseball.ballsports.built"),
				false, null,
				null,
				(serverWorld, user, base, f, r) -> {
					BlockPos home = base.up().offset(f, 1 - Practice.BACK);
					for (int z = Practice.BACK; z <= Practice.WALL; z++) {
						for (int x = -Practice.HALF; x <= Practice.HALF; x++) {
							BlockPos floor = home.offset(f, z).offset(r, x);
							for (int y = 0; y <= Practice.ROOF; y++) {
								BlockState block = part(x, y, z, f);
								BlockPos targetPos = floor.up(y);
								if (block != null) {
									StructureBuilderHelper.setBlockIfBreakable(serverWorld, targetPos, block, Block.NOTIFY_ALL);
								} else if (!serverWorld.isAir(targetPos)) {
									StructureBuilderHelper.setBlockIfBreakable(serverWorld, targetPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
								}
							}
						}
					}
					sign(serverWorld, home.offset(f, Practice.WALL - 1).up(8), f, "HOME RUN", "← 22 m →");
					sign(serverWorld, home.offset(f, -7).up(4), f, "★ NIGHT ★", "BATTING CLUB");
					for (int side : new int[]{-1, 1}) {
						sign(serverWorld, home.offset(f, -5).offset(r, side * 3).up(2), f.getOpposite(), "W A S D", "↑ ← ↓ →");
						for (int z : new int[]{6, 14, 18})
							sign(serverWorld, home.offset(f, z).offset(r, side * 4).up(2), side > 0 ? r : r.getOpposite(), "— " + z + " m —", "◆");
					}
					BlockPos machine = home.offset(f, Practice.MACHINE).up();
					if (LoadedBlocks.entity(serverWorld, machine) instanceof BaseballPitchingMachineBlockEntity) {
						((BaseballPitchingMachineBlockEntity) LoadedBlocks.entity(serverWorld, machine)).arm(true);
					}
					return true;
				},
				null);
	}

	private static void sign(World world, BlockPos pos, Direction wall, String top, String bottom) {
		if (world.isChunkLoaded(pos)) world.setBlockState(pos, Blocks.DARK_OAK_WALL_SIGN.getDefaultState().with(Properties.HORIZONTAL_FACING,wall.getOpposite()));
		if (LoadedBlocks.entity(world, pos) instanceof SignBlockEntity) {
			SignText text = new SignText().withColor(DyeColor.YELLOW).withGlowing(true)
					.withMessage(1, Text.literal(top)).withMessage(2, Text.literal(bottom));
			((SignBlockEntity) LoadedBlocks.entity(world, pos)).setText(text,true);
		}
	}

	private static BlockState part(int x, int y, int z, Direction f) {
		int side = Math.abs(x), roof = Practice.roof(x);
		boolean end = z == Practice.WALL, front = z == -6, rib = (z+6)%4 == 0;
		BlockState steel = Blocks.POLISHED_BLACKSTONE.getDefaultState();
		BlockState red = Blocks.RED_CONCRETE.getDefaultState();
		BlockState lamp = Blocks.SHROOMLIGHT.getDefaultState();
		if (y == 0) {
			if (z < -6) return (side == 2 ? Blocks.SEA_LANTERN : Blocks.STONE_BRICKS).getDefaultState();
			if (z == 0 && x == 0) return Blocks.QUARTZ_BLOCK.getDefaultState();
			if (z == 0 && side == 1) return Blocks.YELLOW_CONCRETE.getDefaultState();
			if (side == 2 && Math.abs(z) <= 2 || Math.abs(z) == 2 && side <= 2)
				return side == 2 && Math.abs(z) == 2 ? red : Blocks.WHITE_CONCRETE.getDefaultState();
			if (z < 3) return (side <= 2 ? Blocks.BROWN_TERRACOTTA : Blocks.DARK_OAK_PLANKS).getDefaultState();
			if (side == 4 || z == Practice.MACHINE && side < 2) return Blocks.WHITE_CONCRETE.getDefaultState();
			return (z%6 < 3 ? Blocks.GREEN_CONCRETE : Blocks.GREEN_WOOL).getDefaultState();
		}
		if (Practice.clearLane(x,y,z) || y > roof) return null;
		if (z < -6) {
			if (side == 4 && z == -8 && y <= 4) return y == 3 ? lamp : steel;
			if (y == 5 && side <= 4) return z == -9 && side%2 == 0 ? red : Blocks.SMOOTH_QUARTZ_SLAB.getDefaultState();
			if (y == 4 && z == -7 && side == 1) return Blocks.SEA_LANTERN.getDefaultState();
			return null;
		}
		if (y == roof) return rib || side == 6 || side == 0 ? steel : Blocks.GRAY_STAINED_GLASS.getDefaultState();
		if (end) {
			if (side <= 1 && y >= 11 && y <= 13) return Baseball.BOARD.getDefaultState();
			if (side <= 2 && y >= 10 && y <= 14) return (side+y)%2 == 0 ? lamp : red;
			if (side == 4 || y == 9 || y == 15) return steel;
			return (y < 5 ? Blocks.BRICKS : Blocks.GRAY_CONCRETE).getDefaultState();
		}
		if (front) {
			if (side == 2 || side == 5) return y == 3 || y == 6 ? lamp : steel;
			if (y == 4 || y == 7) return red;
			if (y <= 2 || y == 5 || y == 6) return Blocks.BRICKS.getDefaultState();
			if (y >= roof-2 || y == 14-side) return steel;
			return (y < 10 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.IRON_BARS).getDefaultState();
		}
		if (side == 6) {
			if (rib) return y == 4 || y == 13 ? lamp : steel;
			if (y <= 2) return Blocks.BRICKS.getDefaultState();
			if (y == 7 || y == 12 || y == 16) return y == 7 ? red : steel;
			if (z <= 2 && y <= 6) return Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState();
			return null;
		}
		if (side == 5) {
			if (rib || y == 8 || y >= roof-1) return steel;
			if (y <= 2) return Blocks.GRAY_CONCRETE.getDefaultState();
			return (z <= 2 && y <= 6 ? Blocks.GLASS : Blocks.IRON_BARS).getDefaultState();
		}
		if (rib && y == roof-1) return side == 3 ? lamp : steel;
		if (side == 3 && Math.abs(z) <= 2 && y == 1)
			return (Math.abs(z) == 2 ? Blocks.POLISHED_BLACKSTONE : Blocks.DARK_OAK_SLAB).getDefaultState();
		if (z == Practice.MACHINE && x == 0 && y == 1)
			return Baseball.MACHINE.getDefaultState().with(Properties.HORIZONTAL_FACING,f.getOpposite());
		return null;
	}
}
