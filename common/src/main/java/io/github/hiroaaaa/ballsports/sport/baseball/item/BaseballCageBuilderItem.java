package io.github.hiroaaaa.ballsports.sport.baseball.item;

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
import net.minecraft.item.ItemUsageContext;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public final class BaseballCageBuilderItem extends Item {
	public BaseballCageBuilderItem() { super(new Settings().maxCount(1)); }

	@Override
	public ActionResult useOnBlock(ItemUsageContext ctx) {
		World world = ctx.getWorld();
		PlayerEntity player = ctx.getPlayer();
		if (player == null || !player.canModifyBlocks()) return ActionResult.FAIL;
		if (world.isClient) return ActionResult.SUCCESS;
		Direction f = ctx.getHorizontalPlayerFacing(), r = f.rotateYClockwise();
		BlockPos home = ctx.getBlockPos().up().offset(f, 1-Practice.BACK);
		BlockPos min = home.offset(f, Practice.BACK).offset(r,-Practice.HALF);
		BlockPos max = home.offset(f, Practice.WALL).offset(r,Practice.HALF).up(Practice.ROOF);
		// Check the entire envelope before changing a single block.
		for (BlockPos p : BlockPos.iterate(min, max)) {
			if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p)
					|| !world.canPlayerModifyAt(player,p) || !world.getBlockState(p).isReplaceable()
					|| !world.getFluidState(p).isEmpty() || world.getBlockEntity(p) != null) {
				player.sendMessage(Text.translatable("baseball.ballsports.obstructed", p.getX(),p.getY(),p.getZ()), true);
				return ActionResult.FAIL;
			}
		}
		for (int z = Practice.BACK; z <= Practice.WALL; z++) {
			for (int x = -Practice.HALF; x <= Practice.HALF; x++) {
				BlockPos floor = home.offset(f,z).offset(r,x);
				for (int y = 0; y <= Practice.ROOF; y++) {
					BlockState block = part(x,y,z,f);
					if (block != null) world.setBlockState(floor.up(y),block, Block.NOTIFY_ALL);
					else if (!world.isAir(floor.up(y))) world.setBlockState(floor.up(y),Blocks.AIR.getDefaultState());
				}
			}
		}
		BlockPos sign = home.offset(f, Practice.WALL-1).up(6);
		world.setBlockState(sign, Blocks.DARK_OAK_WALL_SIGN.getDefaultState().with(Properties.HORIZONTAL_FACING,f.getOpposite()));
		if (world.getBlockEntity(sign) instanceof SignBlockEntity) {
			SignText text = new SignText().withColor(DyeColor.YELLOW).withGlowing(true)
					.withMessage(1, Text.literal("HOME RUN")).withMessage(2, Text.literal("← 22 m →"));
			((SignBlockEntity) world.getBlockEntity(sign)).setText(text,true);
		}
		BlockPos machine = home.offset(f,Practice.MACHINE).up();
		((BaseballPitchingMachineBlockEntity) world.getBlockEntity(machine)).arm(true);
		if (!player.isCreative()) ctx.getStack().decrement(1);
		player.sendMessage(Text.translatable("baseball.ballsports.built"), false);
		return ActionResult.SUCCESS;
	}

	private static BlockState part(int x, int y, int z, Direction f) {
		int side = Math.abs(x);
		boolean edge = side == Practice.HALF, end = z == Practice.WALL, rear = z == Practice.BACK;
		boolean post = edge && (rear || end || z%5 == 0);
		if (y == 0) {
			if (z == 0 && x == 0) return Blocks.QUARTZ_BLOCK.getDefaultState();
			if (z == 0 && side == 1) return Blocks.YELLOW_CONCRETE.getDefaultState();
			if (side == 2 && Math.abs(z) <= 2 || Math.abs(z) == 2 && side <= 2
					|| side == 4 && z > 0 || z == 18 && side < 2) return Blocks.WHITE_CONCRETE.getDefaultState();
			if (z < 3 && side <= 2) return Blocks.BROWN_TERRACOTTA.getDefaultState();
			return (z%6 < 3 ? Blocks.GREEN_CONCRETE : Blocks.GREEN_WOOL).getDefaultState();
		}
		if (y == Practice.ROOF) {
			if (side == 3 && z%5 == 0) return Blocks.SHROOMLIGHT.getDefaultState();
			return (edge || z%5 == 0 || end || rear ? Blocks.DEEPSLATE_TILES : Blocks.GLASS).getDefaultState();
		}
		if (end && side <= 1 && y >= 11 && y <= 13) return Baseball.BOARD.getDefaultState();
		if (rear && side <= 1 && y <= 2) return y == 2 ? null
				: Blocks.DARK_OAK_FENCE_GATE.getDefaultState().with(Properties.HORIZONTAL_FACING,f);
		if (post || end || rear && y == 3) return (y == 3 || y == 10 ? Blocks.RED_CONCRETE : Blocks.DEEPSLATE_TILES).getDefaultState();
		if (edge || rear) {
			if (z <= 2 && y <= 3) return (y == 1 ? Blocks.GRAY_CONCRETE : Blocks.GLASS).getDefaultState();
			return Blocks.IRON_BARS.getDefaultState();
		}
		if (side == 3 && z >= -2 && z <= 2 && y == 1) return Blocks.POLISHED_BLACKSTONE_SLAB.getDefaultState();
		if (z == Practice.MACHINE && x == 0 && y == 1)
			return Baseball.MACHINE.getDefaultState().with(Properties.HORIZONTAL_FACING,f.getOpposite());
		return null;
	}
}
