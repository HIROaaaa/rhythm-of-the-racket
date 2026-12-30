package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoardPicking;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSelectionHelper;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Free-look crosshair & overhead top-down right-click controller for seated Xiangqi play.
 */
public final class XiangqiCrosshairController {

    /** M: open optional lobby/match action menu popup while seated at Xiangqi table. */
    public static KeyBinding keyOpenMenu;

    private static BlockPos activeTablePos;
    private static final XiangqiSelectionHelper.ClickEdgeLatch RIGHT_CLICK_LATCH = new XiangqiSelectionHelper.ClickEdgeLatch();

    private XiangqiCrosshairController() {
    }

    public static void reset() {
        activeTablePos = null;
        RIGHT_CLICK_LATCH.reset();
        XiangqiClientState.clear();
    }

    public static XiangqiTableBlockEntity seatedTable(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null
                || !(mc.player.getVehicle() instanceof XiangqiSeatEntity)) {
            return null;
        }
        BlockPos pos = ((XiangqiSeatEntity) mc.player.getVehicle()).getTablePos();
        if (pos == null || !mc.world.isChunkLoaded(pos)) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, pos);
        return (be instanceof XiangqiTableBlockEntity && !be.isRemoved())
                ? (XiangqiTableBlockEntity) be
                : null;
    }

    public static void onClientTick(MinecraftClient mc) {
        boolean useDown = mc != null && mc.options != null && mc.options.useKey.isPressed();
        RIGHT_CLICK_LATCH.updateKeyState(useDown);
        XiangqiTableBlockEntity table = seatedTable(mc);
        if (table == null) {
            if (activeTablePos != null) {
                reset();
            }
            return;
        }
        activeTablePos = table.getPos();
        refreshHover(mc, table, 1.0F);
        if (mc.currentScreen == null && keyOpenMenu != null) {
            while (keyOpenMenu.wasPressed()) {
                mc.setScreen(new XiangqiSettingsScreen(table));
            }
        }
    }

    public static void refreshHover(MinecraftClient mc, XiangqiTableBlockEntity table, float tickDelta) {
        if (mc == null || mc.player == null || table == null) {
            return;
        }
        if (mc.currentScreen != null || table.pause.paused() || !table.playing() || !table.board().isOngoing()) {
            XiangqiClientState.setHover(table.getPos(), -1, -1);
            return;
        }
        Vec3d origin;
        Vec3d dir;
        if (TableTopDownCamera.isTopDownOrBlending()) {
            origin = TableTopDownCamera.getActiveAimOrigin(mc, tickDelta);
            dir = TableTopDownCamera.getActiveAimDirection(mc, tickDelta);
        } else {
            origin = mc.player.getCameraPosVec(tickDelta);
            dir = mc.player.getRotationVec(tickDelta);
        }
        Direction facing = table.getCachedState().contains(Properties.HORIZONTAL_FACING)
                ? table.getCachedState().get(Properties.HORIZONTAL_FACING)
                : Direction.SOUTH;
        BlockPos p = table.getPos();
        int[] cell = XiangqiBoardPicking.pickCellFromRay(
                origin.x, origin.y, origin.z,
                dir.x, dir.y, dir.z,
                p.getX(), p.getY(), p.getZ(), facing);
        if (cell != null) {
            XiangqiClientState.setHover(p, cell[0], cell[1]);
        } else {
            XiangqiClientState.setHover(p, -1, -1);
        }
    }

    public static boolean tryConsumeRightClick(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null) {
            return false;
        }
        XiangqiTableBlockEntity table = seatedTable(mc);
        if (table == null) {
            return false;
        }
        if (!RIGHT_CLICK_LATCH.tryConsumePress()) {
            return true;
        }
        if (table.pause.paused() || mc.player.isSneaking() && mc.player.getMainHandStack().isEmpty()) {
            mc.setScreen(new XiangqiSettingsScreen(table));
            return true;
        }
        if (!table.playing()) {
            mc.setScreen(new XiangqiRoundScreen(table));
            return true;
        }
        refreshHover(mc, table, 1.0F);
        int seat = table.seatOf(mc.player.getUuid());
        BlockPos p = table.getPos();
        int hovCol = XiangqiClientState.hoveredCol(p);
        int hovRow = XiangqiClientState.hoveredRow(p);
        int selCol = table.selectedSeat() == seat ? table.selectedCol() : -1;
        int selRow = table.selectedSeat() == seat ? table.selectedRow() : -1;

        XiangqiSelectionHelper.Decision d = XiangqiSelectionHelper.decideRightClick(
                table.board(), seat, selCol, selRow, hovCol, hovRow);
        if (d.kind == XiangqiSelectionHelper.ClickKind.SELECT) {
            sendAction(table, XiangqiTableBlockEntity.ACT_SELECT, d.fromCol, d.fromRow, 0, 0);
            mc.player.swingHand(Hand.MAIN_HAND);
        } else if (d.kind == XiangqiSelectionHelper.ClickKind.DESELECT) {
            sendAction(table, XiangqiTableBlockEntity.ACT_SELECT, -1, -1, 0, 0);
        } else if (d.kind == XiangqiSelectionHelper.ClickKind.MOVE) {
            sendAction(table, XiangqiTableBlockEntity.ACT_MOVE, d.fromCol, d.fromRow, d.toCol, d.toRow);
            mc.player.swingHand(Hand.MAIN_HAND);
        }
        return true;
    }

    private static void sendAction(XiangqiTableBlockEntity table, int action, int a, int b, int c, int d) {
        int rev = table.revision();
        BlockPos pos = table.getPos();
        BallSportsServices.PLATFORM.sendToServer(XiangqiTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(rev);
            buf.writeByte(action);
            buf.writeInt(a);
            buf.writeInt(b);
            buf.writeInt(c);
            buf.writeInt(d);
        });
    }
}
