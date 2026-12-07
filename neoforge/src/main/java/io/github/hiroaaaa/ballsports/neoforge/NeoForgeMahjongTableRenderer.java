package io.github.hiroaaaa.ballsports.neoforge;

import io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * NeoForge 1.21.1 麻将桌渲染器封装：
 * 显式覆写 IBlockEntityRendererExtension#getRenderBoundingBox（生成合成桥接方法），
 * 确保完整覆盖 3x3 桌体与四向实体座椅（[-2.0..+3.0]），彻底根除边缘转头视锥闪隐。
 */
public class NeoForgeMahjongTableRenderer extends MahjongTableRenderer {

    public NeoForgeMahjongTableRenderer(BlockEntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public Box getRenderBoundingBox(MahjongTableBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getPos();
        return new Box(
            pos.getX() - 2.6D,
            pos.getY() - 0.1D,
            pos.getZ() - 2.6D,
            pos.getX() + 3.6D,
            pos.getY() + 2.6D,
            pos.getZ() + 3.6D
        );
    }
}
