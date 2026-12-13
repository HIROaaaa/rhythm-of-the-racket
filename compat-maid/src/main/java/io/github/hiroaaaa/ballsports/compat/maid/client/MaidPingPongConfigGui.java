package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongConfigContainer;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDrillMode;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 女仆乒乓球模式的任务配置界面：点击难度按钮即时同步给女仆。
 */
public class MaidPingPongConfigGui extends AbstractMaidContainerGui<MaidPingPongConfigContainer> {

	private static final Identifier BG = new Identifier(TouhouLittleMaid.MOD_ID, "textures/gui/default_task_config.png");

	private MaidPingPongDifficulty currentDifficulty;
	private MaidPingPongDrillMode currentDrillMode;
	private ButtonWidget drillBtn;
	private ButtonWidget inheritBtn;
	private boolean inherited;
	private boolean business;
	private final List<ButtonWidget> diffButtons = new ArrayList<ButtonWidget>();

	public MaidPingPongConfigGui(MaidPingPongConfigContainer container, PlayerInventory inv, Text title) {
		super(container, inv, title);
		MaidPingPongData data = this.getMaid().getOrCreateData(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		this.currentDifficulty = data.difficulty();
		this.business = data.business();
		this.inherited = !data.isDifficultyConfigured();
		this.currentDrillMode = data.drillMode();
	}

	@Override
	protected void initAdditionWidgets() {
		this.diffButtons.clear();
		int startLeft = this.x + 92;
		int row1Y = this.y + 49;
		int row2Y = this.y + 70;
		MaidPingPongDifficulty[] all = MaidPingPongDifficulty.values();
		for (int i = 0; i < all.length; i++) {
			final MaidPingPongDifficulty diff = all[i];
			int bx = startLeft + (i % 3) * 52;
			int by = i < 3 ? row1Y : row2Y;
			Text label = diff == MaidPingPongDifficulty.GODLIKE
					? diff.label().copy().formatted(Formatting.DARK_RED, Formatting.BOLD)
					: diff.label();
			ButtonWidget btn = ButtonWidget.builder(label, b -> this.selectDifficulty(diff))
					.dimensions(bx, by, 49, 18)
					.build();
			btn.active = this.inherited || diff != this.currentDifficulty;
			this.diffButtons.add(btn);
			this.addDrawableChild(btn);
		}
		this.inheritBtn = this.addDrawableChild(ButtonWidget.builder(
				Text.translatable("gui.ballsports.maid.difficulty.inherit"), b -> this.selectDifficulty(null))
				.dimensions(startLeft + 104, row2Y, 49, 18).build());
		this.inheritBtn.active = !this.inherited;
		this.addDrawableChild(ButtonWidget.builder(businessLabel(), button -> {
			this.business = !this.business;
			button.setMessage(businessLabel());
			this.syncConfig();
		}).dimensions(startLeft, this.y + 118, 154, 18).build());
		this.drillBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			this.currentDrillMode = this.currentDrillMode.next();
			this.syncConfig();
			this.refreshDrillLabel();
		}).dimensions(startLeft, this.y + 140, 104, 18).build());
		this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.ballsports.maid.speed.button"), b -> {
			if (this.client != null) {
				io.github.hiroaaaa.ballsports.core.client.SportSettingsEntry entry =
						io.github.hiroaaaa.ballsports.core.client.SportSettingsRegistry.bySport(io.github.hiroaaaa.ballsports.core.match.SportType.PINGPONG);
				if (entry != null) {
					this.client.setScreen(new io.github.hiroaaaa.ballsports.core.client.SportSettingsScreen(
							this, entry, io.github.hiroaaaa.ballsports.core.client.SportSettingsScreen.TAB_RULES));
				}
			}
		}).dimensions(startLeft + 108, this.y + 140, 46, 18).build());
		this.refreshDrillLabel();
	}

	private Text businessLabel() {
		return Text.translatable("gui.ballsports.maid.business." + (this.business ? "on" : "off"));
	}

	private void selectDifficulty(MaidPingPongDifficulty difficulty) {
		this.inherited = difficulty == null;
		this.inheritBtn.active = !this.inherited;
		this.currentDifficulty = this.inherited ? MaidPingPongDifficulty.NORMAL : difficulty;
		this.syncConfig();
		MaidPingPongDifficulty[] all = MaidPingPongDifficulty.values();
		for (int i = 0; i < all.length && i < this.diffButtons.size(); i++) {
			this.diffButtons.get(i).active = this.inherited || all[i] != this.currentDifficulty;
		}
	}

	private void syncConfig() {
		if (this.maid != null) {
			this.maid.setData(MaidPingPongExtension.PINGPONG_DATA,
					(this.inherited ? MaidPingPongData.inherited(this.currentDrillMode)
							: new MaidPingPongData(this.currentDifficulty, this.currentDrillMode)).withBusiness(this.business));
			MaidPingPongCompat.sendConfig(this.maid.getId(), this.inherited ? null : this.currentDifficulty, this.currentDrillMode, this.business);
		}
	}

	private void refreshDrillLabel() {
		if (this.drillBtn != null) {
			this.drillBtn.setMessage(Text.translatable("gui.ballsports.maid.drill.button",
					this.currentDrillMode.label().copy().formatted(Formatting.DARK_AQUA)));
		}
	}

	@Override
	protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
		super.drawBackground(context, delta, mouseX, mouseY);
		context.drawTexture(BG, this.x + 80, this.y + 28, 0, 0, this.backgroundWidth, 137);
	}

	@Override
	protected void renderAddition(DrawContext context, int mouseX, int mouseY, float delta) {
		Text titleText = Text.translatable("gui.ballsports.maid.difficulty.title");
		context.drawText(this.textRenderer, titleText, this.x + 92, this.y + 36, 0x3F3F3F, false);

		Formatting activeColor = this.currentDifficulty == MaidPingPongDifficulty.GODLIKE
				? Formatting.DARK_RED
				: Formatting.DARK_PURPLE;
		Text activeLine = Text.translatable("gui.ballsports.maid.difficulty.current",
				this.currentDifficulty.label().copy().formatted(activeColor, Formatting.BOLD));
		context.drawText(this.textRenderer, activeLine, this.x + 92, this.y + 93, 0x222222, false);
		String source = this.handler.hasTableOverride() ? "table" : this.inherited ? "global" : "personal";
		Text billiards = Text.translatable("gui.ballsports.maid.difficulty.billiards." + source,
				this.handler.effectiveBilliardsDifficulty().label().copy().formatted(Formatting.DARK_AQUA));
		context.drawText(this.textRenderer, billiards, this.x + 92, this.y + 105, 0x222222, false);
		if (mouseX >= this.x + 92 && mouseX < this.x + 246 && mouseY >= this.y + 93 && mouseY < this.y + 104) {
			context.drawOrderedTooltip(this.textRenderer, this.textRenderer.wrapLines(this.currentDifficulty.description(), 152),
					mouseX, mouseY);
		}
	}
}
