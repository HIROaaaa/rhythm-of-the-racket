package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

/**
 * Lightweight two-option overlay allowing the incoming player after a Snooker
 * "Foul and a Miss" to play from the current table or restore the pre-shot snapshot.
 */
public class SnookerMissDecisionScreen extends Screen {
	private final BlockPos tablePos;
	private final int expectedShotSequence;
	private final int penaltyPoints;

	public SnookerMissDecisionScreen(BlockPos tablePos, int expectedShotSequence, int penaltyPoints) {
		super(Text.translatable("gui.ballsports.billiards.miss.title"));
		this.tablePos = tablePos;
		this.expectedShotSequence = expectedShotSequence;
		this.penaltyPoints = penaltyPoints;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		// Keep the 3D snooker table completely visible behind the decision bar.
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int y = Math.max(54, this.height - 104);
		addDrawableChild(ButtonWidget.builder(
				Text.translatable("gui.ballsports.billiards.miss.replay"),
				btn -> sendAndClose(true))
				.dimensions(cx - 144, y + 26, 138, 22)
				.build());
		addDrawableChild(ButtonWidget.builder(
				Text.translatable("gui.ballsports.billiards.miss.play"),
				btn -> sendAndClose(false))
				.dimensions(cx + 6, y + 26, 138, 22)
				.build());
	}

	private void sendAndClose(boolean replay) {
		BilliardsNetwork.sendSnookerMissDecision(this.tablePos, replay, this.expectedShotSequence);
		if (this.client != null) {
			this.client.setScreen(null);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.client == null || this.client.world == null || this.client.player == null) {
			return;
		}
		if (!(LoadedBlocks.entity(this.client.world, this.tablePos) instanceof BilliardsTableBlockEntity)) {
			this.client.setScreen(null);
			return;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) LoadedBlocks.entity(this.client.world, this.tablePos);
		if (!table.getMatchEngine().isSnookerMissDecisionPending()
				|| table.getShotSequence() != this.expectedShotSequence
				|| !table.canHumanPlay(this.client.player.getUuid())) {
			this.client.setScreen(null);
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int cx = this.width / 2;
		int y = Math.max(54, this.height - 104);
		int boxW = 308;
		context.fill(cx - boxW / 2, y, cx + boxW / 2, y + 58, 0xCC111924);
		context.drawBorder(cx - boxW / 2, y, boxW, 58, 0xFFE0B85A);
		context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.translatable("gui.ballsports.billiards.miss.title", this.penaltyPoints).formatted(Formatting.GOLD, Formatting.BOLD),
				cx, y + 8, 0xFFFFFFFF);
		super.render(context, mouseX, mouseY, delta);
	}
}
