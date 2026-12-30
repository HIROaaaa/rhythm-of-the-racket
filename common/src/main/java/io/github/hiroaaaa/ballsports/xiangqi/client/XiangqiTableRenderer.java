package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.client.TableRenderCulling;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMove;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;

/**
 * 3D block entity renderer for the 3x3 Xiangqi table:
 * walnut/brass frame, crisp yellow wooden chessboard, 3D carved wooden pieces,
 * selection lift + legal dot/capture markers, last-move highlights, pulsing check halo,
 * and 7-tick smooth/cannon-arc move & capture shake animations.
 */
public class XiangqiTableRenderer implements BlockEntityRenderer<XiangqiTableBlockEntity> {

    private static final int WALNUT = 0x87452d;
    private static final int DARK_WALNUT = 0x5c2e1e;
    private static final int BRASS = 0xe9b964;
    private static final int LEATHER = 0x492324;
    private static final int BOARD_FRAME = 0xa86b38;
    private static final int GRID_INK = 0x2b180b;
    private static final int WHITE = 0xffffff;
    private static final int SELECT_GOLD = 0xffe066;
    private static final int HOVER_GLOW = 0xfff3b8;
    private static final int LEGAL_JADE = 0x3ce094;
    private static final int CAPTURE_CRIMSON = 0xe83b35;
    private static final int CHECK_RED = 0xff3028;

    private static final Identifier TEX_WALNUT = BallSportsMod.id("textures/card/walnut.png");
    private static final Identifier TEX_GRAIN = BallSportsMod.id("textures/card/grain.png");
    private static final Identifier TEX_BOARD = BallSportsMod.id("textures/xiangqi/board.png");
    private static final Identifier TEX_PIECE_SIDE = BallSportsMod.id("textures/xiangqi/piece_side.png");
    private static final Identifier[] PIECE_TEXTURES = new Identifier[15];

    static {
        for (int p : XiangqiPiece.allFourteenPieces()) {
            int slot = XiangqiPiece.slotOf(p);
            String path = XiangqiPiece.texturePath(p);
            if (slot >= 0 && slot < PIECE_TEXTURES.length && path != null) {
                PIECE_TEXTURES[slot] = BallSportsMod.id(path);
            }
        }
    }

    public static Identifier pieceTexture(int piece) {
        int slot = XiangqiPiece.slotOf(piece);
        return (slot >= 0 && slot < PIECE_TEXTURES.length) ? PIECE_TEXTURES[slot] : null;
    }

    public XiangqiTableRenderer(BlockEntityRendererFactory.Context context) {
    }

    @Override
    public boolean rendersOutsideBoundingBox(XiangqiTableBlockEntity table) {
        return false;
    }

    @Override
    public int getRenderDistance() {
        return 96;
    }

    @Override
    public void render(XiangqiTableBlockEntity table, float delta, MatrixStack matrices,
                       VertexConsumerProvider buffers, int light, int overlay) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int localSeat = mc != null && mc.player != null ? table.seatOf(mc.player.getUuid()) : -1;
        boolean participant = localSeat >= 0;
        BlockPos pos = table.getPos();
        boolean showOverlay = TableRenderCulling.shouldRenderOverlay(pos, TableRenderCulling.TableKind.XIANGQI, participant);
        boolean showDetail = TableRenderCulling.shouldRenderDetail(pos, TableRenderCulling.TableKind.XIANGQI, participant);
        if (showOverlay) {
            io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.draw(table.pause.waiting(), matrices, buffers);
        }
        matrices.push();
        matrices.translate(0.5D, 0.0D, 0.5D);
        Direction front = Direction.SOUTH;
        if (table.getCachedState().contains(Properties.HORIZONTAL_FACING)) {
            front = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        }
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -Math.atan2(front.getOffsetX(), -front.getOffsetZ())));

        Mesh m = new Mesh(matrices, buffers, light);
        m.distant = !showDetail;
        for (int i = 0; i < STATIC_VERTICES.size(); i++) STATIC_VERTICES.get(i).accept(m);

        if (showDetail) {
            long worldTime = table.getWorld() != null ? table.getWorld().getTime() : 0L;
            renderBoardOverlaysAndPieces(m, table, localSeat, showOverlay, worldTime, delta);
        }
        matrices.pop();
    }

    // Capture only local coordinates. Light, transforms and buffers belong to the current frame.
    private static final java.util.List<java.util.function.Consumer<Mesh>> STATIC_VERTICES = bake();

    private static java.util.List<java.util.function.Consumer<Mesh>> bake() {
        Mesh m = new Mesh(null, null, 0);
        m.vertices = new java.util.ArrayList<>();
        renderTableBase(m);
        renderChairs(m);
        renderBoardSurface(m);
        renderBoardGridLines3D(m);

        return m.vertices;
    }

    private static void renderTableBase(Mesh m) {
        m.use(TEX_WALNUT);
        // Compact low-profile Xiangqi table (1.32W x 1.40D x 0.52H, strictly below board surface 0.535)
        m.box(0.0, 0.0, 0.0, 0.52, 0.06, 0.52, LEATHER);
        m.box(0.0, 0.06, 0.0, 0.46, 0.025, 0.46, BRASS);
        m.box(0.0, 0.085, 0.0, 0.36, 0.315, 0.36, WALNUT);
        m.box(0.0, 0.36, 0.0, 0.86, 0.04, 0.86, DARK_WALNUT);

        double[] lx = {-0.54, 0.54};
        double[] lz = {-0.58, 0.58};
        for (int ix = 0; ix < 2; ix++) {
            for (int iz = 0; iz < 2; iz++) {
                m.box(lx[ix], 0.0, lz[iz], 0.11, 0.06, 0.11, BRASS);
                m.box(lx[ix], 0.06, lz[iz], 0.095, 0.36, 0.095, WALNUT);
            }
        }

        m.box(0.0, 0.40, 0.0, 1.24, 0.06, 1.32, DARK_WALNUT);
        m.box(0.0, 0.46, 0.0, XiangqiVfx.TABLE_WIDTH, 0.02, XiangqiVfx.TABLE_DEPTH, BRASS);
        m.use(TEX_GRAIN);
        m.box(0.0, 0.48, 0.0, 1.28, 0.04, 1.36, WALNUT);
        m.box(0.0, 0.520, 0.0, 1.08, 0.006, 1.20, BOARD_FRAME);
        m.box(0.0, 0.520, 0.0, 1.02, 0.007, 1.14, BRASS);
        // Raised board base slab strictly 0.001 below BOARD_SURFACE_Y to prevent Z-fighting
        m.box(0.0, 0.527, 0.0, XiangqiVfx.BOARD_WIDTH, 0.007, XiangqiVfx.BOARD_DEPTH, BOARD_FRAME);
    }

    private static void renderChairs(Mesh m) {
        double[] zOffsets = {XiangqiSeatEntity.SEAT_RADIUS, -XiangqiSeatEntity.SEAT_RADIUS};
        for (int i = 0; i < 2; i++) {
            double z = zOffsets[i];
            double backSign = i == 0 ? 1.0 : -1.0;
            int cushionColor = i == 0 ? 0x7c2020 : 0x1f2b38;
            m.use(TEX_WALNUT);
            m.box(-0.19, 0.0, z - 0.145, 0.06, 0.41, 0.06, WALNUT);
            m.box(0.19, 0.0, z - 0.145, 0.06, 0.41, 0.06, WALNUT);
            m.box(-0.19, 0.0, z + 0.145, 0.06, 0.41, 0.06, WALNUT);
            m.box(0.19, 0.0, z + 0.145, 0.06, 0.41, 0.06, WALNUT);
            m.box(0.0, 0.41, z, 0.48, 0.06, 0.38, DARK_WALNUT);
            m.box(0.0, 0.47, z, 0.42, 0.03, 0.32, cushionColor);
            double bz = z + backSign * 0.175;
            m.box(-0.18, 0.47, bz, 0.055, 0.45, 0.055, WALNUT);
            m.box(0.18, 0.47, bz, 0.055, 0.45, 0.055, WALNUT);
            m.box(0.0, 0.83, bz, 0.44, 0.085, 0.055, WALNUT);
            m.box(0.0, 0.65, bz, 0.28, 0.15, 0.035, BRASS);
        }
    }

    private static void renderBoardSurface(Mesh m) {
        m.use(TEX_BOARD);
        m.top(0.0, XiangqiVfx.BOARD_SURFACE_Y, 0.0, XiangqiVfx.BOARD_WIDTH, XiangqiVfx.BOARD_DEPTH, WHITE);
    }

    private static void renderBoardGridLines3D(Mesh m) {
        double y = XiangqiVfx.BOARD_GRID_Y;
        double hw = 0.0028D;
        double outerHw = 0.0040D;
        double pad = 0.018D;
        double left = cellX(0);
        double right = cellX(8);
        double nearZ = cellZ(0);
        double farZ = cellZ(9);
        double riverNear = cellZ(4);
        double riverFar = cellZ(5);

        m.use(TEX_GRAIN);
        // Outer double frame
        m.lineQuad(left - pad, nearZ + pad, right + pad, nearZ + pad, y, outerHw, GRID_INK);
        m.lineQuad(left - pad, farZ - pad, right + pad, farZ - pad, y, outerHw, GRID_INK);
        m.lineQuad(left - pad, farZ - pad, left - pad, nearZ + pad, y, outerHw, GRID_INK);
        m.lineQuad(right + pad, farZ - pad, right + pad, nearZ + pad, y, outerHw, GRID_INK);

        // 10 horizontal rank lines
        for (int row = 0; row < XiangqiBoard.ROWS; row++) {
            double z = cellZ(row);
            m.lineQuad(left, z, right, z, y, hw, GRID_INK);
        }
        // 9 vertical file lines (cols 1..7 stop cleanly at Chu-Han river banks)
        for (int col = 0; col < XiangqiBoard.COLS; col++) {
            double x = cellX(col);
            if (col == 0 || col == 8) {
                m.lineQuad(x, farZ, x, nearZ, y, hw, GRID_INK);
            } else {
                m.lineQuad(x, riverNear, x, nearZ, y, hw, GRID_INK);
                m.lineQuad(x, farZ, x, riverFar, y, hw, GRID_INK);
            }
        }
        // Both palaces' X-diagonals
        double x3 = cellX(3);
        double x5 = cellX(5);
        m.lineQuad(x3, cellZ(0), x5, cellZ(2), y, hw, GRID_INK);
        m.lineQuad(x5, cellZ(0), x3, cellZ(2), y, hw, GRID_INK);
        m.lineQuad(x3, cellZ(7), x5, cellZ(9), y, hw, GRID_INK);
        m.lineQuad(x5, cellZ(7), x3, cellZ(9), y, hw, GRID_INK);
    }

    private static double cellX(double col) {
        return (col - 4.0D) * XiangqiVfx.CELL_STEP_X;
    }

    private static double cellZ(double row) {
        return (4.5D - row) * XiangqiVfx.CELL_STEP_Z;
    }

    private static void renderBoardOverlaysAndPieces(Mesh m, XiangqiTableBlockEntity table, int localSeat,
                                                     boolean showOverlay, long worldTime, float delta) {
        XiangqiBoard board = table.board();
        BlockPos pos = table.getPos();
        double stepX = XiangqiVfx.CELL_STEP_X;
        double stepZ = XiangqiVfx.CELL_STEP_Z;
        double r = Math.min(stepX, stepZ) * 0.46D;
        double h = 0.032D;
        double baseY = XiangqiVfx.BOARD_TOP_Y;
        double overlayY = XiangqiVfx.BOARD_GRID_Y + 0.0012D;

        int fromCol = board.lastFromCol();
        int fromRow = board.lastFromRow();
        int toCol = board.lastToCol();
        int toRow = board.lastToRow();

        // 1. Last move origin & destination rings
        m.use(TEX_GRAIN);
        if (showOverlay && fromCol >= 0 && fromRow >= 0 && toCol >= 0 && toRow >= 0) {
            m.ringFlat(cellX(fromCol), overlayY, cellZ(fromRow), r * 0.78D, r * 0.96D, BRASS, 16);
            m.ringFlat(cellX(toCol), overlayY, cellZ(toRow), r * 0.88D, r * 1.08D, SELECT_GOLD, 16);
        }

        // 2. Check warning pulse around threatened General
        if (showOverlay && board.isOngoing() && board.isInCheck(board.turn())) {
            int gIdx = board.generalIndex(board.turn());
            if (gIdx >= 0) {
                int gc = XiangqiMove.colOf(gIdx);
                int gr = XiangqiMove.rowOf(gIdx);
                double pulse = 0.5D + 0.5D * Math.sin((worldTime + delta) * 0.28D);
                int glowColor = blend(CHECK_RED, SELECT_GOLD, pulse);
                double rr = r * (1.02D + 0.14D * pulse);
                m.ringFlat(cellX(gc), overlayY + 0.0005D, cellZ(gr), r * 0.86D, rr, glowColor, 20);
            }
        }

        // 3. Server-synced selection (all clients see lifted piece) & local hover pointer + legal markers
        int selSeat = table.selectedSeat();
        int selCol = table.selectedCol();
        int selRow = table.selectedRow();
        int selPiece = (selCol >= 0 && selRow >= 0) ? board.pieceAt(selCol, selRow) : XiangqiPiece.EMPTY;
        boolean hasSyncedSelection = table.playing() && board.isOngoing()
                && selSeat >= 0 && selCol >= 0 && selRow >= 0
                && !XiangqiPiece.isEmpty(selPiece) && XiangqiPiece.sideOf(selPiece).id == selSeat;
        float rawLiftProg = hasSyncedSelection ? table.selectLiftProgress(worldTime, delta) : 0.0F;
        double smoothLift = rawLiftProg * rawLiftProg * (3.0D - 2.0D * rawLiftProg);

        int hovCol = showOverlay ? XiangqiClientState.hoveredCol(pos) : -1;
        int hovRow = showOverlay ? XiangqiClientState.hoveredRow(pos) : -1;
        boolean showHover = showOverlay && localSeat >= 0 && table.playing() && board.isOngoing() && hovCol >= 0 && hovRow >= 0;

        if (showHover) {
            m.ringFlat(cellX(hovCol), overlayY + 0.0003D, cellZ(hovRow), r * 0.90D, r * 1.08D, HOVER_GLOW, 16);
        }

        if (showOverlay && hasSyncedSelection) {
            m.ringFlat(cellX(selCol), overlayY + 0.0007D, cellZ(selRow), r * 0.92D, r * 1.15D, SELECT_GOLD, 20);
            if (selSeat == localSeat) {
                XiangqiClientState.ensureLegalTargets(pos, board, selCol, selRow);
                for (int row = 0; row < XiangqiBoard.ROWS; row++) {
                    for (int col = 0; col < XiangqiBoard.COLS; col++) {
                        if (!XiangqiClientState.isLegalTarget(pos, col, row)) {
                            continue;
                        }
                        double cx = cellX(col);
                        double cz = cellZ(row);
                        int targetPiece = board.pieceAt(col, row);
                        if (XiangqiPiece.isEmpty(targetPiece)) {
                            m.diskColor(cx, overlayY + 0.0010D, cz, r * 0.34D, LEGAL_JADE, 12);
                            m.diskColor(cx, overlayY + 0.0013D, cz, r * 0.16D, SELECT_GOLD, 10);
                        } else {
                            m.ringFlat(cx, overlayY + 0.0010D, cz, r * 0.88D, r * 1.16D, CAPTURE_CRIMSON, 18);
                        }
                    }
                }
            }
        }

        // 4. Smooth movement animation state (last move interpolating across 7 ticks)
        float rawProg = table.moveAnimProgress(worldTime, delta);
        boolean animating = rawProg < 1.0F && fromCol >= 0 && fromRow >= 0 && toCol >= 0 && toRow >= 0;
        double smoothT = rawProg * rawProg * (3.0D - 2.0D * rawProg);

        // Render vanishing/shaking captured piece briefly during first half of capture animation
        if (animating && !XiangqiPiece.isEmpty(table.lastCapturedPiece()) && rawProg < 0.55F) {
            double fade = 1.0D - (rawProg / 0.55D);
            double jitterX = Math.sin(rawProg * 40.0D) * 0.008D * fade;
            double scaleR = r * (0.65D + 0.35D * fade);
            double cy = baseY + 0.002D;
            drawPiece3D(m, table.lastCapturedPiece(), cellX(toCol) + jitterX, cy, cellZ(toRow), scaleR, h * fade);
        }

        // 5. Render all pieces on board
        for (int row = 0; row < XiangqiBoard.ROWS; row++) {
            for (int col = 0; col < XiangqiBoard.COLS; col++) {
                int piece = board.pieceAt(col, row);
                if (XiangqiPiece.isEmpty(piece)) {
                    continue;
                }
                double px = cellX(col);
                double pz = cellZ(row);
                double py = baseY;

                if (animating && col == toCol && row == toRow) {
                    double sx = cellX(fromCol);
                    double sz = cellZ(fromRow);
                    px = sx + (px - sx) * smoothT;
                    pz = sz + (pz - sz) * smoothT;
                    double arc = table.lastWasCannon() ? 0.14D : 0.055D;
                    py += Math.sin(smoothT * Math.PI) * arc;
                } else if (hasSyncedSelection && col == selCol && row == selRow) {
                    double bob = 0.004D * Math.sin((worldTime + delta) * 0.24D);
                    py += 0.12D * smoothLift + bob;
                }

                drawPiece3D(m, piece, px, py, pz, r, h);
            }
        }

        // 6. Crisp 3D floating hover pointer above aimed cell
        if (showHover) {
            boolean hoveringLifted = hasSyncedSelection && hovCol == selCol && hovRow == selRow;
            boolean legalHover = hasSyncedSelection && selSeat == localSeat
                    && XiangqiClientState.isLegalTarget(pos, hovCol, hovRow);
            int ptrColor = legalHover ? LEGAL_JADE : HOVER_GLOW;
            double hoverBob = 0.012D * Math.sin((worldTime + delta) * 0.26D);
            double tipY = baseY + (hoveringLifted ? (0.12D * smoothLift + h + 0.075D)
                    : (XiangqiPiece.isEmpty(board.pieceAt(hovCol, hovRow)) ? 0.075D : h + 0.075D)) + hoverBob;
            m.use(TEX_GRAIN);
            m.pointerDiamond(cellX(hovCol), tipY, cellZ(hovRow), 0.026D, 0.055D, ptrColor);
        }
    }

    private static void drawPiece3D(Mesh m, int piece, double px, double py, double pz, double r, double h) {
        m.use(TEX_PIECE_SIDE);
        m.cylinderSide(px, pz, r, py, py + h, WHITE);
        Identifier faceTex = pieceTexture(piece);
        if (faceTex != null) {
            m.use(faceTex);
            boolean flip = XiangqiPiece.isBlack(piece);
            m.diskTop(px, py + h + 0.0005D, pz, r, flip);
        }
    }

    private static int blend(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static final class Mesh {
        private final MatrixStack matrices;
        private final VertexConsumerProvider buffers;
        private final int light;
        private VertexConsumer out;
        private Identifier current;
        private boolean distant;
        private java.util.List<java.util.function.Consumer<Mesh>> vertices;

        Mesh(MatrixStack matrices, VertexConsumerProvider buffers, int light) {
            this.matrices = matrices;
            this.buffers = buffers;
            this.light = light;
        }

        void use(Identifier tex) {
            if (tex.equals(current)) {
                return;
            }
            current = tex;
            if (vertices != null) {
                vertices.add(mesh -> mesh.use(tex));
                return;
            }
            out = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        }

        void point(double x, double y, double z, int c, float u, float v, float nx, float ny, float nz) {
            if (vertices != null) {
                vertices.add(mesh -> mesh.point(x, y, z, c, u, v, nx, ny, nz));
                return;
            }
            MatrixStack.Entry entry = matrices.peek();
            // Board and pieces follow the sampled light of the table position; a packed full-bright
            // value turned the whole set into a glowing slab under Iris/Oculus shaders.
            out.vertex(entry.getPositionMatrix(), (float) x, (float) y, (float) z)
                    .color((c >> 16) & 255, (c >> 8) & 255, c & 255, 255)
                    .texture(u, v)
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(light)
                    .normal(entry.getNormalMatrix(), nx, ny, nz)
                    .next();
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

        void lineQuad(double x1, double z1, double x2, double z2, double y, double halfWidth, int c) {
            double dx = x2 - x1;
            double dz = z2 - z1;
            double len = Math.hypot(dx, dz);
            if (len < 1.0E-6) {
                return;
            }
            double px = (-dz / len) * halfWidth;
            double pz = (dx / len) * halfWidth;
            double capX = (dx / len) * halfWidth;
            double capZ = (dz / len) * halfWidth;
            point(x1 - capX - px, y, z1 - capZ - pz, c, 0.25F, 0.25F, 0.0F, 1.0F, 0.0F);
            point(x1 - capX + px, y, z1 - capZ + pz, c, 0.25F, 0.75F, 0.0F, 1.0F, 0.0F);
            point(x2 + capX + px, y, z2 + capZ + pz, c, 0.75F, 0.75F, 0.0F, 1.0F, 0.0F);
            point(x2 + capX - px, y, z2 + capZ - pz, c, 0.75F, 0.25F, 0.0F, 1.0F, 0.0F);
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

        void ringFlat(double cx, double y, double cz, double rIn, double rOut, int c, int segs) {
            for (int i = 0; i < segs; i++) {
                double a = (i * 2.0 * Math.PI) / segs;
                double b = ((i + 1) * 2.0 * Math.PI) / segs;
                double sa = Math.sin(a), ca = Math.cos(a);
                double sb = Math.sin(b), cb = Math.cos(b);
                point(cx + sa * rIn, y, cz + ca * rIn, c, 0.25F, 0.25F, 0.0F, 1.0F, 0.0F);
                point(cx + sb * rIn, y, cz + cb * rIn, c, 0.75F, 0.25F, 0.0F, 1.0F, 0.0F);
                point(cx + sb * rOut, y, cz + cb * rOut, c, 0.75F, 0.75F, 0.0F, 1.0F, 0.0F);
                point(cx + sa * rOut, y, cz + ca * rOut, c, 0.25F, 0.75F, 0.0F, 1.0F, 0.0F);
            }
        }

        void diskColor(double cx, double y, double cz, double r, int c, int segs) {
            for (int i = 0; i < segs; i++) {
                double a = (i * 2.0 * Math.PI) / segs;
                double b = ((i + 1) * 2.0 * Math.PI) / segs;
                point(cx, y, cz, c, 0.5F, 0.5F, 0.0F, 1.0F, 0.0F);
                point(cx + Math.sin(a) * r, y, cz + Math.cos(a) * r, c, 0.5F, 0.5F, 0.0F, 1.0F, 0.0F);
                point(cx + Math.sin(b) * r, y, cz + Math.cos(b) * r, c, 0.5F, 0.5F, 0.0F, 1.0F, 0.0F);
                point(cx, y, cz, c, 0.5F, 0.5F, 0.0F, 1.0F, 0.0F);
            }
        }

        void cylinderSide(double cx, double cz, double r, double bottom, double top, int c) {
            int segs = distant ? 8 : 16;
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
            int segs = distant ? 8 : 16;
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

        void pointerDiamond(double cx, double tipY, double cz, double r, double height, int c) {
            double midY = tipY + height * 0.52D;
            double topY = tipY + height;
            double[] ox = {0.0D, r, 0.0D, -r};
            double[] oz = {r, 0.0D, -r, 0.0D};
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) & 3;
                float nx = (float) ((ox[i] + ox[j]) * 0.5D / Math.max(0.001D, r));
                float nz = (float) ((oz[i] + oz[j]) * 0.5D / Math.max(0.001D, r));
                point(cx, tipY, cz, c, 0.5F, 0.5F, nx, -0.5F, nz);
                point(cx + ox[i], midY, cz + oz[i], c, 0.25F, 0.25F, nx, -0.5F, nz);
                point(cx + ox[j], midY, cz + oz[j], c, 0.75F, 0.25F, nx, -0.5F, nz);
                point(cx, tipY, cz, c, 0.5F, 0.5F, nx, -0.5F, nz);

                point(cx + ox[i], midY, cz + oz[i], c, 0.25F, 0.25F, nx, 0.5F, nz);
                point(cx, topY, cz, WHITE, 0.5F, 0.75F, nx, 0.5F, nz);
                point(cx + ox[j], midY, cz + oz[j], c, 0.75F, 0.25F, nx, 0.5F, nz);
                point(cx + ox[i], midY, cz + oz[i], c, 0.25F, 0.25F, nx, 0.5F, nz);
            }
        }
    }
}
