package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

/**
 * Shift+Right-click settings screen for the Xiangqi table:
 * warm-lamp dark-emerald frame with interactive difficulty/speed dropdowns,
 * rules & turn timer toggles, anti-dupe escrow stake selector, independent sound/voice switches,
 * seat/host controls, and nearby Maid Roster assignment.
 */
public final class XiangqiSettingsScreen extends Screen {

    private static final int WIN_W = 324;
    private static final int WIN_H = 232;
    private static final int BG_DARK = 0xF0111E1A;
    private static final int PANEL_BG = 0xE61A2923;
    private static final int GOLD = 0xFFE3B868;
    private static final int GOLD_BORDER = 0xFF9E7B3D;
    private static final int CRIMSON = 0xFFD2483E;

    private enum Dropdown {
        NONE,
        DIFFICULTY,
        SPEED
    }

    private final XiangqiTableBlockEntity table;
    private int x0;
    private int y0;
    private int revision;
    private boolean maidPanel;
    private final io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState stopConfirm =
            new io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState();
    private Dropdown openDropdown = Dropdown.NONE;
    private ButtonWidget diffButton;
    private ButtonWidget speedButton;

    private final List<UUID> maidIds = new ArrayList<UUID>();
    private final List<String> maidLabels = new ArrayList<String>();
    private int selectedMaid;
    private int maidPage;

    public XiangqiSettingsScreen(XiangqiTableBlockEntity table) {
        super(Text.translatable("xiangqi.ballsports.settings.title"));
        this.table = table;
    }

    public static void registerRoster() {
        BallSportsServices.client().registerS2C(XiangqiTableBlockEntity.ROSTER, buf -> {
            BlockPos pos = buf.readBlockPos();
            int count = buf.readVarInt();
            List<UUID> ids = new ArrayList<UUID>();
            List<String> names = new ArrayList<String>();
            for (int i = 0; i < count; i++) {
                ids.add(buf.readUuid());
                String n = buf.readString();
                int tier = buf.readByte();
                names.add(MaidPingPongDifficulty.byId(tier).label().getString() + " · " + n);
            }
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (!(mc.currentScreen instanceof XiangqiSettingsScreen)) return;
                XiangqiSettingsScreen sc = (XiangqiSettingsScreen) mc.currentScreen;
                if (!sc.table.getPos().equals(pos)) return;
                sc.maidIds.clear();
                sc.maidLabels.clear();
                sc.maidIds.addAll(ids);
                sc.maidLabels.addAll(names);
                sc.selectedMaid = 0;
                sc.maidPage = 0;
                sc.clearAndInit();
            });
        });
    }

    private static Text txt(String key, Object... args) {
        return Text.translatable("xiangqi.ballsports." + key, args);
    }

    private void sendAction(int action, int a, int b) {
        BallSportsServices.PLATFORM.sendToServer(XiangqiTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getPos());
            buf.writeInt(revision);
            buf.writeByte(action);
            buf.writeInt(a);
            buf.writeInt(b);
            buf.writeInt(0);
            buf.writeInt(0);
        });
    }

    private void sendBindMaid(int seat, UUID id) {
        BallSportsServices.PLATFORM.sendToServer(XiangqiTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getPos());
            buf.writeInt(revision);
            buf.writeByte(XiangqiTableBlockEntity.ACT_BIND_MAID);
            buf.writeInt(seat);
            buf.writeInt(0);
            buf.writeInt(0);
            buf.writeInt(0);
            buf.writeUuid(id);
        });
    }

    private ButtonWidget addBtn(int rx, int ry, int w, Text label, boolean active, Runnable action) {
        ButtonWidget btn = ButtonWidget.builder(
                Text.literal(textRenderer.trimToWidth(label.getString(), w - 6)), b -> action.run())
                .dimensions(x0 + rx, y0 + ry, w, 18)
                .build();
        btn.active = active;
        return addDrawableChild(btn);
    }

    private boolean canEditRules() {
        return !table.playing() && !table.locked();
    }

    private boolean canEditAi() {
        UUID local = client != null && client.player != null ? client.player.getUuid() : null;
        return !table.playing() || (local != null && table.seatOf(local) >= 0)
                || table.allMaids() || (client != null && client.player != null && client.player.hasPermissionLevel(2));
    }

    @Override
    protected void init() {
        x0 = (width - WIN_W) / 2;
        y0 = (height - WIN_H) / 2;
        revision = table.revision();
        diffButton = null;
        speedButton = null;

        // Top dual audio switches (always clickable)
        addBtn(142, 6, 86, txt("settings.sounds", txt(table.rules.isSounds() ? "on" : "off")), true,
                () -> sendAction(XiangqiTableBlockEntity.ACT_TOGGLE_SOUNDS, 0, 0));
        addBtn(232, 6, 84, txt("settings.voices", txt(table.rules.isVoices() ? "on" : "off")), true,
                () -> sendAction(XiangqiTableBlockEntity.ACT_TOGGLE_VOICES, 0, 0));

        if (maidPanel) {
            buildMaidRosterPanel();
            return;
        }

        boolean edit = canEditRules();
        boolean aiEdit = canEditAi();
        XiangqiRules r = table.rules;

        // Left column: AI Dropdowns + Game Rules + Wagering
        String diffArrow = openDropdown == Dropdown.DIFFICULTY ? " ▴" : " ▾";
        diffButton = addBtn(8, 28, 150, Text.literal(txt("settings.difficulty", r.maidDifficulty().label()).getString() + diffArrow),
                aiEdit, () -> {
                    openDropdown = openDropdown == Dropdown.DIFFICULTY ? Dropdown.NONE : Dropdown.DIFFICULTY;
                    clearAndInit();
                });

        String speedArrow = openDropdown == Dropdown.SPEED ? " ▴" : " ▾";
        speedButton = addBtn(8, 49, 150, Text.literal(txt("settings.speed", txt("speed." + r.maidSpeed().name().toLowerCase())).getString() + speedArrow),
                aiEdit, () -> {
                    openDropdown = openDropdown == Dropdown.SPEED ? Dropdown.NONE : Dropdown.SPEED;
                    clearAndInit();
                });

        addBtn(8, 70, 73, txt("settings.undo", txt(r.isUndoEnabled() ? "on" : "off")), edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_TOGGLE_UNDO, 0, 0));
        addBtn(85, 70, 73, txt("settings.perpetual", txt(r.isPerpetualCheckLoss() ? "on" : "off")), edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_TOGGLE_PERPETUAL_CHECK, 0, 0));

        int tSec = r.getTurnTimeSeconds();
        Text timeText = tSec <= 0 ? txt("settings.time_unlimited") : txt("settings.time_sec", tSec);
        addBtn(8, 91, 73, timeText, edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_CYCLE_TURN_TIME, 0, 0));
        addBtn(85, 91, 73, txt("settings.natural", r.getNaturalLimitMoves()), edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_CYCLE_NATURAL_MOVES, 0, 0));

        // Wagering row
        addBtn(8, 114, 96, txt("settings.wagering", txt(r.isWagering() ? "on" : "off")), edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_TOGGLE_WAGERING, 0, 0));
        addBtn(108, 114, 50, Text.literal("×" + r.getStakeMultiplier()), edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_CYCLE_MULTIPLIER, 0, 0));

        // 9 Hotbar stake item selectors (drawn as icons below in render)
        for (int i = 0; i < 9; i++) {
            final int slot = i;
            boolean hasStack = client != null && client.player != null
                    && !client.player.getInventory().getStack(slot).isEmpty();
            addBtn(8 + slot * 17, 154, 16, Text.empty(), edit && hasStack,
                    () -> sendAction(XiangqiTableBlockEntity.ACT_SET_STAKE_BASE + slot, 0, 0));
        }

        // Bottom-left action: Stop/Refund or Ready/Join
        UUID local = client != null && client.player != null ? client.player.getUuid() : null;
        int mySeat = local != null ? table.seatOf(local) : -1;
        boolean spectatorMgr = table.canManageAsSpectator(local);
        boolean isAdmin = client != null && client.player != null
                && (client.player.isCreative() || client.player.hasPermissionLevel(2));
        boolean hostNow = table.isHost(local);
        boolean canStop = spectatorMgr || hostNow || (mySeat >= 0 && (table.pause.paused() || table.host() == null)) || isAdmin;
        if (table.playing() || table.locked() || table.virtualAiMask() != 0) {
            boolean armed = stopConfirm.isArmed(System.currentTimeMillis());
            addBtn(8, 180, 150, txt(armed ? "settings.confirm_stop" : "settings.stop"), canStop, () -> {
                if (stopConfirm.press(System.currentTimeMillis())) {
                    sendAction(XiangqiTableBlockEntity.ACT_STOP, 0, 0);
                } else {
                    if (client != null && client.player != null) {
                        client.player.sendMessage(txt("settings.confirm_stop_hint"), true);
                    }
                    clearAndInit();
                }
            });
        } else if (mySeat >= 0) {
            stopConfirm.reset();
            addBtn(8, 180, 150, txt(table.isReady(mySeat) ? "btn.unready" : "btn.ready"), true,
                    () -> sendAction(XiangqiTableBlockEntity.ACT_READY, 0, 0));
        } else if (table.seatedHumanCount() == 0) {
            stopConfirm.reset();
            addBtn(8, 180, 150, txt(table.allMaids() ? "btn.start_all_maids" : "btn.start_with_ai"), true, () -> {
                sendAction(XiangqiTableBlockEntity.ACT_START, 0, 0);
                close();
            });
        } else {
            stopConfirm.reset();
            addBtn(8, 180, 150, txt("btn.join"), table.occupant(0) == null || table.occupant(1) == null,
                    () -> sendAction(XiangqiTableBlockEntity.ACT_JOIN, 0, 0));
        }

        // Right column: Seat #0 Red / Seat #1 Black management + Maid Roster + Done
        boolean host = hostNow || spectatorMgr;
        for (int s = 0; s < 2; s++) {
            final int seatIdx = s;
            int ry = 50 + s * 42;
            boolean canKick = !table.playing() && host && table.occupant(seatIdx) != null
                    && (local == null || !local.equals(table.owner(seatIdx)));
            addBtn(266, ry + 16, 48, txt("btn.remove"), canKick,
                    () -> sendAction(XiangqiTableBlockEntity.ACT_REMOVE_SEAT, seatIdx, 0));
        }

        boolean canSwapNow = !table.playing() && (mySeat >= 0 || spectatorMgr);
        addBtn(166, 134, 73, txt("btn.swap_now"), canSwapNow,
                () -> sendAction(XiangqiTableBlockEntity.ACT_SWAP_SEATS, 0, 1));
        addBtn(243, 134, 73, txt("settings.swap_start", txt(r.isSwapSides() ? "on" : "off")), edit,
                () -> sendAction(XiangqiTableBlockEntity.ACT_TOGGLE_SWAP_SIDES, 0, 0));

        addBtn(166, 180, 96, txt("settings.maid_panel"), true, () -> {
            openDropdown = Dropdown.NONE;
            maidPanel = true;
            clearAndInit();
            sendAction(XiangqiTableBlockEntity.ACT_SCAN_MAIDS, 0, 0);
        });
        addBtn(266, 180, 50, Text.translatable("gui.done"), true, this::close);

        if (mySeat >= 0 || table.allMaids()) {
            addBtn(8, 204, 150, txt("btn.open_round"), true, () -> client.setScreen(new XiangqiRoundScreen(table)));
        }
    }

    private void buildMaidRosterPanel() {
        addBtn(8, 30, 112, txt("roster.scan"), true, () -> sendAction(XiangqiTableBlockEntity.ACT_SCAN_MAIDS, 0, 0));
        addBtn(124, 30, 22, Text.literal("‹"), maidPage > 0, () -> {
            maidPage--;
            clearAndInit();
        });
        addBtn(148, 30, 22, Text.literal("›"), (maidPage + 1) * 7 < maidIds.size(), () -> {
            maidPage++;
            clearAndInit();
        });
        addBtn(208, 30, 108, txt("roster.back"), true, () -> {
            maidPanel = false;
            clearAndInit();
        });

        for (int i = 0; i < 7; i++) {
            final int entry = maidPage * 7 + i;
            if (entry < maidIds.size()) {
                String lbl = (selectedMaid == entry ? "▶ " : "") + maidLabels.get(entry);
                addBtn(8, 54 + i * 21, 162, Text.literal(lbl), true, () -> {
                    selectedMaid = entry;
                    clearAndInit();
                });
            }
        }

        boolean canModify = !table.playing() && !table.locked();
        for (int s = 0; s < 2; s++) {
            final int seatIdx = s;
            int ry = 66 + s * 56;
            boolean isMaid = table.isMaidSeat(seatIdx);
            boolean empty = table.occupant(seatIdx) == null;
            String sideName = txt("side.short." + (seatIdx == 0 ? "red" : "black")).getString();
            String occText = isMaid ? table.maidName(seatIdx) : (empty ? txt("seat.vacant").getString() : txt("seat.human").getString());
            addBtn(180, ry, 136, Text.literal(sideName + " · " + occText), false, () -> {});
            addBtn(180, ry + 20, 136, txt(isMaid ? "roster.unbind" : "roster.bind"),
                    canModify && (isMaid || (empty && !maidIds.isEmpty() && selectedMaid < maidIds.size())),
                    () -> {
                        if (isMaid) {
                            sendAction(XiangqiTableBlockEntity.ACT_UNBIND_MAID, seatIdx, 0);
                        } else if (selectedMaid < maidIds.size()) {
                            sendBindMaid(seatIdx, maidIds.get(selectedMaid));
                        }
                    });
        }
    }

    @Override
    public void tick() {
        if (client == null || client.player == null) return;
        BlockPos p = table.getPos();
        if (table.isRemoved()
                || client.player.squaredDistanceTo(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D) > 64.0D) {
            close();
            return;
        }
        if (stopConfirm.expireIfNeeded(System.currentTimeMillis()) || revision != table.revision()) {
            clearAndInit();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) {
            if (openDropdown != Dropdown.NONE) {
                openDropdown = Dropdown.NONE;
                clearAndInit();
                return true;
            }
            if (maidPanel) {
                maidPanel = false;
                clearAndInit();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private int dropdownX() {
        return x0 + 8;
    }

    private int dropdownY() {
        return openDropdown == Dropdown.DIFFICULTY ? y0 + 47 : y0 + 68;
    }

    private int dropdownW() {
        return 150;
    }

    private int dropdownH() {
        return 5 * 18 + 6;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!maidPanel && openDropdown != Dropdown.NONE) {
            int dx = dropdownX();
            int dy = dropdownY();
            int dw = dropdownW();
            int dh = dropdownH();
            if (button == 0 && mouseX >= dx && mouseX <= dx + dw && mouseY >= dy && mouseY <= dy + dh) {
                int idx = (int) ((mouseY - dy - 3) / 18);
                if (idx >= 0 && idx < 5) {
                    if (openDropdown == Dropdown.DIFFICULTY) {
                        MaidPingPongDifficulty tier = MaidPingPongDifficulty.values()[idx];
                        sendAction(XiangqiTableBlockEntity.ACT_SET_DIFFICULTY, tier.id, 0);
                    } else {
                        sendAction(XiangqiTableBlockEntity.ACT_SET_SPEED, idx, 0);
                    }
                    openDropdown = Dropdown.NONE;
                    clearAndInit();
                    return true;
                }
            }
            openDropdown = Dropdown.NONE;
            clearAndInit();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fillGradient(0, 0, width, height, 0x900B110E, 0xA80B110E);
        context.fill(x0, y0, x0 + WIN_W, y0 + WIN_H, BG_DARK);
        context.drawBorder(x0, y0, WIN_W, WIN_H, GOLD);
        context.drawBorder(x0 + 2, y0 + 2, WIN_W - 4, WIN_H - 4, 0x559E7B3D);

        context.drawTextWithShadow(textRenderer,
                Text.translatable("xiangqi.ballsports.settings.title").formatted(Formatting.BOLD),
                x0 + 10, y0 + 11, GOLD);

        if (!maidPanel) {
            renderStakeAndSeatPanels(context, mouseX, mouseY);
        }

        super.render(context, mouseX, mouseY, delta);

        if (!maidPanel) {
            renderHotbarIcons(context);
            renderDropdownOverlay(context, mouseX, mouseY);
        }
    }

    private void renderStakeAndSeatPanels(DrawContext context, int mouseX, int mouseY) {
        // Current stake label & icon
        ItemStack st = table.stakeItem();
        String stakeLine = txt("settings.stake_item", st.getName().getString()).getString();
        context.drawText(textRenderer, textRenderer.trimToWidth(stakeLine, 134), x0 + 28, y0 + 139, 0xFFEADBC0, false);
        context.drawItem(st, x0 + 8, y0 + 135);

        // Seat cards on right side
        for (int s = 0; s < 2; s++) {
            int ry = y0 + 28 + s * 42;
            context.fill(x0 + 166, ry, x0 + 316, ry + 38, PANEL_BG);
            context.drawBorder(x0 + 166, ry, 150, 38, GOLD_BORDER);
            String sideTitle = txt("side.short." + (s == 0 ? "red" : "black")).getString();
            UUID occ = table.occupant(s);
            String occName = table.isVirtualAiSeat(s)
                    ? Text.translatable("ballsports.virtual_ai.name", s + 1).getString()
                    : occ == null ? txt("seat.vacant").getString() : table.seatDisplayName(s);
            boolean host = table.owner(s) != null && table.isHost(table.owner(s));
            String role = host ? " [" + txt("seat.host").getString() + "]"
                    : (table.isMaidSeat(s) ? " [" + txt("seat.maid").getString() + "]" : "");
            context.drawText(textRenderer, sideTitle, x0 + 172, ry + 5, s == 0 ? CRIMSON : 0xFF8CD0E3, false);
            context.drawText(textRenderer, textRenderer.trimToWidth(occName + role, 140),
                    x0 + 172, ry + 16, 0xFFF3E9D2, false);
        }
    }

    private void renderHotbarIcons(DrawContext context) {
        if (client == null || client.player == null) return;
        for (int i = 0; i < 9; i++) {
            ItemStack st = client.player.getInventory().getStack(i);
            if (!st.isEmpty()) {
                context.drawItem(st, x0 + 8 + i * 17, y0 + 155);
            }
        }
    }

    private void renderDropdownOverlay(DrawContext context, int mouseX, int mouseY) {
        if (openDropdown == Dropdown.NONE) return;
        int dx = dropdownX();
        int dy = dropdownY();
        int dw = dropdownW();
        int dh = dropdownH();

        context.getMatrices().push();
        context.getMatrices().translate(0.0F, 0.0F, 260.0F);
        context.fill(dx, dy, dx + dw, dy + dh, 0xF5121D19);
        context.drawBorder(dx, dy, dw, dh, GOLD);

        for (int i = 0; i < 5; i++) {
            int iy = dy + 3 + i * 18;
            boolean hovered = mouseX >= dx && mouseX <= dx + dw && mouseY >= iy && mouseY < iy + 18;
            boolean active = openDropdown == Dropdown.DIFFICULTY
                    ? table.rules.maidDifficulty().ordinal() == i
                    : table.rules.maidSpeed().ordinal() == i;
            if (active) context.fill(dx + 2, iy, dx + dw - 2, iy + 17, 0x66E3B868);
            else if (hovered) context.fill(dx + 2, iy, dx + dw - 2, iy + 17, 0x33FFFFFF);
            String label = openDropdown == Dropdown.DIFFICULTY
                    ? MaidPingPongDifficulty.values()[i].label().getString()
                    : txt("speed." + XiangqiRules.MaidSpeed.values()[i].name().toLowerCase()).getString();
            context.drawText(textRenderer, label, dx + 8, iy + 5, active ? GOLD : 0xFFF2E9D5, false);
        }
        context.getMatrices().pop();
    }
}
