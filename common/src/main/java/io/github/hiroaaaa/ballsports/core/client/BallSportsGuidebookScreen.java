package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * 匠魂风格的双页教程手册界面：《球类运动图鉴》（操作与快捷键、乒乓球/羽毛球规则、配方、场馆与女仆 AI）。
 */
public class BallSportsGuidebookScreen extends Screen {

	private static final int BOOK_W = 308;
	private static final int BOOK_H = 204;
	private GuideLayout book;
	private int spreads;
	private final java.util.Map<String,ItemStack[]> images = new java.util.HashMap<>();
	private static final float SCALE = .8F;

	private static final int COL_INK = 0xFF2B2118;
	private static final int COL_SUB_INK = 0xFF5A4837;
	private static final int COL_TAG_INK = 0xFF6B4E26;
	private static final int COL_HEADING_BLUE = 0xFF1A4E8A;
	private static final int COL_HEADING_RED = 0xFF9E2A2B;
	private static final int COL_RULE = 0xFFC5B18B;

	private int spread;
	private int x0;
	private int y0;

	private ButtonWidget prevBtn;
	private ButtonWidget nextBtn;
	private ButtonWidget indexBtn;

	private final List<TocRegion> tocRegions = new ArrayList<>();
	private ItemStack hoveredRecipeStack = ItemStack.EMPTY;

	private static final class TocRegion {
		final int targetSpread;
		final int x;
		final int y;
		final int w;
		final int h;

		TocRegion(int targetSpread, int x, int y, int w, int h) {
			this.targetSpread = targetSpread;
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
		}

		boolean contains(double mx, double my) {
			return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
		}
	}

	public BallSportsGuidebookScreen() {
		super(Text.translatable("item.ballsports.pingpong_guidebook"));
	}

	@Override
	protected void init() {
		book = new GuideLayout(key -> Text.translatable(key).getString(), textRenderer::getWidth, textRenderer.fontHeight);
		spreads = (book.pages.size()+1)/2;
		spread = Math.min(spread,spreads-1);
		this.x0 = (this.width - BOOK_W) / 2;
		this.y0 = (this.height - BOOK_H) / 2;

		this.prevBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> setSpread(this.spread - 1))
				.dimensions(this.x0 + 18, this.y0 + BOOK_H - 25, 22, 16)
				.build());
		this.nextBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> setSpread(this.spread + 1))
				.dimensions(this.x0 + BOOK_W - 40, this.y0 + BOOK_H - 25, 22, 16)
				.build());
		this.indexBtn = this.addDrawableChild(ButtonWidget.builder(
						Text.translatable("guide.ballsports.btn.index"), b -> setSpread(book.indexSpread))
				.dimensions(this.x0 + (BOOK_W / 2) - 24, this.y0 + BOOK_H - 25, 48, 16)
				.build());

		updateNavButtons();
	}

	private void setSpread(int next) {
		int clamped = Math.max(0, Math.min(spreads - 1, next));
		if (clamped != this.spread) {
			this.spread = clamped;
			if (this.client != null && this.client.player != null) {
				this.client.player.playSound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.7F, 1.0F);
			}
			updateNavButtons();
		}
	}

	private void updateNavButtons() {
		this.prevBtn.active = this.spread > 0;
		this.nextBtn.active = this.spread < spreads - 1;
		this.indexBtn.visible = this.spread != book.indexSpread;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (verticalAmount < 0) {
			setSpread(this.spread + 1);
			return true;
		} else if (verticalAmount > 0) {
			setSpread(this.spread - 1);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == 262 || keyCode == 68) {
			setSpread(this.spread + 1);
			return true;
		}
		if (keyCode == 263 || keyCode == 65) {
			setSpread(this.spread - 1);
			return true;
		}
		if (keyCode == 268 || keyCode == 259) {
			setSpread(book.indexSpread);
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			for (TocRegion r : tocRegions) {
				if (r.contains(mouseX, mouseY)) {
					setSpread(r.targetSpread);
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		super.renderBackground(context, mouseX, mouseY, delta);
		drawBookFrame(context);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		this.hoveredRecipeStack = ItemStack.EMPTY;
		this.tocRegions.clear();
		for (int side = 0; side < 2; side++) {
			int page = spread * 2 + side;
			if (page >= book.pages.size()) break;
			int x = x0 + 20 + 144 * side, y = y0 + 18;
			context.getMatrices().push();
			context.getMatrices().translate(x,y,0);
			context.getMatrices().scale(SCALE,SCALE,1);
			for (GuideLayout.Row row : book.pages.get(page)) {
				drawRow(context,row,(int)Math.floor((mouseX-x)/SCALE),(int)Math.floor((mouseY-y)/SCALE),x,y);
			}
			context.getMatrices().pop();
			context.drawCenteredTextWithShadow(textRenderer,String.valueOf(page+1),x+62,y0+183,COL_SUB_INK);
		}
		if (!this.hoveredRecipeStack.isEmpty()) {
			context.drawItemTooltip(this.textRenderer, this.hoveredRecipeStack, mouseX, mouseY);
		}
	}

	private void drawBookFrame(DrawContext context) {
		int x = this.x0;
		int y = this.y0;

		// 顶部红色书签丝带
		context.fill(x + 252, y - 8, x + 266, y + 6, 0xFFB8292E);
		context.fill(x + 254, y - 6, x + 264, y + 4, 0xFFD93B40);

		// 皮革封皮与阴影轮廓
		context.fill(x - 3, y + 3, x + BOOK_W + 3, y + BOOK_H + 5, 0x66000000);
		context.fill(x, y, x + BOOK_W, y + BOOK_H, 0xFF1B2B4B);
		context.fill(x + 2, y + 2, x + BOOK_W - 2, y + BOOK_H - 2, 0xFF284170);

		// 四角金箔护角
		context.fill(x, y, x + 10, y + 10, 0xFFE3B23C);
		context.fill(x + BOOK_W - 10, y, x + BOOK_W, y + 10, 0xFFE3B23C);
		context.fill(x, y + BOOK_H - 10, x + 10, y + BOOK_H, 0xFFE3B23C);
		context.fill(x + BOOK_W - 10, y + BOOK_H - 10, x + BOOK_W, y + BOOK_H, 0xFFE3B23C);

		// 纸张边缘层叠
		context.fill(x + 9, y + 7, x + BOOK_W - 9, y + BOOK_H - 7, 0xFFCDB992);
		context.fill(x + 11, y + 9, x + BOOK_W - 11, y + BOOK_H - 9, 0xFFE2D3B1);

		// 左右羊皮纸页
		int spineX = x + BOOK_W / 2;
		context.fill(x + 13, y + 11, spineX, y + BOOK_H - 11, 0xFFF5ECD6);
		context.fill(spineX, y + 11, x + BOOK_W - 13, y + BOOK_H - 11, 0xFFF5ECD6);

		// 淡淡的横格装饰
		for (int ly = y + 44; ly < y + BOOK_H - 28; ly += 14) {
			context.fill(x + 20, ly, spineX - 10, ly + 1, 0x1ECBB994);
			context.fill(spineX + 10, ly, x + BOOK_W - 20, ly + 1, 0x1ECBB994);
		}

		// 中央书脊阴影
		context.fill(spineX - 8, y + 11, spineX + 8, y + BOOK_H - 11, 0x229C845B);
		context.fill(spineX - 4, y + 11, spineX + 4, y + BOOK_H - 11, 0x44856E48);
		context.fill(spineX - 1, y + 11, spineX + 1, y + BOOK_H - 11, 0x88624F32);
		context.drawBorder(x + 13, y + 11, BOOK_W - 26, BOOK_H - 22, 0xFFD0BE98);
	}

	private void drawRow(DrawContext ctx, GuideLayout.Row row, int mx, int my, int x, int y) {
		int top = row.y;
		int color = COL_INK;
		switch (row.kind) {
			case TITLE:
				if (row.underline) {
					ctx.fill(0, top + row.height - 2, GuideLayout.WIDTH, top + row.height - 1, COL_RULE);
				}
				color = COL_HEADING_RED;
				break;
			case TAG:
				ctx.fill(0, top - 1, GuideLayout.WIDTH, top + row.height - 2, 0x24B79B6B);
				color = COL_TAG_INK;
				break;
			case HEADER:
				ctx.fill(0, top + 1, 2, top + row.height - 4, COL_HEADING_BLUE);
				color = COL_HEADING_BLUE;
				break;
			case LINK: {
				int targetPage = book.starts[row.link];
				tocRegions.add(new TocRegion(targetPage / 2, x, y + (int) Math.floor(top * SCALE),
						(int) Math.ceil(GuideLayout.WIDTH * SCALE), (int) Math.ceil(row.height * SCALE)));
				boolean hover = mx >= 0 && mx < GuideLayout.WIDTH && my >= top && my < top + row.height;
				ctx.fill(0, top - 1, GuideLayout.WIDTH, top + row.height - 1, hover ? 0x55D39A3F : 0x148A7350);
				color = hover ? COL_HEADING_RED : COL_INK;
				String pg = String.valueOf(targetPage + 1);
				ctx.drawText(textRenderer, pg, GuideLayout.WIDTH - textRenderer.getWidth(pg) - 2, top,
						hover ? COL_HEADING_RED : COL_SUB_INK, false);
				break;
			}
			case GRID:
			case ITEMS:
				ItemStack[] stacks = images.computeIfAbsent(row.key, this::illustrations);
				boolean grid = row.kind == GuideLayout.Kind.GRID;
				for (int i = 0; i < stacks.length; i++) {
					int sx = grid ? (i == 9 ? 110 : 22 + i % 3 * 17) : 8 + i * 22;
					int sy = top + 1 + (grid ? (i == 9 ? 17 : i / 3 * 17) : 0);
					ctx.fill(sx, sy, sx + 16, sy + 16, i == 9 ? 0x88E3C685 : 0x44B7A07A);
					drawTrackableItem(ctx, stacks[i], sx, sy, mx, my);
				}
				if (grid) ctx.drawText(textRenderer, "→", 84, top + 21, COL_HEADING_RED, false);
				return;
			default:
				break;
		}
		ctx.drawText(textRenderer, row.text, row.x, top, color, false);
	}

	private static ItemStack guideItem(String path, int count) {
		return new ItemStack(Registries.ITEM.get(BallSportsMod.id(path)), count);
	}

	private ItemStack[] illustrations(String key) {
		switch (key) {
			case "recipe.ball": return new ItemStack[]{
				new ItemStack(Items.SLIME_BALL), new ItemStack(Items.WHITE_DYE), ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.PINGPONG_BALL, 2)};
			case "recipe.paddle": return new ItemStack[]{
				new ItemStack(Items.RED_WOOL), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.BLACK_WOOL),
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				new ItemStack(ModItems.PINGPONG_PADDLE)};
			case "recipe.table": return new ItemStack[]{
				new ItemStack(Items.BLUE_WOOL), new ItemStack(Items.BLUE_WOOL), new ItemStack(Items.BLUE_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.STICK),
				new ItemStack(ModBlocks.PINGPONG_TABLE.asItem())};
			case "recipe.scoreboard": return new ItemStack[]{
				new ItemStack(Items.RED_DYE), new ItemStack(Items.PAPER), new ItemStack(Items.BLUE_DYE),
				new ItemStack(Items.IRON_INGOT), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.IRON_INGOT),
				new ItemStack(Items.STICK), new ItemStack(Items.STICK), new ItemStack(Items.STICK),
				new ItemStack(ModBlocks.SCOREBOARD_ITEM)};
			case "recipe.hall_builder": return new ItemStack[]{
				new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.SEA_LANTERN), new ItemStack(Items.QUARTZ_BLOCK),
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(ModBlocks.SCOREBOARD_ITEM),
				new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.DIAMOND_BLOCK), new ItemStack(Items.QUARTZ_BLOCK),
				new ItemStack(ModItems.PINGPONG_HALL_BUILDER)};
			case "recipe.court_floor": return new ItemStack[]{
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE),
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.GLOWSTONE_DUST), new ItemStack(Items.BLUE_CONCRETE),
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE),
				new ItemStack(ModBlocks.BLUE_COURT_FLOOR, 8)};
			case "floors": return new ItemStack[]{
				new ItemStack(ModBlocks.BLUE_COURT_FLOOR),
				new ItemStack(ModBlocks.CYAN_COURT_FLOOR),
				new ItemStack(ModBlocks.WHITE_COURT_FLOOR),
				new ItemStack(ModBlocks.RED_COURT_FLOOR),
				new ItemStack(ModBlocks.GREEN_COURT_FLOOR),
				new ItemStack(ModBlocks.ORANGE_COURT_FLOOR)};
			case "recipe.shuttlecock": return new ItemStack[]{
				ItemStack.EMPTY, new ItemStack(Items.FEATHER), ItemStack.EMPTY,
				new ItemStack(Items.FEATHER), new ItemStack(Items.SLIME_BALL), new ItemStack(Items.FEATHER),
				ItemStack.EMPTY, new ItemStack(Items.WHITE_WOOL), ItemStack.EMPTY,
				new ItemStack(ModItems.SHUTTLECOCK, 2)};
			case "recipe.badminton_racket": return new ItemStack[]{
				ItemStack.EMPTY, new ItemStack(Items.STRING), new ItemStack(Items.IRON_INGOT),
				ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT), new ItemStack(Items.STRING),
				new ItemStack(Items.LIGHT_BLUE_WOOL), ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.BADMINTON_RACKET)};
			case "recipe.badminton_court": return new ItemStack[]{
				new ItemStack(ModBlocks.GREEN_COURT_FLOOR), new ItemStack(ModBlocks.WHITE_COURT_FLOOR), new ItemStack(ModBlocks.GREEN_COURT_FLOOR),
				new ItemStack(Items.STRING), new ItemStack(Items.STRING), new ItemStack(Items.STRING),
				new ItemStack(ModBlocks.GREEN_COURT_FLOOR), new ItemStack(ModBlocks.WHITE_COURT_FLOOR), new ItemStack(ModBlocks.GREEN_COURT_FLOOR),
				new ItemStack(ModBlocks.BADMINTON_COURT_ITEM)};
			case "recipe.badminton_hall": return new ItemStack[]{
				new ItemStack(Items.GLOWSTONE), new ItemStack(Items.DIAMOND_BLOCK), new ItemStack(Items.GLOWSTONE),
				new ItemStack(ModBlocks.SCOREBOARD_ITEM), new ItemStack(ModBlocks.BADMINTON_COURT_ITEM), new ItemStack(ModBlocks.SCOREBOARD_ITEM),
				new ItemStack(Items.GLOWSTONE), new ItemStack(Items.GLOWSTONE), new ItemStack(Items.GLOWSTONE),
				new ItemStack(ModItems.BADMINTON_HALL_BUILDER)};
			case "recipe.mahjong_table": return new ItemStack[]{
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.EMERALD), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM)};
			case "recipe.mahjong_parlor": return new ItemStack[]{
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.LANTERN), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.PAPER), new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM), new ItemStack(Items.PAPER),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.RED_WOOL), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(ModItems.MAHJONG_PARLOR_BUILDER)};
			case "recipe.xiangqi_table": return new ItemStack[]{
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM)};

			case "recipe.xiangqi_parlor": return new ItemStack[]{
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.LANTERN), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.PAPER), new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM), new ItemStack(Items.PAPER),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.RED_WOOL), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(ModItems.XIANGQI_PARLOR)};
			case "recipe.custom_paddle": return new ItemStack[]{
				new ItemStack(PingPongEquipmentRegistry.RUBBER_INVERTED),
				new ItemStack(PingPongEquipmentRegistry.BLADE_VISCARIA),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_LONG_PIPS),
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				CustomPingPongPaddleItem.presetJooSaehyukLongPips()};
			case "recipe.racket_workbench": return new ItemStack[]{
				new ItemStack(Items.RED_DYE), new ItemStack(Items.SLIME_BALL), new ItemStack(Items.BLACK_DYE),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.IRON_INGOT), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.RACKET_WORKBENCH_ITEM)};
			case "rubbers": return new ItemStack[]{
				new ItemStack(PingPongEquipmentRegistry.RUBBER_INVERTED),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_SHORT_PIPS),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_MEDIUM_PIPS),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_LONG_PIPS),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_ANTI_SPIN)};
			case "recipe.billiards_table": return new ItemStack[]{
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.DARK_OAK_LOG), ItemStack.EMPTY, new ItemStack(Items.DARK_OAK_LOG),
				new ItemStack(ModBlocks.BILLIARDS_TABLE_ITEM)};
			case "recipe.billiards_cue": return new ItemStack[]{
				ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.LIGHT_BLUE_DYE),
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				new ItemStack(Items.DARK_OAK_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.BILLIARDS_CUE)};
			case "recipe.giant_pingpong_table": return new ItemStack[]{
				new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()),
				new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(Items.DIAMOND), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()),
				new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()),
				new ItemStack(ModBlocks.GIANT_PINGPONG_TABLE_ITEM)};
			case "recipe.giant_pingpong_hall": return new ItemStack[]{
				new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.SEA_LANTERN), new ItemStack(Items.QUARTZ_BLOCK),
				new ItemStack(ModBlocks.GIANT_PINGPONG_TABLE_ITEM), new ItemStack(ModItems.PINGPONG_HALL_BUILDER), new ItemStack(ModBlocks.SCOREBOARD_ITEM),
				new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.DIAMOND_BLOCK), new ItemStack(Items.QUARTZ_BLOCK),
				new ItemStack(ModItems.GIANT_PINGPONG_HALL_BUILDER)};
			case "recipe.snooker_table": return new ItemStack[]{
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Items.DARK_OAK_LOG), ItemStack.EMPTY, new ItemStack(Items.DARK_OAK_LOG),
				new ItemStack(ModBlocks.SNOOKER_TABLE_ITEM)};
			case "recipe.billiards_rest_cue": return new ItemStack[]{
				ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT), ItemStack.EMPTY,
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.STICK), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(Items.DARK_OAK_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.BILLIARDS_REST_CUE)};
			case "recipe.billiards_hall": return new ItemStack[]{
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.LANTERN), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.STONE_BRICKS), new ItemStack(ModBlocks.BILLIARDS_TABLE_ITEM), new ItemStack(Items.STONE_BRICKS),
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(ModItems.BILLIARDS_HALL_BUILDER)};
			case "recipe.baseball": return new ItemStack[]{
				new ItemStack(Items.LEATHER), new ItemStack(Items.STRING), new ItemStack(Items.WHITE_DYE),
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(Baseball.BALL, 2)};
			case "recipe.baseball_bat": return new ItemStack[]{
				ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.OAK_LOG),
				ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY,
				new ItemStack(Items.STICK), ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(Baseball.BAT)};
			case "recipe.baseball_glove": return new ItemStack[]{
				new ItemStack(Items.LEATHER), ItemStack.EMPTY, new ItemStack(Items.LEATHER),
				new ItemStack(Items.LEATHER), new ItemStack(Items.STRING), new ItemStack(Items.LEATHER),
				ItemStack.EMPTY, new ItemStack(Items.LEATHER), ItemStack.EMPTY,
				new ItemStack(Baseball.GLOVE)};
			case "recipe.pitching_machine": return new ItemStack[]{
				new ItemStack(Items.IRON_INGOT), new ItemStack(Items.REDSTONE), new ItemStack(Items.IRON_INGOT),
				new ItemStack(Items.IRON_INGOT), new ItemStack(Items.DISPENSER), new ItemStack(Items.IRON_INGOT),
				new ItemStack(Items.IRON_INGOT), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT),
				new ItemStack(Baseball.MACHINE_ITEM)};
			case "recipe.home_run_board": return new ItemStack[]{
				new ItemStack(Items.RED_WOOL), new ItemStack(Items.GLOWSTONE_DUST), new ItemStack(Items.RED_WOOL),
				new ItemStack(Items.GLOWSTONE_DUST), new ItemStack(Items.TARGET), new ItemStack(Items.GLOWSTONE_DUST),
				new ItemStack(Items.IRON_INGOT), new ItemStack(Items.RED_WOOL), new ItemStack(Items.IRON_INGOT),
				new ItemStack(Baseball.BOARD_ITEM)};
			case "recipe.baseball_cage": return new ItemStack[]{
				new ItemStack(Items.IRON_BARS), new ItemStack(Items.GLOWSTONE), new ItemStack(Items.IRON_BARS),
				new ItemStack(Baseball.MACHINE_ITEM), new ItemStack(Baseball.BALL), new ItemStack(Baseball.BOARD_ITEM),
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.DIAMOND), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Baseball.CAGE)};
			case "recipe.volleyball": return new ItemStack[]{
				ItemStack.EMPTY, new ItemStack(Items.WHITE_WOOL), ItemStack.EMPTY,
				new ItemStack(Items.BLUE_DYE), new ItemStack(Items.LEATHER), new ItemStack(Items.YELLOW_DYE),
				ItemStack.EMPTY, new ItemStack(Items.WHITE_WOOL), ItemStack.EMPTY,
				new ItemStack(ModItems.VOLLEYBALL)};
			case "recipe.volleyball_court": return new ItemStack[]{
				new ItemStack(ModBlocks.BLUE_COURT_FLOOR), new ItemStack(ModBlocks.WHITE_COURT_FLOOR), new ItemStack(ModBlocks.BLUE_COURT_FLOOR),
				new ItemStack(Items.STRING), new ItemStack(Items.STRING), new ItemStack(Items.STRING),
				new ItemStack(ModBlocks.ORANGE_COURT_FLOOR), new ItemStack(ModBlocks.WHITE_COURT_FLOOR), new ItemStack(ModBlocks.ORANGE_COURT_FLOOR),
				new ItemStack(ModItems.VOLLEY_COURT)};
			case "recipe.beach_volleyball_court": return new ItemStack[]{
				new ItemStack(Items.SAND), new ItemStack(Items.BLUE_WOOL), new ItemStack(Items.SAND),
				new ItemStack(Items.STRING), new ItemStack(Items.STRING), new ItemStack(Items.STRING),
				new ItemStack(Items.SANDSTONE), new ItemStack(Items.SANDSTONE), new ItemStack(Items.SANDSTONE),
				new ItemStack(ModItems.BEACH_COURT)};
			case "recipe.volleyball_hall": return new ItemStack[]{
				new ItemStack(Items.SMOOTH_QUARTZ), new ItemStack(Items.LANTERN), new ItemStack(Items.SMOOTH_QUARTZ),
				new ItemStack(ModBlocks.SCOREBOARD_ITEM), new ItemStack(ModItems.VOLLEY_COURT), new ItemStack(ModItems.VOLLEYBALL),
				new ItemStack(Items.SMOOTH_QUARTZ), new ItemStack(Items.DIAMOND_BLOCK), new ItemStack(Items.SMOOTH_QUARTZ),
				new ItemStack(ModItems.VOLLEY_HALL)};
			case "recipe.card_table": return new ItemStack[]{
				new ItemStack(Items.CYAN_WOOL), new ItemStack(Items.CYAN_WOOL), new ItemStack(Items.CYAN_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.PAPER), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.CARD_TABLE_ITEM)};
			case "recipe.card_parlor": return new ItemStack[]{
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.LANTERN), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.PAPER), new ItemStack(ModBlocks.CARD_TABLE_ITEM), new ItemStack(Items.PAPER),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.RED_WOOL), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(ModItems.CARD_PARLOR)};
			case "recipe.toy_hammer_red": return new ItemStack[]{
				new ItemStack(Items.RED_WOOL), new ItemStack(Items.YELLOW_WOOL), new ItemStack(Items.RED_WOOL),
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				new ItemStack(WhacAMole.HAMMER_RED)};
			case "recipe.toy_hammer_gold": return new ItemStack[]{
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(WhacAMole.HAMMER_RED), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(WhacAMole.HAMMER_GOLD)};
			case "recipe.whac_a_mole_machine": return new ItemStack[]{
				new ItemStack(Items.REDSTONE), new ItemStack(Items.GLOWSTONE_DUST), new ItemStack(Items.REDSTONE),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.RED_WOOL), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(WhacAMole.MACHINE_ITEM)};
			case "recipe.whac_stall_builder": return new ItemStack[]{
				new ItemStack(Items.RED_WOOL), new ItemStack(Items.WHITE_WOOL), new ItemStack(Items.RED_WOOL),
				new ItemStack(WhacAMole.MACHINE_ITEM), new ItemStack(Items.LANTERN), new ItemStack(WhacAMole.MACHINE_ITEM),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(WhacAMole.STALL_BUILDER)};
			case "recipe.mole_roulette_machine": return new ItemStack[]{
				new ItemStack(Items.REDSTONE), new ItemStack(Items.BELL), new ItemStack(Items.REDSTONE),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GREEN_CARPET), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.ORANGE_WOOL), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.MACHINE_ITEM)};
			case "recipe.soccer_ball": return new ItemStack[]{
				ItemStack.EMPTY, new ItemStack(Items.WHITE_WOOL), ItemStack.EMPTY,
				new ItemStack(Items.BLACK_DYE), new ItemStack(Items.LEATHER), new ItemStack(Items.BLACK_DYE),
				ItemStack.EMPTY, new ItemStack(Items.WHITE_WOOL), ItemStack.EMPTY,
				new ItemStack(Soccer.BALL_ITEM)};
			case "recipe.soccer_pitch_builder": return new ItemStack[]{
				new ItemStack(Items.LIME_CONCRETE), new ItemStack(Items.GREEN_CONCRETE), new ItemStack(Items.LIME_CONCRETE),
				new ItemStack(Items.WHITE_CONCRETE), new ItemStack(Items.STRING), new ItemStack(Items.WHITE_CONCRETE),
				new ItemStack(Items.IRON_BARS), ItemStack.EMPTY, new ItemStack(Items.IRON_BARS),
				new ItemStack(Soccer.PITCH_BUILDER)};
			case "recipe.hockey_ice": return new ItemStack[]{
				new ItemStack(Items.PACKED_ICE), new ItemStack(Items.PACKED_ICE), ItemStack.EMPTY,
				new ItemStack(Items.SNOW_BLOCK), new ItemStack(Items.SNOW_BLOCK), ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				guideItem("hockey_ice", 4)};
			case "recipe.hockey_board": return new ItemStack[]{
				new ItemStack(Items.WHITE_CONCRETE), new ItemStack(Items.WHITE_CONCRETE), new ItemStack(Items.WHITE_CONCRETE),
				new ItemStack(Items.IRON_NUGGET), ItemStack.EMPTY, new ItemStack(Items.IRON_NUGGET),
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				guideItem("hockey_board", 4)};
			case "recipe.hockey_stick": return new ItemStack[]{
				ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.STICK),
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				new ItemStack(Items.PAPER), new ItemStack(Items.IRON_INGOT), ItemStack.EMPTY,
				guideItem("hockey_stick", 1)};
			case "recipe.hockey_puck": return new ItemStack[]{
				ItemStack.EMPTY, new ItemStack(Items.BLACK_DYE), ItemStack.EMPTY,
				new ItemStack(Items.BLACK_DYE), new ItemStack(Items.DRIED_KELP), new ItemStack(Items.BLACK_DYE),
				ItemStack.EMPTY, new ItemStack(Items.BLACK_DYE), ItemStack.EMPTY,
				guideItem("hockey_puck", 2)};
			case "recipe.hockey_rink_builder": return new ItemStack[]{
				guideItem("hockey_board", 1), new ItemStack(Items.IRON_BARS), guideItem("hockey_board", 1),
				guideItem("hockey_ice", 1), guideItem("hockey_puck", 1), guideItem("hockey_ice", 1),
				new ItemStack(Items.RED_CONCRETE), guideItem("hockey_stick", 1), new ItemStack(Items.RED_CONCRETE),
				guideItem("hockey_rink_builder", 1)};
			case "cues": return new ItemStack[]{
				new ItemStack(ModBlocks.SNOOKER_TABLE_ITEM), new ItemStack(ModItems.BILLIARDS_REST_CUE), new ItemStack(ModItems.BILLIARDS_HALL_BUILDER)};
			default: throw new IllegalArgumentException(key);
		}
	}

	private void drawTrackableItem(DrawContext context, ItemStack stack, int x, int y, int mx, int my) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		context.drawItem(stack, x, y);
		if (stack.getCount() > 1) {
			context.drawItemInSlot(this.textRenderer, stack, x, y);
		}
		if (mx >= x && mx < x + 16 && my >= y && my < y + 16) {
			this.hoveredRecipeStack = stack;
		}
	}
}
