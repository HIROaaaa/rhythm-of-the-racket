package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.util.SeatGeometry;
import io.github.hiroaaaa.ballsports.core.util.YsmBridge;
import io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig;
import net.minecraft.entity.Entity;
import java.util.function.ToDoubleFunction;

public final class MaidSeatHeight {
    private MaidSeatHeight() {}
    public static ToDoubleFunction<String> modelScale = id -> 1.0;

    public static double offset(Entity rider, double cushionAboveAnchor) {
        EntityMaid maid = (EntityMaid) rider;
        if (maid.isYsmModel()) {
            // Ignore hidden TLM fallback modelId scale; YSM renders player-format rigs at standing entity scale.
            double entityScale = YsmBridge.standingScale(maid);
            double customOffset = maid.getWorld() != null && maid.getWorld().isClient
                    ? YsmSeatOffsetConfig.lookup(maid.getYsmModelId(), false, true)
                    : 0.0D;
            return SeatGeometry.ysmMaidOrigin(cushionAboveAnchor, entityScale, customOffset);
        }
        return SeatGeometry.origin(cushionAboveAnchor, scale(maid), false);
    }

    public static YsmBridge.YsmEntityInfo inspectEntity(Entity entity) {
        if (!(entity instanceof EntityMaid)) {
            return null;
        }
        EntityMaid maid = (EntityMaid) entity;
        boolean ysm = maid.isYsmModel();
        double s = ysm ? YsmBridge.standingScale(maid) : scale(maid);
        return new YsmBridge.YsmEntityInfo(
                ysm,
                ysm ? maid.getYsmModelId() : maid.getModelId(),
                ysm ? maid.getYsmModelTexture() : "",
                s,
                false);
    }

    public static boolean atTable(EntityMaid maid) {
        return maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.card.CardSeatEntity
                || maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity
                || maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
    }

    public static double scale(EntityMaid maid) {
        double scale = YsmBridge.standingScale(maid);
        if (maid.getWorld() != null && maid.getWorld().isClient) {
            scale = Math.min(scale, modelScale.applyAsDouble(maid.getModelId()));
        }
        return scale;
    }
}
