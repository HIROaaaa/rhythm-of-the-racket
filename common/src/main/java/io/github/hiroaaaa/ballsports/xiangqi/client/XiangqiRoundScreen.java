package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.card.CardSeatMenu;
import io.github.hiroaaaa.ballsports.card.CardSettingsMenu;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoardPicking;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceSubtitle;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.Camera;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Interactive seated Chinese Chess screen with accurate 3D board intersection ray-picking
 * (first-person and rotated U-key top-down views), walnut-gold action bar, host seat menu,
 * top turn/timer HUD, and maid subtitle strip.
 */
public final class XiangqiRoundScreen extends Screen {

    private static final int WALNUT_BG = 0xD8201310;
    private static final int GOLD = 0xFFE3B868;
    private static final int GOLD_BORDER = 0xFF9F7A3E;
    private static final int CRIMSON = 0xFFD94A40;
    private static final int IVORY = 0xFFF7EEDB;
    private static final int SUB_BG = 0xD2151C19;

    private final XiangqiTableBlockEntity table;
    private final CardSeatMenu seatMenu = new CardSeatMenu();
    private final List<ButtonWidget> barButtons = new ArrayList<ButtonWidget>();
    private ButtonWidget switchButton;
    private int seat = -1;
    private int version = -1;
    private boolean lastPlaying;
    private String seatNotice;
    private long seatNoticeUntil;

    public XiangqiRoundScreen(XiangqiTableBlockEntity table) {
        super(Text.translatable("xiangqi.ballsports.screen.round"));
        this.table = table;
    }

    public static void register() {
        XiangqiSettingsScreen.registerRoster();
        BallSportsServices.client().registerEndClientTick(mc -> {
            if (mc.player == null || mc.currentScreen != null
                    || !(mc.player.getVehicle() instanceof XiangqiSeatEntity)) {
                return;
            }
            XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) mc.player.getVehicle();
            if (mc.world != null && mc.world.getBlockEntity(seatEnt.getTablePos()) instanceof XiangqiTableBlockEntity) {
                XiangqiTableBlockEntity t = (XiangqiTableBlockEntity) mc.world.getBlockEntity(seatEnt.getTablePos());
                if (t.seatOf(mc.player.getUuid()) >= 0) {
                    mc.setScreen(new XiangqiRoundScreen(t));
                }
            }
        });
        XiangqiTableBlockEntity.openGame = t -> MinecraftClient.getInstance().setScreen(new XiangqiRoundScreen(t));
        XiangqiTableBlockEntity.openSettings = t -> MinecraftClient.getInstance().setScreen(new XiangqiSettingsScreen(t));

        BallSportsServices.client().registerS2C(XiangqiTableBlockEntity.VOICE, buf -> {
            BlockPos pos = buf.readBlockPos();
            int seq = buf.readInt();
            int seatIdx = buf.readUnsignedByte();
            String speaker = buf.readString();
            XiangqiVoice voice = XiangqiVoice.byOrdinal(buf.readUnsignedByte());
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world != null && voice != null
                        && mc.world.getBlockEntity(pos) instanceof XiangqiTableBlockEntity) {
                    ((XiangqiTableBlockEntity) mc.world.getBlockEntity(pos))
                            .receiveVoiceSubtitle(seq, seatIdx, speaker, voice, mc.world.getTime());
                }
            });
        });

        BallSportsServices.client().registerS2C(XiangqiTableBlockEntity.VFX, buf -> {
            BlockPos pos = buf.readBlockPos();
            XiangqiVfx.Preset preset = XiangqiVfx.Preset.byOrdinal(buf.readUnsignedByte());
            int fromCol = buf.readByte();
            int fromRow = buf.readByte();
            int toCol = buf.readByte();
            int toRow = buf.readByte();
            int checkCol = buf.readByte();
            int checkRow = buf.readByte();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world != null && preset != null) {
                    XiangqiVfxPlayer.enqueue(pos, new XiangqiVfx.Event(
                            preset, fromCol, fromRow, toCol, toRow, checkCol, checkRow));
                }
            });
        });
    }

    private static Text txt(String key, Object... args) {
        return Text.translatable("xiangqi.ballsports." + key, args);
    }

    private void sendAction(int action) {
        sendAction(action, 0, 0, 0, 0);
    }

    private void sendAction(int action, int a, int b, int c, int d) {
        BallSportsServices.PLATFORM.sendToServer(XiangqiTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getPos());
            buf.writeInt(version);
            buf.writeByte(action);
            buf.writeInt(a);
            buf.writeInt(b);
            buf.writeInt(c);
            buf.writeInt(d);
        });
    }

    private void addBarButton(Text text, boolean active, Runnable action) {
        ButtonWidget btn = ButtonWidget.builder(text, b -> action.run())
                .dimensions(0, 0, 68, 18)
                .build();
        btn.active = active;
        barButtons.add(btn);
    }

    @Override
    protected void init() {
        version = table.revision();
        lastPlaying = table.playing();
        seat = client != null && client.player != null ? table.seatOf(client.player.getUuid()) : -1;
        if (seat < 0 || !table.playing()) {
            XiangqiClientState.clearSelection();
        } else if (XiangqiClientState.isTableActive(table.getPos())
                && !XiangqiClientState.hasSelectedOwnPiece(table.getPos(), table.board(), seat)) {
            XiangqiClientState.clearSelection();
        }

        boolean[] occ = {table.occupant(0) != null, table.occupant(1) != null};
        if (table.playing() || seat < 0) {
            seatMenu.close();
        } else {
            seatMenu.validateSelection(2, occ);
        }

        barButtons.clear();
        switchButton = null;

        if (seat < 0) {
            if (!table.playing()) {
                if (table.allMaids()) {
                    addBarButton(txt("btn.start"), true, () -> sendAction(XiangqiTableBlockEntity.ACT_START));
                } else {
                    addBarButton(txt("btn.join"), table.occupant(0) == null || table.occupant(1) == null,
                            () -> sendAction(XiangqiTableBlockEntity.ACT_JOIN));
                }
            }
            addBarButton(txt("btn.settings"), true, () -> client.setScreen(new XiangqiSettingsScreen(table)));
        } else if (!table.playing()) {
            boolean ready = table.isReady(seat);
            addBarButton(txt(ready ? "btn.unready" : "btn.ready"), true,
                    () -> sendAction(XiangqiTableBlockEntity.ACT_READY));
            boolean canStart = table.occupant(0) != null && table.occupant(1) != null
                    && (table.owner(0) == null || table.isReady(0))
                    && (table.owner(1) == null || table.isReady(1));
            addBarButton(txt("btn.start"), canStart, () -> sendAction(XiangqiTableBlockEntity.ACT_START));
            String switchLbl = CardSettingsMenu.triggerLabel(txt("btn.switch_seat").getString(), seatMenu.isOpen());
            addBarButton(Text.literal(switchLbl), true, () -> {
                seatMenu.toggle(true);
                clearAndInit();
            });
            switchButton = barButtons.get(barButtons.size() - 1);
            addBarButton(txt("btn.settings"), true, () -> client.setScreen(new XiangqiSettingsScreen(table)));
            addBarButton(txt("btn.leave"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_LEAVE);
                close();
            });
        } else {
            boolean canUndo = table.rules.isUndoEnabled() && table.board().canUndo(1);
            addBarButton(txt("btn.undo"), canUndo, () -> sendAction(XiangqiTableBlockEntity.ACT_UNDO));
            addBarButton(txt("btn.draw"), true, () -> sendAction(XiangqiTableBlockEntity.ACT_DRAW));
            addBarButton(txt("btn.resign"), true, () -> sendAction(XiangqiTableBlockEntity.ACT_RESIGN));
            addBarButton(txt("btn.settings"), true, () -> client.setScreen(new XiangqiSettingsScreen(table)));
            addBarButton(txt("btn.leave"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_LEAVE);
                close();
            });
        }

        int n = barButtons.size();
        int btnW = n > 0 ? Math.min(76, Math.max(54, (width - 24) / n - 4)) : 68;
        int totalW = n * btnW + Math.max(0, n - 1) * 4;
        int startX = (width - totalW) / 2;
        int by = height - 24;
        for (int i = 0; i < n; i++) {
            ButtonWidget b = barButtons.get(i);
            b.setWidth(btnW);
            b.setPosition(startX + i * (btnW + 4), by);
            addDrawableChild(b);
        }
    }

    @Override
    public void tick() {
        if (client == null || client.player == null) {
            return;
        }
        BlockPos p = table.getPos();
        if (table.isRemoved()
                || client.player.squaredDistanceTo(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D) > 36.0D) {
            close();
            return;
        }
        int curSeat = table.seatOf(client.player.getUuid());
        if (seat >= 0 && (curSeat < 0 || !(client.player.getVehicle() instanceof XiangqiSeatEntity))) {
            close();
            return;
        }
        if (version != table.revision() || lastPlaying != table.playing()) {
            clearAndInit();
        }
    }

    @Override
    public void removed() {
        XiangqiClientState.clear();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && seatMenu.onEscape()) {
            clearAndInit();
            return true;
        }
        if (keyCode == 256 && table.playing()) {
            client.setScreen(null);
            client.openGameMenu(false);
            return true;
        }
        boolean command = client.options.commandKey.matchesKey(keyCode, scanCode);
        if (command || client.options.chatKey.matchesKey(keyCode, scanCode)) {
            client.setScreen(new ChatScreen(command ? "/" : ""));
            return true;
        }
        if (seat >= 0 && TableTopDownCamera.matchesToggleKey(keyCode, scanCode)) {
            TableTopDownCamera.toggle(client);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    }

    private int[] pickBoardCell(double mouseX, double mouseY) {
        if (client == null || client.gameRenderer == null || client.gameRenderer.getCamera() == null) {
            return null;
        }
        Camera cam = client.gameRenderer.getCamera();
        double fov = client.options.getFov().getValue().doubleValue();
        Direction facing = Direction.SOUTH;
        if (table.getCachedState().contains(Properties.HORIZONTAL_FACING)) {
            facing = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        }
        return XiangqiBoardPicking.pickCell(
                cam.getPos().x, cam.getPos().y, cam.getPos().z,
                cam.getYaw(), cam.getPitch(),
                fov, width, height, mouseX, mouseY,
                table.getPos().getX(), table.getPos().getY(), table.getPos().getZ(),
                facing);
    }

    private CardSettingsMenu.Rect switchTriggerRect() {
        if (switchButton == null) {
            return new CardSettingsMenu.Rect(width / 2 - 36, height - 24, 72, 18);
        }
        return new CardSettingsMenu.Rect(
                switchButton.getX(), switchButton.getY(), switchButton.getWidth(), switchButton.getHeight());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (seatMenu.isOpen() && seat >= 0 && !table.playing()) {
            UUID local = client.player != null ? client.player.getUuid() : null;
            boolean host = table.isHost(local);
            CardSettingsMenu.Rect trig = switchTriggerRect();
            CardSettingsMenu.Rect panel = seatMenu.panelRect(trig.x, trig.y - 82, width, height, 2, host);
            boolean[] occ = {table.occupant(0) != null, table.occupant(1) != null};
            CardSeatMenu.Action sel = seatMenu.handleClick(
                    mouseX, mouseY, button, panel, trig, 2, seat, host, table.playing(), occ);
            if (sel.outcome == CardSeatMenu.Outcome.MOVE_OR_SWAP) {
                sendAction(XiangqiTableBlockEntity.ACT_SWAP_SEATS, sel.fromSeat, sel.toSeat, 0, 0);
                seatMenu.close();
                clearAndInit();
            } else if (sel.outcome == CardSeatMenu.Outcome.REMOVE_SEAT) {
                sendAction(XiangqiTableBlockEntity.ACT_REMOVE_SEAT, sel.fromSeat, 0, 0, 0);
                clearAndInit();
            } else if (sel.outcome == CardSeatMenu.Outcome.DENIED_OCCUPIED) {
                seatNotice = Text.translatable("card.ballsports.seat_occupied_denied").getString();
                seatNoticeUntil = System.nanoTime() + 2000000000L;
            } else if (sel.outcome == CardSeatMenu.Outcome.SELECT_SOURCE
                    || sel.outcome == CardSeatMenu.Outcome.CLEAR_SOURCE
                    || sel.outcome == CardSeatMenu.Outcome.CONSUMED_CLOSE) {
                clearAndInit();
            }
            return true;
        }

        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }

        if (mouseY < 42 || mouseY > height - 30) {
            return false;
        }

        if (button == 1) {
            XiangqiClientState.clearSelection();
            return true;
        }

        if (button == 0 && seat >= 0 && table.playing() && table.board().isOngoing()) {
            XiangqiBoard board = table.board();
            if (board.turn().id != seat) {
                return false;
            }
            int[] cell = pickBoardCell(mouseX, mouseY);
            if (cell == null) {
                XiangqiClientState.clearSelection();
                return true;
            }
            int col = cell[0];
            int row = cell[1];
            BlockPos pos = table.getPos();
            if (XiangqiClientState.hasSelectedOwnPiece(pos, board, seat)
                    && XiangqiClientState.isLegalTarget(pos, col, row)) {
                int fc = XiangqiClientState.selectedCol(pos);
                int fr = XiangqiClientState.selectedRow(pos);
                XiangqiClientState.clearSelection();
                playLocalClickSound(1.32F);
                sendAction(XiangqiTableBlockEntity.ACT_MOVE, fc, fr, col, row);
                return true;
            }
            int clickedPiece = board.pieceAt(col, row);
            if (!XiangqiPiece.isEmpty(clickedPiece) && XiangqiPiece.sideOf(clickedPiece).id == seat) {
                XiangqiClientState.select(pos, col, row, board);
                playLocalClickSound(1.12F);
                return true;
            }
            XiangqiClientState.clearSelection();
            return true;
        }
        return false;
    }

    private void playLocalClickSound(float pitch) {
        if (table.rules.isSounds() && client != null && client.player != null) {
            client.player.playSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.45F, pitch);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Update live board hover marker when playing on own turn
        if (seat >= 0 && table.playing() && !seatMenu.isOpen() && mouseY >= 42 && mouseY <= height - 30) {
            int[] hover = pickBoardCell(mouseX, mouseY);
            if (hover != null) {
                XiangqiClientState.setHover(table.getPos(), hover[0], hover[1]);
            } else {
                XiangqiClientState.setHover(table.getPos(), -1, -1);
            }
        } else {
            XiangqiClientState.setHover(table.getPos(), -1, -1);
        }

        renderTopHudBar(context);
        renderBottomBarBackdrop(context);
        super.render(context, mouseX, mouseY, delta);
        renderSwitchSeatDropdown(context, mouseX, mouseY);
        renderVoiceSubtitle(context, delta);
        renderViewHint(context);
    }

    private void renderTopHudBar(DrawContext context) {
        int barW = Math.min(430, width - 24);
        int bx = (width - barW) / 2;
        int by = 6;
        int bh = 32;

        context.fill(bx, by, bx + barW, by + bh, WALNUT_BG);
        context.drawBorder(bx, by, barW, bh, GOLD_BORDER);

        // Red seat (left)
        String redName = formatSeatLabel(0);
        context.drawTextWithShadow(textRenderer, Text.literal(redName).formatted(Formatting.RED),
                bx + 8, by + 5, CRIMSON);
        String redCap = txt("hud.captured", table.capturedPieceCount(XiangqiSide.BLACK)).getString();
        context.drawText(textRenderer, redCap, bx + 8, by + 18, 0xFFD9C7A3, false);

        // Black seat (right)
        String blackName = formatSeatLabel(1);
        int bw = textRenderer.getWidth(blackName);
        context.drawTextWithShadow(textRenderer, Text.literal(blackName).formatted(Formatting.AQUA),
                bx + barW - 8 - bw, by + 5, 0xFF9ED0DE);
        String blackCap = txt("hud.captured", table.capturedPieceCount(XiangqiSide.RED)).getString();
        int bcw = textRenderer.getWidth(blackCap);
        context.drawText(textRenderer, blackCap, bx + barW - 8 - bcw, by + 18, 0xFFD9C7A3, false);

        // Center turn / check / timer / result banner
        XiangqiBoard board = table.board();
        Text topCenter;
        int topCol = GOLD;
        if (!table.playing()) {
            if (board.status() != XiangqiBoard.Status.ONGOING) {
                topCenter = txt("hud.result." + board.status().name().toLowerCase() + "." + board.endReason().key);
                topCol = 0xFFFFE57F;
            } else {
                topCenter = txt("hud.waiting");
            }
        } else if (board.isInCheck(board.turn())) {
            topCenter = txt("hud.check", txt("side." + board.turn().key));
            topCol = 0xFFFF5A4E;
        } else {
            topCenter = txt("hud.turn", txt("side." + board.turn().key));
            topCol = board.turn() == XiangqiSide.RED ? 0xFFFF8878 : 0xFF9AD8EA;
        }
        context.drawCenteredTextWithShadow(textRenderer, topCenter, width / 2, by + 5, topCol);

        long now = client != null && client.world != null ? client.world.getTime() : 0L;
        int remSec = table.turnRemainingSeconds(now);
        String subCenter = table.playing()
                ? (remSec >= 0 ? txt("hud.timer", remSec).getString() : txt("hud.unlimited").getString())
                : txt("hud.rule_summary", table.rules.maidDifficulty().label().getString()).getString();
        if (table.playing() && (table.drawOfferMask() != 0 || table.undoOfferMask() != 0)) {
            subCenter = txt(table.drawOfferMask() != 0 ? "hud.draw_pending" : "hud.undo_pending").getString();
        }
        context.drawCenteredTextWithShadow(textRenderer, Text.literal(subCenter), width / 2, by + 18, 0xFFE6D6B8);
    }

    private String formatSeatLabel(int seatIdx) {
        String sideTag = txt("side.short." + (seatIdx == 0 ? "red" : "black")).getString();
        UUID occ = table.occupant(seatIdx);
        if (occ == null) {
            return sideTag + " " + txt("seat.vacant").getString();
        }
        String name = table.seatDisplayName(seatIdx);
        boolean isHost = table.owner(seatIdx) != null && table.isHost(table.owner(seatIdx));
        String hostTag = isHost ? " [" + txt("seat.host").getString() + "]" : "";
        String maidTag = table.isMaidSeat(seatIdx) ? " [" + txt("seat.maid").getString() + "]" : "";
        String readyTag = !table.playing() && table.owner(seatIdx) != null && table.isReady(seatIdx) ? " ✔" : "";
        return sideTag + " " + textRenderer.trimToWidth(name, 88) + hostTag + maidTag + readyTag;
    }

    private void renderBottomBarBackdrop(DrawContext context) {
        if (barButtons.isEmpty()) return;
        int minX = width;
        int maxX = 0;
        for (int i = 0; i < barButtons.size(); i++) {
            ButtonWidget b = barButtons.get(i);
            minX = Math.min(minX, b.getX());
            maxX = Math.max(maxX, b.getX() + b.getWidth());
        }
        context.fill(minX - 6, height - 28, maxX + 6, height - 3, WALNUT_BG);
        context.drawBorder(minX - 6, height - 28, maxX - minX + 12, 25, GOLD_BORDER);
    }

    private void renderSwitchSeatDropdown(DrawContext context, int mouseX, int mouseY) {
        if (!seatMenu.isOpen() || seat < 0 || table.playing()) {
            return;
        }
        UUID local = client != null && client.player != null ? client.player.getUuid() : null;
        boolean host = table.isHost(local);
        CardSettingsMenu.Rect trig = switchTriggerRect();
        CardSettingsMenu.Rect panel = seatMenu.panelRect(trig.x, trig.y - 82, width, height, 2, host);
        context.fill(panel.x, panel.y, panel.x + panel.w, panel.y + panel.h, 0xEE18110E);
        context.drawBorder(panel.x, panel.y, panel.w, panel.h, GOLD);

        for (int i = 0; i < 2; i++) {
            CardSettingsMenu.Rect row = seatMenu.rowRect(panel, 2, i);
            boolean hov = row.contains(mouseX, mouseY);
            boolean sel = seatMenu.selectedSeat() == i;
            if (sel) context.fill(row.x, row.y, row.x + row.w, row.y + row.h, 0x66E3B868);
            else if (hov) context.fill(row.x, row.y, row.x + row.w, row.y + row.h, 0x33FFFFFF);
            String label = "#" + (i + 1) + " " + formatSeatLabel(i);
            context.drawText(textRenderer, textRenderer.trimToWidth(label, row.w - 8),
                    row.x + 4, row.y + 4, IVORY, false);
        }

        if (host) {
            boolean[] occ = {table.occupant(0) != null, table.occupant(1) != null};
            CardSettingsMenu.Rect footer = seatMenu.removeButtonRect(panel, 2, true);
            boolean canRem = seatMenu.canRemove(2, seat, true, table.playing(), occ);
            int bg = canRem ? (footer.contains(mouseX, mouseY) ? 0xCC9E2822 : 0xAA781E1A) : 0x44333333;
            context.fill(footer.x, footer.y, footer.x + footer.w, footer.y + footer.h, bg);
            context.drawBorder(footer.x, footer.y, footer.w, footer.h, canRem ? CRIMSON : 0xFF555555);
            context.drawCenteredTextWithShadow(textRenderer,
                    Text.translatable("card.ballsports.seat_remove"),
                    footer.x + footer.w / 2, footer.y + 4, canRem ? IVORY : 0xFF888888);
        }

        if (seatNotice != null && System.nanoTime() < seatNoticeUntil) {
            context.drawCenteredTextWithShadow(textRenderer, Text.literal(seatNotice),
                    panel.x + panel.w / 2, panel.y - 12, 0xFFFF8877);
        }
    }

    private void renderVoiceSubtitle(DrawContext context, float delta) {
        if (client == null || client.world == null || !table.rules.isVoices()) {
            return;
        }
        XiangqiVoiceSubtitle sub = table.voiceSubtitle();
        long now = client.world.getTime();
        float alpha = sub.alpha(now, delta);
        if (alpha <= 0.02F || sub.voice() == null) {
            return;
        }
        String speakerPrefix = "[" + (sub.speaker().isEmpty() ? txt("seat.maid").getString() : sub.speaker()) + "] ";
        String line = Text.translatable(sub.voice().translationKey()).getString();
        Text full = Text.literal(speakerPrefix).formatted(Formatting.GOLD)
                .append(Text.literal(line).formatted(Formatting.WHITE));

        int boxW = Math.min(310, width - 48);
        List<OrderedText> wrapped = textRenderer.wrapLines(full, boxW - 16);
        int lineCount = Math.min(2, wrapped.size());
        int boxH = 10 + lineCount * 11;
        int bx = (width - boxW) / 2;
        int by = height - 34 - boxH;

        int aBg = ((int) (alpha * 0xD2) & 0xFF) << 24;
        int aBorder = ((int) (alpha * 0xFF) & 0xFF) << 24;
        int aText = ((int) (alpha * 0xFF) & 0xFF) << 24;

        context.fill(bx, by, bx + boxW, by + boxH, aBg | (SUB_BG & 0x00FFFFFF));
        context.drawBorder(bx, by, boxW, boxH, aBorder | (GOLD_BORDER & 0x00FFFFFF));
        for (int i = 0; i < lineCount; i++) {
            context.drawCenteredTextWithShadow(textRenderer, wrapped.get(i),
                    width / 2, by + 5 + i * 11, aText | 0x00FFFFFF);
        }
    }

    private void renderViewHint(DrawContext context) {
        if (seat < 0) return;
        Text hint = TableTopDownCamera.hudToggleHintText();
        int hw = textRenderer.getWidth(hint) + 10;
        int hx = width - hw - 8;
        int hy = height - 22;
        context.fill(hx, hy, hx + hw, hy + 14, 0xAA161210);
        context.drawBorder(hx, hy, hw, 14, GOLD_BORDER);
        context.drawText(textRenderer, hint, hx + 5, hy + 3, GOLD, false);
    }
}
