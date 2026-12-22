package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.client.BallSportsSettingsScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

public final class PitchingScreen extends Screen {
	private static final String PREFIX = "baseball.ballsports.";
	private static final String[] TYPES = {"fastball","curveball","slider","changeup","mixed"};
	private final Screen parent;
	private final BlockPos pos;
	private final int[] options;
	private final boolean running;

	public PitchingScreen(Screen parent) {
		super(Text.translatable("gui.ballsports.settings.sport_entry.baseball"));
		this.parent = parent;
		this.pos = null;
		this.options = null;
		this.running = false;
	}

	private PitchingScreen(BlockPos pos, int[] options, boolean running) {
		super(Text.translatable("block.ballsports.pitching_machine"));
		this.parent = null;
		this.pos = pos;
		this.options = options;
		this.running = running;
	}

	private static final Batting.MachineRequest REQUEST = new Batting.MachineRequest();

	static boolean request(MinecraftClient mc) {
		cancelRequest();
		if (!(mc.crosshairTarget instanceof BlockHitResult) || mc.crosshairTarget.getType() != HitResult.Type.BLOCK) return false;
		BlockPos target = ((BlockHitResult) mc.crosshairTarget).getBlockPos();
		if (!LoadedBlocks.stateOrAir(mc.world, target).isOf(Baseball.MACHINE)) return false;
		REQUEST.begin(target.asLong(), mc.world.getTime());
		return true;
	}

	public static void cancelRequest() { REQUEST.cancel(); }

	public static void register() {
		BallSportsSettingsScreen.setBaseballSettingsOpener(PitchingScreen::new,
				() -> Baseball.BALL == null ? ItemStack.EMPTY : new ItemStack(Baseball.BALL));
		BallSportsServices.client().registerS2C(BaseballPitchingMachineBlockEntity.OPEN, buf -> {
			PitchingScreen screen = new PitchingScreen(buf.readBlockPos(), buf.readIntArray(4), buf.readBoolean());
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.execute(() -> {
				if (mc.player == null || mc.world == null) return;
				if (REQUEST.accept(screen.pos.asLong(), mc.world.getTime(), mc.currentScreen != null || BattingClient.active())
						&& LoadedBlocks.stateOrAir(mc.world, screen.pos).isOf(Baseball.MACHINE)
						&& mc.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(screen.pos)) <= 36) mc.setScreen(screen);
			});
		});
	}

	private Text label(int row) {
		int value = options[row];
		return Text.translatable(PREFIX + (row == 1 ? TYPES[value] : "option." + row + "." + value));
	}

	private Text toggleLabel(boolean world) {
		String key = PREFIX + (world ? "world_trajectory" : "hud_trajectory");
		return Text.translatable(key, Text.translatable(BallSportsClientSettings.baseballTrajectory(world)
				? "options.on" : "options.off"));
	}

	private void toggle(boolean world, int y) {
		addDrawableChild(ButtonWidget.builder(toggleLabel(world), button -> {
			BallSportsClientSettings.toggleBaseballTrajectory(world);
			button.setMessage(toggleLabel(world));
		}).dimensions(width/2-104,y,208,18).build());
	}

	@Override
	public void close() {
		if (parent != null) client.setScreen(parent);
		else super.close();
	}

	@Override
	protected void init() {
		int x = width/2, y = height/2;
		toggle(false,y+(parent == null ? 17 : -20));
		toggle(true,y+(parent == null ? 38 : 2));
		if (parent != null) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), button -> close())
					.dimensions(x-104,y+28,208,20).build());
			return;
		}
		for (int i = 0; i < 4; i++) {
			final int row = i;
			addDrawableChild(ButtonWidget.builder(label(i), button -> {
				options[row] = (options[row]+1) % BaseballPitchingMachineBlockEntity.OPTIONS[row];
				button.setMessage(label(row));
			}).dimensions(x-38, y-66+i*20, 142, 18).build());
		}
		addDrawableChild(ButtonWidget.builder(Text.translatable(PREFIX + (running ? "restart" : "start")),
				button -> save(true)).dimensions(x-104, y+62, 101, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable(PREFIX + "stop"),
				button -> save(false)).dimensions(x+3, y+62, 101, 20).build());
	}

	private void save(boolean run) {
		BallSportsServices.PLATFORM.sendToServer(BaseballPitchingMachineBlockEntity.CONFIG, buf -> {
			buf.writeBlockPos(pos);
			buf.writeIntArray(options);
			buf.writeBoolean(run);
		});
		close();
	}

	@Override
	public void render(DrawContext ctx, int mx, int my, float delta) {
		this.renderBackground(ctx);
		int x = width/2, y = height/2;
		int top = y-(parent == null ? 92 : 52), bottom = y+(parent == null ? 90 : 56);
		ctx.fill(x-114, top, x+114, bottom, 0xF4181B26);
		ctx.fill(x-114, top, x-110, bottom, 0xFFFF3545);
		ctx.drawTextWithShadow(textRenderer, title, x-103, top+10, 0xFFFFFFFF);
		if (parent == null) {
			ctx.drawTextWithShadow(textRenderer, Text.translatable(PREFIX + (running ? "armed" : "idle")),
					x+53, top+10, running ? 0xFF80F6B1 : 0xFFFFC452);
			for (int i = 0; i < 4; i++) ctx.drawTextWithShadow(textRenderer, Text.translatable(PREFIX+"row."+i),
					x-103, y-61+i*20, 0xFFE8E8EE);
		}
		super.render(ctx, mx, my, delta);
	}

	@Override
	public boolean shouldPause() { return parent != null; }
}
