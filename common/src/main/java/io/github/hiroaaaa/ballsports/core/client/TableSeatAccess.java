package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;

/** World, passenger and table updates can arrive separately. Allow vanilla input until all agree. */
public final class TableSeatAccess {
    private TableSeatAccess() {}

    public static BlockEntity current(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null || !mc.player.isAlive()
                || mc.player.getWorld() != mc.world) return null;
        Entity seat = mc.player.getVehicle();
        if (!SeatSafetyHelper.isModSeatEntity(seat) || seat.isRemoved() || seat.getWorld() != mc.world
                || seat.getFirstPassenger() != mc.player) return null;
        BlockPos pos = SeatSafetyHelper.seatTablePos(seat);
        BlockEntity table = LoadedBlocks.entity(mc.world, pos);
        if (table == null || table.isRemoved() || table.getWorld() != mc.world) return null;
        if (seat instanceof CardSeatEntity && table instanceof CardTableBlockEntity) {
            return ((CardTableBlockEntity) table).seat(mc.player.getUuid()) >= 0 ? table : null;
        }
        if (seat instanceof XiangqiSeatEntity && table instanceof XiangqiTableBlockEntity) {
            int index = ((XiangqiSeatEntity) seat).getSeatIndex();
            return index >= 0 && index == ((XiangqiTableBlockEntity) table).seatOf(mc.player.getUuid()) ? table : null;
        }
        if (seat instanceof MahjongSeatEntity && table instanceof MahjongTableBlockEntity) {
            MahjongClientView view = MahjongNetwork.getClientView(pos);
            int index = ((MahjongSeatEntity) seat).getSeatIndex();
            return view != null && index >= 0 && index < 4 && view.getViewerSeat() == index
                    && view.isSeatOccupied(index) && view.isSeatHuman(index) ? table : null;
        }
        return null;
    }

    public static BlockPos mahjong(MinecraftClient mc) {
        BlockEntity table = current(mc);
        return table instanceof MahjongTableBlockEntity ? table.getPos() : null;
    }
}
