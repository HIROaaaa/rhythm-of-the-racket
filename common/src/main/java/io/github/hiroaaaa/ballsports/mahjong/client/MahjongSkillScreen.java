package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.card.SeatExitGuard;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkillState;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.List;

final class MahjongSkillScreen extends Screen {
    private static final String KEY = "skill.ballsports.mahjong.";
    private static final String BUTTON = "button.ballsports.mahjong.";
    private static final MahjongSkill[] OPTIONS = MahjongSkill.values();
    private static final int ROWS = (OPTIONS.length + 2) / 3;
    private static final int GRID_TOP = 63, GRID_BOTTOM = GRID_TOP + ROWS * 20;
    private static final int W = 456, H = GRID_BOTTOM + 113, GOLD = 0xFFFFDA88, MINT = 0xFF96EDBE, WHITE = 0xFFF2F5EA;
    private final SeatExitGuard exit = new SeatExitGuard();
    private final io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState forceEndConfirm =
            new io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState();
    private final BlockPos pos;
    private float scale;
    private int left, top;

    MahjongSkillScreen(BlockPos pos) {
        super(Text.translatable(KEY + "select_title"));
        this.pos = pos;
    }

    @Override public boolean shouldPause() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    private boolean sneakDown() {
        InputUtil.Key key = InputUtil.fromTranslationKey(client.options.sneakKey.getBoundKeyTranslationKey());
        return hasShiftDown() || (key.getCategory() == InputUtil.Type.KEYSYM && key.getCode() >= 0
                && InputUtil.isKeyPressed(client.getWindow().getHandle(), key.getCode()));
    }

    @Override protected void init() {
        exit.opened(sneakDown());
        scale = Math.min(1F, Math.min((width - 6F) / W, (height - 6F) / H));
        left = (int) ((width - W * scale) / 2);
        top = (int) ((height - H * scale) / 2);
    }

    private MahjongClientView current() {
        MahjongClientView v = MahjongNetwork.getClientView(pos);
        if (v == null || !v.waiting.isEmpty() || v.getPhase() != GamePhase.SKILL_SELECT || v.getViewerSeat() < 0
                || client.player == null || !pos.equals(io.github.hiroaaaa.ballsports.core.client.TableSeatAccess.mahjong(client))) return null;
        MahjongSeatEntity seat = (MahjongSeatEntity) client.player.getVehicle();
        return pos.equals(seat.getTablePos()) && seat.getSeatIndex() == v.getViewerSeat() ? v : null;
    }

    @Override public void tick() {
        exit.observeRelease(sneakDown());
        forceEndConfirm.expireIfNeeded(System.currentTimeMillis());
        if (current() == null) close();
    }

    @Override public boolean keyReleased(int key, int scan, int mods) {
        exit.observeRelease(sneakDown());
        return super.keyReleased(key, scan, mods);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT
                || client.options.sneakKey.matchesKey(key, scan)) {
            if (exit.press(current() != null, false)) MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(pos));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    // Both pointer events and paint use the same scaled panel coordinates.
    private int hit(double mx, double my) {
        int x = (int) ((mx - left) / scale) - 12, y = (int) ((my - top) / scale);
        if (x < 0 || x >= 432 || x % 144 >= 140) return -1;
        if (y >= H - 30 && y < H - 12) return OPTIONS.length + x / 144;
        if (y < GRID_TOP || y >= GRID_BOTTOM || (y - GRID_TOP) % 20 >= 18) return -1;
        int index = (y - GRID_TOP) / 20 * 3 + x / 144;
        return index < OPTIONS.length ? index : -1;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        MahjongClientView v = current();
        int i = hit(x, y);
        if (button != 0 || v == null || i < 0) return false;
        int s = v.getViewerSeat();
        if (i < OPTIONS.length) {
            if (!v.ready(s)) MahjongNetwork.sendToServer(C2SMahjongActionPacket.selectSkill(pos, s, i));
        } else if (i == OPTIONS.length) {
            MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(pos));
        } else if (i == OPTIONS.length + 1) {
            if (!v.selectionHost()) return false;
            if (forceEndConfirm.press(System.currentTimeMillis())) {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.forceEndRound(pos));
            } else if (client != null && client.player != null) {
                client.player.sendMessage(Text.translatable(BUTTON + "force_end_confirm_hint"), true);
            }
        } else if (v.selected(s)) {
            MahjongNetwork.sendToServer(C2SMahjongActionPacket.selectSkill(pos, s,
                    v.ready(s) ? MahjongSkillState.UNREADY : MahjongSkillState.READY));
        }
        return true;
    }

    private void label(DrawContext g, Text text, int x, int y, int width, int color) {
        float fit = Math.min(1F, (float) width / Math.max(1, textRenderer.getWidth(text)));
        g.getMatrices().push();
        g.getMatrices().translate(x + width / 2F, y, 0);
        g.getMatrices().scale(fit, fit, 1);
        g.drawCenteredTextWithShadow(textRenderer, text, 0, 0, color);
        g.getMatrices().pop();
    }

    private void button(DrawContext g, int x, int y, Text text, boolean hover, boolean active, int color) {
        g.fill(x, y, x + 140, y + 18, active ? color : hover ? GOLD : 0xFF486658);
        g.fill(x + 1, y + 1, x + 139, y + 17, hover ? 0xFF365747 : active ? 0xFF235642 : 0xFF182F29);
        label(g, text, x + 3, y + 5, 134, color);
    }

    @Override public void render(DrawContext g, int mx, int my, float delta) {
        MahjongClientView v = current();
        if (v == null) return;
        int s = v.getViewerSeat(), hover = hit(mx, my);
        int chosen = v.selected(s) ? v.skill(s).ordinal() : -1;
        int ticks = v.selectionTicks();
        g.getMatrices().push();
        g.getMatrices().translate(left, top, 0);
        g.getMatrices().scale(scale, scale, 1);
        g.fill(0, 0, W, H, 0xFFD6B574);
        g.fill(1, 1, W - 1, H - 1, 0xFC0C201D);
        label(g, title, 12, 9, 204, GOLD);
        label(g, Text.translatable(KEY + "seconds", (ticks + 19) / 20), 312, 9, 128, ticks <= 100 ? 0xFFFF937D : WHITE);
        g.fill(12, 23, 440, 26, 0xFF364A43);
        g.fill(12, 23, 12 + 428 * ticks / MahjongSkillState.SELECT_TICKS, 26, MINT);
        for (int i = 0; i < 4; i++) {
            int x = 12 + 108 * i;
            g.fill(x, 30, x + 104, 58, i == s ? 0xFF314339 : 0xFF142C25);
            label(g, Text.literal((i + 1) + " · " + v.getSeatName(i)), x + 3, 34, 98, i == s ? GOLD : WHITE);
            label(g, Text.translatable(KEY + (v.ready(i) ? "confirmed" : "waiting")), x, 46, 104,
                    v.ready(i) ? MINT : 0xFFADBDB2);
        }
        for (int i = 0; i < OPTIONS.length; i++) {
            button(g, 12 + i % 3 * 144, GRID_TOP + i / 3 * 20, Text.translatable(OPTIONS[i].key()),
                    hover == i, chosen == i, chosen == i ? GOLD : WHITE);
        }
        int preview = hover >= 0 && hover < OPTIONS.length ? hover : Math.max(0, chosen);
        int previewY = GRID_BOTTOM + 4;
        label(g, Text.translatable(OPTIONS[preview].key()), 12, previewY, 180, MINT);
        label(g, chosen < 0 ? Text.translatable(KEY + "choose")
                : Text.translatable(KEY + "selected", Text.translatable(v.skill(s).key())), 196, previewY, 244, GOLD);
        List<OrderedText> lines = textRenderer.wrapLines(Text.translatable(OPTIONS[preview].key() + ".desc"), 424);
        int lineHeight = textRenderer.fontHeight + 2;
        float fit = Math.min(1F, 60F / Math.max(1, lines.size() * lineHeight));
        g.getMatrices().push();
        g.getMatrices().translate(15, previewY + 14, 0);
        g.getMatrices().scale(fit, fit, 1);
        int y = 0;
        for (OrderedText line : lines) {
            g.drawTextWithShadow(textRenderer, line, 0, y, WHITE);
            y += lineHeight;
        }
        g.getMatrices().pop();
        int action = hover - OPTIONS.length;
        int btnY = H - 30;
        button(g, 12, btnY, Text.translatable(BUTTON + "leave"), action == 0, false, WHITE);
        boolean armed = forceEndConfirm.isArmed(System.currentTimeMillis());
        if (v.selectionHost()) button(g, 156, btnY, Text.translatable(BUTTON + (armed ? "force_end_confirm" : "force_end")),
                action == 1, armed, 0xFFFFAA99);
        button(g, 300, btnY, Text.translatable(KEY + (v.ready(s) ? "unready" : "ready")),
                chosen >= 0 && action == 2, chosen >= 0, chosen >= 0 ? MINT : 0xFF819087);
        g.getMatrices().pop();
    }
}
