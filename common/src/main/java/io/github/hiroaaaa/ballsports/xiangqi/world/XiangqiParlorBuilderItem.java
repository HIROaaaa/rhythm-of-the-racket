package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongParlorBuilderItem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * 象棋牌屋建造卷轴（11×11×7）：
 * 100% 复用麻将牌屋建筑结构、暖灯、墙体、地毯与软装模板，仅将中央桌体替换为象棋桌。
 */
public class XiangqiParlorBuilderItem extends MahjongParlorBuilderItem {

    public XiangqiParlorBuilderItem(Settings settings) {
        super(settings);
    }

    @Override
    protected String tooltipKeyPrefix() {
        return "item.ballsports.xiangqi_parlor";
    }

    @Override
    protected String messageKeyPrefix() {
        return "message.ballsports.xiangqi_parlor";
    }

    @Override
    protected void placeCenterTable(HallPlacement placement, ServerWorld world, BlockPos tableCenter, Direction forward) {
        placement.set(tableCenter, ModBlocks.XIANGQI_TABLE.getDefaultState()
                .with(Properties.HORIZONTAL_FACING, forward));
        Block partBlock = ModBlocks.XIANGQI_TABLE_PART;
        if (partBlock != null) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockState partState = partBlock.getDefaultState()
                            .with(XiangqiTablePartBlock.DX, dx + 1)
                            .with(XiangqiTablePartBlock.DZ, dz + 1);
                    placement.set(tableCenter.add(dx, 0, dz), partState);
                }
            }
        }
    }
}
