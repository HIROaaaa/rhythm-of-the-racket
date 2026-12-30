package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteNet;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Client-only Shift+Right-click settings panel for Mole Roulette (all 27 machine blocks, idle or active).
 * Every authoritative mutation travels via C2S packets and is validated strictly on the server.
 */
public final class MoleRouletteSettingsScreen extends Screen {
    private static final java.util.Map<String, Text> LABELS = new java.util.HashMap<>();

    private static Text fixed(String key) {
        return LABELS.computeIfAbsent(key, Text::translatable);
    }

    public static final class MaidOption {
        public final UUID id;
        public final String name;
        public final boolean wineFox;

        public MaidOption(UUID id, String name, boolean wineFox) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.wineFox = wineFox;
        }
    }

    public static final class SettingsSnapshot {
        public final BlockPos pos;
        public final MoleGameMode mode;
        public final MolePhase phase;
        public final int roundNumber;
        public final int hp0;
        public final int hp1;
        public final MoleAiDifficulty diff0;
        public final MoleAiDifficulty diff1;
        public final String side0Name;
        public final String side1Name;
        public final byte side0Kind;
        public final byte side1Kind;
        public final UUID side0Uuid;
        public final UUID side1Uuid;
        public final boolean canForceEnd;
        public final boolean canEditMode;
        public final boolean canEditDifficulty;
        public final boolean canManageSeats;
        public final boolean canStart;
        public final List<MaidOption> nearbyMaids;
        public final int maxHp;
        public final int supplyItemCount;

        public SettingsSnapshot(BlockPos pos,
                                MoleGameMode mode,
                                MolePhase phase,
                                int roundNumber,
                                int hp0,
                                int hp1,
                                MoleAiDifficulty diff0,
                                MoleAiDifficulty diff1,
                                String side0Name,
                                String side1Name,
                                byte side0Kind,
                                byte side1Kind,
                                UUID side0Uuid,
                                UUID side1Uuid,
                                boolean canForceEnd,
                                boolean canEditMode,
                                boolean canEditDifficulty,
                                boolean canManageSeats,
                                boolean canStart,
                                List<MaidOption> nearbyMaids) {
            this(pos, mode, phase, roundNumber, hp0, hp1, diff0, diff1, side0Name, side1Name,
                    side0Kind, side1Kind, side0Uuid, side1Uuid, canForceEnd, canEditMode,
                    canEditDifficulty, canManageSeats, canStart, nearbyMaids,
                    MoleRouletteEngine.DEFAULT_MAX_HP, MoleRouletteEngine.DEFAULT_SUPPLY_COUNT);
        }

        public SettingsSnapshot(BlockPos pos,
                                MoleGameMode mode,
                                MolePhase phase,
                                int roundNumber,
                                int hp0,
                                int hp1,
                                MoleAiDifficulty diff0,
                                MoleAiDifficulty diff1,
                                String side0Name,
                                String side1Name,
                                byte side0Kind,
                                byte side1Kind,
                                UUID side0Uuid,
                                UUID side1Uuid,
                                boolean canForceEnd,
                                boolean canEditMode,
                                boolean canEditDifficulty,
                                boolean canManageSeats,
                                boolean canStart,
                                List<MaidOption> nearbyMaids,
                                int maxHp,
                                int supplyItemCount) {
            this.maxHp = MoleRouletteEngine.clampMaxHp(maxHp);
            this.supplyItemCount = MoleRouletteEngine.clampSupplyItemCount(supplyItemCount);
            this.pos = pos;
            this.mode = mode != null ? mode : MoleGameMode.PVM;
            this.phase = phase != null ? phase : MolePhase.WAITING;
            this.roundNumber = roundNumber;
            this.hp0 = hp0;
            this.hp1 = hp1;
            this.diff0 = diff0 != null ? diff0 : MoleAiDifficulty.NORMAL;
            this.diff1 = diff1 != null ? diff1 : MoleAiDifficulty.NORMAL;
            this.side0Name = side0Name == null ? "" : side0Name;
            this.side1Name = side1Name == null ? "" : side1Name;
            this.side0Kind = side0Kind;
            this.side1Kind = side1Kind;
            this.side0Uuid = side0Uuid;
            this.side1Uuid = side1Uuid;
            this.canForceEnd = canForceEnd;
            this.canEditMode = canEditMode;
            this.canEditDifficulty = canEditDifficulty;
            this.canManageSeats = canManageSeats;
            this.canStart = canStart;
            this.nearbyMaids = nearbyMaids != null
                    ? new ArrayList<MaidOption>(nearbyMaids)
                    : new ArrayList<MaidOption>();
        }
    }

    private static final int WIN_W = 356;
    private static final int WIN_H = 278;
    private static final int ROSTER_PAGE_SIZE = 6;

    private static final int BG_DARK = 0xF010141D;
    private static final int PANEL_BG = 0xE6182130;
    private static final int GOLD = 0xFFF59E0B;
    private static final int BORDER = 0xCC475569;
    private static final int RED = 0xFFEF4444;
    private static final int BLUE = 0xFF38BDF8;

    private SettingsSnapshot snap;
    private SettingsSnapshot displayed;
    private int displayedRound;
    private MolePhase displayedPhase;
    private Text status, roster;
    private String name0, name1;
    private net.minecraft.util.Language language;
    private float scale;
    private int x0;
    private int y0;
    private int pickingSide = -1; // -1 = main view, 0 = red maid picker, 1 = blue maid picker
    private int maidPage = 0;

    public MoleRouletteSettingsScreen(SettingsSnapshot snapshot) {
        super(fixed("gui.ballsports.mole_roulette.settings.title"));
        this.snap = snapshot;
    }

    public boolean matchesPos(BlockPos pos) {
        return snap != null && snap.pos.equals(pos);
    }

    public void applySnapshot(SettingsSnapshot snapshot) {
        this.snap = snapshot;
        if (snapshot.phase.isRunning()) {
            this.pickingSide = -1;
        }
        int maxPage = Math.max(0, (snapshot.nearbyMaids.size() - 1) / ROSTER_PAGE_SIZE);
        if (maidPage > maxPage) {
            maidPage = maxPage;
        }
        if (client != null) {
            clearAndInit();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private ButtonWidget addBtn(int rx, int ry, int w, int h, Text label, boolean active, Runnable action) {
        ButtonWidget btn = ButtonWidget.builder(
                Text.literal(textRenderer.trimToWidth(label.getString(), Math.max(12, (int)(w * scale) - 6))),
                b -> action.run())
                .dimensions(Math.round((x0 + rx) * scale), Math.round((y0 + ry) * scale),
                        (int)(w * scale), (int)(h * scale))
                .build();
        btn.active = active;
        return addDrawableChild(btn);
    }

    @Override
    protected void init() {
        scale = io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.settingsScale(width, height, WIN_W, WIN_H);
        x0 = ((int)(width / scale) - WIN_W) / 2;
        y0 = ((int)(height / scale) - WIN_H) / 2;

        if (pickingSide >= 0) {
            initMaidPicker();
            return;
        }

        // Top right quick controls
        addBtn(WIN_W - 104, 6, 48, 16, fixed("gui.ballsports.mole_roulette.settings.refresh"), true,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_REFRESH, 0, 0, null));
        addBtn(WIN_W - 52, 6, 44, 16, fixed("gui.ballsports.mole_roulette.settings.close"), true,
                this::close);

        // Mode row (PvM / PvP / MvM) - editable while waiting
        int mw = 108;
        addBtn(12, 74, mw, 18,
                modeButtonLabel(MoleGameMode.PVM),
                snap.canEditMode,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_MODE, MoleGameMode.PVM.getId(), 0, null));
        addBtn(124, 74, mw, 18,
                modeButtonLabel(MoleGameMode.PVP),
                snap.canEditMode,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_MODE, MoleGameMode.PVP.getId(), 0, null));
        addBtn(236, 74, mw, 18,
                modeButtonLabel(MoleGameMode.MVM),
                snap.canEditMode,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_MODE, MoleGameMode.MVM.getId(), 0, null));

        // AI Difficulty row (unified for PvM/PvP, or independent Red/Blue for MvM)
        if (snap.mode == MoleGameMode.MVM) {
            int dw = 38;
            MoleAiDifficulty[] tiers = MoleAiDifficulty.values();
            for (int i = 0; i < tiers.length; i++) {
                final MoleAiDifficulty tier = tiers[i];
                addBtn(46 + i * (dw + 2), 108, dw, 16,
                        diffButtonLabel(tier, snap.diff0 == tier),
                        snap.canEditDifficulty,
                        () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_DIFFICULTY, 0, tier.getId(), null));
                addBtn(222 + i * (dw + 2), 108, dw, 16,
                        diffButtonLabel(tier, snap.diff1 == tier),
                        snap.canEditDifficulty,
                        () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_DIFFICULTY, 1, tier.getId(), null));
            }
        } else {
            int dw = 84;
            MoleAiDifficulty[] tiers = MoleAiDifficulty.values();
            for (int i = 0; i < tiers.length; i++) {
                final MoleAiDifficulty tier = tiers[i];
                addBtn(86 + i * (dw + 4), 107, dw, 17,
                        diffButtonLabel(tier, snap.diff1 == tier),
                        snap.canEditDifficulty,
                        () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_DIFFICULTY, -1, tier.getId(), null));
            }
        }

        // Rules row: custom max HP (2..12) & supply count (0..6, 0 = no items) — editable while idle
        boolean canEditRules = snap.canEditMode;
        addBtn(12, 138, 22, 16, Text.literal("-"), canEditRules && snap.maxHp > MoleRouletteEngine.MIN_MAX_HP,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_MAX_HP, snap.maxHp - 1, 0, null));
        addBtn(152, 138, 22, 16, Text.literal("+"), canEditRules && snap.maxHp < MoleRouletteEngine.MAX_MAX_HP,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_MAX_HP, snap.maxHp + 1, 0, null));
        addBtn(182, 138, 22, 16, Text.literal("-"), canEditRules && snap.supplyItemCount > MoleRouletteEngine.MIN_SUPPLY_COUNT,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_SUPPLY_COUNT, snap.supplyItemCount - 1, 0, null));
        addBtn(322, 138, 22, 16, Text.literal("+"), canEditRules && snap.supplyItemCount < MoleRouletteEngine.MAX_SUPPLY_COUNT,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SET_SUPPLY_COUNT, snap.supplyItemCount + 1, 0, null));

        // Participant / Dual-maid selection buttons
        boolean canPickRed = snap.canManageSeats && snap.mode == MoleGameMode.MVM;
        boolean canPickBlue = snap.canManageSeats && (snap.mode == MoleGameMode.MVM || snap.mode == MoleGameMode.PVM);
        addBtn(12, 174, 162, 18,
                fixed("gui.ballsports.mole_roulette.settings.pick_red"),
                canPickRed,
                () -> {
                    pickingSide = 0;
                    maidPage = 0;
                    clearAndInit();
                });
        addBtn(182, 174, 162, 18,
                fixed("gui.ballsports.mole_roulette.settings.pick_blue"),
                canPickBlue,
                () -> {
                    pickingSide = 1;
                    maidPage = 0;
                    clearAndInit();
                });

        // Quick roster & match control row
        addBtn(12, 198, 110, 18,
                fixed("gui.ballsports.mole_roulette.settings.auto_maids"),
                snap.canManageSeats,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_AUTO_SELECT_MAIDS, 0, 0, null));
        addBtn(126, 198, 104, 18,
                fixed("gui.ballsports.mole_roulette.settings.clear_seats"),
                snap.canManageSeats,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_CLEAR_SEATS, 0, 0, null));
        addBtn(234, 198, 110, 18,
                fixed("gui.ballsports.mole_roulette.settings.start"),
                snap.canStart,
                () -> {
                    MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_START_MATCH, 0, 0, null);
                    close();
                });

        // Bottom row: Force End (in-match) & Spectator Cinematic Camera (client-side toggle, default OFF)
        addBtn(12, 228, 162, 20,
                fixed("gui.ballsports.mole_roulette.settings.force_end"),
                snap.canForceEnd,
                () -> MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_FORCE_END, 0, 0, null));
        boolean specOn = MoleRouletteClient.isSpectatorCinematic();
        addBtn(182, 228, 162, 20,
                Text.translatable("gui.ballsports.mole_roulette.settings.spectator_cam",
                        Text.translatable(specOn ? "gui.ballsports.mole_roulette.settings.on" : "gui.ballsports.mole_roulette.settings.off")),
                true,
                () -> {
                    MoleRouletteClient.setSpectatorCinematic(!MoleRouletteClient.isSpectatorCinematic());
                    clearAndInit();
                });
    }

    private void initMaidPicker() {
        UUID otherUuid = pickingSide == 0 ? snap.side1Uuid : snap.side0Uuid;
        UUID currentUuid = pickingSide == 0 ? snap.side0Uuid : snap.side1Uuid;
        String sideKey = pickingSide == 0 ? "gui.ballsports.mole_roulette.settings.side_red"
                : "gui.ballsports.mole_roulette.settings.side_blue";
        addBtn(WIN_W - 60, 6, 52, 16, fixed("gui.ballsports.mole_roulette.settings.back"), true, () -> {
            pickingSide = -1;
            clearAndInit();
        });
        addBtn(12, 26, 108, 16,
                Text.translatable("gui.ballsports.mole_roulette.settings.clear_slot", Text.translatable(sideKey)),
                snap.canManageSeats,
                () -> {
                    MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SELECT_MAID, pickingSide, 0, null);
                    pickingSide = -1;
                    clearAndInit();
                });

        int start = maidPage * ROSTER_PAGE_SIZE;
        int end = Math.min(snap.nearbyMaids.size(), start + ROSTER_PAGE_SIZE);
        int rowY = 52;
        for (int i = start; i < end; i++) {
            final MaidOption opt = snap.nearbyMaids.get(i);
            boolean takenByOther = otherUuid != null && opt.id.equals(otherUuid);
            boolean selectedHere = currentUuid != null && opt.id.equals(currentUuid);
            String prefix = selectedHere ? "★ " : (opt.wineFox ? "🦊 " : "");
            String suffix = takenByOther
                    ? " [" + fixed("gui.ballsports.mole_roulette.settings.occupied_other").getString() + "]"
                    : "";
            Text label = Text.literal(prefix + opt.name + suffix);
            addBtn(16, rowY, WIN_W - 32, 20, label, snap.canManageSeats && !takenByOther, () -> {
                MoleRouletteClient.sendSettingsAction(snap.pos, MoleRouletteNet.SETTINGS_SELECT_MAID, pickingSide, 0, opt.id);
                pickingSide = -1;
                clearAndInit();
            });
            rowY += 24;
        }

        int totalPages = Math.max(1, (snap.nearbyMaids.size() + ROSTER_PAGE_SIZE - 1) / ROSTER_PAGE_SIZE);
        addBtn(16, WIN_H - 30, 80, 18, fixed("gui.ballsports.mole_roulette.settings.prev"),
                maidPage > 0, () -> {
                    maidPage--;
                    clearAndInit();
                });
        addBtn(WIN_W - 96, WIN_H - 30, 80, 18, fixed("gui.ballsports.mole_roulette.settings.next"),
                maidPage + 1 < totalPages, () -> {
                    maidPage++;
                    clearAndInit();
                });
    }

    private Text modeButtonLabel(MoleGameMode mode) {
        String base = Text.translatable(mode.getTranslationKey()).getString();
        return Text.literal(snap.mode == mode ? ("▶ " + base) : base);
    }

    private Text diffButtonLabel(MoleAiDifficulty tier, boolean selected) {
        String base = Text.translatable(tier.getTranslationKey()).getString();
        return Text.literal(selected ? ("[" + base + "]") : base);
    }

    private String formatKind(byte kind) {
        if (kind == MoleRouletteNet.PARTICIPANT_PLAYER) {
            return Text.translatable("gui.ballsports.mole_roulette.settings.kind.player").getString();
        }
        if (kind == MoleRouletteNet.PARTICIPANT_MAID) {
            return Text.translatable("gui.ballsports.mole_roulette.settings.kind.maid").getString();
        }
        return Text.translatable("gui.ballsports.mole_roulette.settings.kind.empty").getString();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && pickingSide >= 0) {
            pickingSide = -1;
            clearAndInit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        super.renderBackground(context, mouseX, mouseY, delta);
        panel(context);
        context.fill(x0, y0, x0 + WIN_W, y0 + WIN_H, BG_DARK);
        context.drawBorder(x0, y0, WIN_W, WIN_H, GOLD);
        context.fill(x0 + 2, y0 + 2, x0 + WIN_W - 2, y0 + 24, PANEL_BG);

        if (pickingSide < 0) {
            // Overview box (Phase / Round / Mode + Red vs Blue names/HP)
            context.fill(x0 + 10, y0 + 28, x0 + WIN_W - 10, y0 + 62, PANEL_BG);
            context.drawBorder(x0 + 10, y0 + 28, WIN_W - 20, 34, BORDER);
        }
        context.getMatrices().pop();
    }

    private void panel(DrawContext context) {
        context.getMatrices().push();
        context.getMatrices().scale(scale, scale, 1);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        panel(context);
        // Live mirror HP/phase updates if client sync ticks while panel stays open
        MoleViewSnapshot live = null;
        if (client != null && client.world != null) {
            net.minecraft.block.entity.BlockEntity be =
                    io.github.hiroaaaa.ballsports.core.util.LoadedBlocks.entity(client.world, snap.pos);
            if (be instanceof io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity) {
                live = ((io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity) be).getClientView();
            }
        }
        MolePhase phase = live != null ? live.phase : snap.phase;
        int round = live != null ? live.roundNumber : snap.roundNumber;
        MoleRouletteClientAnimator.ResolveAnim anim = MoleRouletteClientAnimator.getMachineAnim(snap.pos);
        double animTick = anim != null ? anim.tick() : (live != null ? live.resolveElapsedTicks : 0.0);
        int maxHp = live != null ? live.maxHp : snap.maxHp;
        int hp0 = live != null ? live.displayedHp(0, animTick) : snap.hp0;
        int hp1 = live != null ? live.displayedHp(1, animTick) : snap.hp1;

        if (pickingSide >= 0) {
            String sideKey = pickingSide == 0 ? "gui.ballsports.mole_roulette.settings.side_red"
                    : "gui.ballsports.mole_roulette.settings.side_blue";
            context.drawTextWithShadow(textRenderer,
                    Text.translatable("gui.ballsports.mole_roulette.settings.picker_title", Text.translatable(sideKey)),
                    x0 + 12, y0 + 9, GOLD);
            if (snap.nearbyMaids.isEmpty()) {
                context.drawCenteredTextWithShadow(textRenderer,
                        fixed("gui.ballsports.mole_roulette.settings.no_maids_nearby"),
                        x0 + WIN_W / 2, y0 + 116, 0xFF94A3B8);
            }
            int totalPages = Math.max(1, (snap.nearbyMaids.size() + ROSTER_PAGE_SIZE - 1) / ROSTER_PAGE_SIZE);
            context.drawCenteredTextWithShadow(textRenderer,
                    Text.literal((maidPage + 1) + " / " + totalPages),
                    x0 + WIN_W / 2, y0 + WIN_H - 25, 0xFFE2E8F0);
            context.getMatrices().pop();
            return;
        }

        context.drawTextWithShadow(textRenderer, title, x0 + 12, y0 + 9, GOLD);

        if (displayed != snap || displayedRound != round || displayedPhase != phase
                || language != net.minecraft.util.Language.getInstance()) {
            displayed = snap;
            displayedRound = round;
            displayedPhase = phase;
            language = net.minecraft.util.Language.getInstance();
            roster = Text.translatable("gui.ballsports.mole_roulette.settings.roster_label", snap.nearbyMaids.size());
            status = Text.translatable("gui.ballsports.mole_roulette.settings.overview",
                    fixed(snap.mode.getTranslationKey()),
                    fixed(phase.getTranslationKey()),
                    round);
            name0 = snap.side0Name.isEmpty() ? formatKind(snap.side0Kind) : snap.side0Name + " (" + formatKind(snap.side0Kind) + ")";
            name1 = snap.side1Name.isEmpty() ? formatKind(snap.side1Kind) : snap.side1Name + " (" + formatKind(snap.side1Kind) + ")";
        }
        context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(status.getString(), WIN_W - 28), x0 + WIN_W / 2, y0 + 32, 0xFFFDE68A);


        drawSideSummary(context, x0 + 16, y0 + 44, name0, hp0, maxHp, RED);
        drawSideSummary(context, x0 + WIN_W / 2 + 6, y0 + 44, name1, hp1, maxHp, BLUE);

        // Section labels
        context.drawTextWithShadow(textRenderer,
                fixed("gui.ballsports.mole_roulette.settings.mode_label"),
                x0 + 12, y0 + 64, 0xFFCBD5E1);
        if (snap.mode == MoleGameMode.MVM) {
            context.drawTextWithShadow(textRenderer,
                    fixed("gui.ballsports.mole_roulette.settings.side_red"),
                    x0 + 12, y0 + 112, RED);
            context.drawTextWithShadow(textRenderer,
                    fixed("gui.ballsports.mole_roulette.settings.side_blue"),
                    x0 + 188, y0 + 112, BLUE);
            context.drawTextWithShadow(textRenderer,
                    fixed("gui.ballsports.mole_roulette.settings.diff_label_mvm"),
                    x0 + 12, y0 + 96, 0xFFCBD5E1);
        } else {
            context.drawTextWithShadow(textRenderer,
                    fixed("gui.ballsports.mole_roulette.settings.diff_label"),
                    x0 + 12, y0 + 111, 0xFFCBD5E1);
        }
        context.drawTextWithShadow(textRenderer,
                fixed("gui.ballsports.mole_roulette.settings.rules_label"),
                x0 + 12, y0 + 127, 0xFFCBD5E1);
        Text hpRuleText = Text.translatable("gui.ballsports.mole_roulette.settings.max_hp", snap.maxHp);
        Text supRuleText = snap.supplyItemCount <= 0
                ? fixed("gui.ballsports.mole_roulette.settings.supply_none")
                : Text.translatable("gui.ballsports.mole_roulette.settings.supply_count", snap.supplyItemCount);
        context.fill(x0 + 36, y0 + 138, x0 + 150, y0 + 154, PANEL_BG);
        context.drawBorder(x0 + 36, y0 + 138, 114, 16, BORDER);
        context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(hpRuleText.getString(), 108),
                x0 + 93, y0 + 142, 0xFFFDE68A);
        context.fill(x0 + 206, y0 + 138, x0 + 320, y0 + 154, PANEL_BG);
        context.drawBorder(x0 + 206, y0 + 138, 114, 16, BORDER);
        context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(supRuleText.getString(), 108),
                x0 + 263, y0 + 142, snap.supplyItemCount <= 0 ? 0xFFFCA5A5 : 0xFF7DD3FC);

        context.drawTextWithShadow(textRenderer,
                roster,
                x0 + 12, y0 + 162, 0xFFCBD5E1);
        context.drawCenteredTextWithShadow(textRenderer,
                textRenderer.trimToWidth(fixed("gui.ballsports.mole_roulette.settings.hint").getString(), WIN_W - 16),
                x0 + WIN_W / 2, y0 + 256, 0xFF94A3B8);

        context.getMatrices().pop();
    }

    private void drawSideSummary(DrawContext context, int x, int y, String label, int hp, int maxHp, int color) {
        int safeMax = Math.max(1, maxHp);
        String trimmed = textRenderer.trimToWidth(label, 88);
        context.drawTextWithShadow(textRenderer, trimmed, x, y, color);
        int barX = x + 91;
        int totalW = 40;
        int gap = safeMax > 8 ? 1 : 2;
        int segW = Math.max(1, (totalW - gap * (safeMax - 1)) / safeMax);
        for (int i = 0; i < safeMax; i++) {
            int col = i < hp ? color : 0xFF1F2937;
            int px = barX + i * (segW + gap);
            context.fill(px, y + 1, px + segW, y + 8, col);
        }
        if (safeMax > 6) {
            context.drawTextWithShadow(textRenderer, hp + "/" + safeMax, barX + totalW + 2, y, 0xFFE2E8F0);
        }
    }
}
