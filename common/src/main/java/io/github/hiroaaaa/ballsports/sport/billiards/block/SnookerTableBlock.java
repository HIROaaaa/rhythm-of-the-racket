package io.github.hiroaaaa.ballsports.sport.billiards.block;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.item.Item;
import net.minecraft.util.math.Direction;

/**
 * 7x5 full-size Snooker tournament table center block:
 * hosts 34 placeholder blocks and defaults to Snooker rules (22 small-radius balls).
 */
public class SnookerTableBlock extends BilliardsTableBlock {

	public static final MapCodec<SnookerTableBlock> CODEC = createCodec(SnookerTableBlock::new);

	public SnookerTableBlock(Settings settings) {
		super(settings);
	}

	@Override
	protected MapCodec<? extends BlockWithEntity> getCodec() {
		return CODEC;
	}

	@Override
	protected int getHalfSpanX(Direction facing) {
		return facing.getAxis() == Direction.Axis.X ? 3 : 2;
	}

	@Override
	protected int getHalfSpanZ(Direction facing) {
		return facing.getAxis() == Direction.Axis.Z ? 3 : 2;
	}

	@Override
	protected int getPartOffsetBase() {
		return 3;
	}

	@Override
	protected Block getPartBlock() {
		return ModBlocks.SNOOKER_TABLE_PART;
	}

	@Override
	protected Item getTableItem() {
		return ModBlocks.SNOOKER_TABLE_ITEM;
	}

	@Override
	protected BlockState createPartState(Direction facing, int dx, int dz) {
		Block partBlock = getPartBlock();
		if (partBlock == null) {
			return null;
		}
		return partBlock.getDefaultState()
				.with(SnookerTablePartBlock.DX, dx + 3)
				.with(SnookerTablePartBlock.DZ, dz + 3)
				.with(SnookerTablePartBlock.FACING, facing);
	}
}
