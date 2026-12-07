package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * 高清麻将牌面与精修家具图集 UV 映射器（8x8 网格，1024x1024 像素，每格 128x128）。
 * 四边 UV 各内缩 0.75px / atlasSize，彻底根除远距离插值/mipmap 相邻格渗边。
 */
public final class MahjongTileAtlas {

    public static final Identifier ATLAS_TEXTURE =
        BallSportsMod.id("textures/mahjong/mahjong_tiles_atlas.png");

    public static final int ATLAS_WIDTH = 1024;
    public static final int ATLAS_HEIGHT = 1024;
    public static final int CELL_SIZE = 128;
    public static final int COLS = 8;

    public static final int CELL_BACK = 42;
    public static final int CELL_SIDE = 43;
    public static final int CELL_FELT = 44;
    public static final int CELL_RIICHI_STICK = 45;
    public static final int CELL_DEALER_BADGE = 46;
    public static final int CELL_BLANK = 47;
    public static final int CELL_DICE_BASE = 48; // 48..53 -> 1..6
    public static final int CELL_WOOD_DARK = 54;
    public static final int CELL_CONSOLE_METAL = 55;
    public static final int CELL_BRASS_GOLD = 56;
    public static final int CELL_LEATHER_QUILT = 57;
    public static final int CELL_GLASS_COVER = 58;
    public static final int CELL_HIGHLIGHT = 59;

    // 按要求向内收缩 >= 0.75px，避免 mipmap / 双线性滤波串色闪边
    private static final float UV_EPS_U = 0.75F / ATLAS_WIDTH;
    private static final float UV_EPS_V = 0.75F / ATLAS_HEIGHT;

    private MahjongTileAtlas() {
    }

    public static int cellForTileId(int tileId) {
        if (tileId >= 0 && tileId <= 41) {
            return tileId;
        }
        return CELL_BACK;
    }

    public static int cellForDiceValue(int value) {
        int clamped = Math.max(1, Math.min(6, value));
        return CELL_DICE_BASE + (clamped - 1);
    }

    public static float u0(int cell) {
        int col = cell % COLS;
        return (col * CELL_SIZE) / (float) ATLAS_WIDTH + UV_EPS_U;
    }

    public static float u1(int cell) {
        int col = cell % COLS;
        return ((col + 1) * CELL_SIZE) / (float) ATLAS_WIDTH - UV_EPS_U;
    }

    public static float v0(int cell) {
        int row = cell / COLS;
        return (row * CELL_SIZE) / (float) ATLAS_HEIGHT + UV_EPS_V;
    }

    public static float v1(int cell) {
        int row = cell / COLS;
        return ((row + 1) * CELL_SIZE) / (float) ATLAS_HEIGHT - UV_EPS_V;
    }

    public static void drawTile2D(DrawContext ctx, int cell, int x, int y, int width, int height) {
        int col = cell % COLS;
        int row = cell / COLS;
        ctx.drawTexture(
            ATLAS_TEXTURE,
            x, y, width, height,
            col * CELL_SIZE, row * CELL_SIZE,
            CELL_SIZE, CELL_SIZE,
            ATLAS_WIDTH, ATLAS_HEIGHT
        );
    }
}
