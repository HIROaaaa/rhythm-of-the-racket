package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;

/**
 * 3D block entity renderer for the 3x3 Xiangqi table:
 * reuses card table walnut/grain trim textures with an embedded wooden chessboard
 * and carved 3D pieces synced live from XiangqiBoard.
 */
public class XiangqiTableRenderer implements BlockEntityRenderer<XiangqiTableBlockEntity> {

    private static final int WALNUT = 0x87452d;
    private static final int DARK_WALNUT = 0x5c2e1e;
    private static final int BRASS = 0xe9b964;
    private static final int LEATHER = 0x492324;
    private static final int BOARD_FRAME = 0xa86b38;
    private static final int WHITE = 0xffffff;

    private static final Identifier TEX_WALNUT = BallSportsMod.id("textures/card/walnut.png");
    private static final Identifier TEX_GRAIN = BallSportsMod.id("textures/card/grain.png");
    private static final Identifier TEX_BOARD = BallSportsMod.id("textures/xiangqi/board.png");
    private static final Identifier TEX_PIECE_SIDE = BallSportsMod.id("textures/xiangqi/piece_side.png");
    private static final Identifier[] PIECE_TEXTURES = new Identifier[15];

    static {
        for (int p : XiangqiPiece.allFourteenPieces()) {
            PIECE_TEXTURES[p] = BallSportsMod.id("textures/xiangqi/" + XiangqiPiece.textureKey(p) + ".png");
        }
    }

    public XiangqiTableRenderer(BlockEntityRendererFactory.Context context) {
    }

    @Override
    public boolean rendersOutsideBoundingBox(XiangqiTableBlockEntity table) {
        return true;
    }

    @Override
    public void render(XiangqiTableBlockEntity table, float delta, MatrixStack matrices,
                       VertexConsumerProvider buffers, int light, int overlay) {
        matrices.push();
        matrices.translate(0.5D, 0.0D, 0.5D);
        Direction front = Direction.SOUTH;
        if (table.getCachedState().contains(Properties.HORIZONTAL_FACING)) {
            front = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        }
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -Math.atan2(front.getOffsetX(), -front.getOffsetZ())));

        Mesh m = new Mesh(matrices, buffers, light);
        renderTableBase(m);
        renderChairs(m);
        renderBoardSurface(m);
        renderPieces(m, table.board(), table.board().lastFromCol(), table.board().lastFromRow(),
                table.board().lastToCol(), table.board().lastToRow());

        matrices.pop();
    }

    private static void renderTableBase(Mesh m) {
        m.use(TEX_WALNUT, false);
        // Central pedestal & plinth
        m.box(0.0, 0.0, 0.0, 0.88, 0.12, 0.88, LEATHER);
        m.box(0.0, 0.12, 0.0, 0.78, 0.04, 0.78, BRASS);
        m.box(0.0, 0.16, 0.0, 0.64, 0.54, 0.64, WALNUT);
        m.box(0.0, 0.70, 0.0, 1.44, 0.10, 1.44, DARK_WALNUT);

        // Four corner carved legs
        double[] lx = {-1.02, 1.02};
        double[] lz = {-1.02, 1.02};
        for (int ix = 0; ix < 2; ix++) {
            for (int iz = 0; iz < 2; iz++) {
                m.box(lx[ix], 0.0, lz[iz], 0.16, 0.10, 0.16, BRASS);
                m.box(lx[ix], 0.10, lz[iz], 0.14, 0.72, 0.14, WALNUT);
            }
        }

        // Tabletop apron & brass molding
        m.box(0.0, 0.78, 0.0, 2.34, 0.10, 2.34, DARK_WALNUT);
        m.box(0.0, 0.88, 0.0, 2.40, 0.025, 2.40, BRASS);
        m.use(TEX_GRAIN, false);
        m.box(0.0, 0.905, 0.0, 2.36, 0.055, 2.36, WALNUT);
        m.box(0.0, 0.960, 0.0, 1.62, 0.015, 1.78, BOARD_FRAME);
        m.box(0.0, 0.962, 0.0, 1.54, 0.016, 1.70, BRASS);
    }

    private static void renderChairs(Mesh m) {
        double[] zOffsets = {1.28, -1.28};
        for (int i = 0; i < 2; i++) {
            double z = zOffsets[i];
            double backSign = i == 0 ? 1.0 : -1.0;
            int cushionColor = i == 0 ? 0x7c2020 : 0x1f2b38;
            m.use(TEX_WALNUT, false);
            m.box(-0.22, 0.0, z - 0.18, 0.07, 0.48, 0.07, WALNUT);
            m.box(0.22, 0.0, z - 0.18, 0.07, 0.48, 0.07, WALNUT);
            m.box(-0.22, 0.0, z + 0.18, 0.07, 0.48, 0.07, WALNUT);
            m.box(0.22, 0.0, z + 0.18, 0.07, 0.48, 0.07, WALNUT);
            m.box(0.0, 0.48, z, 0.54, 0.07, 0.46, DARK_WALNUT);
            m.box(0.0, 0.55, z, 0.46, 0.035, 0.38, cushionColor);
            // Chair backrest
            double bz = z + backSign * 0.21;
            m.box(-0.21, 0.55, bz, 0.06, 0.48, 0.06, WALNUT);
            m.box(0.21, 0.55, bz, 0.06, 0.48, 0.06, WALNUT);
            m.box(0.0, 0.94, bz, 0.50, 0.10, 0.06, WALNUT);
            m.box(0.0, 0.74, bz, 0.34, 0.18, 0.04, BRASS);
        }
    }

    private static void renderBoardSurface(Mesh m) {
        m.use(TEX_BOARD, true);
        m.top(0.0, 0.979, 0.0, 1.50, 1.66, WHITE);
    }

    private static void renderPieces(Mesh m, XiangqiBoard board, int fromCol, int fromRow, int toCol, int toRow) {
        double stepX = 1.50 / 9.0;
        double stepZ = 1.66 / 10.0;
        double r = Math.min(stepX, stepZ) * 0.44;
        double h = 0.032;
        double baseY = 0.980;

        // Highlight last move origin & target squares subtly in brass
        if (fromCol >= 0 && fromRow >= 0 && toCol >= 0 && toRow >= 0) {
            m.use(TEX_GRAIN, false);
            double fx = (fromCol - 4.0) * stepX;
            double fz = (4.5 - fromRow) * stepZ;
            double tx = (toCol - 4.0) * stepX;
            double tz = (4.5 - toRow) * stepZ;
            m.top(fx, baseY + 0.0005, fz, r * 1.9, r * 1.9, BRASS);
            m.top(tx, baseY + 0.0005, tz, r * 2.15, r * 2.15, BRASS);
        }

        for (int row = 0; row < XiangqiBoard.ROWS; row++) {
            for (int col = 0; col < XiangqiBoard.COLS; col++) {
                int piece = board.pieceAt(col, row);
                if (XiangqiPiece.isEmpty(piece)) {
                    continue;
                }
                double px = (col - 4.0) * stepX;
                double pz = (4.5 - row) * stepZ;

                // Carved cylindrical side
                m.use(TEX_PIECE_SIDE, false);
                m.cylinderSide(px, pz, r, baseY, baseY + h, WHITE);

                // Piece top face oriented toward owning side
                Identifier faceTex = PIECE_TEXTURES[piece];
                if (faceTex != null) {
                    m.use(faceTex, true);
                    boolean flip = XiangqiPiece.isBlack(piece);
                    m.diskTop(px, baseY + h + 0.0005, pz, r, flip);
                }
            }
        }
    }

    private static final class Mesh {
        private final MatrixStack matrices;
        private final VertexConsumerProvider buffers;
        private final int light;
        private VertexConsumer out;
        private Identifier current;
        private boolean bright;

        Mesh(MatrixStack matrices, VertexConsumerProvider buffers, int light) {
            this.matrices = matrices;
            this.buffers = buffers;
            this.light = light;
        }

        void use(Identifier tex, boolean brightLit) {
            this.bright = brightLit;
            if (tex.equals(current)) {
                return;
            }
            current = tex;
            out = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        }

        void point(double x, double y, double z, int c, float u, float v, float nx, float ny, float nz) {
            MatrixStack.Entry entry = matrices.peek();
            int usedLight = bright ? 0x00F000F0 : light;
            out.vertex(entry.getPositionMatrix(), (float) x, (float) y, (float) z)
                    .color((c >> 16) & 255, (c >> 8) & 255, c & 255, 255)
                    .texture(u, v)
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(usedLight)
                    .normal(entry, nx, ny, nz);
        }

        void top(double x, double y, double z, double w, double d, int c) {
            point(x - w / 2.0, y, z - d / 2.0, c, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
            point(x - w / 2.0, y, z + d / 2.0, c, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F);
            point(x + w / 2.0, y, z + d / 2.0, c, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
            point(x + w / 2.0, y, z - d / 2.0, c, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
        }

        void wall(double x, double z, double u, double v, double bottom, double top, int c) {
            double len = Math.hypot(u - x, v - z);
            if (len < 1.0E-6) {
                return;
            }
            float nx = (float) ((v - z) / len);
            float nz = (float) ((x - u) / len);
            point(x, bottom, z, c, 0.0F, 1.0F, nx, 0.0F, nz);
            point(x, top, z, c, 0.0F, 0.0F, nx, 0.0F, nz);
            point(u, top, v, c, 1.0F, 0.0F, nx, 0.0F, nz);
            point(u, bottom, v, c, 1.0F, 1.0F, nx, 0.0F, nz);
        }

        void box(double x, double y, double z, double w, double h, double d, int c) {
            top(x, y + h, z, w, d, c);
            double l = x - w / 2.0;
            double r = x + w / 2.0;
            double f = z - d / 2.0;
            double b = z + d / 2.0;
            wall(l, f, r, f, y, y + h, c);
            wall(r, f, r, b, y, y + h, c);
            wall(r, b, l, b, y, y + h, c);
            wall(l, b, l, f, y, y + h, c);
        }

        void cylinderSide(double cx, double cz, double r, double bottom, double top, int c) {
            int segs = 16;
            for (int i = 0; i < segs; i++) {
                double a = (i * 2.0 * Math.PI) / segs;
                double b = ((i + 1) * 2.0 * Math.PI) / segs;
                double x1 = cx + Math.sin(a) * r;
                double z1 = cz + Math.cos(a) * r;
                double x2 = cx + Math.sin(b) * r;
                double z2 = cz + Math.cos(b) * r;
                wall(x1, z1, x2, z2, bottom, top, c);
            }
        }

        void diskTop(double cx, double y, double cz, double r, boolean flip180) {
            int segs = 16;
            for (int i = 0; i < segs; i++) {
                double a = (i * 2.0 * Math.PI) / segs;
                double b = ((i + 1) * 2.0 * Math.PI) / segs;
                double sx1 = Math.sin(a);
                double sz1 = Math.cos(a);
                double sx2 = Math.sin(b);
                double sz2 = Math.cos(b);
                float u1 = flip180 ? (float) (0.5 - 0.48 * sx1) : (float) (0.5 + 0.48 * sx1);
                float v1 = flip180 ? (float) (0.5 - 0.48 * sz1) : (float) (0.5 + 0.48 * sz1);
                float u2 = flip180 ? (float) (0.5 - 0.48 * sx2) : (float) (0.5 + 0.48 * sx2);
                float v2 = flip180 ? (float) (0.5 - 0.48 * sz2) : (float) (0.5 + 0.48 * sz2);
                point(cx, y, cz, WHITE, 0.5F, 0.5F, 0.0F, 1.0F, 0.0F);
                point(cx + sx1 * r, y, cz + sz1 * r, WHITE, u1, v1, 0.0F, 1.0F, 0.0F);
                point(cx + sx2 * r, y, cz + sz2 * r, WHITE, u2, v2, 0.0F, 1.0F, 0.0F);
                point(cx, y, cz, WHITE, 0.5F, 0.5F, 0.0F, 1.0F, 0.0F);
            }
        }
    }
}
