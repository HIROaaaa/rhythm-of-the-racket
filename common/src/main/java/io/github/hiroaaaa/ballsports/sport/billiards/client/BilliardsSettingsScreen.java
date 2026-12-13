package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Billiards settings screen (opened via table right-click or Ctrl + ] -> Sports -> Billiards):
 * configures aim guide toggle, 8-Ball / 9-Ball mode switch, 1v1 / 2v2 format switch,
 * 5-tier maid difficulty, and per-seat tamed maid bindings (scanning 16 blocks).
 */
public class BilliardsSettingsScreen extends Screen {

	public static final class TableSnapshot {
		public final BlockPos tablePos;
		public final boolean snookerTable;
		public final BilliardsGameMode gameMode;
		public final BilliardsMatchFormat matchFormat;
		public final int maidDifficulty;
		public final int globalDifficulty;
		public final boolean canEditGlobal;
		public final boolean seriesLocked;
		public final boolean practice;
		public final int shotClockSeconds;
		public final UUID[] boundUuids;
		public final String[] boundNames;
		public final List<BilliardsMaidBridge.NearbyMaidInfo> nearbyMaids;

		public TableSnapshot(BlockPos tablePos,
							 boolean snookerTable,
							 BilliardsGameMode gameMode,
							 BilliardsMatchFormat matchFormat,
							 int maidDifficulty,
							 UUID[] boundUuids,
							 String[] boundNames,
							 List<BilliardsMaidBridge.NearbyMaidInfo> nearbyMaids, int globalDifficulty, boolean canEditGlobal,
							 boolean seriesLocked, boolean practice, int shotClockSeconds) {
			this.tablePos = tablePos;
			this.snookerTable = snookerTable;
			this.gameMode = gameMode != null ? gameMode : BilliardsGameMode.EIGHT_BALL;
			this.matchFormat = matchFormat != null ? matchFormat : BilliardsMatchFormat.SINGLES;
			this.maidDifficulty = maidDifficulty < 0 ? -1 : BilliardsMaidStateLogic.clampMaidDifficulty(maidDifficulty);
			this.globalDifficulty = globalDifficulty;
			this.canEditGlobal = canEditGlobal;
			this.seriesLocked = seriesLocked;
			this.practice = practice;
			this.shotClockSeconds = shotClockSeconds;
			this.boundUuids = new UUID[4];
			this.boundNames = new String[4];
			for (int i = 0; i < 4; i++) {
				this.boundUuids[i] = (boundUuids != null && i < boundUuids.length) ? boundUuids[i] : null;
				this.boundNames[i] = (boundNames != null && i < boundNames.length && boundNames[i] != null)
						? boundNames[i] : "";
			}
			this.nearbyMaids = nearbyMaids != null
					? new ArrayList<BilliardsMaidBridge.NearbyMaidInfo>(nearbyMaids)
					: Collections.<BilliardsMaidBridge.NearbyMaidInfo>emptyList();
		}
	}

	private final Screen parent;
	private BlockPos targetTablePos;
	private boolean snookerTable;
	private BilliardsGameMode gameMode = BilliardsGameMode.EIGHT_BALL;
	private BilliardsMatchFormat matchFormat = BilliardsMatchFormat.SINGLES;
	private int maidDifficulty;
	private int globalDifficulty = 1;
	private boolean canEditGlobal;
	private boolean seriesLocked;
	private boolean practice;
	private int shotClockSeconds;
	private final UUID[] boundUuids = new UUID[4];
	private final String[] boundNames = new String[4];
	private final List<BilliardsMaidBridge.NearbyMaidInfo> nearbyMaids =
			new ArrayList<BilliardsMaidBridge.NearbyMaidInfo>();
	private boolean snapshotReceived;
	private boolean snapshotRequested;

	private int panelW;
	private int panelH;
	private int panelLeft;
	private int panelTop;
	private int cardTop;
	private int cardBottom;

	private ButtonWidget aimGuideToggleBtn;
	private ButtonWidget gameModeBtn;
	private ButtonWidget practiceBtn;
	private ButtonWidget shotClockBtn;
	private ButtonWidget matchFormatBtn;
	private ButtonWidget maidDifficultyBtn;
	private ButtonWidget globalDifficultyBtn;
	private final ButtonWidget[] seatBindBtns = new ButtonWidget[4];
	private final ButtonWidget[] seatClearBtns = new ButtonWidget[4];

	public BilliardsSettingsScreen(Screen parent) {
		super(Text.translatable("gui.ballsports.settings.sport_title.billiards"));
		this.parent = parent;
		this.maidDifficulty = BallSportsClientSettings.getBilliardsMaidDifficulty();
		for (int i = 0; i < 4; i++) {
			this.boundNames[i] = "";
		}
	}

	public BilliardsSettingsScreen(Screen parent, TableSnapshot snapshot) {
		this(parent);
		if (snapshot != null) {
			copyFromSnapshot(snapshot);
		}
	}

	public boolean matchesTable(BlockPos pos) {
		return pos != null && pos.equals(this.targetTablePos);
	}

	public void applySnapshot(TableSnapshot snapshot) {
		if (snapshot == null) {
			return;
		}
		copyFromSnapshot(snapshot);
		if (this.client != null) {
			this.clearAndInit();
		}
	}

	private void copyFromSnapshot(TableSnapshot snapshot) {
		this.snapshotReceived = true;
		this.targetTablePos = snapshot.tablePos;
		this.snookerTable = snapshot.snookerTable;
		this.gameMode = snapshot.gameMode;
		this.matchFormat = snapshot.matchFormat;
		this.maidDifficulty = snapshot.maidDifficulty;
		this.globalDifficulty = snapshot.globalDifficulty;
		this.canEditGlobal = snapshot.canEditGlobal;
		this.seriesLocked = snapshot.seriesLocked;
		this.practice = snapshot.practice;
		this.shotClockSeconds = snapshot.shotClockSeconds;
		for (int i = 0; i < 4; i++) {
			this.boundUuids[i] = snapshot.boundUuids[i];
			this.boundNames[i] = snapshot.boundNames[i];
		}
		this.nearbyMaids.clear();
		this.nearbyMaids.addAll(snapshot.nearbyMaids);
	}

	@Override
	protected void init() {
		if (this.targetTablePos == null && this.client != null && this.client.world != null && this.client.player != null) {
			BilliardsTableBlockEntity nearby = BilliardsTableCoords.findNearestTable(
					this.client.world, this.client.player.getPos(), 9.0);
			if (nearby != null) {
				this.targetTablePos = nearby.getPos();
				this.snookerTable = nearby.isSnookerTable();
				this.gameMode = nearby.getGameMode();
				this.practice = nearby.isPractice();
				this.seriesLocked = nearby.isSeriesLocked();
				this.shotClockSeconds = nearby.getShotClockSeconds();
				this.matchFormat = nearby.getMatchFormat();
				this.maidDifficulty = nearby.getMaidDifficulty();
				for (int i = 0; i < 4; i++) {
					this.boundUuids[i] = nearby.getBoundMaidUuid(i);
					this.boundNames[i] = nearby.getBoundMaidName(i);
				}
			}
		}
		if (!this.snapshotReceived && !this.snapshotRequested && this.targetTablePos != null
				&& this.client != null && this.client.getNetworkHandler() != null) {
			this.snapshotRequested = true;
			BilliardsNetwork.sendRequestSettings(this.targetTablePos);
		}

		this.panelW = Math.min(376, Math.max(296, this.width - 16));
		this.panelH = Math.min(286, Math.max(230, this.height - 10));
		this.panelLeft = (this.width - this.panelW) / 2;
		this.panelTop = Math.max(5, (this.height - this.panelH) / 2);
		this.cardTop = this.panelTop + 30;
		this.cardBottom = this.panelTop + this.panelH - 28;

		int btnX = this.panelLeft + this.panelW - 118;
		int btnW = 98;
		this.aimGuideToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleBilliardsAimGuideEnabled();
			refreshLabels();
		}).dimensions(btnX, this.cardTop + 6, btnW, 18).build());

		this.gameModeBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			if (this.targetTablePos != null) {
				BilliardsGameMode next = this.practice ? BilliardsGameMode.byId((this.gameMode.id + 1) % BilliardsGameMode.values().length)
						: this.gameMode.nextStandardMode();
				this.gameMode = next;
				MinecraftClient mc = this.client;
				if (mc != null && mc.getNetworkHandler() != null) {
					BilliardsNetwork.sendTableMode(this.targetTablePos, next.id);
				}
				refreshLabels();
			}
		}).dimensions(btnX, this.cardTop + 26, btnW, 18).build());

		this.matchFormatBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			if (this.targetTablePos != null) {
				BilliardsMatchFormat next = this.matchFormat.toggle();
				this.matchFormat = next;
				MinecraftClient mc = this.client;
				if (mc != null && mc.getNetworkHandler() != null) {
					BilliardsNetwork.sendTableFormat(this.targetTablePos, next.id);
				}
				this.clearAndInit();
			}
		}).dimensions(btnX, this.cardTop + 46, btnW, 18).build());

		this.maidDifficultyBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			this.maidDifficulty = BilliardsMaidStateLogic.nextTableDifficulty(this.maidDifficulty);

			MinecraftClient mc = this.client;
			if (this.targetTablePos != null && mc != null && mc.getNetworkHandler() != null) {
				BilliardsNetwork.sendTableSettings(this.targetTablePos, this.maidDifficulty);
			}
			refreshLabels();
		}).dimensions(btnX, this.cardTop + 66, (btnW - 4) / 2, 18).build());
		this.globalDifficultyBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			if (this.canEditGlobal && this.targetTablePos != null) {
				this.globalDifficulty = BilliardsMaidStateLogic.nextMaidDifficulty(this.globalDifficulty);
				BilliardsNetwork.sendGlobalDifficulty(this.targetTablePos, this.globalDifficulty);
				refreshLabels();
			}
		}).dimensions(btnX + (btnW + 4) / 2, this.cardTop + 66, (btnW - 4) / 2, 18).build());

		this.practiceBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BilliardsNetwork.sendTablePlaySetting(this.targetTablePos, BilliardsNetwork.OP_PRACTICE, this.practice ? 0 : 1);
		}).dimensions(btnX, this.cardTop + 86, btnW, 18).build());
		this.shotClockBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			int next = this.shotClockSeconds >= 60 ? 0 : this.shotClockSeconds + 15;
			BilliardsNetwork.sendTablePlaySetting(this.targetTablePos, BilliardsNetwork.OP_SHOT_CLOCK, next);
		}).dimensions(btnX, this.cardTop + 106, btnW, 18).build());

		int seatCount = this.matchFormat.seatCount();
		int colW = (this.panelW - 44) / 2;
		int bindTop = this.cardTop + 138;
		for (int i = 0; i < 4; i++) {
			this.seatBindBtns[i] = null;
			this.seatClearBtns[i] = null;
		}
		for (int i = 0; i < seatCount; i++) {
			final int seatIdx = i;
			int col = i % 2;
			int row = i / 2;
			int bx = this.panelLeft + 18 + col * (colW + 8);
			int by = bindTop + row * 22;
			int clearW = 18;
			this.seatBindBtns[i] = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> cycleSeatBinding(seatIdx))
					.dimensions(bx, by, colW - clearW - 2, 18).build());
			this.seatClearBtns[i] = this.addDrawableChild(ButtonWidget.builder(Text.literal("×"), b -> clearSeatBinding(seatIdx))
					.dimensions(bx + colW - clearW, by, clearW, 18).build());
		}

		this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close())
				.dimensions(this.panelLeft + this.panelW / 2 - 55, this.panelTop + this.panelH - 22, 110, 18)
				.build());

		refreshLabels();
	}

	private void cycleSeatBinding(int seatIdx) {
		if (this.targetTablePos == null || this.nearbyMaids.isEmpty()) {
			return;
		}
		UUID current = this.boundUuids[seatIdx];
		int nextIdx = -1;
		if (current == null) {
			nextIdx = 0;
			for (int i = 0; i < this.nearbyMaids.size(); i++) {
				if (!isMaidBoundToOtherSeat(this.nearbyMaids.get(i).uuid, seatIdx)) {
					nextIdx = i;
					break;
				}
			}
		} else {
			int curIdx = -1;
			for (int i = 0; i < this.nearbyMaids.size(); i++) {
				if (current.equals(this.nearbyMaids.get(i).uuid)) {
					curIdx = i;
					break;
				}
			}
			int cand = curIdx + 1;
			while (cand < this.nearbyMaids.size() && isMaidBoundToOtherSeat(this.nearbyMaids.get(cand).uuid, seatIdx)) {
				cand++;
			}
			nextIdx = (cand < this.nearbyMaids.size()) ? cand : -1;
		}

		if (nextIdx >= 0 && nextIdx < this.nearbyMaids.size()) {
			BilliardsMaidBridge.NearbyMaidInfo info = this.nearbyMaids.get(nextIdx);
			this.boundUuids[seatIdx] = info.uuid;
			this.boundNames[seatIdx] = info.name;
			sendSeatBindPacket(seatIdx, info.uuid, info.name);
		} else {
			clearSeatBinding(seatIdx);
		}
		refreshLabels();
	}

	private void clearSeatBinding(int seatIdx) {
		if (this.targetTablePos == null) {
			return;
		}
		this.boundUuids[seatIdx] = null;
		this.boundNames[seatIdx] = "";
		sendSeatBindPacket(seatIdx, null, "");
		refreshLabels();
	}

	private void sendSeatBindPacket(int seatIdx, UUID uuid, String name) {
		MinecraftClient mc = this.client;
		if (this.targetTablePos != null && mc != null && mc.getNetworkHandler() != null) {
			BilliardsNetwork.sendBindMaid(this.targetTablePos, seatIdx, uuid, name);
		}
	}

	private boolean isMaidBoundToOtherSeat(UUID uuid, int excludeSeat) {
		if (uuid == null) {
			return false;
		}
		for (int i = 0; i < this.matchFormat.seatCount(); i++) {
			if (i != excludeSeat && uuid.equals(this.boundUuids[i])) {
				return true;
			}
		}
		return false;
	}

	private void refreshLabels() {
		boolean enabled = BallSportsClientSettings.isBilliardsAimGuideEnabled();
		this.aimGuideToggleBtn.setMessage(
				Text.translatable(enabled ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
						.formatted(enabled ? Formatting.GREEN : Formatting.RED));

		Formatting modeCol = this.gameMode == BilliardsGameMode.SNOOKER
				? Formatting.DARK_GREEN
				: (this.gameMode == BilliardsGameMode.NINE_BALL ? Formatting.GOLD : Formatting.AQUA);
		this.gameModeBtn.setMessage(Text.translatable(this.gameMode.langKey()).formatted(modeCol, Formatting.BOLD));
		this.gameModeBtn.active = !this.seriesLocked && (this.practice || !this.snookerTable) && this.targetTablePos != null;

		Formatting fmtCol = this.matchFormat == BilliardsMatchFormat.DOUBLES ? Formatting.LIGHT_PURPLE : Formatting.GREEN;
		this.matchFormatBtn.setMessage(Text.translatable(this.matchFormat.langKey()).formatted(fmtCol, Formatting.BOLD));
		this.matchFormatBtn.active = !this.practice && !this.seriesLocked && this.targetTablePos != null;
		this.practiceBtn.active = !this.seriesLocked && this.targetTablePos != null;
		this.practiceBtn.setMessage(Text.translatable(this.practice ? "hud.ballsports.short.on" : "hud.ballsports.short.off"));
		this.shotClockBtn.active = !this.practice && this.targetTablePos != null;
		this.shotClockBtn.setMessage(this.shotClockSeconds == 0
				? Text.translatable("gui.ballsports.billiards.clock.auto")
				: Text.translatable("gui.ballsports.billiards.clock.seconds", this.shotClockSeconds));

		Formatting diffColor;
		switch (this.maidDifficulty) {
			case 0:
				diffColor = Formatting.GREEN;
				break;
			case 2:
				diffColor = Formatting.GOLD;
				break;
			case 3:
				diffColor = Formatting.RED;
				break;
			case 4:
				diffColor = Formatting.LIGHT_PURPLE;
				break;
			case 1:
			default:
				diffColor = Formatting.AQUA;
				break;
		}
		this.maidDifficultyBtn.setMessage(
				Text.translatable(this.maidDifficulty < 0 ? "gui.ballsports.billiards.difficulty.inherit"
						: BilliardsMaidStateLogic.maidDifficultyLangKey(this.maidDifficulty))
						.formatted(diffColor, Formatting.BOLD));
		this.globalDifficultyBtn.setMessage(Text.translatable("gui.ballsports.billiards.difficulty.global",
				Text.translatable(BilliardsMaidStateLogic.maidDifficultyLangKey(this.globalDifficulty))));
		this.maidDifficultyBtn.active = !this.practice && this.targetTablePos != null;
		this.globalDifficultyBtn.active = !this.practice && this.canEditGlobal;

		for (int i = 0; i < this.matchFormat.seatCount(); i++) {
			ButtonWidget bindBtn = this.seatBindBtns[i];
			ButtonWidget clearBtn = this.seatClearBtns[i];
			if (bindBtn == null || clearBtn == null) {
				continue;
			}
			String prefix = seatPrefixLabel(i);
			boolean hasBound = this.boundUuids[i] != null;
			if (hasBound) {
				String name = (this.boundNames[i] != null && !this.boundNames[i].isEmpty())
						? this.boundNames[i]
						: "Maid";
				if (name.length() > 10) {
					name = name.substring(0, 9) + "..";
				}
				bindBtn.setMessage(Text.literal(prefix + ": ").formatted(Formatting.GOLD)
						.append(Text.literal(name).formatted(Formatting.WHITE)));
			} else {
				bindBtn.setMessage(Text.literal(prefix + ": ").formatted(Formatting.GRAY)
						.append(Text.translatable("gui.ballsports.billiards.seat_open").formatted(Formatting.DARK_GRAY)));
			}
			bindBtn.visible = !this.practice;
			clearBtn.visible = !this.practice;
			bindBtn.active = !this.practice && !this.seriesLocked && this.targetTablePos != null && !this.nearbyMaids.isEmpty();
			clearBtn.active = !this.practice && !this.seriesLocked && this.targetTablePos != null && hasBound;
		}
	}

	private String seatPrefixLabel(int seatIdx) {
		if (this.matchFormat == BilliardsMatchFormat.DOUBLES) {
			if (seatIdx == 0) {
				return "A1";
			}
			if (seatIdx == 1) {
				return "B1";
			}
			if (seatIdx == 2) {
				return "A2";
			}
			return "B2";
		}
		return seatIdx == 0 ? "1P" : "2P";
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parent);
		}
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		super.renderBackground(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.fill(left, top, left + this.panelW, top + this.panelH, 0xEE161922);
		context.drawBorder(left, top, this.panelW, this.panelH, 0xFF4F5A6E);

		context.fill(left + 12, this.cardTop, left + this.panelW - 12, this.cardBottom, 0xCC11151E);
		context.drawBorder(left + 12, this.cardTop, this.panelW - 24, this.cardBottom - this.cardTop, 0xFF394254);

		int[] accents = new int[]{0xFF22C55E, 0xFF38BDF8, 0xFFA855F7, 0xFFF59E0B, 0xFF2DD4BF, 0xFFF97316};
		for (int r = 0; r < accents.length; r++) {
			int ry = this.cardTop + 6 + r * 20;
			boolean hover = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
					&& mouseY >= ry - 2 && mouseY <= ry + 20;
			context.fill(left + 16, ry - 2, left + this.panelW - 16, ry + 20, hover ? 0x552B3548 : 0x331D2432);
			context.fill(left + 16, ry - 2, left + 19, ry + 20, accents[r]);
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, left + this.panelW / 2, top + 9, 0xFFFFFF);

		String[] labels = new String[]{
				"gui.ballsports.settings.label.billiards_aim_guide",
				"gui.ballsports.settings.label.billiards_game_mode",
				"gui.ballsports.settings.label.billiards_match_format",
				"gui.ballsports.settings.label.billiards_maid_difficulty",
				"gui.ballsports.billiards.practice",
				"gui.ballsports.billiards.clock"
		};
		for (int r = 0; r < labels.length; r++) {
			int ry = this.cardTop + 6 + r * 20;
			boolean inactive = this.practice && (r == 2 || r == 3 || r == 5);
			context.drawTextWithShadow(this.textRenderer, Text.translatable(labels[r]), left + 24, ry + 5,
					inactive ? 0xFF858B98 : 0xFFE6ECF5);
		}

		context.drawTextWithShadow(this.textRenderer,
				(this.practice ? Text.translatable("gui.ballsports.billiards.practice.disabled_options")
						: Text.translatable("gui.ballsports.settings.billiards.maid_binding_title", this.nearbyMaids.size()))
						.formatted(Formatting.AQUA),
				left + 20, this.cardTop + 126, 0xFFFFFF);

		int noteY = Math.max(this.cardTop + 184, this.cardBottom - 22);
		List<OrderedText> lines = this.textRenderer.wrapLines(
				Text.translatable(this.nearbyMaids.isEmpty()
						? "gui.ballsports.settings.billiards.maid_binding_empty"
						: "gui.ballsports.settings.billiards.controls_short").formatted(Formatting.GRAY),
				this.panelW - 40);
		for (int i = 0; !this.practice && i < lines.size(); i++) {
			int ly = noteY + i * 10;
			if (ly + 9 <= this.cardBottom - 2) {
				context.drawTextWithShadow(this.textRenderer, lines.get(i), left + 20, ly, 0xFFFFFF);
			}
		}

		String[] tips = new String[]{
				"gui.ballsports.settings.tip.billiards_aim_guide",
				"gui.ballsports.settings.tip.billiards_game_mode",
				"gui.ballsports.settings.tip.billiards_match_format",
				"gui.ballsports.settings.tip.billiards_maid_difficulty",
				"gui.ballsports.billiards.practice.tip",
				"gui.ballsports.billiards.clock.tip"
		};
		for (int r = 0; r < tips.length; r++) {
			int ry = this.cardTop + 6 + r * 20;
			if (mouseX >= left + 16 && mouseX <= left + this.panelW - 16
					&& mouseY >= ry - 2 && mouseY <= ry + 20) {
				List<OrderedText> tip = this.textRenderer.wrapLines(Text.translatable(tips[r]), 210);
				context.drawOrderedTooltip(this.textRenderer, tip, mouseX, mouseY);
				break;
			}
		}
	}
}
