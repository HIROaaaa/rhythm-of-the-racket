package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.core.client.TableRenderCulling;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongSameTileMatcher;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3D 实体全自动麻将桌合批渲染器：
 * - 整桌顶框高度 1.0F（绒布面 0.968F），四向中式轻奢座椅联动抬高；
 * - 洗牌动画：中央盖板向上升起（绝不下沉进桌体）露出收牌缝隙后平稳合拢；
 * - 升牌动画：4 块独立可动绿绒升牌挡板下沉开槽露出深色内凹槽腔，再托升牌墙平稳锁平；
 * - 联机可见立牌平滑抬起插值：支持四家瞄准/选牌（含 AI 出牌前挑牌）微倾抬起同步展示；
 * - 零共面防闪烁 + NeoForge 大包围盒 + 桌面空气格稳定光照采样。
 */
public class MahjongTableRenderer implements BlockEntityRenderer<MahjongTableBlockEntity> {

    private static final float FELT_Y = MahjongTableLayout.FELT_TOP_Y;
    private static final float TW = MahjongTableLayout.TILE_W;
    private static final float TH = MahjongTableLayout.TILE_H;
    private static final float TD = MahjongTableLayout.TILE_D;

    private static final Map<BlockPos, ClientAnimTracker> ANIM_TRACKERS =
        new ConcurrentHashMap<BlockPos, ClientAnimTracker>();

    public static void clearAnimations() { ANIM_TRACKERS.clear(); }

    private static final class ClientAnimTracker {
        int lastSeq = -1;
        long flightStartMs = 0L;
        long discardShowStartMs = 0L;
        int shownDiscardSeat = -1;
        int shownDiscardTile = -1;
        TableAnimState lastState = TableAnimState.IDLE;
        float maxProgress = 0.0F;
        final float[][] tileLift = new float[4][14];
        final float[][] riverMatchLift = new float[4][36];
        final float[][] meldMatchLift = new float[4][20];
        long lastFrameMs = System.currentTimeMillis();
    }

    private final TextRenderer textRenderer;

    public MahjongTableRenderer(BlockEntityRendererFactory.Context ctx) {
        this.textRenderer = ctx.getTextRenderer();
    }

    @Override
    public boolean rendersOutsideBoundingBox(MahjongTableBlockEntity blockEntity) {
        return false;
    }

    @Override
    public int getRenderDistance() {
        return 96;
    }

    public Box getRenderBoundingBox(MahjongTableBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getPos();
        return new Box(
            pos.getX() - 2.6D,
            pos.getY() - 0.1D,
            pos.getZ() - 2.6D,
            pos.getX() + 3.6D,
            pos.getY() + 2.6D,
            pos.getZ() + 3.6D
        );
    }

    @Override
    public void render(MahjongTableBlockEntity entity,
                       float tickDelta,
                       MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers,
                       int packedLight,
                       int overlay) {
        BlockPos tablePos = entity.getPos();
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        boolean participant = view != null && view.getViewerSeat() >= 0;
        boolean showOverlay = TableRenderCulling.shouldRenderOverlay(tablePos, TableRenderCulling.TableKind.MAHJONG, participant);
        boolean showDetail = TableRenderCulling.shouldRenderDetail(tablePos, TableRenderCulling.TableKind.MAHJONG, participant);
        if (showOverlay && view != null) {
            io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.draw(view.waiting, matrices, vertexConsumers);
        }
        int light = resolveStableTableLight(entity, packedLight);

        ClientAnimTracker tracker = trackerFor(tablePos);
        long nowMs = System.currentTimeMillis();
        float frameDt = Math.max(0.001F, Math.min(0.05F, (nowMs - tracker.lastFrameMs) / 1000.0F));
        tracker.lastFrameMs = nowMs;

        TableAnimState animState = view != null ? view.getAnimState() : TableAnimState.IDLE;
        float animProg = resolveMonotonicAnimProgress(tracker, view, animState);

        VertexConsumer opaqueVc = vertexConsumers.getBuffer(
            RenderLayer.getEntityCutoutNoCull(MahjongTileAtlas.ATLAS_TEXTURE));

        matrices.push();
        matrices.translate(0.5F, 0.0F, 0.5F);

        // 1. 机箱、底座立柱、红木外框、深色升牌暗槽与四块静态绿绒布
        renderAutomaticTableBody(matrices, opaqueVc, light);

        // 2. 四向宽大豪华单人皮质沙发椅（坐垫前探贴桌、靠背高挑外延）
        renderFourPhysicalChairs(matrices, opaqueVc, light);

        // 3. 中央盖板与骰盘：SHUFFLING 期间向上升起（+0.088F），绝对不向下沉入桌体
        float consoleOffsetY = computeConsoleRiseOffset(animState, animProg);
        boolean consoleHovered = showOverlay && MahjongCrosshairController.isConsoleHovered(tablePos);
        renderCenterConsoleAndDiceOpaque(matrices, opaqueVc, light, view, animState, animProg, consoleOffsetY, consoleHovered, showDetail);

        // 4. 4 块可动升牌挡板（开槽下沉 -> 托升牌墙 -> 锁平）
        float palletOffsetY = computePalletOffset(animState, animProg);
        float palletScale = computePalletWidthScale(animState, animProg);
        renderElevatorPallets(matrices, opaqueVc, light, palletOffsetY, palletScale);

        if (showDetail) {
            // 洗牌聚拢残牌动画（非首次空桌开局时展示向中心槽汇入）
            if (animState == TableAnimState.SHUFFLING && view != null && view.getAnimDurationTicks() > 20) {
                renderShufflingInwardTiles(matrices, opaqueVc, light, animProg);
            }

            if (view == null || view.getPhase() == GamePhase.INIT || view.getPhase() == GamePhase.SKILL_SELECT) {
                // 未开局/刚落座/旁观走进房间时也立即完整展示四面 136 张备战牌墙，绝不渲染空白绿布桌
                for (int s = 0; s < 4; s++) {
                    matrices.push();
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));
                    renderWallStack(matrices, opaqueVc, light, 34, palletOffsetY);
                    if (view != null) renderMelds(matrices, opaqueVc, light, tracker, frameDt, view, s, -1);
                    matrices.pop();
                }
            } else {
                float flightProgress = resolveDiscardFlightProgress(tracker, view);
                GamePhase phase = view.getPhase();
                boolean showdown = (phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU);
                int matchTileId = (!showOverlay || showdown || animState.isAnimatingStart())
                    ? -1
                    : MahjongCrosshairController.getSelectedHighlightTileId(tablePos, view);

                float wallRaiseY = palletOffsetY;
                boolean showWalls = (animState != TableAnimState.SHUFFLING) && !(animState == TableAnimState.WALL_RISING && animProg < 0.25F);
                float dealProgress = computeDealProgress(animState, animProg);

                int totalWall = view.getRemainingWallTiles();
                int[] wallPerSide = distributeWallCounts(totalWall);

                for (int s = 0; s < 4; s++) {
                    matrices.push();
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));

                    if (showWalls) {
                        renderWallStack(matrices, opaqueVc, light, wallPerSide[s], wallRaiseY);
                    }

                    if (dealProgress > 0.001F) {
                        renderClosedHand(matrices, opaqueVc, light, tracker, frameDt, tablePos, view, s, showdown, dealProgress);
                    }

                    renderMelds(matrices, opaqueVc, light, tracker, frameDt, view, s, matchTileId);
                    renderRiver(matrices, opaqueVc, light, tracker, frameDt, view, s, flightProgress, matchTileId);

                    if (s == view.getDealerSeat()) {
                        drawSolidBox(matrices, opaqueVc, light,
                            MahjongTableLayout.DEALER_BADGE_LOCAL_X,
                            FELT_Y + 0.003F,
                            MahjongTableLayout.DEALER_BADGE_LOCAL_Z,
                            MahjongTableLayout.DEALER_BADGE_SIZE,
                            0.014F,
                            MahjongTableLayout.DEALER_BADGE_SIZE,
                            MahjongTileAtlas.CELL_DEALER_BADGE, MahjongTileAtlas.CELL_BRASS_GOLD, 255, 255, 255);
                    }
                    if (view.isRiichi(s)) {
                        drawSolidBox(matrices, opaqueVc, light, 0.0F, FELT_Y + 0.003F, 0.200F, 0.21F, 0.012F, 0.028F,
                            MahjongTileAtlas.CELL_RIICHI_STICK, MahjongTileAtlas.CELL_SIDE, 255, 255, 255);
                    }
                    if (showOverlay && !showdown && !animState.isAnimatingStart()) {
                        if (s == view.getCurrentSeat()) {
                            drawSolidBox(matrices, opaqueVc, light, 0.0F, FELT_Y + 0.003F, 0.174F, 0.29F, 0.006F, 0.014F,
                                MahjongTileAtlas.CELL_BRASS_GOLD, MahjongTileAtlas.CELL_BRASS_GOLD, 255, 232, 118);
                        }
                        if (!view.isRiichi(s) && view.isSeatTenpai(s)) {
                            drawSolidBox(matrices, opaqueVc, light,
                                MahjongTableLayout.TENPAI_BAR_LOCAL_X,
                                FELT_Y + 0.003F,
                                MahjongTableLayout.TENPAI_BAR_LOCAL_Z,
                                MahjongTableLayout.TENPAI_BAR_W,
                                0.008F,
                                MahjongTableLayout.TENPAI_BAR_D,
                                MahjongTileAtlas.CELL_BLANK, MahjongTileAtlas.CELL_CONSOLE_METAL, 88, 232, 200);
                        }
                    }

                    matrices.pop();
                }
            }
        }

        // 5. 半透明通道：亚克力骰罩 + 本地准心瞄准高光框
        VertexConsumer transVc = vertexConsumers.getBuffer(
            RenderLayer.getEntityTranslucent(MahjongTileAtlas.ATLAS_TEXTURE));
        renderCenterGlassCoverTranslucent(matrices, transVc, light, consoleOffsetY, consoleHovered);
        if (showOverlay && showDetail && view != null && view.getPhase() != GamePhase.INIT && !animState.isAnimatingStart()) {
            renderCrosshairHighlightShellTranslucent(matrices, transVc, light, tracker, tablePos, view);
            renderSameTileMatchShellsTranslucent(matrices, transVc, tracker, view);
        }

        matrices.pop();

        if (!showOverlay) return;
        if (view == null || view.getPhase() == GamePhase.INIT) {
            renderCenterLabel(matrices, vertexConsumers, light, tablePos, view,
                "点击中央按骰开局 · 点击座椅入座", 0xFFF3E2A2, FELT_Y + 0.088F);
        } else {
            String centerText = view.getPhase() == GamePhase.SKILL_SELECT
                ? net.minecraft.text.Text.translatable("skill.ballsports.mahjong.select_title").getString()
                : animState.isAnimatingStart()
                ? animBannerText(animState, view.getDice1(), view.getDice2())
                : ("余" + view.getRemainingWallTiles() + (view.getPot() > 0 ? " · 供托" + view.getPot() : ""));
            renderCenterLabel(matrices, vertexConsumers, light, tablePos, view,
                centerText, 0xFFF3E2A2, FELT_Y + 0.085F + consoleOffsetY);
        }
        renderSeatEdgeLabels(matrices, vertexConsumers, light, tablePos, view);

        // 6. 他家出牌前方空中放大 3D 展示（严格仅对非出牌者与旁观者可见，绝不遮挡出牌者自己）
        if (view != null && view.getPhase() != GamePhase.INIT && !animState.isAnimatingStart()) {
            renderFloatingDiscardShowcase(matrices, vertexConsumers, tracker, tablePos, view);
        }
    }

    private static int resolveStableTableLight(MahjongTableBlockEntity entity, int packedLight) {
        if (entity.getWorld() == null) {
            return packedLight;
        }
        int aboveLight = WorldRenderer.getLightmapCoordinates(entity.getWorld(), entity.getPos().up());
        int blockL = Math.max(
            LightmapTextureManager.getBlockLightCoordinates(packedLight),
            LightmapTextureManager.getBlockLightCoordinates(aboveLight)
        );
        int skyL = Math.max(
            LightmapTextureManager.getSkyLightCoordinates(packedLight),
            LightmapTextureManager.getSkyLightCoordinates(aboveLight)
        );
        return LightmapTextureManager.pack(Math.max(4, blockL), skyL);
    }

    private static ClientAnimTracker trackerFor(BlockPos pos) {
        ClientAnimTracker t = ANIM_TRACKERS.get(pos);
        if (t == null) {
            t = new ClientAnimTracker();
            ANIM_TRACKERS.put(pos, t);
        }
        return t;
    }

    private static float resolveMonotonicAnimProgress(ClientAnimTracker tr, MahjongClientView view, TableAnimState state) {
        if (view == null) {
            return 1.0F;
        }
        float p = view.getSmoothAnimProgress();
        if (state != tr.lastState) {
            tr.lastState = state;
            tr.maxProgress = p;
        } else if (p > tr.maxProgress) {
            tr.maxProgress = p;
        }
        return tr.maxProgress;
    }

    private static float resolveDiscardFlightProgress(ClientAnimTracker tracker, MahjongClientView view) {
        int seq = view.getActionEventSeq();
        GamePhase phase = view.getPhase();
        if (phase == GamePhase.INIT || phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU || view.getAnimState().isAnimatingStart()) {
            tracker.discardShowStartMs = 0L;
            tracker.shownDiscardSeat = -1;
            tracker.shownDiscardTile = -1;
        }
        if (seq != tracker.lastSeq) {
            tracker.lastSeq = seq;
            int evt = view.getLastEventTypeOrdinal();
            if ((evt == ActionType.DISCARD.ordinal() || evt == ActionType.RIICHI.ordinal())
                && view.getLastDiscardSeat() >= 0
                && view.getLastDiscardTile() >= 0) {
                long now = System.currentTimeMillis();
                tracker.flightStartMs = now;
                tracker.discardShowStartMs = now;
                tracker.shownDiscardSeat = view.getLastDiscardSeat();
                tracker.shownDiscardTile = view.getLastDiscardTile();
            } else {
                tracker.flightStartMs = 0L;
                if (evt != ActionType.DRAW.ordinal() && evt != ActionType.PASS.ordinal()) {
                    tracker.discardShowStartMs = 0L;
                    tracker.shownDiscardSeat = -1;
                    tracker.shownDiscardTile = -1;
                }
            }
        }
        if (tracker.flightStartMs <= 0L) {
            return 1.0F;
        }
        long dt = System.currentTimeMillis() - tracker.flightStartMs;
        if (dt >= 230L) {
            return 1.0F;
        }
        return Math.max(0.0F, dt / 230.0F);
    }

    private static String animBannerText(TableAnimState st, int d1, int d2) {
        if (st == TableAnimState.SHUFFLING) return "盖板收牌洗牌中...";
        if (st == TableAnimState.WALL_RISING) return "开槽升牌中...";
        if (st == TableAnimState.DICE_ROLLING) return "掷骰中...";
        if (st == TableAnimState.DEALING) return "点数 " + d1 + "+" + d2 + "=" + (d1 + d2) + " 发牌中";
        return "";
    }

    /**
     * 洗牌阶段（SHUFFLING）中央盖板平稳向上升起露槽，绝不向下沉入桌体！
     * 0..20% 升起至 +0.088F -> 20..80% 保持升起 -> 80..100% 平稳回落至 0.0F。
     */
    private static float computeConsoleRiseOffset(TableAnimState st, float p) {
        if (st != TableAnimState.SHUFFLING) {
            return 0.0F;
        }
        if (p < 0.20F) {
            return 0.088F * easeOutCubic(p / 0.20F);
        }
        if (p <= 0.80F) {
            return 0.088F;
        }
        return 0.088F * (1.0F - easeOutCubic((p - 0.80F) / 0.20F));
    }

    /**
     * 三段式机械升牌挡板高度：
     * 0..28% 开槽下沉至 -0.135F -> 28..88% 托升牌墙至 0.0F -> 88..100% 齐平锁定。
     */
    private static float computePalletOffset(TableAnimState st, float p) {
        if (st == TableAnimState.SHUFFLING) {
            return 0.0F;
        }
        if (st != TableAnimState.WALL_RISING) {
            return 0.0F;
        }
        if (p < 0.28F) {
            return -0.135F * easeOutCubic(p / 0.28F);
        }
        if (p < 0.88F) {
            return -0.135F * (1.0F - easeOutCubic((p - 0.28F) / 0.60F));
        }
        return 0.0F;
    }

    private static float computePalletWidthScale(TableAnimState st, float p) {
        if (st == TableAnimState.WALL_RISING && p < 0.88F) {
            return 0.985F;
        }
        return 1.0F;
    }

    private static float computeDealProgress(TableAnimState st, float p) {
        if (st == TableAnimState.SHUFFLING || st == TableAnimState.WALL_RISING || st == TableAnimState.DICE_ROLLING) {
            return 0.0F;
        }
        if (st == TableAnimState.DEALING) {
            return Math.max(0.05F, Math.min(1.0F, p));
        }
        return 1.0F;
    }

    // ---------- 1. 1.04F 中高台自动麻将桌体与深色封闭升牌暗槽 ----------

    private static void renderAutomaticTableBody(MatrixStack matrices, VertexConsumer vc, int light) {
        int wood = MahjongTileAtlas.CELL_WOOD_DARK;
        int acrylic = MahjongTileAtlas.CELL_CONSOLE_METAL;
        int brass = MahjongTileAtlas.CELL_BRASS_GOLD;
        int felt = MahjongTileAtlas.CELL_FELT;

        // 底座阶梯：防滑黄铜环 [0.000..0.022] -> 亚克力底座 [0.022..0.075] -> 二级胡桃木底座 [0.075..0.135]
        drawSolidBox(matrices, vc, light, 0.0F, 0.000F, 0.0F, 1.08F, 0.022F, 1.08F, brass, brass, 225, 215, 200);
        drawSolidBox(matrices, vc, light, 0.0F, 0.022F, 0.0F, 0.96F, 0.053F, 0.96F, acrylic, acrylic, 235, 235, 240);
        drawSolidBox(matrices, vc, light, 0.0F, 0.075F, 0.0F, 0.80F, 0.060F, 0.80F, wood, wood, 230, 225, 220);

        // 中央收腰主立柱 [0.135..0.695] 与四向斜撑台阶
        drawSolidBox(matrices, vc, light, 0.0F, 0.135F, 0.0F, 0.54F, 0.560F, 0.54F, wood, wood, 218, 210, 204);
        for (int s = 0; s < 4; s++) {
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));
            drawSolidBox(matrices, vc, light, 0.0F, 0.475F, 0.365F, 0.14F, 0.095F, 0.20F, wood, wood, 212, 206, 200);
            drawSolidBox(matrices, vc, light, 0.0F, 0.570F, 0.465F, 0.18F, 0.125F, 0.25F, wood, wood, 222, 216, 210);

            // 抽屉面板与黄铜小拉手（紧贴机箱外裙 [0.695..0.919]）
            drawSolidBox(matrices, vc, light, 0.32F, 0.735F, 0.822F, 0.44F, 0.088F, 0.024F, wood, wood, 245, 238, 230);
            drawSolidBox(matrices, vc, light, 0.32F, 0.773F, 0.842F, 0.14F, 0.016F, 0.016F, brass, brass, 250, 244, 230);
            matrices.pop();
        }

        // 洗牌机箱下底壳 [0.695..0.800]（1.62F×1.62F，高于 0.665F 沙发座垫，双腿舒适容膝）
        drawSolidBox(matrices, vc, light, 0.0F, MahjongTableLayout.BELLY_BOTTOM_Y, 0.0F,
            1.62F, 0.105F, 1.62F, wood, wood, 226, 220, 215);

        // 机箱外围裙板（±0.650..±0.810，高 [0.800..0.919]），包裹升牌暗槽外缘
        drawSolidBox(matrices, vc, light, 0.0F, 0.800F, 0.730F, 1.62F, 0.119F, 0.160F, wood, wood, 232, 226, 220);
        drawSolidBox(matrices, vc, light, 0.0F, 0.800F, -0.730F, 1.62F, 0.119F, 0.160F, wood, wood, 232, 226, 220);
        drawSolidBox(matrices, vc, light, 0.730F, 0.800F, 0.0F, 0.160F, 0.119F, 1.298F, wood, wood, 228, 222, 216);
        drawSolidBox(matrices, vc, light, -0.730F, 0.800F, 0.0F, 0.160F, 0.119F, 1.298F, wood, wood, 228, 222, 216);

        // 中央静态绿绒布块（[-0.543..+0.543]，高 [0.919..0.945]）及其底托
        float feltBot = FELT_Y - 0.026F;
        float centerSpan = MahjongTableLayout.WALL_SLOT_INNER_Z * 2.0F - 0.004F;
        drawSolidBox(matrices, vc, light, 0.0F, 0.800F, 0.0F, centerSpan - 0.006F, 0.119F, centerSpan - 0.006F,
            acrylic, acrylic, 170, 175, 180);
        drawSolidBox(matrices, vc, light, 0.0F, feltBot, 0.0F, centerSpan, 0.026F, centerSpan, felt, felt, 246, 255, 246);

        // 四角静态绿绒布块与槽口衔接细条（严密对齐、绝无重叠共面）
        float cornerStart = MahjongTableLayout.WALL_SLOT_INNER_Z + 0.001F;
        float cornerEnd = MahjongTableLayout.FELT_HALF;
        float cornerSpan = cornerEnd - cornerStart;
        float cornerCenter = (cornerStart + cornerEnd) * 0.5F;
        float seamW = Math.max(0.003F, MahjongTableLayout.WALL_SLOT_INNER_Z - MahjongTableLayout.WALL_SLOT_HALF_W - 0.002F);
        float seamX = (MahjongTableLayout.WALL_SLOT_HALF_W + 0.001F + MahjongTableLayout.WALL_SLOT_INNER_Z) * 0.5F;
        float seamZ = (MahjongTableLayout.WALL_SLOT_INNER_Z + 0.001F + cornerEnd) * 0.5F;
        float seamLen = cornerEnd - MahjongTableLayout.WALL_SLOT_INNER_Z - 0.002F;
        for (int qx = -1; qx <= 1; qx += 2) {
            for (int qz = -1; qz <= 1; qz += 2) {
                drawSolidBox(matrices, vc, light, qx * cornerCenter, feltBot, qz * cornerCenter,
                    cornerSpan, 0.026F, cornerSpan, felt, felt, 246, 255, 246);
                drawSolidBox(matrices, vc, light, qx * seamX, feltBot, qz * seamZ,
                    seamW, 0.026F, seamLen, felt, felt, 242, 252, 242);
            }
        }

        float outerFeltSpan = MahjongTableLayout.WALL_SLOT_HALF_W * 2.0F - 0.002F;
        float outerFeltDepth = MahjongTableLayout.FELT_HALF - MahjongTableLayout.WALL_SLOT_OUTER_Z - 0.002F;
        float outerFeltZ = (MahjongTableLayout.WALL_SLOT_OUTER_Z + MahjongTableLayout.FELT_HALF) * 0.5F + 0.0005F;
        float slotCenterZ = (MahjongTableLayout.WALL_SLOT_INNER_Z + MahjongTableLayout.WALL_SLOT_OUTER_Z) * 0.5F;
        float slotDepth = MahjongTableLayout.WALL_SLOT_OUTER_Z - MahjongTableLayout.WALL_SLOT_INNER_Z;

        for (int s = 0; s < 4; s++) {
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));
            // 外缘手牌/副露绿绒带
            drawSolidBox(matrices, vc, light, 0.0F, feltBot, outerFeltZ, outerFeltSpan, 0.026F, outerFeltDepth,
                felt, felt, 246, 255, 246);
            // 升牌挡板下方的深色封闭内凹槽腔
            drawSolidBox(matrices, vc, light, 0.0F, 0.805F, slotCenterZ,
                MahjongTableLayout.WALL_SLOT_HALF_W * 2.0F, 0.010F, slotDepth, acrylic, acrylic, 70, 75, 82);
            drawSolidBox(matrices, vc, light, 0.0F, 0.815F, MahjongTableLayout.WALL_SLOT_INNER_Z + 0.002F,
                outerFeltSpan, 0.126F, 0.004F, acrylic, acrylic, 95, 100, 108);
            drawSolidBox(matrices, vc, light, 0.0F, 0.815F, MahjongTableLayout.WALL_SLOT_OUTER_Z - 0.002F,
                outerFeltSpan, 0.126F, 0.004F, acrylic, acrylic, 95, 100, 108);
            matrices.pop();
        }

        // 红木加高外框（顶面 1.040F，外径 1.96F，N/S 全宽、E/W 内缩，角部零重合）
        float outerHalf = MahjongTableLayout.TABLE_HALF;
        float feltHalf = MahjongTableLayout.FELT_HALF;
        float rimThick = outerHalf - feltHalf;
        float rimCenter = (outerHalf + feltHalf) * 0.5F;
        float fullSpan = outerHalf * 2.0F;
        float innerSpan = feltHalf * 2.0F - 0.002F;
        float frameBot = MahjongTableLayout.FRAME_BOTTOM_Y;
        float frameH = MahjongTableLayout.FRAME_TOP_Y - frameBot;

        drawSolidBox(matrices, vc, light, 0.0F, frameBot, rimCenter, fullSpan, frameH, rimThick, wood, wood, 255, 255, 255);
        drawSolidBox(matrices, vc, light, 0.0F, frameBot, -rimCenter, fullSpan, frameH, rimThick, wood, wood, 255, 255, 255);
        drawSolidBox(matrices, vc, light, rimCenter, frameBot, 0.0F, rimThick, frameH, innerSpan, wood, wood, 246, 244, 242);
        drawSolidBox(matrices, vc, light, -rimCenter, frameBot, 0.0F, rimThick, frameH, innerSpan, wood, wood, 246, 244, 242);

        // 内圈斜角红木压条
        float stepThick = 0.015F;
        float stepCenter = feltHalf - stepThick * 0.5F - 0.001F;
        float stepOuter = feltHalf * 2.0F - 0.002F;
        float stepInner = stepOuter - stepThick * 2.0F - 0.002F;
        float stepBaseY = FELT_Y + 0.002F;
        drawSolidBox(matrices, vc, light, 0.0F, stepBaseY, stepCenter, stepOuter, 0.015F, stepThick, wood, wood, 236, 228, 220);
        drawSolidBox(matrices, vc, light, 0.0F, stepBaseY, -stepCenter, stepOuter, 0.015F, stepThick, wood, wood, 236, 228, 220);
        drawSolidBox(matrices, vc, light, stepCenter, stepBaseY, 0.0F, stepThick, 0.015F, stepInner, wood, wood, 230, 222, 215);
        drawSolidBox(matrices, vc, light, -stepCenter, stepBaseY, 0.0F, stepThick, 0.015F, stepInner, wood, wood, 230, 222, 215);

        // 四角拉丝黄铜护角 + 隐蔽茶杯垫槽
        float cornerBadgeOffset = outerHalf - 0.042F;
        for (int cx = -1; cx <= 1; cx += 2) {
            for (int cz = -1; cz <= 1; cz += 2) {
                drawSolidBox(matrices, vc, light, cx * cornerBadgeOffset, MahjongTableLayout.FRAME_TOP_Y + 0.003F, cz * cornerBadgeOffset,
                    0.084F, 0.005F, 0.084F, brass, brass, 255, 248, 235);
                drawSolidBox(matrices, vc, light, cx * cornerBadgeOffset, MahjongTableLayout.FRAME_TOP_Y + 0.008F, cz * cornerBadgeOffset,
                    0.052F, 0.004F, 0.052F, acrylic, acrylic, 180, 190, 200);
            }
        }
    }

    private static void renderElevatorPallets(MatrixStack matrices,
                                              VertexConsumer vc,
                                              int light,
                                              float palletOffsetY,
                                              float widthScale) {
        float slotCenterZ = (MahjongTableLayout.WALL_SLOT_INNER_Z + MahjongTableLayout.WALL_SLOT_OUTER_Z) * 0.5F;
        float palletW = (MahjongTableLayout.WALL_SLOT_HALF_W * 2.0F - 0.008F) * widthScale;
        float palletD = (MahjongTableLayout.WALL_SLOT_OUTER_Z - MahjongTableLayout.WALL_SLOT_INNER_Z) - 0.008F;
        float baseY = FELT_Y - 0.024F + palletOffsetY;

        for (int s = 0; s < 4; s++) {
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));
            drawSolidBox(matrices, vc, light, 0.0F, baseY, slotCenterZ,
                palletW, 0.024F, palletD,
                MahjongTileAtlas.CELL_FELT, MahjongTileAtlas.CELL_CONSOLE_METAL, 240, 252, 242);
            matrices.pop();
        }
    }

    private static void renderShufflingInwardTiles(MatrixStack matrices, VertexConsumer vc, int light, float animProg) {
        if (animProg < 0.15F || animProg > 0.85F) {
            return;
        }
        float localP = (animProg - 0.15F) / 0.70F;
        float rDist = 0.42F * (1.0F - localP) + 0.12F;
        for (int i = 0; i < 6; i++) {
            float ang = (i * 60.0F) + localP * 240.0F;
            float rad = (float) Math.toRadians(ang);
            float tx = (float) Math.cos(rad) * rDist;
            float tz = (float) Math.sin(rad) * rDist;
            matrices.push();
            matrices.translate(tx, FELT_Y + 0.004F, tz);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-ang));
            drawTwoToneFlatTile(matrices, vc, light, 0.0F, 0.0F, 0.0F, TW * 0.9F, TD * 0.85F, TH * 0.9F,
                MahjongTileAtlas.CELL_BACK, false, 255, 255, 255);
            matrices.pop();
        }
    }

    // ---------- 2. 四向宽大豪华单人皮质沙发椅（宽 1.02F / 坐垫 0.545F / 扶手 0.720F / 靠背外仰 +11° 达 ~1.37F） ----------

    private static void renderFourPhysicalChairs(MatrixStack matrices, VertexConsumer vc, int light) {
        int wood = MahjongTileAtlas.CELL_WOOD_DARK;
        int brass = MahjongTileAtlas.CELL_BRASS_GOLD;
        int leather = MahjongTileAtlas.CELL_LEATHER_QUILT;

        for (int s = 0; s < 4; s++) {
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));

            // 1. 四只短粗胡桃木底座脚配黄铜脚套（[0.000..0.140]，Z ∈ [1.04..1.84]）
            for (float sx = -1.0F; sx <= 1.0F; sx += 2.0F) {
                float lx = sx * 0.410F;
                drawSolidBox(matrices, vc, light, lx, 0.000F, 1.080F, 0.086F, 0.032F, 0.086F, brass, brass, 242, 230, 210);
                drawSolidBox(matrices, vc, light, lx, 0.032F, 1.080F, 0.094F, 0.108F, 0.094F, wood, wood, 224, 218, 212);
                drawSolidBox(matrices, vc, light, lx, 0.000F, 1.800F, 0.086F, 0.032F, 0.086F, brass, brass, 242, 230, 210);
                drawSolidBox(matrices, vc, light, lx, 0.032F, 1.800F, 0.094F, 0.108F, 0.094F, wood, wood, 224, 218, 212);
            }

            // 2. 厚重胡桃木底座外框 [0.140..0.220]（宽 0.980F）
            drawSolidBox(matrices, vc, light, 0.0F, 0.140F, 1.440F, 0.980F, 0.080F, 0.860F, wood, wood, 236, 228, 220);

            // 3. 双层加厚皮质大坐垫：下承托箱 [0.220..0.435] + 金线镶边 + 饱满上层菱格软垫 [0.440..0.665]
            drawSolidBox(matrices, vc, light, 0.0F, 0.220F, 1.425F, 0.900F, 0.215F, 0.840F, leather, leather, 220, 212, 210);
            drawSolidBox(matrices, vc, light, 0.0F, 0.436F, 1.002F, 0.700F, 0.004F, 0.008F, brass, brass, 250, 242, 222);
            drawSolidBox(matrices, vc, light, 0.0F, 0.440F, 1.365F, 0.710F, 0.225F, 0.730F, leather, leather, 255, 248, 246);
            // 前端阶梯圆润软包滚边（前探至 0.988F）
            drawSolidBox(matrices, vc, light, 0.0F, 0.475F, 0.995F, 0.702F, 0.160F, 0.014F, leather, leather, 246, 238, 236);

            // 4. 左右宽厚软包扶手 [0.220..0.825]（Z ∈ [1.020..1.860]，完全避让 0.980F 桌沿零穿模，带外侧胡桃木护板）
            for (float sx = -1.0F; sx <= 1.0F; sx += 2.0F) {
                float armX = sx * 0.430F;
                drawSolidBox(matrices, vc, light, armX, 0.220F, 1.440F, 0.160F, 0.525F, 0.840F, leather, leather, 238, 230, 228);
                drawSolidBox(matrices, vc, light, armX, 0.745F, 1.440F, 0.174F, 0.080F, 0.855F, leather, leather, 255, 248, 246);
                drawSolidBox(matrices, vc, light, sx * 0.515F, 0.240F, 1.440F, 0.012F, 0.470F, 0.780F, wood, wood, 242, 235, 228);
                drawSolidBox(matrices, vc, light, sx * 0.523F, 0.680F, 1.440F, 0.005F, 0.014F, 0.740F, brass, brass, 252, 244, 226);
            }

            // 5. 高大厚实外仰靠背 [0.665..1.485]：绕 POSITIVE_X(+11.0°) 旋转，随 Y 升高向 +Z（远离桌心方向）优雅后仰
            matrices.push();
            matrices.translate(0.0F, MahjongTableLayout.CHAIR_SEAT_Y, 1.730F);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(11.0F));
            // 厚实腰枕、菱格主靠背、软包头枕皇冠与后背胡桃木饰壳
            drawSolidBox(matrices, vc, light, 0.0F, 0.000F, -0.025F, 0.710F, 0.255F, 0.165F, leather, leather, 255, 248, 246);
            drawSolidBox(matrices, vc, light, 0.0F, 0.255F, 0.005F, 0.770F, 0.390F, 0.155F, leather, leather, 250, 244, 242);
            drawSolidBox(matrices, vc, light, 0.0F, 0.645F, -0.005F, 0.720F, 0.195F, 0.180F, leather, leather, 255, 250, 248);
            for (float sx = -1.0F; sx <= 1.0F; sx += 2.0F) {
                drawSolidBox(matrices, vc, light, sx * 0.410F, 0.160F, 0.005F, 0.075F, 0.540F, 0.160F, leather, leather, 242, 236, 234);
            }
            drawSolidBox(matrices, vc, light, 0.0F, -0.020F, 0.115F, 0.920F, 0.850F, 0.036F, wood, wood, 238, 230, 222);
            drawSolidBox(matrices, vc, light, 0.0F, 0.760F, 0.136F, 0.500F, 0.018F, 0.008F, brass, brass, 252, 244, 226);
            matrices.pop();

            matrices.pop();
        }
    }

    // ---------- 3. 中央升起式电动控制台 + 透明骰盘 + 双 3D 骰子 ----------

    private static void renderCenterConsoleAndDiceOpaque(MatrixStack matrices,
                                                         VertexConsumer vc,
                                                         int light,
                                                         MahjongClientView view,
                                                         TableAnimState st,
                                                         float prog,
                                                         float liftY,
                                                         boolean hovered,
                                                         boolean showDice) {
        int acrylic = MahjongTileAtlas.CELL_CONSOLE_METAL;
        int brass = MahjongTileAtlas.CELL_BRASS_GOLD;
        float baseY = FELT_Y + 0.004F + liftY;
        float ch = MahjongTableLayout.CONSOLE_HALF;

        // 当盖板升起收牌时，绘制从桌面伸出的中心升降柱与黑暗收牌内腔
        if (liftY > 0.002F) {
            drawSolidBox(matrices, vc, light, 0.0F, FELT_Y + 0.001F, 0.0F, 0.16F, liftY + 0.003F, 0.16F,
                acrylic, acrylic, 85, 92, 100);
        }

        int hr = hovered ? 255 : 242;
        int hg = hovered ? 250 : 238;
        int hb = hovered ? 195 : 225;
        drawSolidBox(matrices, vc, light, 0.0F, baseY, 0.0F, ch * 2.04F, 0.008F, ch * 2.04F, brass, brass, hr, hg, hb);
        drawSolidBox(matrices, vc, light, 0.0F, baseY + 0.008F, 0.0F, ch * 1.84F, 0.008F, ch * 1.84F, acrylic, acrylic, 240, 244, 250);
        drawSolidBox(matrices, vc, light, 0.0F, baseY + 0.016F, 0.0F, 0.146F, 0.004F, 0.146F,
            MahjongTileAtlas.CELL_FELT, acrylic, 200, 242, 210);

        int[][] btnColors = {
            {78, 212, 138}, {236, 98, 98}, {92, 168, 242}, {242, 198, 76}
        };
        for (int s = 0; s < 4; s++) {
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));
            boolean isActive = view != null && view.getCurrentSeat() == s && st == TableAnimState.PLAYING;
            int[] bc = btnColors[s];
            int boost = isActive ? 35 : 0;
            drawSolidBox(matrices, vc, light, 0.0F, baseY + 0.018F, ch * 0.68F, 0.050F, 0.009F, 0.024F,
                MahjongTileAtlas.CELL_BLANK, acrylic,
                Math.min(255, bc[0] + boost), Math.min(255, bc[1] + boost), Math.min(255, bc[2] + boost));
            int indR = isActive ? 255 : 92;
            int indG = isActive ? 228 : 112;
            int indB = isActive ? 110 : 104;
            drawSolidBox(matrices, vc, light, 0.0F, baseY + 0.017F, ch * 0.87F, 0.095F, 0.004F, 0.008F,
                MahjongTileAtlas.CELL_BLANK, MahjongTileAtlas.CELL_BLANK, indR, indG, indB);
            matrices.pop();
        }

        int d1 = view != null ? view.getDice1() : 1;
        int d2 = view != null ? view.getDice2() : 1;
        float diceSize = 0.034F;
        float d1Bounce = 0.0F;
        float d2Bounce = 0.0F;
        float d1SpinX = 0.0F, d1SpinY = 18.0F, d1SpinZ = 0.0F;
        float d2SpinX = 0.0F, d2SpinY = -24.0F, d2SpinZ = 0.0F;

        if (st == TableAnimState.DICE_ROLLING) {
            float settle = Math.max(0.0F, 1.0F - prog);
            d1Bounce = Math.abs((float) Math.sin(prog * Math.PI * 3.2F)) * settle * 0.130F;
            d2Bounce = Math.abs((float) Math.sin((prog + 0.18F) * Math.PI * 3.0F)) * settle * 0.120F;
            float spin = settle * settle * 720.0F;
            d1SpinX = spin * 1.1F;
            d1SpinY = 18.0F + spin * 1.6F;
            d1SpinZ = spin * 0.7F;
            d2SpinX = -spin * 1.3F;
            d2SpinY = -24.0F - spin * 1.4F;
            d2SpinZ = spin * 0.9F;
        }

        if (!showDice) {
            return;
        }
        renderSingleDice(matrices, vc, light, -0.030F, baseY + 0.024F + d1Bounce, -0.010F, diceSize, d1, d1SpinX, d1SpinY, d1SpinZ);
        renderSingleDice(matrices, vc, light, 0.030F, baseY + 0.024F + d2Bounce, 0.012F, diceSize, d2, d2SpinX, d2SpinY, d2SpinZ);
    }

    private static void renderCenterGlassCoverTranslucent(MatrixStack matrices,
                                                          VertexConsumer vc,
                                                          int light,
                                                          float liftY,
                                                          boolean hovered) {
        float baseY = FELT_Y + 0.025F + liftY;
        int glass = MahjongTileAtlas.CELL_GLASS_COVER;
        int r = hovered ? 245 : 210;
        int g = hovered ? 245 : 230;
        int b = hovered ? 185 : 245;
        drawSolidBox(matrices, vc, light, 0.0F, baseY, 0.0F, 0.156F, 0.046F, 0.156F, glass, glass, r, g, b);
    }

    private static void renderCrosshairHighlightShellTranslucent(MatrixStack matrices,
                                                                 VertexConsumer vc,
                                                                 int light,
                                                                 ClientAnimTracker tracker,
                                                                 BlockPos tablePos,
                                                                 MahjongClientView view) {
        int viewerSeat = view.getViewerSeat();
        if (viewerSeat < 0 || viewerSeat >= 4) {
            return;
        }
        List<Integer> closed = view.getClosedTiles(viewerSeat);
        int count = closed.size();
        boolean hasDrawn = view.hasDrawnTile(viewerSeat);
        float handShiftX = handShiftForView(view, viewerSeat, count, hasDrawn);
        int uiHoverId = MahjongCrosshairController.getUiHoveredDiscardTile();
        boolean uiMatched = false;

        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(viewerSeat * 90.0F));
        for (int i = 0; i < count; i++) {
            boolean hovered = MahjongCrosshairController.isTileHovered(tablePos, i, false);
            if (!hovered && !uiMatched && uiHoverId >= 0 && closed.get(i) == uiHoverId) {
                hovered = true;
                uiMatched = true;
            }
            boolean selected = MahjongCrosshairController.isExchangeSelected(tablePos, i, false);
            if (!hovered && !selected) {
                continue;
            }
            float x = MahjongTableLayout.closedTileCenterX(i, count, hasDrawn, handShiftX);
            float lift = tracker.tileLift[viewerSeat][Math.min(13, i)];
            float tiltDeg = MahjongTableLayout.HAND_TILT_DEG - Math.min(1.0F, lift / 0.052F) * 6.0F;
            float pad = 0.004F;
            matrices.push();
            matrices.translate(x, FELT_Y + 0.004F + lift - pad * 0.5F, MahjongTableLayout.HAND_Z);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tiltDeg));
            drawSolidBox(matrices, vc, light,
                0.0F, 0.0F, 0.0F,
                TW + pad, TH + pad, TD + pad,
                MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT,
                selected ? 120 : 255, selected ? 255 : 228, selected ? 185 : 100);
            matrices.pop();
        }
        if (hasDrawn) {
            boolean hovered = MahjongCrosshairController.isTileHovered(tablePos, count, true);
            if (!hovered && !uiMatched && uiHoverId >= 0 && view.getDrawnTile(viewerSeat) == uiHoverId) {
                hovered = true;
            }
            boolean selected = MahjongCrosshairController.isExchangeSelected(tablePos, count, true);
            if (hovered || selected) {
                float x = MahjongTableLayout.drawnTileCenterX(count, true, handShiftX);
                float lift = tracker.tileLift[viewerSeat][Math.min(13, count)];
                float tiltDeg = MahjongTableLayout.HAND_TILT_DEG - Math.min(1.0F, lift / 0.052F) * 6.0F;
                float pad = 0.004F;
                matrices.push();
                matrices.translate(x, FELT_Y + 0.004F + lift - pad * 0.5F, MahjongTableLayout.HAND_Z);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tiltDeg));
                drawSolidBox(matrices, vc, light,
                    0.0F, 0.0F, 0.0F,
                    TW + pad, TH + pad, TD + pad,
                    MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT,
                    selected ? 120 : 255, selected ? 255 : 228, selected ? 185 : 100);
                matrices.pop();
            }
        }
        matrices.pop();
    }

    private static void renderSingleDice(MatrixStack matrices,
                                         VertexConsumer vc,
                                         int light,
                                         float cx,
                                         float baseY,
                                         float cz,
                                         float size,
                                         int topValue,
                                         float rotX,
                                         float rotY,
                                         float rotZ) {
        matrices.push();
        matrices.translate(cx, baseY + size * 0.5F, cz);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(rotY));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(rotX));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rotZ));

        float h = size * 0.5F;
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f mat = entry.getPositionMatrix();

        int topCell = MahjongTileAtlas.cellForDiceValue(topValue);
        int bottomCell = MahjongTileAtlas.cellForDiceValue(7 - topValue);
        int sideA = MahjongTileAtlas.cellForDiceValue((topValue % 6) + 1);
        int sideB = MahjongTileAtlas.cellForDiceValue(((topValue + 1) % 6) + 1);
        int sideC = MahjongTileAtlas.cellForDiceValue(((topValue + 2) % 6) + 1);
        int sideD = MahjongTileAtlas.cellForDiceValue(((topValue + 4) % 6) + 1);

        emitQuad(vc, entry, mat, light, -h, h, h, h, h, h, h, h, -h, -h, h, -h, 0, 1, 0, topCell, 255, 255, 255);
        emitQuad(vc, entry, mat, light, -h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h, 0, -1, 0, bottomCell, 220, 220, 220);
        emitQuad(vc, entry, mat, light, -h, -h, h, h, -h, h, h, h, h, -h, h, h, 0, 0, 1, sideA, 245, 245, 245);
        emitQuad(vc, entry, mat, light, h, -h, -h, -h, -h, -h, -h, h, -h, h, h, -h, 0, 0, -1, sideB, 240, 240, 240);
        emitQuad(vc, entry, mat, light, -h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h, -1, 0, 0, sideC, 235, 235, 235);
        emitQuad(vc, entry, mat, light, h, -h, h, h, -h, -h, h, h, -h, h, h, h, 1, 0, 0, sideD, 235, 235, 235);

        matrices.pop();
    }

    // ---------- 4. 牌山 / 手牌（含四家平滑抬起同步）/ 副露 / 牌河 ----------

    private static int[] distributeWallCounts(int total) {
        int[] per = new int[4];
        int rem = Math.max(0, total);
        for (int i = 0; i < 4; i++) {
            int take = Math.min(34, rem / (4 - i));
            per[i] = take;
            rem -= take;
        }
        return per;
    }

    private void renderWallStack(MatrixStack matrices, VertexConsumer vc, int light, int count, float raiseOffsetY) {
        int stacks = (count + 1) / 2;
        if (stacks <= 0) {
            return;
        }
        float step = 0.062F;
        float startX = -((17 - 1) * step) * 0.5F;
        float baseY = FELT_Y + 0.004F + raiseOffsetY;
        float wallW = 0.060F;
        float wallL = 0.090F;
        float tileThick = 0.038F;
        for (int i = 0; i < stacks; i++) {
            float x = startX + i * step;
            float z = MahjongTableLayout.WALL_Z;
            drawTwoToneFlatTile(matrices, vc, light, x, baseY, z, wallW, tileThick, wallL,
                MahjongTileAtlas.CELL_BACK, false, 255, 255, 255);
            if (i * 2 + 1 < count) {
                drawTwoToneFlatTile(matrices, vc, light, x, baseY + tileThick + 0.003F, z, wallW, tileThick, wallL,
                    MahjongTileAtlas.CELL_BACK, false, 255, 255, 255);
            }
        }
    }

    private void renderClosedHand(MatrixStack matrices,
                                  VertexConsumer vc,
                                  int light,
                                  ClientAnimTracker tracker,
                                  float frameDt,
                                  BlockPos tablePos,
                                  MahjongClientView view,
                                  int seat,
                                  boolean showdown,
                                  float dealProgress) {
        List<Integer> closed = view.getClosedTiles(seat);
        int count = closed.size();
        boolean hasDrawn = view.hasDrawnTile(seat);
        int drawn = view.getDrawnTile(seat);
        float handShiftX = handShiftForView(view, seat, count, hasDrawn);
        boolean reveal = showdown || seat == view.getViewerSeat()
            || (view.getViewerSeat() < 0 && !view.isHideHandsFromSpectators());
        boolean isViewerSeat = (seat == view.getViewerSeat());

        int visibleCount = dealProgress >= 0.999F ? count : Math.min(count, (int) Math.ceil(dealProgress * count));
        float slideY = dealProgress >= 0.999F ? 0.0F : -0.055F * (1.0F - dealProgress);
        int uiHoverId = (isViewerSeat && !showdown) ? MahjongCrosshairController.getUiHoveredDiscardTile() : -1;
        boolean uiMatched = false;
        int remoteHoveredSlot = !showdown ? view.getHoveredHandIndex(seat) : -1;
        float lerpFactor = Math.min(1.0F, frameDt * 18.0F);

        for (int i = 0; i < visibleCount; i++) {
            int tileId = closed.get(i);
            boolean hasFace = (reveal && tileId >= 0);
            int faceCell = hasFace ? MahjongTileAtlas.cellForTileId(tileId) : MahjongTileAtlas.CELL_BACK;
            float x = MahjongTableLayout.closedTileCenterX(i, count, hasDrawn, handShiftX);

            float targetLift = 0.0F;
            boolean selectedEx = false;
            boolean hoveredLocal = false;
            if (!showdown) {
                if (isViewerSeat) {
                    selectedEx = MahjongCrosshairController.isExchangeSelected(tablePos, i, false);
                    hoveredLocal = MahjongCrosshairController.isTileHovered(tablePos, i, false);
                    if (!hoveredLocal && !uiMatched && uiHoverId >= 0 && tileId == uiHoverId) {
                        hoveredLocal = true;
                        uiMatched = true;
                    }
                    if (selectedEx) {
                        targetLift = 0.060F;
                    } else if (hoveredLocal || remoteHoveredSlot == i) {
                        targetLift = 0.052F;
                    }
                } else if (remoteHoveredSlot == i) {
                    targetLift = 0.052F;
                }
            }

            int slotIdx = Math.min(13, i);
            float curLift = tracker.tileLift[seat][slotIdx];
            curLift += (targetLift - curLift) * lerpFactor;
            tracker.tileLift[seat][slotIdx] = curLift;

            int tintR = selectedEx ? 215 : 255;
            int tintG = selectedEx ? 255 : (hoveredLocal ? 250 : 255);
            int tintB = selectedEx ? 230 : (hoveredLocal ? 212 : 255);
            if (isViewerSeat && view.viewerRed(tileId) && closed.indexOf(tileId) == i) {
                tintG = 148;
                tintB = 140;
            }
            if (isViewerSeat && !showdown && !view.viewerRed(tileId) && SpiritFeedback.highlight(view, tileId)) {
                tintR = 128;
                tintB = 214;
            }
            if (isViewerSeat && !showdown && view.isDangerTile(tileId)) {
                tintG = Math.min(tintG, 178);
                tintB = Math.min(tintB, 172);
            }

            if (showdown) {
                drawTwoToneFlatTile(matrices, vc, light, x, FELT_Y + 0.004F, MahjongTableLayout.HAND_Z,
                    TW * 0.90F, TD * 0.84F, TH * 0.88F, faceCell, true, 255, 255, 255);
            } else {
                float tiltDeg = MahjongTableLayout.HAND_TILT_DEG - Math.min(1.0F, curLift / 0.052F) * 6.0F;
                matrices.push();
                matrices.translate(x, FELT_Y + 0.004F + slideY + curLift, MahjongTableLayout.HAND_Z);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tiltDeg));
                drawTwoToneStandingTile(matrices, vc, light, 0.0F, 0.0F, 0.0F,
                    TW, TH, TD, faceCell, hasFace, tintR, tintG, tintB);
                matrices.pop();
            }
        }

        if (hasDrawn && dealProgress >= 0.92F) {
            boolean hasFace = (reveal && drawn >= 0);
            int faceCell = hasFace ? MahjongTileAtlas.cellForTileId(drawn) : MahjongTileAtlas.CELL_BACK;
            float x = MahjongTableLayout.drawnTileCenterX(count, true, handShiftX);

            float targetLift = 0.0F;
            boolean selectedEx = false;
            boolean hoveredLocal = false;
            if (!showdown) {
                if (isViewerSeat) {
                    selectedEx = MahjongCrosshairController.isExchangeSelected(tablePos, count, true);
                    hoveredLocal = MahjongCrosshairController.isTileHovered(tablePos, count, true);
                    if (!hoveredLocal && !uiMatched && uiHoverId >= 0 && drawn == uiHoverId) {
                        hoveredLocal = true;
                    }
                    if (selectedEx) {
                        targetLift = 0.060F;
                    } else if (hoveredLocal || remoteHoveredSlot == count) {
                        targetLift = 0.052F;
                    }
                } else if (remoteHoveredSlot == count) {
                    targetLift = 0.052F;
                }
            }

            int slotIdx = Math.min(13, count);
            float curLift = tracker.tileLift[seat][slotIdx];
            curLift += (targetLift - curLift) * lerpFactor;
            tracker.tileLift[seat][slotIdx] = curLift;

            int tintR = selectedEx ? 215 : 255;
            int tintG = selectedEx ? 255 : (hoveredLocal ? 250 : 255);
            int tintB = selectedEx ? 230 : (hoveredLocal ? 212 : 255);
            if (isViewerSeat && view.viewerRed(drawn) && !closed.contains(drawn)) {
                tintG = 148;
                tintB = 140;
            }
            if (isViewerSeat && !showdown && !view.viewerRed(drawn) && SpiritFeedback.highlight(view, drawn)) {
                tintR = 128;
                tintB = 214;
            }
            if (isViewerSeat && !showdown && view.isDangerTile(drawn)) {
                tintG = Math.min(tintG, 178);
                tintB = Math.min(tintB, 172);
            }

            if (showdown) {
                drawTwoToneFlatTile(matrices, vc, light, x, FELT_Y + 0.004F, MahjongTableLayout.HAND_Z,
                    TW * 0.90F, TD * 0.84F, TH * 0.88F, faceCell, true, 255, 255, 255);
            } else {
                float tiltDeg = MahjongTableLayout.HAND_TILT_DEG - Math.min(1.0F, curLift / 0.052F) * 6.0F;
                matrices.push();
                matrices.translate(x, FELT_Y + 0.004F + slideY + curLift, MahjongTableLayout.HAND_Z);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tiltDeg));
                drawTwoToneStandingTile(matrices, vc, light, 0.0F, 0.0F, 0.0F,
                    TW, TH, TD, faceCell, hasFace, tintR, tintG, tintB);
                matrices.pop();
            }
        }
    }

    private static float handShiftForView(MahjongClientView view, int seat, int closedCount, boolean hasDrawn) {
        return MahjongTableLayout.computeHandShiftX(closedCount, hasDrawn, view.getMeldLayout(seat));
    }

    private void renderMelds(MatrixStack matrices,
                             VertexConsumer vc,
                             int light,
                             ClientAnimTracker tracker,
                             float frameDt,
                             MahjongClientView view,
                             int seat,
                             int matchTileId) {
        List<MahjongClientView.MeldView> melds = view.getMelds(seat);
        int slotIdx = 0;
        if (!melds.isEmpty()) {
            MahjongTableLayout.MeldLayoutResult layout = view.getMeldLayout(seat);
            float mw = MahjongTableLayout.MELD_TILE_W;
            float ml = MahjongTableLayout.MELD_TILE_L;
            float mt = MahjongTableLayout.MELD_TILE_T;
            for (MahjongTableLayout.MeldTilePlacement p : layout.getTiles()) {
                MahjongClientView.MeldView m = melds.get(p.getMeldIndex());
                List<Integer> tiles = m.getTiles();
                int i = p.getTileIndex();
                int tileId = tiles.get(i);
                boolean faceDown = tileId < 0 || Meld.isFaceDown(m.getType(), view.getRuleId(), i);
                int cell = faceDown ? MahjongTileAtlas.CELL_BACK : MahjongTileAtlas.cellForTileId(tileId);
                boolean matched = !faceDown && matchTileId >= 0
                    && MahjongSameTileMatcher.matchesOpenMeldTile(matchTileId, m.getType(), view.getRuleId(), i, tileId);
                float lift = slotIdx < 20
                    ? (tracker.meldMatchLift[seat][slotIdx] = MahjongSameTileMatcher.stepLift(
                        tracker.meldMatchLift[seat][slotIdx], matched, frameDt))
                    : (matched ? MahjongSameTileMatcher.MATCH_LIFT_HEIGHT : 0.0F);
                float glow = Math.min(1.0F, lift / MahjongSameTileMatcher.MATCH_LIFT_HEIGHT);
                int tileLight = glow > 0.02F ? LightmapTextureManager.MAX_LIGHT_COORDINATE : light;
                int r = 255;
                int g = glow > 0.02F ? Math.round(255 - 8.0F * glow) : 255;
                int b = glow > 0.02F ? Math.round(255 - 64.0F * glow) : 255;
                if (Math.abs(p.getRotYDeg()) > 0.1F) {
                    matrices.push();
                    matrices.translate(p.getCenterX(), FELT_Y + 0.004F + p.getLift() + lift, p.getCenterZ());
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(p.getRotYDeg()));
                    drawTwoToneFlatTile(matrices, vc, tileLight, 0.0F, 0.0F, 0.0F,
                        mw, mt, ml, cell, !faceDown, r, g, b);
                    matrices.pop();
                } else {
                    drawTwoToneFlatTile(matrices, vc, tileLight, p.getCenterX(), FELT_Y + 0.004F + p.getLift() + lift, p.getCenterZ(),
                        mw, mt, ml, cell, !faceDown, r, g, b);
                }
                slotIdx++;
            }
        }
        for (int k = slotIdx; k < 20; k++) {
            if (tracker.meldMatchLift[seat][k] > 0.0F) {
                tracker.meldMatchLift[seat][k] = MahjongSameTileMatcher.stepLift(tracker.meldMatchLift[seat][k], false, frameDt);
            }
        }
    }

    private static void renderSameTileMatchShellsTranslucent(MatrixStack matrices,
                                                             VertexConsumer vc,
                                                             ClientAnimTracker tracker,
                                                             MahjongClientView view) {
        int brightLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        float rw = TW * 0.985F;
        float rl = TH * 0.94F;
        float rt = TD * 0.85F;
        float mw = MahjongTableLayout.MELD_TILE_W;
        float ml = MahjongTableLayout.MELD_TILE_L;
        float mt = MahjongTableLayout.MELD_TILE_T;
        float pad = 0.0045F;

        for (int s = 0; s < 4; s++) {
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s * 90.0F));

            List<Integer> river = view.getRiver(s);
            int rn = Math.min(river.size(), 36);
            int riichiIdx = view.getRiichiDiscardIndex(s);
            for (int i = 0; i < rn; i++) {
                float lift = tracker.riverMatchLift[s][i];
                if (lift <= 0.002F) {
                    continue;
                }
                float drawX = MahjongTableLayout.riverTileCenterX(i);
                float drawZ = MahjongTableLayout.riverTileCenterZ(i);
                boolean isLast = (s == view.getLastDiscardSeat() && i == river.size() - 1);
                float drawY = (isLast ? (FELT_Y + 0.007F) : (FELT_Y + 0.004F)) + lift;
                if (i == riichiIdx) {
                    matrices.push();
                    matrices.translate(drawX, drawY - pad * 0.4F, drawZ);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90.0F));
                    drawSolidBox(matrices, vc, brightLight, 0.0F, 0.0F, 0.0F,
                        rw + pad, rt + pad, rl + pad,
                        MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT, 255, 224, 102);
                    matrices.pop();
                } else {
                    drawSolidBox(matrices, vc, brightLight, drawX, drawY - pad * 0.4F, drawZ,
                        rw + pad, rt + pad, rl + pad,
                        MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT, 255, 224, 102);
                }
            }

            List<MahjongClientView.MeldView> melds = view.getMelds(s);
            if (!melds.isEmpty()) {
                MahjongTableLayout.MeldLayoutResult layout = view.getMeldLayout(s);
                int slotIdx = 0;
                for (MahjongTableLayout.MeldTilePlacement p : layout.getTiles()) {
                    if (slotIdx >= 20) {
                        break;
                    }
                    float lift = tracker.meldMatchLift[s][slotIdx];
                    MahjongClientView.MeldView m = melds.get(p.getMeldIndex());
                    int ti = p.getTileIndex();
                    int tileId = m.getTiles().get(ti);
                    boolean faceDown = tileId < 0 || !m.getType().isOpen() || Meld.isFaceDown(m.getType(), view.getRuleId(), ti);
                    if (!faceDown && lift > 0.002F) {
                        float drawY = FELT_Y + 0.004F + p.getLift() + lift - pad * 0.4F;
                        if (Math.abs(p.getRotYDeg()) > 0.1F) {
                            matrices.push();
                            matrices.translate(p.getCenterX(), drawY, p.getCenterZ());
                            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(p.getRotYDeg()));
                            drawSolidBox(matrices, vc, brightLight, 0.0F, 0.0F, 0.0F,
                                mw + pad, mt + pad, ml + pad,
                                MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT, 255, 224, 102);
                            matrices.pop();
                        } else {
                            drawSolidBox(matrices, vc, brightLight, p.getCenterX(), drawY, p.getCenterZ(),
                                mw + pad, mt + pad, ml + pad,
                                MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT, 255, 224, 102);
                        }
                    }
                    slotIdx++;
                }
            }

            matrices.pop();
        }
    }

    /**
     * 在刚出牌者前方空中渲染放大的 3D 悬浮出牌展示：
     * - 仅对除出牌者本人以外的其余三家玩家及旁观者（viewerSeat == -1）可见；
     * - Billboard 面向当前本地玩家相机，周期 2.35s 平滑弹起 -> 悬浮微动 -> 收起淡出。
     */
    private void renderFloatingDiscardShowcase(MatrixStack matrices,
                                               VertexConsumerProvider vertexConsumers,
                                               ClientAnimTracker tracker,
                                               BlockPos tablePos,
                                               MahjongClientView view) {
        if (tracker.discardShowStartMs <= 0L || tracker.shownDiscardSeat < 0 || tracker.shownDiscardTile < 0) {
            return;
        }
        int localSeat = view.getViewerSeat();
        if (localSeat >= 0 && localSeat == tracker.shownDiscardSeat) {
            return;
        }
        long elapsed = System.currentTimeMillis() - tracker.discardShowStartMs;
        if (elapsed >= 2350L) {
            tracker.discardShowStartMs = 0L;
            return;
        }
        float popScale;
        if (elapsed < 180L) {
            float t = elapsed / 180.0F;
            popScale = 0.35F + 0.65F * easeOutCubic(t);
        } else if (elapsed <= 2000L) {
            popScale = 1.0F;
        } else {
            float t = (elapsed - 2000L) / 350.0F;
            popScale = 1.0F - easeOutCubic(t);
        }
        if (popScale <= 0.02F) {
            return;
        }

        // 计算出牌者前方空中展示锚点相对桌心 (0.5, 0, 0.5) 的世界偏移
        double seatRad = Math.toRadians(tracker.shownDiscardSeat * 90.0D);
        double anchorLocalZ = 0.44D;
        double offsetX = Math.sin(seatRad) * anchorLocalZ;
        double offsetZ = Math.cos(seatRad) * anchorLocalZ;
        float bobY = (float) Math.sin(elapsed * 0.0065D) * 0.014F;
        float anchorY = FELT_Y + 0.42F + bobY;

        MinecraftClient mc = MinecraftClient.getInstance();
        float billboardYaw = tracker.shownDiscardSeat * 90.0F + 180.0F;
        if (mc != null && mc.gameRenderer != null) {
            Camera cam = mc.gameRenderer.getCamera();
            double wx = tablePos.getX() + 0.5D + offsetX;
            double wz = tablePos.getZ() + 0.5D + offsetZ;
            billboardYaw = (float) Math.toDegrees(Math.atan2(cam.getPos().x - wx, cam.getPos().z - wz));
        }

        float scale = 1.98F * popScale;
        float w = TW * scale;
        float h = TH * scale;
        float d = TD * scale;
        int cell = MahjongTileAtlas.cellForTileId(tracker.shownDiscardTile);
        int brightLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        matrices.push();
        matrices.translate(0.5D + offsetX, anchorY, 0.5D + offsetZ);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(billboardYaw));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-10.0F));

        VertexConsumer opaqueVc = vertexConsumers.getBuffer(
            RenderLayer.getEntityCutoutNoCull(MahjongTileAtlas.ATLAS_TEXTURE));
        drawTwoToneStandingTile(matrices, opaqueVc, brightLight,
            0.0F, -h * 0.5F, 0.0F,
            w, h, d,
            cell, true, 255, 252, 236);

        VertexConsumer transVc = vertexConsumers.getBuffer(
            RenderLayer.getEntityTranslucent(MahjongTileAtlas.ATLAS_TEXTURE));
        float pad = 0.010F * popScale;
        drawSolidBox(matrices, transVc, brightLight,
            0.0F, -h * 0.5F - pad * 0.5F, 0.0F,
            w + pad, h + pad, d + pad,
            MahjongTileAtlas.CELL_HIGHLIGHT, MahjongTileAtlas.CELL_HIGHLIGHT,
            255, 224, 108);

        matrices.pop();
    }

    private void renderRiver(MatrixStack matrices,
                             VertexConsumer vc,
                             int light,
                             ClientAnimTracker tracker,
                             float frameDt,
                             MahjongClientView view,
                             int seat,
                             float flightProgress,
                             int matchTileId) {
        List<Integer> river = view.getRiver(seat);
        int n = river.size();
        int riichiIdx = view.getRiichiDiscardIndex(seat);
        float rw = TW * 0.985F;
        float rl = TH * 0.94F;
        float rt = TD * 0.85F;
        for (int i = 0; i < n; i++) {
            float targetX = MahjongTableLayout.riverTileCenterX(i);
            float targetZ = MahjongTableLayout.riverTileCenterZ(i);
            boolean isLast = (seat == view.getLastDiscardSeat() && i == n - 1);
            boolean isRiichiTile = (i == riichiIdx);
            int tileId = river.get(i);
            boolean matched = matchTileId >= 0 && MahjongSameTileMatcher.matchesRiverTile(matchTileId, tileId);
            float lift = i < 36
                ? (tracker.riverMatchLift[seat][i] = MahjongSameTileMatcher.stepLift(
                    tracker.riverMatchLift[seat][i], matched, frameDt))
                : (matched ? MahjongSameTileMatcher.MATCH_LIFT_HEIGHT : 0.0F);
            float glow = Math.min(1.0F, lift / MahjongSameTileMatcher.MATCH_LIFT_HEIGHT);

            float drawX = targetX;
            float drawY = (isLast ? (FELT_Y + 0.007F) : (FELT_Y + 0.004F)) + lift * (isLast ? flightProgress : 1.0F);
            float drawZ = targetZ;

            if (isLast && flightProgress < 1.0F) {
                float e = easeOutCubic(flightProgress);
                drawX = targetX * e;
                drawZ = MahjongTableLayout.HAND_Z + (targetZ - MahjongTableLayout.HAND_Z) * e;
                drawY = FELT_Y + 0.007F + 0.06F * (1.0F - e) + (float) Math.sin(flightProgress * Math.PI) * 0.10F + lift * flightProgress;
            }

            int baseR = isLast ? 255 : 246;
            int baseG = isLast ? 248 : 246;
            int baseB = isLast ? 196 : 246;
            int r = glow > 0.02F ? 255 : baseR;
            int g = glow > 0.02F ? Math.round(baseG + (246.0F - baseG) * glow) : baseG;
            int b = glow > 0.02F ? Math.round(baseB + (182.0F - baseB) * glow) : baseB;
            int tileLight = glow > 0.02F ? LightmapTextureManager.MAX_LIGHT_COORDINATE : light;
            int cell = MahjongTileAtlas.cellForTileId(tileId);

            if (isRiichiTile) {
                matrices.push();
                matrices.translate(drawX, drawY, drawZ);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90.0F));
                drawTwoToneFlatTile(matrices, vc, tileLight, 0.0F, 0.0F, 0.0F, rw, rt, rl,
                    cell, true, r, g, b);
                matrices.pop();
            } else {
                drawTwoToneFlatTile(matrices, vc, tileLight, drawX, drawY, drawZ, rw, rt, rl,
                    cell, true, r, g, b);
            }
        }
        for (int k = n; k < 36; k++) {
            if (tracker.riverMatchLift[seat][k] > 0.0F) {
                tracker.riverMatchLift[seat][k] = MahjongSameTileMatcher.stepLift(tracker.riverMatchLift[seat][k], false, frameDt);
            }
        }
    }

    /**
     * 计算牌面贴地文本绕 +Y 轴的正向旋转角（度）：
     * - 已入座玩家（0..3）：固定面向其座位方向（seat * 90°）；
     * - 未入座旁观者（-1）：按观察者摄像机与文本锚点的水平相对方向动态正对读者。
     */
    public static float computeViewerFacingAngleDeg(int viewerSeat,
                                                      double anchorWorldX,
                                                      double anchorWorldZ,
                                                      double camX,
                                                      double camZ) {
        if (viewerSeat >= 0 && viewerSeat < 4) {
            return viewerSeat * 90.0F;
        }
        double dx = camX - anchorWorldX;
        double dz = camZ - anchorWorldZ;
        if ((dx * dx + dz * dz) < 1.0E-4D) {
            return 0.0F;
        }
        return (float) Math.toDegrees(Math.atan2(dx, dz));
    }

    private static float resolveViewerFacingAngleDeg(MahjongClientView view,
                                                     double anchorWorldX,
                                                     double anchorWorldZ) {
        int viewerSeat = view != null ? view.getViewerSeat() : -1;
        if (viewerSeat >= 0 && viewerSeat < 4) {
            return viewerSeat * 90.0F;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
            Camera cam = mc.gameRenderer.getCamera();
            Vec3d camPos = cam.getPos();
            return computeViewerFacingAngleDeg(-1, anchorWorldX, anchorWorldZ, camPos.x, camPos.z);
        }
        return 0.0F;
    }

    private void renderFlatWorldText(MatrixStack matrices,
                                     VertexConsumerProvider vertexConsumers,
                                     int light,
                                     float localX,
                                     float localY,
                                     float localZ,
                                     float angleYDeg,
                                     float scale,
                                     String line1,
                                     int color1,
                                     String line2,
                                     int color2) {
        if ((line1 == null || line1.isEmpty()) && (line2 == null || line2.isEmpty())) {
            return;
        }
        matrices.push();
        matrices.translate(localX, localY, localZ);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(angleYDeg));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-90.0F));
        matrices.scale(scale, -scale, scale);
        Matrix4f mat = matrices.peek().getPositionMatrix();
        if (line1 != null && !line1.isEmpty()) {
            int w1 = this.textRenderer.getWidth(line1);
            float y1 = (line2 != null && !line2.isEmpty()) ? -8.5F : -4.0F;
            this.textRenderer.draw(line1, -w1 * 0.5F, y1, color1, false,
                mat, vertexConsumers, TextRenderer.TextLayerType.NORMAL, 0x60000000, light);
        }
        if (line2 != null && !line2.isEmpty()) {
            int w2 = this.textRenderer.getWidth(line2);
            this.textRenderer.draw(line2, -w2 * 0.5F, 1.5F, color2, false,
                mat, vertexConsumers, TextRenderer.TextLayerType.NORMAL, 0x60000000, light);
        }
        matrices.pop();
    }

    private void renderCenterLabel(MatrixStack matrices,
                                   VertexConsumerProvider vertexConsumers,
                                   int light,
                                   BlockPos tablePos,
                                   MahjongClientView view,
                                   String text,
                                   int argb,
                                   float yPos) {
        if (text == null || text.isEmpty()) {
            return;
        }
        float angleY = resolveViewerFacingAngleDeg(view, tablePos.getX() + 0.5D, tablePos.getZ() + 0.5D);
        renderFlatWorldText(matrices, vertexConsumers, light,
            0.5F, yPos, 0.5F, angleY, 0.0092F,
            text, argb, null, 0);
    }

    private void renderSeatEdgeLabels(MatrixStack matrices,
                                      VertexConsumerProvider vertexConsumers,
                                      int light,
                                      BlockPos tablePos,
                                      MahjongClientView view) {
        String[] winds = new String[] {"东", "南", "西", "北"};
        float labelY = FELT_Y + 0.005F;
        float[] xz = new float[2];
        for (int s = 0; s < 4; s++) {
            MahjongTableLayout.seatLocalToWorldXZ(
                s, MahjongTableLayout.SEAT_LABEL_LOCAL_X, MahjongTableLayout.SEAT_LABEL_LOCAL_Z, xz);
            float localX = 0.5F + xz[0];
            float localZ = 0.5F + xz[1];
            float angleY = resolveViewerFacingAngleDeg(view,
                tablePos.getX() + localX, tablePos.getZ() + localZ);

            int windIdx = (view != null && view.getPhase() != GamePhase.INIT)
                ? ((s - view.getDealerSeat() + 4) & 3)
                : (s & 3);
            String wind = winds[windIdx];
            if (view == null || view.getPhase() == GamePhase.INIT) {
                String seatName = (view != null && view.isSeatOccupied(s) && view.getSeatName(s) != null)
                    ? view.getSeatName(s) : "";
                String line1 = !seatName.isEmpty() ? (wind + "·" + trimCompactName(seatName)) : wind;
                int c1 = (view != null && view.isSeatOccupied(s)) ? 0xFFEAF6EA : 0xFFB8D4B8;
                renderFlatWorldText(matrices, vertexConsumers, light,
                    localX, labelY, localZ, angleY, 0.0050F,
                    line1, c1, null, 0);
                continue;
            }

            boolean isDealer = (s == view.getDealerSeat());
            boolean isTurn = (s == view.getCurrentSeat());
            String line1 = wind + (isDealer ? "[庄] " : " ") + view.getScore(s);
            int c1 = isTurn ? 0xFFFFE67A : (isDealer ? 0xFFF7C97E : 0xFFEAF6EA);

            StringBuilder tags = new StringBuilder();
            if (view.isWon(s)) {
                tags.append("胡");
            } else if (view.isRiichi(s)) {
                tags.append("立直");
            } else if (view.isSeatTenpai(s)) {
                tags.append("听牌");
            }
            int lackOrd = view.getLackSuitOrdinal(s);
            if (lackOrd >= 0 && lackOrd < TileSuit.values().length) {
                TileSuit lackSuit = TileSuit.values()[lackOrd];
                if (lackSuit == TileSuit.WAN || lackSuit == TileSuit.BING || lackSuit == TileSuit.TIAO) {
                    if (tags.length() > 0) {
                        tags.append("·");
                    }
                    tags.append("缺").append(shortSuitChar(lackSuit));
                }
            }
            String line2 = tags.length() > 0 ? tags.toString() : null;
            int c2 = view.isWon(s) ? 0xFFFF8866 : (view.isRiichi(s) ? 0xFFFFD866 : 0xFF7AECE0);

            renderFlatWorldText(matrices, vertexConsumers, light,
                localX, labelY, localZ, angleY, 0.0046F,
                line1, c1, line2, c2);
        }
    }

    private static String trimCompactName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() > 6) {
            return s.substring(0, 6) + "…";
        }
        return s;
    }

    private static String shortSuitChar(TileSuit suit) {
        if (suit == TileSuit.WAN) {
            return "万";
        }
        if (suit == TileSuit.BING) {
            return "筒";
        }
        if (suit == TileSuit.TIAO) {
            return "条";
        }
        return "";
    }

    private static float easeOutCubic(float t) {
        float c = Math.max(0.0F, Math.min(1.0F, t));
        float inv = 1.0F - c;
        return 1.0F - inv * inv * inv;
    }

    private static void drawTwoToneStandingTile(MatrixStack matrices,
                                                VertexConsumer vc,
                                                int light,
                                                float cx,
                                                float baseY,
                                                float cz,
                                                float w,
                                                float h,
                                                float d,
                                                int faceCell,
                                                boolean showFront,
                                                int r,
                                                int g,
                                                int b) {
        float x0 = cx - w * 0.5F;
        float x1 = cx + w * 0.5F;
        float y0 = baseY;
        float y1 = baseY + h;
        float zBack = cz - d * 0.50F;
        float zSplit = cz - d * 0.18F;
        float zFront = cz + d * 0.50F;

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f mat = entry.getPositionMatrix();

        int backCell = MahjongTileAtlas.CELL_BACK;
        emitQuad(vc, entry, mat, light, x1, y0, zBack, x0, y0, zBack, x0, y1, zBack, x1, y1, zBack,
            0.0F, 0.0F, -1.0F, backCell, (r * 238) / 255, (g * 242) / 255, (b * 238) / 255);
        emitQuad(vc, entry, mat, light, x0, y1, zSplit, x1, y1, zSplit, x1, y1, zBack, x0, y1, zBack,
            0.0F, 1.0F, 0.0F, backCell, r, g, b);
        emitQuad(vc, entry, mat, light, x0, y0, zBack, x1, y0, zBack, x1, y0, zSplit, x0, y0, zSplit,
            0.0F, -1.0F, 0.0F, backCell, (r * 200) / 255, (g * 200) / 255, (b * 200) / 255);
        emitQuad(vc, entry, mat, light, x0, y0, zBack, x0, y0, zSplit, x0, y1, zSplit, x0, y1, zBack,
            -1.0F, 0.0F, 0.0F, backCell, (r * 225) / 255, (g * 225) / 255, (b * 225) / 255);
        emitQuad(vc, entry, mat, light, x1, y0, zSplit, x1, y0, zBack, x1, y1, zBack, x1, y1, zSplit,
            1.0F, 0.0F, 0.0F, backCell, (r * 225) / 255, (g * 225) / 255, (b * 225) / 255);

        int frontCell = showFront ? faceCell : backCell;
        int sideCell = MahjongTileAtlas.CELL_SIDE;
        emitQuad(vc, entry, mat, light, x0, y0, zFront, x1, y0, zFront, x1, y1, zFront, x0, y1, zFront,
            0.0F, 0.0F, 1.0F, frontCell, r, g, b);
        emitQuad(vc, entry, mat, light, x0, y1, zFront, x1, y1, zFront, x1, y1, zSplit, x0, y1, zSplit,
            0.0F, 1.0F, 0.0F, sideCell, r, g, b);
        emitQuad(vc, entry, mat, light, x0, y0, zSplit, x1, y0, zSplit, x1, y0, zFront, x0, y0, zFront,
            0.0F, -1.0F, 0.0F, sideCell, (r * 205) / 255, (g * 205) / 255, (b * 205) / 255);
        emitQuad(vc, entry, mat, light, x0, y0, zSplit, x0, y0, zFront, x0, y1, zFront, x0, y1, zSplit,
            -1.0F, 0.0F, 0.0F, sideCell, (r * 232) / 255, (g * 232) / 255, (b * 232) / 255);
        emitQuad(vc, entry, mat, light, x1, y0, zFront, x1, y0, zSplit, x1, y1, zSplit, x1, y1, zFront,
            1.0F, 0.0F, 0.0F, sideCell, (r * 232) / 255, (g * 232) / 255, (b * 232) / 255);
    }

    private static void drawTwoToneFlatTile(MatrixStack matrices,
                                            VertexConsumer vc,
                                            int light,
                                            float cx,
                                            float baseY,
                                            float cz,
                                            float w,
                                            float thick,
                                            float len,
                                            int topFaceCell,
                                            boolean faceUp,
                                            int r,
                                            int g,
                                            int b) {
        float x0 = cx - w * 0.5F;
        float x1 = cx + w * 0.5F;
        float y0 = baseY;
        float y1 = baseY + thick;
        float ySplit = faceUp ? (baseY + thick * 0.32F) : (baseY + thick * 0.68F);
        float z0 = cz - len * 0.5F;
        float z1 = cz + len * 0.5F;

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f mat = entry.getPositionMatrix();

        int lowerCell = faceUp ? MahjongTileAtlas.CELL_BACK : MahjongTileAtlas.CELL_SIDE;
        int upperCell = faceUp ? MahjongTileAtlas.CELL_SIDE : MahjongTileAtlas.CELL_BACK;
        int topCell = faceUp ? topFaceCell : MahjongTileAtlas.CELL_BACK;

        emitQuad(vc, entry, mat, light, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1,
            0.0F, -1.0F, 0.0F, lowerCell, (r * 200) / 255, (g * 200) / 255, (b * 200) / 255);
        emitQuad(vc, entry, mat, light, x0, y0, z1, x1, y0, z1, x1, ySplit, z1, x0, ySplit, z1,
            0.0F, 0.0F, 1.0F, lowerCell, (r * 235) / 255, (g * 235) / 255, (b * 235) / 255);
        emitQuad(vc, entry, mat, light, x1, y0, z0, x0, y0, z0, x0, ySplit, z0, x1, ySplit, z0,
            0.0F, 0.0F, -1.0F, lowerCell, (r * 235) / 255, (g * 235) / 255, (b * 235) / 255);
        emitQuad(vc, entry, mat, light, x0, y0, z0, x0, y0, z1, x0, ySplit, z1, x0, ySplit, z0,
            -1.0F, 0.0F, 0.0F, lowerCell, (r * 222) / 255, (g * 222) / 255, (b * 222) / 255);
        emitQuad(vc, entry, mat, light, x1, y0, z1, x1, y0, z0, x1, ySplit, z0, x1, ySplit, z1,
            1.0F, 0.0F, 0.0F, lowerCell, (r * 222) / 255, (g * 222) / 255, (b * 222) / 255);

        emitQuad(vc, entry, mat, light, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0,
            0.0F, 1.0F, 0.0F, topCell, r, g, b);
        emitQuad(vc, entry, mat, light, x0, ySplit, z1, x1, ySplit, z1, x1, y1, z1, x0, y1, z1,
            0.0F, 0.0F, 1.0F, upperCell, (r * 238) / 255, (g * 238) / 255, (b * 238) / 255);
        emitQuad(vc, entry, mat, light, x1, ySplit, z0, x0, ySplit, z0, x0, y1, z0, x1, y1, z0,
            0.0F, 0.0F, -1.0F, upperCell, (r * 238) / 255, (g * 238) / 255, (b * 238) / 255);
        emitQuad(vc, entry, mat, light, x0, ySplit, z0, x0, ySplit, z1, x0, y1, z1, x0, y1, z0,
            -1.0F, 0.0F, 0.0F, upperCell, (r * 226) / 255, (g * 226) / 255, (b * 226) / 255);
        emitQuad(vc, entry, mat, light, x1, ySplit, z1, x1, ySplit, z0, x1, y1, z0, x1, y1, z1,
            1.0F, 0.0F, 0.0F, upperCell, (r * 226) / 255, (g * 226) / 255, (b * 226) / 255);
    }

    private static void drawSolidBox(MatrixStack matrices,
                                     VertexConsumer vc,
                                     int light,
                                     float cx,
                                     float baseY,
                                     float cz,
                                     float w,
                                     float thick,
                                     float len,
                                     int topCell,
                                     int sideCell,
                                     int r,
                                     int g,
                                     int b) {
        float x0 = cx - w * 0.5F;
        float x1 = cx + w * 0.5F;
        float y0 = baseY;
        float y1 = baseY + thick;
        float z0 = cz - len * 0.5F;
        float z1 = cz + len * 0.5F;

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f mat = entry.getPositionMatrix();

        emitQuad(vc, entry, mat, light, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0,
            0.0F, 1.0F, 0.0F, topCell, r, g, b);
        emitQuad(vc, entry, mat, light, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1,
            0.0F, -1.0F, 0.0F, sideCell, (r * 200) / 255, (g * 200) / 255, (b * 200) / 255);
        emitQuad(vc, entry, mat, light, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1,
            0.0F, 0.0F, 1.0F, sideCell, (r * 235) / 255, (g * 235) / 255, (b * 235) / 255);
        emitQuad(vc, entry, mat, light, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0,
            0.0F, 0.0F, -1.0F, sideCell, (r * 235) / 255, (g * 235) / 255, (b * 235) / 255);
        emitQuad(vc, entry, mat, light, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0,
            -1.0F, 0.0F, 0.0F, sideCell, (r * 220) / 255, (g * 220) / 255, (b * 220) / 255);
        emitQuad(vc, entry, mat, light, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1,
            1.0F, 0.0F, 0.0F, sideCell, (r * 220) / 255, (g * 220) / 255, (b * 220) / 255);
    }

    private static void emitQuad(VertexConsumer vc,
                                 MatrixStack.Entry entry,
                                 Matrix4f mat,
                                 int light,
                                 float x0, float y0, float z0,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 float x3, float y3, float z3,
                                 float nx, float ny, float nz,
                                 int cell,
                                 int r, int g, int b) {
        float u0 = MahjongTileAtlas.u0(cell);
        float v0 = MahjongTileAtlas.v0(cell);
        float u1 = MahjongTileAtlas.u1(cell);
        float v1 = MahjongTileAtlas.v1(cell);

        vc.vertex(mat, x0, y0, z0).color(r, g, b, 255).texture(u0, v1)
            .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(mat, x1, y1, z1).color(r, g, b, 255).texture(u1, v1)
            .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(mat, x2, y2, z2).color(r, g, b, 255).texture(u1, v0)
            .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(mat, x3, y3, z3).color(r, g, b, 255).texture(u0, v0)
            .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
    }
}
