package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated secondary screen for configuring per-position soccer lineups (3v3 / 5v5 / Penalty)
 * matching ScoreboardScreen's dark-card Red/Blue visual styling.
 * Features:
 * - Left main slot button + right compact '×' clear button per position row
 * - Centered modal member-picker overlay showing only unassigned team members
 * - Accurate [Player]/[Maid] tagging, pixel-aware ellipsis truncation, and full-name tooltips
 */
public final class SoccerLineupScreen extends Screen {
    private static final int CARD_W = 328;
    private static final int CARD_H = 216;
    private static final int MAIN_BTN_W = 120;
    private static final int CLEAR_BTN_W = 19;
    private static final int CLEAR_BTN_GAP = 3;

    private static final int PICKER_W = 196;
    private static final int PICKER_ROW_H = 20;
    private static final int PICKER_MAX_ROWS = 5;

    private final Screen parent;
    private final ScoreboardBlockEntity board;
    private final List<SlotRowEntry> slotRows = new ArrayList<SlotRowEntry>(10);
    private ButtonWidget autoFillBtn;
    private ButtonWidget backBtn;
    private int layoutMode;
    private int left;
    private int top;

    // Modal picker overlay state
    private boolean pickerOpen;
    private boolean pickerIsBlue;
    private String pickerRoleKey;
    private int pickerScroll;
    private int pickerX;
    private int pickerY;
    private int pickerH;

    private static final class SlotRowEntry {
        final boolean isBlue;
        final String roleKey;
        final ButtonWidget mainButton;
        final ButtonWidget clearButton;
        Text fullTooltip;

        SlotRowEntry(boolean isBlue, String roleKey, ButtonWidget mainButton, ButtonWidget clearButton) {
            this.isBlue = isBlue;
            this.roleKey = roleKey;
            this.mainButton = mainButton;
            this.clearButton = clearButton;
        }
    }

    public SoccerLineupScreen(Screen parent, ScoreboardBlockEntity board) {
        super(Text.translatable(board.isHockey() ? "gui.ballsports.hockey.match" : "gui.ballsports.soccer_lineup.title"));
        this.parent = parent;
        this.board = board;
    }

    /**
     * Pure candidate-pool filter: returns strictly those roster UUIDs not currently assigned to any slot
     * on that team, preserving roster order. Once assigned, a member vanishes from all candidate lists;
     * clearing their slot via '×' returns them immediately.
     */
    public static List<UUID> availableCandidates(List<UUID> teamRoster, Map<String, UUID> teamLineup) {
        List<UUID> out = new ArrayList<UUID>();
        if (teamRoster == null || teamRoster.isEmpty()) {
            return out;
        }
        Set<UUID> assigned = new HashSet<UUID>();
        if (teamLineup != null && !teamLineup.isEmpty()) {
            for (UUID uid : teamLineup.values()) {
                if (uid != null) {
                    assigned.add(uid);
                }
            }
        }
        for (int i = 0; i < teamRoster.size(); i++) {
            UUID uid = teamRoster.get(i);
            if (uid != null && !assigned.contains(uid)) {
                out.add(uid);
            }
        }
        return out;
    }

    /** Pure identity resolver combining board-synced player set with live client player lookup. */
    public static boolean resolveIsPlayer(boolean boardFlag, boolean clientPlayerLookup) {
        return boardFlag || clientPlayerLookup;
    }

    @Override
    protected void init() {
        super.init();
        this.left = (this.width - CARD_W) / 2;
        this.top = (this.height - CARD_H) / 2;
        this.slotRows.clear();

        if (this.layoutMode != this.board.getMatchMode()) {
            closePicker();
        }
        this.layoutMode = this.board.getMatchMode();
        String[] slots = ScoreboardBlockEntity.soccerLineupSlotsForMode(this.layoutMode);
        boolean compact5v5 = slots.length >= 5;
        int btnH = compact5v5 ? 19 : 22;
        int stepY = compact5v5 ? 22 : 29;
        int startY = this.top + (compact5v5 ? 54 : 62);

        int redMainX = this.left + 13;
        int blueMainX = this.left + 173;

        for (int i = 0; i < slots.length; i++) {
            final String roleKey = slots[i];
            int y = startY + i * stepY;

            ButtonWidget redMain = this.addDrawableChild(ButtonWidget.builder(Text.empty(),
                    b -> openPicker(false, roleKey))
                    .dimensions(redMainX, y, MAIN_BTN_W, btnH).build());
            ButtonWidget redClear = this.addDrawableChild(ButtonWidget.builder(Text.literal("×"),
                    b -> clearSlot(false, roleKey))
                    .dimensions(redMainX + MAIN_BTN_W + CLEAR_BTN_GAP, y, CLEAR_BTN_W, btnH).build());
            this.slotRows.add(new SlotRowEntry(false, roleKey, redMain, redClear));

            ButtonWidget blueMain = this.addDrawableChild(ButtonWidget.builder(Text.empty(),
                    b -> openPicker(true, roleKey))
                    .dimensions(blueMainX, y, MAIN_BTN_W, btnH).build());
            ButtonWidget blueClear = this.addDrawableChild(ButtonWidget.builder(Text.literal("×"),
                    b -> clearSlot(true, roleKey))
                    .dimensions(blueMainX + MAIN_BTN_W + CLEAR_BTN_GAP, y, CLEAR_BTN_W, btnH).build());
            this.slotRows.add(new SlotRowEntry(true, roleKey, blueMain, blueClear));
        }

        this.autoFillBtn = this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.ballsports.soccer_lineup.auto_fill"), b -> sendAutoFill())
                .dimensions(this.left + 16, this.top + 186, 140, 20).build());
        this.backBtn = this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.ballsports.soccer_lineup.back"), b -> close())
                .dimensions(this.left + 172, this.top + 186, 140, 20).build());

        refreshSlotLabels();
    }

    private boolean refreshLayoutIfChanged() {
        if (this.layoutMode == this.board.getMatchMode()) {
            return false;
        }
        clearAndInit();
        return true;
    }

    private void openPicker(boolean isBlue, String roleKey) {
        if (this.board.isMatchActiveOrIntermission()) {
            return;
        }
        this.pickerOpen = true;
        this.pickerIsBlue = isBlue;
        this.pickerRoleKey = roleKey;
        this.pickerScroll = 0;
        updatePickerBounds();
    }

    private void closePicker() {
        this.pickerOpen = false;
        this.pickerRoleKey = null;
        this.pickerScroll = 0;
    }

    private List<UUID> currentPickerCandidates() {
        if (!this.pickerOpen) {
            return new ArrayList<UUID>();
        }
        boolean isRed = !this.pickerIsBlue;
        return availableCandidates(this.board.getSoccerRosterIds(isRed), this.board.getSoccerLineup(isRed));
    }

    private void updatePickerBounds() {
        List<UUID> candidates = currentPickerCandidates();
        int visibleRows = candidates.isEmpty() ? 1 : Math.min(PICKER_MAX_ROWS, candidates.size());
        this.pickerH = 28 + visibleRows * (PICKER_ROW_H + 3) + 28;
        this.pickerX = (this.width - PICKER_W) / 2;
        this.pickerY = (this.height - this.pickerH) / 2;
        int maxScroll = Math.max(0, candidates.size() - PICKER_MAX_ROWS);
        if (this.pickerScroll > maxScroll) {
            this.pickerScroll = maxScroll;
        }
        if (this.pickerScroll < 0) {
            this.pickerScroll = 0;
        }
    }

    private void assignSlot(boolean isBlue, String roleKey, UUID memberId) {
        if (this.board.isMatchActiveOrIntermission() || roleKey == null) {
            return;
        }
        this.board.setSoccerLineupSlot(isBlue, roleKey, memberId);
        sendSetSlot(isBlue, roleKey, memberId);
        refreshSlotLabels();
    }

    private void clearSlot(boolean isBlue, String roleKey) {
        if (this.board.isMatchActiveOrIntermission() || roleKey == null) {
            return;
        }
        if (this.board.getSoccerLineupSlot(isBlue, roleKey) == null) {
            return;
        }
        assignSlot(isBlue, roleKey, null);
    }

    private void sendSetSlot(boolean isBlue, String roleKey, UUID memberId) {
        final BlockPos pos = this.board.getPos();
        BallSportsServices.PLATFORM.sendToServer(Soccer.LINEUP_CHANNEL, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(0);
            buf.writeBoolean(isBlue);
            buf.writeString(roleKey, 24);
            buf.writeBoolean(memberId != null);
            if (memberId != null) {
                buf.writeUuid(memberId);
            }
        });
    }

    private void sendAutoFill() {
        if (this.board.isMatchActiveOrIntermission()) {
            return;
        }
        closePicker();
        this.board.autoFillSoccerLineup();
        final BlockPos pos = this.board.getPos();
        BallSportsServices.PLATFORM.sendToServer(Soccer.LINEUP_CHANNEL, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(1);
            buf.writeBoolean(false);
            buf.writeString("", 24);
            buf.writeBoolean(false);
        });
        refreshSlotLabels();
    }

    private boolean isMemberHumanPlayer(UUID id) {
        if (id == null) {
            return false;
        }
        boolean clientMatch = false;
        if (this.client != null) {
            if (this.client.player != null && id.equals(this.client.player.getUuid())) {
                clientMatch = true;
            } else if (this.client.world != null && this.client.world.getPlayerByUuid(id) != null) {
                clientMatch = true;
            } else if (this.client.getNetworkHandler() != null
                    && this.client.getNetworkHandler().getPlayerListEntry(id) != null) {
                clientMatch = true;
            }
        }
        return resolveIsPlayer(this.board.isSoccerMemberPlayer(id), clientMatch);
    }

    private String memberTag(UUID id) {
        return Text.translatable(isMemberHumanPlayer(id)
                ? "gui.ballsports.soccer_lineup.tag_player"
                : "gui.ballsports.soccer_lineup.tag_maid").getString();
    }

    private String trimToWidthWithEllipsis(String text, int maxPx) {
        if (text == null || this.textRenderer == null || maxPx <= 0) {
            return text == null ? "" : text;
        }
        if (this.textRenderer.getWidth(text) <= maxPx) {
            return text;
        }
        String ellipsis = "...";
        int ellW = this.textRenderer.getWidth(ellipsis);
        int avail = Math.max(4, maxPx - ellW);
        String trimmed = this.textRenderer.trimToWidth(text, avail);
        return trimmed + ellipsis;
    }

    private void refreshSlotLabels() {
        boolean editable = !this.board.isMatchActiveOrIntermission();
        if (!editable && this.pickerOpen) {
            closePicker();
        }
        boolean bgInteractive = editable && !this.pickerOpen;
        if (this.autoFillBtn != null) {
            this.autoFillBtn.active = bgInteractive;
        }
        if (this.backBtn != null) {
            this.backBtn.active = !this.pickerOpen;
        }
        for (int i = 0; i < this.slotRows.size(); i++) {
            SlotRowEntry row = this.slotRows.get(i);
            UUID assigned = this.board.getSoccerLineupSlot(row.isBlue, row.roleKey);
            String slotLabel = Text.translatable(slotTranslationKey(row.roleKey)).getString();
            row.mainButton.active = bgInteractive;
            row.clearButton.active = bgInteractive && assigned != null;

            if (assigned == null) {
                String autoStr = Text.translatable("gui.ballsports.soccer_lineup.tag_auto").getString();
                String display = trimToWidthWithEllipsis(slotLabel + ": " + autoStr, MAIN_BTN_W - 8);
                row.mainButton.setMessage(Text.literal(display).formatted(Formatting.GRAY));
                row.clearButton.setMessage(Text.literal("×").formatted(Formatting.DARK_GRAY));
                row.fullTooltip = null;
            } else {
                String tag = memberTag(assigned);
                String rawName = this.board.getSoccerMemberName(!row.isBlue, assigned);
                String fullText = slotLabel + ": " + tag + " " + rawName;
                String display = trimToWidthWithEllipsis(fullText, MAIN_BTN_W - 8);
                row.mainButton.setMessage(Text.literal(display).formatted(Formatting.WHITE));
                row.clearButton.setMessage(Text.literal("×").formatted(Formatting.RED));
                row.fullTooltip = Text.literal(fullText).formatted(
                        isMemberHumanPlayer(assigned) ? Formatting.AQUA : Formatting.GOLD);
            }
        }
    }

    public static String slotTranslationKey(String roleKey) {
        if ("GK".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_gk";
        if ("DF".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_df";
        if ("FW".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_fw";
        if ("LDF".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_ldf";
        if ("RDF".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_rdf";
        if ("LMF".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_lmf";
        if ("RMF".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_rmf";
        if ("PEN_KICKER".equals(roleKey)) return "gui.ballsports.soccer_lineup.slot_pen_kicker";
        return "gui.ballsports.soccer_lineup.slot_fw";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        refreshLayoutIfChanged();
        refreshSlotLabels();
        this.renderBackground(context, mouseX, mouseY, delta);

        // Dark card container matching ScoreboardScreen
        context.fill(this.left, this.top, this.left + CARD_W, this.top + CARD_H, 0xEE161922);
        context.drawBorder(this.left, this.top, CARD_W, CARD_H, 0xFF4F5A6E);

        // Red & Blue team cards
        context.fill(this.left + 8, this.top + 34, this.left + 160, this.top + 178, 0xCC3B1820);
        context.drawBorder(this.left + 8, this.top + 34, 152, 144, 0xFFD94A4A);

        context.fill(this.left + 168, this.top + 34, this.left + 320, this.top + 178, 0xCC162640);
        context.drawBorder(this.left + 168, this.top + 34, 152, 144, 0xFF4A90E2);

        String modeKey = this.board.getMatchMode() == 2
                ? "gui.ballsports.scoreboard.soccer_mode_penalty"
                : (this.board.getMatchMode() == 1
                ? "gui.ballsports.scoreboard.soccer_mode_5v5"
                : "gui.ballsports.scoreboard.soccer_mode_3v3");
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.ballsports.soccer_lineup.header", Text.translatable(board.isHockey() ? "gui.ballsports.hockey.match" : modeKey)),
                this.left + CARD_W / 2, this.top + 10, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.ballsports.soccer_lineup.hint").formatted(Formatting.GRAY),
                this.left + CARD_W / 2, this.top + 22, 0xFFCBD5E1);

        int cap = this.board.getSoccerTeamCap();
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(Text.translatable("gui.ballsports.scoreboard.team_red").getString()
                        + " (" + this.board.getSoccerTeamCount(true) + "/" + cap + ")"),
                this.left + 84, this.top + 40, 0xFFFF9999);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(Text.translatable("gui.ballsports.scoreboard.team_blue").getString()
                        + " (" + this.board.getSoccerTeamCount(false) + "/" + cap + ")"),
                this.left + 244, this.top + 40, 0xFF99CCFF);

        // Suppress hover highlights on underlying widgets while modal picker is open.
        int bgMouseX = this.pickerOpen ? -1000 : mouseX;
        int bgMouseY = this.pickerOpen ? -1000 : mouseY;
        if (this.pickerOpen && getFocused() != null) {
            setFocused(null);
        }
        super.render(context, bgMouseX, bgMouseY, delta);

        if (this.pickerOpen) {
            // Flush queued widget glyphs before drawing the entire modal above the base screen.
            context.draw();
            context.getMatrices().push();
            try {
                context.getMatrices().translate(0.0F, 0.0F, 400.0F);
                renderPickerOverlay(context, mouseX, mouseY);
                context.draw();
            } finally {
                context.getMatrices().pop();
            }
        } else {
            renderSlotTooltips(context, mouseX, mouseY);
        }
    }

    private void renderSlotTooltips(DrawContext context, int mouseX, int mouseY) {
        for (int i = 0; i < this.slotRows.size(); i++) {
            SlotRowEntry row = this.slotRows.get(i);
            if (row.fullTooltip != null && row.mainButton.isMouseOver(mouseX, mouseY)) {
                context.drawTooltip(this.textRenderer, row.fullTooltip, mouseX, mouseY);
                return;
            }
            if (row.clearButton.active && row.clearButton.isMouseOver(mouseX, mouseY)) {
                context.drawTooltip(this.textRenderer,
                        Text.translatable("gui.ballsports.soccer_lineup.clear_tip").formatted(Formatting.RED),
                        mouseX, mouseY);
                return;
            }
        }
    }

    private void renderPickerOverlay(DrawContext context, int mouseX, int mouseY) {
        updatePickerBounds();
        List<UUID> candidates = currentPickerCandidates();

        // Dim underlying card cleanly to emphasize modal focus
        context.fill(0, 0, this.width, this.height, 0x99060910);

        int borderCol = this.pickerIsBlue ? 0xFF4A90E2 : 0xFFD94A4A;
        int headerBg = this.pickerIsBlue ? 0xEE14233C : 0xEE35151E;
        context.fill(this.pickerX, this.pickerY, this.pickerX + PICKER_W, this.pickerY + this.pickerH, 0xFF121620);
        context.drawBorder(this.pickerX, this.pickerY, PICKER_W, this.pickerH, borderCol);
        context.fill(this.pickerX + 1, this.pickerY + 1, this.pickerX + PICKER_W - 1, this.pickerY + 23, headerBg);

        Text teamText = Text.translatable(this.pickerIsBlue
                ? "gui.ballsports.scoreboard.team_blue"
                : "gui.ballsports.scoreboard.team_red");
        Text roleText = Text.translatable(slotTranslationKey(this.pickerRoleKey));
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.ballsports.soccer_lineup.picker_title", teamText, roleText),
                this.pickerX + PICKER_W / 2, this.pickerY + 8, 0xFFFFFFFF);

        int listTop = this.pickerY + 28;
        int rowX = this.pickerX + 10;
        int rowW = PICKER_W - 20;

        Text hoveredFull = null;
        if (candidates.isEmpty()) {
            context.fill(rowX, listTop, rowX + rowW, listTop + PICKER_ROW_H, 0x881C2230);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("gui.ballsports.soccer_lineup.picker_empty").formatted(Formatting.GRAY),
                    this.pickerX + PICKER_W / 2, listTop + 6, 0xFF94A3B8);
        } else {
            int visible = Math.min(PICKER_MAX_ROWS, candidates.size() - this.pickerScroll);
            for (int i = 0; i < visible; i++) {
                UUID uid = candidates.get(this.pickerScroll + i);
                int ry = listTop + i * (PICKER_ROW_H + 3);
                boolean hovered = mouseX >= rowX && mouseX < rowX + rowW
                        && mouseY >= ry && mouseY < ry + PICKER_ROW_H;
                int bg = hovered
                        ? (this.pickerIsBlue ? 0xCC244675 : 0xCC6B2531)
                        : 0xBB1D2331;
                context.fill(rowX, ry, rowX + rowW, ry + PICKER_ROW_H, bg);
                context.drawBorder(rowX, ry, rowW, PICKER_ROW_H, hovered ? borderCol : 0xFF394254);

                boolean isPlayer = isMemberHumanPlayer(uid);
                String tag = memberTag(uid);
                String rawName = this.board.getSoccerMemberName(!this.pickerIsBlue, uid);
                String full = tag + " " + rawName;
                String shown = trimToWidthWithEllipsis(full, rowW - 12);
                int color = isPlayer ? 0xFF7DD3FC : 0xFFFDE68A;
                context.drawTextWithShadow(this.textRenderer, Text.literal(shown), rowX + 6, ry + 6, color);
                if (hovered && !shown.equals(full)) {
                    hoveredFull = Text.literal(full).formatted(isPlayer ? Formatting.AQUA : Formatting.GOLD);
                }
            }
            if (candidates.size() > PICKER_MAX_ROWS) {
                String scrollHint = (this.pickerScroll + 1) + "-"
                        + Math.min(candidates.size(), this.pickerScroll + PICKER_MAX_ROWS)
                        + " / " + candidates.size();
                context.drawTextWithShadow(this.textRenderer, Text.literal(scrollHint).formatted(Formatting.GRAY),
                        this.pickerX + 10, this.pickerY + this.pickerH - 18, 0xFF94A3B8);
            }
        }

        // Bottom close button inside modal
        int closeW = 68;
        int closeH = 18;
        int closeX = this.pickerX + PICKER_W - closeW - 10;
        int closeY = this.pickerY + this.pickerH - 22;
        boolean closeHover = mouseX >= closeX && mouseX < closeX + closeW
                && mouseY >= closeY && mouseY < closeY + closeH;
        context.fill(closeX, closeY, closeX + closeW, closeY + closeH, closeHover ? 0xDD3B4458 : 0xCC232A38);
        context.drawBorder(closeX, closeY, closeW, closeH, 0xFF64748B);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.ballsports.soccer_lineup.picker_close"),
                closeX + closeW / 2, closeY + 5, 0xFFFFFFFF);

        if (hoveredFull != null) {
            context.drawTooltip(this.textRenderer, hoveredFull, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (refreshLayoutIfChanged()) {
            return true;
        }
        if (this.pickerOpen) {
            if (button != 0) {
                return true;
            }
            updatePickerBounds();
            boolean insideModal = mouseX >= this.pickerX && mouseX < this.pickerX + PICKER_W
                    && mouseY >= this.pickerY && mouseY < this.pickerY + this.pickerH;
            if (!insideModal) {
                closePicker();
                return true;
            }
            // Check close button inside modal
            int closeW = 68;
            int closeH = 18;
            int closeX = this.pickerX + PICKER_W - closeW - 10;
            int closeY = this.pickerY + this.pickerH - 22;
            if (mouseX >= closeX && mouseX < closeX + closeW
                    && mouseY >= closeY && mouseY < closeY + closeH) {
                closePicker();
                return true;
            }
            // Check candidate list rows
            List<UUID> candidates = currentPickerCandidates();
            int listTop = this.pickerY + 28;
            int rowX = this.pickerX + 10;
            int rowW = PICKER_W - 20;
            int visible = Math.min(PICKER_MAX_ROWS, Math.max(0, candidates.size() - this.pickerScroll));
            for (int i = 0; i < visible; i++) {
                int ry = listTop + i * (PICKER_ROW_H + 3);
                if (mouseX >= rowX && mouseX < rowX + rowW
                        && mouseY >= ry && mouseY < ry + PICKER_ROW_H) {
                    UUID picked = candidates.get(this.pickerScroll + i);
                    assignSlot(this.pickerIsBlue, this.pickerRoleKey, picked);
                    closePicker();
                    return true;
                }
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.pickerOpen) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (this.pickerOpen) {
            List<UUID> candidates = currentPickerCandidates();
            int maxScroll = Math.max(0, candidates.size() - PICKER_MAX_ROWS);
            if (maxScroll > 0) {
                if (verticalAmount < 0.0) {
                    this.pickerScroll = Math.min(maxScroll, this.pickerScroll + 1);
                } else if (verticalAmount > 0.0) {
                    this.pickerScroll = Math.max(0, this.pickerScroll - 1);
                }
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (refreshLayoutIfChanged()) {
            return true;
        }
        if (this.pickerOpen) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closePicker();
                return true;
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void close() {
        if (this.pickerOpen) {
            closePicker();
            return;
        }
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
