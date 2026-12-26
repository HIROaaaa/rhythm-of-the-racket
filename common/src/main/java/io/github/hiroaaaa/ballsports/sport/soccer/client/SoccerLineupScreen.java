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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Dedicated secondary screen for configuring per-position soccer lineups (3v3 / 5v5 / Penalty)
 * matching ScoreboardScreen's dark-card Red/Blue visual styling.
 */
public final class SoccerLineupScreen extends Screen {
    private static final int CARD_W = 304;
    private static final int CARD_H = 212;

    private final Screen parent;
    private final ScoreboardBlockEntity board;
    private final List<SlotButtonEntry> slotButtons = new ArrayList<SlotButtonEntry>(10);
    private ButtonWidget autoFillBtn;
    private ButtonWidget backBtn;
    private int left;
    private int top;

    private static final class SlotButtonEntry {
        final boolean isBlue;
        final String roleKey;
        final ButtonWidget button;

        SlotButtonEntry(boolean isBlue, String roleKey, ButtonWidget button) {
            this.isBlue = isBlue;
            this.roleKey = roleKey;
            this.button = button;
        }
    }

    public SoccerLineupScreen(Screen parent, ScoreboardBlockEntity board) {
        super(Text.translatable("gui.ballsports.soccer_lineup.title"));
        this.parent = parent;
        this.board = board;
    }

    @Override
    protected void init() {
        super.init();
        this.left = (this.width - CARD_W) / 2;
        this.top = (this.height - CARD_H) / 2;
        this.slotButtons.clear();

        String[] slots = ScoreboardBlockEntity.soccerLineupSlotsForMode(this.board.getMatchMode());
        boolean compact5v5 = slots.length >= 5;
        int btnH = compact5v5 ? 19 : 22;
        int stepY = compact5v5 ? 21 : 28;
        int startY = this.top + (compact5v5 ? 54 : 62);

        for (int i = 0; i < slots.length; i++) {
            final String roleKey = slots[i];
            int y = startY + i * stepY;
            ButtonWidget redBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(),
                    b -> cycleSlotMember(false, roleKey))
                    .dimensions(this.left + 16, y, 124, btnH).build());
            this.slotButtons.add(new SlotButtonEntry(false, roleKey, redBtn));

            ButtonWidget blueBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(),
                    b -> cycleSlotMember(true, roleKey))
                    .dimensions(this.left + 164, y, 124, btnH).build());
            this.slotButtons.add(new SlotButtonEntry(true, roleKey, blueBtn));
        }

        this.autoFillBtn = this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.ballsports.soccer_lineup.auto_fill"), b -> sendAutoFill())
                .dimensions(this.left + 14, this.top + 182, 128, 20).build());
        this.backBtn = this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.ballsports.soccer_lineup.back"), b -> close())
                .dimensions(this.left + 162, this.top + 182, 128, 20).build());

        refreshSlotLabels();
    }

    private void cycleSlotMember(boolean isBlue, String roleKey) {
        if (this.board.isMatchActiveOrIntermission()) {
            return;
        }
        List<UUID> roster = this.board.getSoccerRosterIds(!isBlue);
        UUID current = this.board.getSoccerLineupSlot(isBlue, roleKey);
        UUID next;
        if (roster.isEmpty()) {
            next = null;
        } else if (current == null) {
            next = roster.get(0);
        } else {
            int idx = roster.indexOf(current);
            next = (idx < 0 || idx + 1 >= roster.size()) ? null : roster.get(idx + 1);
        }
        // Optimistic local update for instant visual feedback + authoritative server sync.
        this.board.setSoccerLineupSlot(isBlue, roleKey, next);
        sendSetSlot(isBlue, roleKey, next);
        refreshSlotLabels();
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

    private void refreshSlotLabels() {
        boolean editable = !this.board.isMatchActiveOrIntermission();
        if (this.autoFillBtn != null) {
            this.autoFillBtn.active = editable;
        }
        for (int i = 0; i < this.slotButtons.size(); i++) {
            SlotButtonEntry entry = this.slotButtons.get(i);
            entry.button.active = editable;
            UUID assigned = this.board.getSoccerLineupSlot(entry.isBlue, entry.roleKey);
            String slotLabel = Text.translatable(slotTranslationKey(entry.roleKey)).getString();
            String assigneeText;
            if (assigned == null) {
                assigneeText = Text.translatable("gui.ballsports.soccer_lineup.tag_auto").getString();
            } else {
                String tag = Text.translatable(this.board.isSoccerMemberPlayer(assigned)
                        ? "gui.ballsports.soccer_lineup.tag_player"
                        : "gui.ballsports.soccer_lineup.tag_maid").getString();
                String rawName = this.board.getSoccerMemberName(!entry.isBlue, assigned);
                String shortName = rawName.length() > 7 ? rawName.substring(0, 7) : rawName;
                assigneeText = tag + " " + shortName;
            }
            entry.button.setMessage(Text.literal(slotLabel + ": " + assigneeText)
                    .formatted(assigned == null ? Formatting.GRAY : Formatting.WHITE));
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
        refreshSlotLabels();
        this.renderBackground(context, mouseX, mouseY, delta);

        // Dark card container matching ScoreboardScreen
        context.fill(this.left, this.top, this.left + CARD_W, this.top + CARD_H, 0xEE161922);
        context.drawBorder(this.left, this.top, CARD_W, CARD_H, 0xFF4F5A6E);

        // Red & Blue team cards
        context.fill(this.left + 12, this.top + 34, this.left + 146, this.top + 174, 0xCC3B1820);
        context.drawBorder(this.left + 12, this.top + 34, 134, 140, 0xFFD94A4A);

        context.fill(this.left + 158, this.top + 34, this.left + 292, this.top + 174, 0xCC162640);
        context.drawBorder(this.left + 158, this.top + 34, 134, 140, 0xFF4A90E2);

        String modeKey = this.board.getMatchMode() == 2
                ? "gui.ballsports.scoreboard.soccer_mode_penalty"
                : (this.board.getMatchMode() == 1
                ? "gui.ballsports.scoreboard.soccer_mode_5v5"
                : "gui.ballsports.scoreboard.soccer_mode_3v3");
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.ballsports.soccer_lineup.header", Text.translatable(modeKey)),
                this.left + CARD_W / 2, this.top + 10, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("gui.ballsports.soccer_lineup.hint").formatted(Formatting.GRAY),
                this.left + CARD_W / 2, this.top + 22, 0xFFCBD5E1);

        int cap = this.board.getSoccerTeamCap();
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(Text.translatable("gui.ballsports.scoreboard.team_red").getString()
                        + " (" + this.board.getSoccerTeamCount(true) + "/" + cap + ")"),
                this.left + 79, this.top + 40, 0xFFFF9999);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(Text.translatable("gui.ballsports.scoreboard.team_blue").getString()
                        + " (" + this.board.getSoccerTeamCount(false) + "/" + cap + ")"),
                this.left + 225, this.top + 40, 0xFF99CCFF);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
