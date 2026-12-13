package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;

public final class PitchingScreen extends Screen {
	private static final String PREFIX = "baseball.ballsports.";
	private static final String[] TYPES = {"fastball","curveball","slider","changeup","mixed"};
	private final BlockPos pos;
	private final int[] options;
	private final boolean running;

	private PitchingScreen(BlockPos pos, int[] options, boolean running) {
		super(Text.translatable("block.ballsports.pitching_machine"));
		this.pos = pos;
		this.options = options;
		this.running = running;
	}

	private static final Batting.MachineRequest REQUEST = new Batting.MachineRequest();

	static boolean request(MinecraftClient mc) {
		cancelRequest();
		if (!(mc.crosshairTarget instanceof BlockHitResult) || mc.crosshairTarget.getType() != HitResult.Type.BLOCK) return false;
		BlockPos target = ((BlockHitResult) mc.crosshairTarget).getBlockPos();
		if (!mc.world.getBlockState(target).isOf(Baseball.MACHINE)) return false;
		REQUEST.begin(target.asLong(), mc.world.getTime());
		return true;
	}

	public static void cancelRequest() { REQUEST.cancel(); }

	public static void register() {
		BallSportsServices.client().registerS2C(BaseballPitchingMachineBlockEntity.OPEN, buf -> {
			PitchingScreen screen = new PitchingScreen(buf.readBlockPos(), buf.readIntArray(4), buf.readBoolean());
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.execute(() -> {
				if (mc.player == null || mc.world == null) return;
				if (REQUEST.accept(screen.pos.asLong(), mc.world.getTime(), mc.currentScreen != null || BattingClient.active())
						&& mc.world.getBlockState(screen.pos).isOf(Baseball.MACHINE)
						&& mc.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(screen.pos)) <= 36) mc.setScreen(screen);
			});
		});
	}

	private Text label(int row) {
		int value = options[row];
		return Text.translatable(PREFIX + (row == 1 ? TYPES[value] : "option." + row + "." + value));
	}

	@Override
	protected void init() {
		int x = width/2, y = height/2;
		for (int i = 0; i < 4; i++) {
			final int row = i;
			addDrawableChild(ButtonWidget.builder(label(i), button -> {
				options[row] = (options[row]+1) % BaseballPitchingMachineBlockEntity.OPTIONS[row];
				button.setMessage(label(row));
			}).dimensions(x-38, y-53+i*24, 142, 20).build());
		}
		addDrawableChild(ButtonWidget.builder(Text.translatable(PREFIX + (running ? "restart" : "start")),
				button -> save(true)).dimensions(x-104, y+49, 101, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable(PREFIX + "stop"),
				button -> save(false)).dimensions(x+3, y+49, 101, 20).build());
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
	public void renderBackground(DrawContext ctx, int mx, int my, float delta) {
		super.renderBackground(ctx, mx, my, delta);
		int x = width/2, y = height/2;
		ctx.fill(x-114, y-84, x+114, y+79, 0xF4181B26);
		ctx.fill(x-114, y-84, x-110, y+79, 0xFFFF3545);
		ctx.drawTextWithShadow(textRenderer, title, x-103, y-73, 0xFFFFFFFF);
		ctx.drawTextWithShadow(textRenderer, Text.translatable(PREFIX + (running ? "armed" : "idle")),
				x+53, y-73, running ? 0xFF80F6B1 : 0xFFFFC452);
		for (int i = 0; i < 4; i++) ctx.drawTextWithShadow(textRenderer, Text.translatable(PREFIX+"row."+i),
				x-103, y-47+i*24, 0xFFE8E8EE);
	}

	@Override
	public boolean shouldPause() { return false; }
}
