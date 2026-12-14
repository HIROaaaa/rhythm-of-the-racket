package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/**
 * 匠魂风格的双页教程手册界面：《球类运动图鉴》（操作与快捷键、乒乓球/羽毛球规则、配方、场馆与女仆 AI）。
 */
public class BallSportsGuidebookScreen extends Screen {

	private static final int BOOK_W = 308;
	private static final int BOOK_H = 204;
	private static final int TOTAL_SPREADS = 17;

	private static final int COL_INK = 0xFF2B2118;
	private static final int COL_SUB_INK = 0xFF5A4837;
	private static final int COL_HEADING_BLUE = 0xFF1A4E8A;
	private static final int COL_HEADING_RED = 0xFF9E2A2B;
	private static final int COL_RULE = 0xFFC5B18B;

	private int spread;
	private int selectedTocCategory;
	private int x0;
	private int y0;

	private ButtonWidget prevBtn;
	private ButtonWidget nextBtn;
	private ButtonWidget indexBtn;

	private final List<TocRegion> tocRegions = new ArrayList<>();
	private final List<TocRegion> categoryRegions = new ArrayList<>();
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
		this.x0 = (this.width - BOOK_W) / 2;
		this.y0 = (this.height - BOOK_H) / 2;

		this.prevBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> setSpread(this.spread - 1))
				.dimensions(this.x0 + 18, this.y0 + BOOK_H - 25, 22, 16)
				.build());
		this.nextBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> setSpread(this.spread + 1))
				.dimensions(this.x0 + BOOK_W - 40, this.y0 + BOOK_H - 25, 22, 16)
				.build());
		this.indexBtn = this.addDrawableChild(ButtonWidget.builder(
						Text.translatable("guide.ballsports.btn.index"), b -> setSpread(0))
				.dimensions(this.x0 + (BOOK_W / 2) - 24, this.y0 + BOOK_H - 25, 48, 16)
				.build());

		updateNavButtons();
	}

	private void setSpread(int next) {
		int clamped = Math.max(0, Math.min(TOTAL_SPREADS - 1, next));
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
		this.nextBtn.active = this.spread < TOTAL_SPREADS - 1;
		this.indexBtn.visible = this.spread > 0;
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
			setSpread(0);
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0 && this.spread == 0) {
			for (int i = 0; i < this.categoryRegions.size(); i++) {
				TocRegion c = this.categoryRegions.get(i);
				if (c.contains(mouseX, mouseY)) {
					this.selectedTocCategory = c.targetSpread;
					if (this.client != null && this.client.player != null) {
						this.client.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.5F, 1.1F);
					}
					return true;
				}
			}
			for (int i = 0; i < this.tocRegions.size(); i++) {
				TocRegion r = this.tocRegions.get(i);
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
		this.categoryRegions.clear();

		int leftX = this.x0 + 20;
		int rightX = this.x0 + 164;
		int topY = this.y0 + 18;
		int pageW = 124;

		switch (this.spread) {
			case 0:
				renderCoverAndIndex(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 1:
				renderControlsAndKeys(context, leftX, rightX, topY, pageW);
				break;
			case 2:
				renderRules(context, leftX, rightX, topY, pageW);
				break;
			case 3:
				renderItemsOne(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 4:
				renderItemsTwo(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 5:
				renderBadmintonAndStamina(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 6:
				renderBadmintonHallAndCourt(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 7:
				renderMaidAndDifficulties(context, leftX, rightX, topY, pageW);
				break;
			case 8:
				renderMahjongGuide(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 9:
				renderMahjongMaidGuide(context, leftX, rightX, topY, pageW);
				break;
			case 10:
				renderPingPongEquipmentGuide(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 11:
				renderRacketWorkbenchGuide(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 12:
				renderBilliardsGuide(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 15:
				renderCardGuide(context,leftX,rightX,topY,pageW);
				break;
			case 16:
				renderXiangqiGuide(context, leftX, rightX, topY, pageW, mouseX, mouseY);
				break;
			case 14:
				renderBaseballGuide(context, leftX, rightX, topY, pageW);
				break;
			case 13:
				renderMahjongWageringGuide(context, leftX, rightX, topY, pageW);
				break;
			default:
				break;
		}

		String leftNum = String.valueOf(this.spread * 2 + 1);
		String rightNum = String.valueOf(this.spread * 2 + 2);
		context.drawText(this.textRenderer, leftNum, this.x0 + 78, this.y0 + BOOK_H - 21, COL_SUB_INK, false);
		context.drawText(this.textRenderer, rightNum, this.x0 + BOOK_W - 84, this.y0 + BOOK_H - 21, COL_SUB_INK, false);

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
			context.fill(x + 20, ly, spineX - 10, ly + 1, 0x33CBB994);
			context.fill(spineX + 10, ly, x + BOOK_W - 20, ly + 1, 0x33CBB994);
		}

		// 中央书脊阴影
		context.fill(spineX - 8, y + 11, spineX + 8, y + BOOK_H - 11, 0x229C845B);
		context.fill(spineX - 4, y + 11, spineX + 4, y + BOOK_H - 11, 0x44856E48);
		context.fill(spineX - 1, y + 11, spineX + 1, y + BOOK_H - 11, 0x88624F32);
		context.drawBorder(x + 13, y + 11, BOOK_W - 26, BOOK_H - 22, 0xFFD0BE98);
	}

	private int drawPageHeader(DrawContext context, int x, int y, int w, String titleKey, int color, ItemStack icon) {
		if (!icon.isEmpty()) {
			context.drawItem(icon, x, y - 2);
			context.drawText(this.textRenderer, Text.translatable(titleKey).formatted(Formatting.BOLD), x + 20, y + 2, color, false);
		} else {
			context.drawCenteredTextWithShadow(this.textRenderer,
					Text.translatable(titleKey).formatted(Formatting.BOLD), x + w / 2, y + 1, color);
		}
		context.fill(x, y + 15, x + w, y + 16, COL_RULE);
		return y + 21;
	}

	private int drawSection(DrawContext context, int x, int y, int w, String headingKey, String bodyKey, int headingColor) {
		y = drawScaledLine(context, x, y, Text.translatable(headingKey).formatted(Formatting.BOLD), 0.88F, headingColor);
		y += 2;
		y = drawWrappedScaled(context, x, y, w, Text.translatable(bodyKey), 0.80F, COL_INK);
		return y + 4;
	}

	private int drawScaledLine(DrawContext context, int x, int y, Text text, float scale, int color) {
		MatrixStack matrices = context.getMatrices();
		matrices.push();
		matrices.translate(x, y, 0.0F);
		matrices.scale(scale, scale, 1.0F);
		context.drawText(this.textRenderer, text, 0, 0, color, false);
		matrices.pop();
		return y + Math.round(this.textRenderer.fontHeight * scale);
	}

	private int drawWrappedScaled(DrawContext context, int x, int y, int maxW, Text text, float scale, int color) {
		int unscaledW = Math.max(20, Math.round(maxW / scale));
		List<OrderedText> lines = this.textRenderer.wrapLines(text, unscaledW);
		int step = Math.max(7, Math.round((this.textRenderer.fontHeight + 1.5F) * scale));
		MatrixStack matrices = context.getMatrices();
		for (int i = 0; i < lines.size(); i++) {
			matrices.push();
			matrices.translate(x, y + i * step, 0.0F);
			matrices.scale(scale, scale, 1.0F);
			context.drawText(this.textRenderer, lines.get(i), 0, 0, color, false);
			matrices.pop();
		}
		return y + lines.size() * step;
	}

	/** 首页：简介与快速上手 + 7 章可点击目录 */
	private void renderCoverAndIndex(DrawContext context, int lx, int rx, int y, int w, int mouseX, int mouseY) {
		context.fill(lx, y, lx + w, y + 26, 0x221B4E8A);
		context.drawBorder(lx, y, w, 26, 0xFF8FA6C8);
		context.drawItem(PingPongPaddleItem.dyedStack(0xD93B40), lx + 4, y + 5);
		context.drawItem(new ItemStack(ModItems.SHUTTLECOCK), lx + w - 20, y + 5);
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.translatable("guide.ballsports.cover.title").formatted(Formatting.BOLD),
				lx + w / 2, y + 5, 0xFFFFFFFF);
		drawScaledLine(context, lx + 23, y + 16,
				Text.translatable("guide.ballsports.cover.subtitle"), 0.75F, COL_HEADING_BLUE);

		int cy = y + 31;
		cy = drawSection(context, lx, cy, w, "guide.ballsports.preface.h1", "guide.ballsports.preface.b1", COL_HEADING_RED);
		cy = drawSection(context, lx, cy, w, "guide.ballsports.preface.h2", "guide.ballsports.preface.b2", COL_HEADING_BLUE);
		drawWrappedScaled(context, lx, cy + 1, w, Text.translatable("guide.ballsports.preface.tip"), 0.78F, COL_SUB_INK);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.toc.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.PINGPONG_GUIDEBOOK));

		// Categorized TOC filter pills: Row 1 (Ping Pong / Badminton / Mahjong), Row 2 (Billiards / General)
		String[] catKeys = {
				"guide.ballsports.toc.cat.pingpong",
				"guide.ballsports.toc.cat.badminton",
				"guide.ballsports.toc.cat.mahjong",
				"guide.ballsports.toc.cat.billiards",
				"guide.ballsports.toc.cat.general"
		};
		int[] catColors = {0xFF1A4E8A, 0xFF2B6CB0, 0xFFB45309, 0xFF15803D, 0xFF6B21A8};
		int pillGap = 2;
		int row1W = (w - pillGap * 2) / 3;
		int row2W = (w - pillGap) / 2;
		for (int c = 0; c < 5; c++) {
			int px = c < 3 ? rx + c * (row1W + pillGap) : rx + (c - 3) * (row2W + pillGap);
			int py = c < 3 ? ry : ry + 15;
			int pw = c < 3 ? row1W : row2W;
			TocRegion catReg = new TocRegion(c, px, py, pw, 13);
			this.categoryRegions.add(catReg);
			boolean active = this.selectedTocCategory == c;
			boolean hover = catReg.contains(mouseX, mouseY);
			int bg = active ? catColors[c] : (hover ? 0x44E3B23C : 0x269C845B);
			context.fill(px, py, px + pw, py + 13, bg);
			context.drawBorder(px, py, pw, 13, active ? 0xFFE3B23C : 0x889C845B);
			Text label = Text.translatable(catKeys[c]);
			float lblScale = 0.66F;
			int tw = Math.round(this.textRenderer.getWidth(label) * lblScale);
			int tx = px + Math.max(2, (pw - tw) / 2);
			drawScaledLine(context, tx, py + 3, label, lblScale, active ? 0xFFFFFFFF : COL_INK);
		}

		int listTop = ry + 32;
		context.fill(rx, listTop - 2, rx + w, listTop - 1, COL_RULE);

		int[][] catSpreads = {
				{2, 3, 4, 10, 11},
				{5, 6},
				{8, 9, 13},
				{12},
				{1, 7, 14, 15, 16}
		};
		String[] allChKeys = {
				"",
				"guide.ballsports.toc.ch1",
				"guide.ballsports.toc.ch2",
				"guide.ballsports.toc.ch3",
				"guide.ballsports.toc.ch4",
				"guide.ballsports.toc.ch5",
				"guide.ballsports.toc.ch6",
				"guide.ballsports.toc.ch7",
				"guide.ballsports.toc.ch8",
				"guide.ballsports.toc.ch9",
				"guide.ballsports.toc.ch10",
				"guide.ballsports.toc.ch11",
				"guide.ballsports.toc.ch12",
				"guide.ballsports.toc.ch13",
				"guide.ballsports.toc.ch14",
				"guide.ballsports.toc.ch15",
				"guide.ballsports.toc.ch16"
		};
		ItemStack[] allChIcons = {
				ItemStack.EMPTY,
				new ItemStack(ModItems.PINGPONG_PADDLE),
				new ItemStack(ModBlocks.SCOREBOARD_ITEM),
				new ItemStack(ModItems.PINGPONG_BALL),
				new ItemStack(ModItems.PINGPONG_HALL_BUILDER),
				new ItemStack(ModItems.BADMINTON_RACKET),
				new ItemStack(ModItems.BADMINTON_HALL_BUILDER),
				new ItemStack(ModItems.MAID_BADMINTON_RACKET),
				new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM),
				new ItemStack(ModItems.MAHJONG_PARLOR_BUILDER),
				CustomPingPongPaddleItem.presetViscariaStandard(),
				new ItemStack(ModBlocks.RACKET_WORKBENCH_ITEM),
				new ItemStack(ModItems.BILLIARDS_CUE),
				new ItemStack(Items.DIAMOND),
				new ItemStack(io.github.hiroaaaa.ballsports.sport.baseball.Baseball.BAT),
				new ItemStack(ModBlocks.CARD_TABLE_ITEM),
				new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM)
		};

		int catIdx = Math.max(0, Math.min(catSpreads.length - 1, this.selectedTocCategory));
		int[] visibleSpreads = catSpreads[catIdx];
		int rowStep = 18;
		for (int i = 0; i < visibleSpreads.length; i++) {
			int sp = visibleSpreads[i];
			int rowY = listTop + i * rowStep;
			TocRegion region = new TocRegion(sp, rx, rowY, w, 16);
			this.tocRegions.add(region);
			boolean hover = region.contains(mouseX, mouseY);
			context.fill(rx, rowY, rx + w, rowY + 16, hover ? 0x44E3B23C : 0x1A9C845B);
			context.fill(rx, rowY, rx + 2, rowY + 16, catColors[catIdx]);
			if (hover) {
				context.drawBorder(rx, rowY, w, 16, 0xFFC88A1E);
			}
			MatrixStack matrices = context.getMatrices();
			matrices.push();
			matrices.translate(rx + 4, rowY + 2.0F, 0.0F);
			matrices.scale(0.75F, 0.75F, 1.0F);
			context.drawItem(allChIcons[sp], 0, 0);
			matrices.pop();
			drawScaledLine(context, rx + 19, rowY + 5,
					Text.translatable(allChKeys[sp]), 0.73F, hover ? COL_HEADING_RED : COL_INK);
			String pgLabel = "P." + (sp * 2 + 1);
			drawScaledLine(context, rx + w - 21, rowY + 5,
					Text.literal(pgLabel), 0.65F, COL_SUB_INK);
			context.drawText(this.textRenderer, ">", rx + w - 7, rowY + 4,
					hover ? COL_HEADING_RED : COL_SUB_INK, false);
		}
		int tipY = listTop + visibleSpreads.length * rowStep + 6;
		if (tipY + 18 <= this.y0 + BOOK_H - 28) {
			drawWrappedScaled(context, rx, tipY, w,
					Text.translatable("guide.ballsports.toc.hint"), 0.72F, COL_SUB_INK);
		}
	}

	/** 第1章：基本操作与快捷键 */
	private void renderControlsAndKeys(DrawContext context, int lx, int rx, int y, int w) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch1.left.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.PINGPONG_PADDLE));
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch1.h1", "guide.ballsports.ch1.b1", COL_HEADING_RED);
		drawSection(context, lx, ly, w, "guide.ballsports.ch1.h2", "guide.ballsports.ch1.b2", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch1.right.title", COL_HEADING_RED,
				new ItemStack(Items.COMPASS));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch1.h3", "guide.ballsports.ch1.b3", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, "guide.ballsports.ch1.h4", "guide.ballsports.ch1.b4", COL_HEADING_RED);
	}

	/** 第2章：乒乓球核心规则（发球/对拉/记分牌 11 分/双打） */
	private void renderRules(DrawContext context, int lx, int rx, int y, int w) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch2.left.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.PINGPONG_BALL));
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch2.h1", "guide.ballsports.ch2.b1", COL_HEADING_RED);
		drawSection(context, lx, ly, w, "guide.ballsports.ch2.h2", "guide.ballsports.ch2.b2", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch2.right.title", COL_HEADING_RED,
				new ItemStack(ModBlocks.SCOREBOARD_ITEM));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch2.h3", "guide.ballsports.ch2.b3", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, "guide.ballsports.ch2.h4", "guide.ballsports.ch2.b4", COL_HEADING_RED);
	}

	/** 第3章：物品功能与配方（乒乓球、基础球拍与染色、女仆拍、球台） */
	private void renderItemsOne(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch3.left.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.PINGPONG_PADDLE));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.ball", mx, my,
				new ItemStack(Items.SLIME_BALL), new ItemStack(Items.WHITE_DYE), ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.PINGPONG_BALL, 2));
		ly += 4;
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.paddle", mx, my,
				new ItemStack(Items.RED_WOOL), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.BLACK_WOOL),
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				new ItemStack(ModItems.PINGPONG_PADDLE));
		drawWrappedScaled(context, lx, ly + 4, w, Text.translatable("guide.ballsports.ch3.dye_note"), 0.80F, COL_INK);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch3.right.title", COL_HEADING_RED,
				new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()));
		ry = drawRecipeBox(context, rx, ry, w, "guide.ballsports.recipe.table", mx, my,
				new ItemStack(Items.BLUE_WOOL), new ItemStack(Items.BLUE_WOOL), new ItemStack(Items.BLUE_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.STICK),
				new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()));
		ry = drawSection(context, rx, ry + 4, w, "guide.ballsports.ch3.maid_share.h", "guide.ballsports.ch3.maid_share.b", COL_HEADING_BLUE);
		drawWrappedScaled(context, rx, ry + 2, w, Text.translatable("guide.ballsports.ch3.table_note"), 0.80F, COL_INK);
	}

	/** 第4章：物品功能与配方（记分牌、一键球馆建造核心、发光地胶） */
	private void renderItemsTwo(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch4.left.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.PINGPONG_HALL_BUILDER));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.scoreboard", mx, my,
				new ItemStack(Items.RED_DYE), new ItemStack(Items.PAPER), new ItemStack(Items.BLUE_DYE),
				new ItemStack(Items.IRON_INGOT), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.IRON_INGOT),
				new ItemStack(Items.STICK), new ItemStack(Items.STICK), new ItemStack(Items.STICK),
				new ItemStack(ModBlocks.SCOREBOARD_ITEM));
		ly += 4;
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.hall_builder", mx, my,
				new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.SEA_LANTERN), new ItemStack(Items.QUARTZ_BLOCK),
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(ModBlocks.PINGPONG_TABLE.asItem()), new ItemStack(ModBlocks.SCOREBOARD_ITEM),
				new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.DIAMOND_BLOCK), new ItemStack(Items.QUARTZ_BLOCK),
				new ItemStack(ModItems.PINGPONG_HALL_BUILDER));
		drawWrappedScaled(context, lx, ly + 4, w, Text.translatable("guide.ballsports.ch4.hall_note"), 0.80F, COL_INK);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch4.right.title", COL_HEADING_RED,
				new ItemStack(ModBlocks.BLUE_COURT_FLOOR));
		ry = drawRecipeBox(context, rx, ry, w, "guide.ballsports.recipe.court_floor", mx, my,
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE),
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.GLOWSTONE_DUST), new ItemStack(Items.BLUE_CONCRETE),
				new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE), new ItemStack(Items.BLUE_CONCRETE),
				new ItemStack(ModBlocks.BLUE_COURT_FLOOR, 8));
		ry += 4;
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch4.floor.h", "guide.ballsports.ch4.floor.b", COL_HEADING_BLUE);
		ItemStack[] floors = {
				new ItemStack(ModBlocks.BLUE_COURT_FLOOR),
				new ItemStack(ModBlocks.CYAN_COURT_FLOOR),
				new ItemStack(ModBlocks.WHITE_COURT_FLOOR),
				new ItemStack(ModBlocks.RED_COURT_FLOOR),
				new ItemStack(ModBlocks.GREEN_COURT_FLOOR),
				new ItemStack(ModBlocks.ORANGE_COURT_FLOOR)
		};
		for (int i = 0; i < floors.length; i++) {
			drawTrackableItem(context, floors[i], rx + i * 20, ry, mx, my);
		}
	}

	/** 第5章：羽毛球玩法、双发球、体力系统与配方 */
	private void renderBadmintonAndStamina(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_badminton.left.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.BADMINTON_RACKET));
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch_badminton.h1", "guide.ballsports.ch_badminton.b1", COL_HEADING_RED);
		drawSection(context, lx, ly, w, "guide.ballsports.ch_badminton.h2", "guide.ballsports.ch_badminton.b2", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_badminton.right.title", COL_HEADING_RED,
				new ItemStack(ModItems.SHUTTLECOCK));
		ry = drawRecipeBox(context, rx, ry, w, "guide.ballsports.recipe.shuttlecock", mx, my,
				ItemStack.EMPTY, new ItemStack(Items.FEATHER), ItemStack.EMPTY,
				new ItemStack(Items.FEATHER), new ItemStack(Items.SLIME_BALL), new ItemStack(Items.FEATHER),
				ItemStack.EMPTY, new ItemStack(Items.WHITE_WOOL), ItemStack.EMPTY,
				new ItemStack(ModItems.SHUTTLECOCK, 2));
		ry += 3;
		ry = drawRecipeBox(context, rx, ry, w, "guide.ballsports.recipe.badminton_racket", mx, my,
				ItemStack.EMPTY, new ItemStack(Items.STRING), new ItemStack(Items.IRON_INGOT),
				ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT), new ItemStack(Items.STRING),
				new ItemStack(Items.LIGHT_BLUE_WOOL), ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.BADMINTON_RACKET));
		drawWrappedScaled(context, rx, ry + 3, w, Text.translatable("guide.ballsports.ch_badminton.racket_note"), 0.78F, COL_INK);
	}

	/** 第6章：羽毛球场地线位、21 分制与 35×47×24 专业球馆 */
	private void renderBadmintonHallAndCourt(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_hall.left.title", COL_HEADING_BLUE,
				new ItemStack(ModBlocks.BADMINTON_COURT_ITEM));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.badminton_court", mx, my,
				new ItemStack(ModBlocks.GREEN_COURT_FLOOR), new ItemStack(ModBlocks.WHITE_COURT_FLOOR), new ItemStack(ModBlocks.GREEN_COURT_FLOOR),
				new ItemStack(Items.STRING), new ItemStack(Items.STRING), new ItemStack(Items.STRING),
				new ItemStack(ModBlocks.GREEN_COURT_FLOOR), new ItemStack(ModBlocks.WHITE_COURT_FLOOR), new ItemStack(ModBlocks.GREEN_COURT_FLOOR),
				new ItemStack(ModBlocks.BADMINTON_COURT_ITEM));
		ly += 3;
		drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.badminton_hall", mx, my,
				new ItemStack(Items.GLOWSTONE), new ItemStack(Items.DIAMOND_BLOCK), new ItemStack(Items.GLOWSTONE),
				new ItemStack(ModBlocks.SCOREBOARD_ITEM), new ItemStack(ModBlocks.BADMINTON_COURT_ITEM), new ItemStack(ModBlocks.SCOREBOARD_ITEM),
				new ItemStack(Items.GLOWSTONE), new ItemStack(Items.GLOWSTONE), new ItemStack(Items.GLOWSTONE),
				new ItemStack(ModItems.BADMINTON_HALL_BUILDER));

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_hall.right.title", COL_HEADING_RED,
				new ItemStack(ModItems.BADMINTON_HALL_BUILDER));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_hall.h1", "guide.ballsports.ch_hall.b1", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, "guide.ballsports.ch_hall.h2", "guide.ballsports.ch_hall.b2", COL_HEADING_RED);
	}

	/** 第7章：女仆 AI、双打轮转与 5 档难度说明 */
	private void renderMaidAndDifficulties(DrawContext context, int lx, int rx, int y, int w) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch5.left.title", COL_HEADING_BLUE,
				new ItemStack(ModItems.MAID_BADMINTON_RACKET));
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch5.h1", "guide.ballsports.ch5.b1", COL_HEADING_RED);
		drawSection(context, lx, ly, w, "guide.ballsports.ch5.h2", "guide.ballsports.ch5.b2", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch5.right.title", COL_HEADING_RED,
				new ItemStack(Items.NETHER_STAR));
		int[] colors = {0xFF3E9C4F, 0xFF2B6CB0, 0xFFD97706, 0xFFDC2626, 0xFF7E22CE};
		MaidPingPongDifficulty[] diffs = MaidPingPongDifficulty.values();
		for (int i = 0; i < diffs.length; i++) {
			ry = drawCompactDifficultyRow(context, rx, ry, w, diffs[i], colors[i]);
		}
	}

	private int drawCompactDifficultyRow(DrawContext context, int x, int y, int w, MaidPingPongDifficulty d, int accent) {
		int h = 28;
		context.fill(x, y, x + w, y + h, 0x168A7350);
		context.fill(x, y, x + 3, y + h, accent);
		context.drawBorder(x, y, w, h, 0x66B7A07A);

		drawScaledLine(context, x + 6, y + 3, d.label().copy().formatted(Formatting.BOLD), 0.85F, accent);
		float ratio = Math.min(1.0F, d.tierIntensity());
		int barX = x + 46;
		int barW = w - 52;
		context.fill(barX, y + 5, barX + barW, y + 8, 0x338A7350);
		context.fill(barX, y + 5, barX + Math.max(4, Math.round(barW * ratio)), y + 8, accent);

		drawWrappedScaled(context, x + 6, y + 12, w - 10, d.description(), 0.72F, COL_INK);
		return y + h + 2;
	}

	/** 第8章：全自动麻将桌、牌屋卷轴与自定义规则 */
	private void renderMahjongGuide(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_mahjong.left.title", COL_HEADING_BLUE,
				new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.mahjong_table", mx, my,
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.EMERALD), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM));
		ly += 3;
		drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.mahjong_parlor", mx, my,
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.LANTERN), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.PAPER), new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM), new ItemStack(Items.PAPER),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.RED_WOOL), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(ModItems.MAHJONG_PARLOR_BUILDER));

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_mahjong.right.title", COL_HEADING_RED,
				new ItemStack(ModItems.MAHJONG_PARLOR_BUILDER));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong.h1", "guide.ballsports.ch_mahjong.b1", COL_HEADING_BLUE);
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong.h2", "guide.ballsports.ch_mahjong.b2", COL_HEADING_RED);
		drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong.h3", "guide.ballsports.ch_mahjong.b3", COL_HEADING_BLUE);
	}

	/** 第9章：车万女仆麻将联动 */
	private void renderMahjongMaidGuide(DrawContext context, int lx, int rx, int y, int w) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_mahjong_maid.left.title", COL_HEADING_RED,
				new ItemStack(ModItems.MAID_BADMINTON_RACKET));
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch_mahjong_maid.h1", "guide.ballsports.ch_mahjong_maid.b1", COL_HEADING_BLUE);
		drawSection(context, lx, ly, w, "guide.ballsports.ch_mahjong_maid.h2", "guide.ballsports.ch_mahjong_maid.b2", COL_HEADING_RED);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_mahjong_maid.right.title", COL_HEADING_BLUE,
				new ItemStack(Items.EMERALD));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong_maid.h3", "guide.ballsports.ch_mahjong_maid.b3", COL_HEADING_RED);
		drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong_maid.h4", "guide.ballsports.ch_mahjong_maid.b4", COL_HEADING_BLUE);
	}

	private void renderCardGuide(DrawContext context, int lx, int rx, int y, int w) {
		String key="guide.ballsports.cards.";
		int left=drawPageHeader(context,lx,y,w,key+"left",COL_HEADING_BLUE,new ItemStack(ModBlocks.CARD_TABLE_ITEM));
		left=drawSection(context,lx,left,w,key+"h1",key+"b1",COL_HEADING_RED);
		left=drawSection(context,lx,left,w,key+"h2",key+"b2",COL_HEADING_BLUE);
		drawSection(context,lx,left,w,key+"h3",key+"b3",COL_HEADING_RED);
		int right=drawPageHeader(context,rx,y,w,key+"right",COL_HEADING_RED,new ItemStack(ModItems.CARD_PARLOR));
		right=drawSection(context,rx,right,w,key+"h4",key+"b4",COL_HEADING_BLUE);
		right=drawSection(context,rx,right,w,key+"h5",key+"b5",COL_HEADING_RED);
		drawSection(context,rx,right,w,key+"h6",key+"b6",COL_HEADING_BLUE);
	}

	private void renderXiangqiGuide(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		String key = "guide.ballsports.xiangqi.";
		int ly = drawPageHeader(context, lx, y, w, key + "left", COL_HEADING_BLUE, new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.xiangqi_table", mx, my,
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM));
		ly += 3;
		drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.xiangqi_parlor", mx, my,
				new ItemStack(Items.DARK_OAK_PLANKS), new ItemStack(Items.LANTERN), new ItemStack(Items.DARK_OAK_PLANKS),
				new ItemStack(Items.PAPER), new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM), new ItemStack(Items.PAPER),
				new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.RED_WOOL), new ItemStack(Items.GOLD_INGOT),
				new ItemStack(ModItems.XIANGQI_PARLOR));

		int ry = drawPageHeader(context, rx, y, w, key + "right", COL_HEADING_RED, new ItemStack(ModItems.XIANGQI_PARLOR));
		ry = drawSection(context, rx, ry, w, key + "h1", key + "b1", COL_HEADING_BLUE);
		ry = drawSection(context, rx, ry, w, key + "h2", key + "b2", COL_HEADING_RED);
		ry = drawSection(context, rx, ry, w, key + "h3", key + "b3", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, key + "h4", key + "b4", COL_HEADING_RED);
	}

	private void renderBaseballGuide(DrawContext context, int lx, int rx, int y, int w) {
		String key = "guide.ballsports.baseball.";
		int left = drawPageHeader(context,lx,y,w,key+"left",COL_HEADING_BLUE,
				new ItemStack(io.github.hiroaaaa.ballsports.sport.baseball.Baseball.BAT));
		left = drawSection(context,lx,left,w,key+"h1",key+"b1",COL_HEADING_RED);
		drawSection(context,lx,left,w,key+"h2",key+"b2",COL_HEADING_BLUE);
		int right = drawPageHeader(context,rx,y,w,key+"right",COL_HEADING_RED,
				new ItemStack(io.github.hiroaaaa.ballsports.sport.baseball.Baseball.MACHINE_ITEM));
		right = drawSection(context,rx,right,w,key+"h3",key+"b3",COL_HEADING_BLUE);
		drawSection(context,rx,right,w,key+"h4",key+"b4",COL_HEADING_RED);
	}

	/** 第13章：麻将下注对局与安全托管机制 */
	private void renderMahjongWageringGuide(DrawContext context, int lx, int rx, int y, int w) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_mahjong_wager.left.title", COL_HEADING_BLUE,
				new ItemStack(Items.DIAMOND));
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch_mahjong_wager.h1", "guide.ballsports.ch_mahjong_wager.b1", COL_HEADING_RED);
		drawSection(context, lx, ly, w, "guide.ballsports.ch_mahjong_wager.h2", "guide.ballsports.ch_mahjong_wager.b2", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_mahjong_wager.right.title", COL_HEADING_RED,
				new ItemStack(Items.GOLD_INGOT));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong_wager.h3", "guide.ballsports.ch_mahjong_wager.b3", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, "guide.ballsports.ch_mahjong_wager.h4", "guide.ballsports.ch_mahjong_wager.b4", COL_HEADING_RED);
	}

	/** 第10章：乒乓球五大胶皮、七大名板、双面粘拍与旋转/倒板体系 */
	private void renderPingPongEquipmentGuide(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_pp_equip.left.title", COL_HEADING_RED,
				CustomPingPongPaddleItem.presetJooSaehyukLongPips());
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.custom_paddle", mx, my,
				new ItemStack(PingPongEquipmentRegistry.RUBBER_INVERTED),
				new ItemStack(PingPongEquipmentRegistry.BLADE_VISCARIA),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_LONG_PIPS),
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
				CustomPingPongPaddleItem.presetJooSaehyukLongPips());
		ly += 3;
		drawSection(context, lx, ly, w, "guide.ballsports.ch_pp_equip.h1", "guide.ballsports.ch_pp_equip.b1", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_pp_equip.right.title", COL_HEADING_BLUE,
				new ItemStack(PingPongEquipmentRegistry.BLADE_SUPER_ZLC));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_pp_equip.h2", "guide.ballsports.ch_pp_equip.b2", COL_HEADING_RED);
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_pp_equip.h3", "guide.ballsports.ch_pp_equip.b3", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, "guide.ballsports.ch_pp_equip.h4", "guide.ballsports.ch_pp_equip.b4", COL_HEADING_RED);
	}

	/** 第11章：球拍制作台、五大胶皮配方特性与正反手换胶 */
	private void renderRacketWorkbenchGuide(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_workbench.left.title", COL_HEADING_BLUE,
				new ItemStack(ModBlocks.RACKET_WORKBENCH_ITEM));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.racket_workbench", mx, my,
				new ItemStack(Items.RED_DYE), new ItemStack(Items.SLIME_BALL), new ItemStack(Items.BLACK_DYE),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.IRON_INGOT), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(ModBlocks.RACKET_WORKBENCH_ITEM));
		ly += 3;
		ly = drawSection(context, lx, ly, w, "guide.ballsports.ch_workbench.h1", "guide.ballsports.ch_workbench.b1", COL_HEADING_RED);
		drawSection(context, lx, ly, w, "guide.ballsports.ch_workbench.h2", "guide.ballsports.ch_workbench.b2", COL_HEADING_BLUE);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_workbench.right.title", COL_HEADING_RED,
				new ItemStack(PingPongEquipmentRegistry.RUBBER_INVERTED));
		ItemStack[] rubbers = {
				new ItemStack(PingPongEquipmentRegistry.RUBBER_INVERTED),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_SHORT_PIPS),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_MEDIUM_PIPS),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_LONG_PIPS),
				new ItemStack(PingPongEquipmentRegistry.RUBBER_ANTI_SPIN)
		};
		RubberType[] types = {
				RubberType.INVERTED,
				RubberType.SHORT_PIPS,
				RubberType.MEDIUM_PIPS,
				RubberType.LONG_PIPS,
				RubberType.ANTI_SPIN
		};
		String[] descKeys = {
				"guide.ballsports.ch_workbench.rubber.inverted",
				"guide.ballsports.ch_workbench.rubber.short_pips",
				"guide.ballsports.ch_workbench.rubber.medium_pips",
				"guide.ballsports.ch_workbench.rubber.long_pips",
				"guide.ballsports.ch_workbench.rubber.anti_spin"
		};
		for (int i = 0; i < rubbers.length; i++) {
			ry = drawRubberGuideCard(context, rx, ry, w, rubbers[i], types[i], descKeys[i], mx, my);
		}
	}

	private int drawRubberGuideCard(DrawContext context, int x, int y, int w, ItemStack stack,
									RubberType type, String descKey, int mx, int my) {
		int h = 25;
		int accent = 0xFF000000 | type.accentColor;
		context.fill(x, y, x + w, y + h, 0x168A7350);
		context.fill(x, y, x + 3, y + h, accent);
		context.drawBorder(x, y, w, h, 0x66B7A07A);

		drawTrackableItem(context, stack, x + 5, y + 4, mx, my);
		drawScaledLine(context, x + 23, y + 2,
				Text.translatable(type.translationKey).formatted(Formatting.BOLD), 0.72F, accent);
		drawWrappedScaled(context, x + 23, y + 10, w - 25,
				Text.translatable(descKey), 0.64F, COL_INK);
		return y + h + 2;
	}

	private int drawRecipeBox(DrawContext context, int x, int y, int w, String labelKey, int mx, int my,
							  ItemStack s0, ItemStack s1, ItemStack s2,
							  ItemStack s3, ItemStack s4, ItemStack s5,
							  ItemStack s6, ItemStack s7, ItemStack s8,
							  ItemStack output) {
		int boxH = 60;
		context.fill(x, y, x + w, y + boxH, 0x1A9C845B);
		context.drawBorder(x, y, w, boxH, 0x88B7A07A);
		drawScaledLine(context, x + 4, y + 2, Text.translatable(labelKey).formatted(Formatting.BOLD), 0.78F, COL_HEADING_BLUE);

		int gx = x + 6;
		int gy = y + 11;
		ItemStack[] grid = {s0, s1, s2, s3, s4, s5, s6, s7, s8};
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 3; col++) {
				int sx = gx + col * 16;
				int sy = gy + row * 16;
				context.fill(sx, sy, sx + 15, sy + 15, 0x66D6C49D);
				context.drawBorder(sx, sy, 15, 15, 0xFF9C8660);
				drawTrackableItem(context, grid[row * 3 + col], sx, sy - 1, mx, my);
			}
		}

		context.drawText(this.textRenderer, "=>", gx + 54, gy + 19, COL_HEADING_RED, false);
		int ox = gx + 74;
		int oy = gy + 15;
		context.fill(ox - 1, oy - 1, ox + 17, oy + 17, 0x88E3C685);
		context.drawBorder(ox - 1, oy - 1, 18, 18, 0xFFB8862D);
		drawTrackableItem(context, output, ox, oy, mx, my);
		return y + boxH;
	}

	/** 第12章：中式八球台球桌、架杆击球、辅助杆、瞄准辅助线与女仆对战 */
	private void renderBilliardsGuide(DrawContext context, int lx, int rx, int y, int w, int mx, int my) {
		int ly = drawPageHeader(context, lx, y, w, "guide.ballsports.ch_billiards.left.title", COL_HEADING_BLUE,
				new ItemStack(ModBlocks.BILLIARDS_TABLE_ITEM));
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.billiards_table", mx, my,
				new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL), new ItemStack(Items.GREEN_WOOL),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.DARK_OAK_LOG), ItemStack.EMPTY, new ItemStack(Items.DARK_OAK_LOG),
				new ItemStack(ModBlocks.BILLIARDS_TABLE_ITEM));
		ly += 3;
		ly = drawRecipeBox(context, lx, ly, w, "guide.ballsports.recipe.billiards_cue", mx, my,
				ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.LIGHT_BLUE_DYE),
				ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
				new ItemStack(Items.DARK_OAK_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
				new ItemStack(ModItems.BILLIARDS_CUE));
		drawTrackableItem(context, new ItemStack(ModBlocks.SNOOKER_TABLE_ITEM), lx + 2, ly + 3, mx, my);
		drawTrackableItem(context, new ItemStack(ModItems.BILLIARDS_REST_CUE), lx + 20, ly + 3, mx, my);
		drawTrackableItem(context, new ItemStack(ModItems.BILLIARDS_HALL_BUILDER), lx + 38, ly + 3, mx, my);
		drawWrappedScaled(context, lx + 57, ly + 3, w - 58,
				Text.translatable("guide.ballsports.ch_billiards.items_note"), 0.72F, COL_INK);

		int ry = drawPageHeader(context, rx, y, w, "guide.ballsports.ch_billiards.right.title", COL_HEADING_RED,
				new ItemStack(ModItems.BILLIARDS_REST_CUE));
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_billiards.h1", "guide.ballsports.ch_billiards.b1", COL_HEADING_BLUE);
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_billiards.h2", "guide.ballsports.ch_billiards.b2", COL_HEADING_RED);
		ry = drawSection(context, rx, ry, w, "guide.ballsports.ch_billiards.h3", "guide.ballsports.ch_billiards.b3", COL_HEADING_BLUE);
		drawSection(context, rx, ry, w, "guide.ballsports.ch_billiards.h4", "guide.ballsports.ch_billiards.b4", COL_HEADING_RED);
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
