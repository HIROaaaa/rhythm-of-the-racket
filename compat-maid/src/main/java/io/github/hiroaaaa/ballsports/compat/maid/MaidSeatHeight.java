package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.util.SeatGeometry;
import net.minecraft.entity.Entity;
import java.util.function.ToDoubleFunction;

public final class MaidSeatHeight {
    private MaidSeatHeight() {}
    public static ToDoubleFunction<String> modelScale = id -> 1.0;

    public static double offset(Entity rider, double cushionAboveAnchor) {
        EntityMaid maid = (EntityMaid) rider;
        if (maid.isYsmModel()) {
            // Ignore hidden TLM fallback modelId scale; YSM renders player-format rigs at entity scale.
            double entityScale = maid.getHeight() / maid.getType().getHeight();
            return SeatGeometry.origin(cushionAboveAnchor, entityScale, true);
        }
        return SeatGeometry.origin(cushionAboveAnchor, scale(maid), false);
    }

    public static boolean atTable(EntityMaid maid) {
        return maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.card.CardSeatEntity
                || maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity
                || maid.getVehicle() instanceof io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
    }

    public static double scale(EntityMaid maid) {
        double scale = maid.getHeight() / maid.getType().getHeight();
        if (maid.getWorld().isClient) scale = Math.min(scale, modelScale.applyAsDouble(maid.getModelId()));
        return scale;
    }
}
