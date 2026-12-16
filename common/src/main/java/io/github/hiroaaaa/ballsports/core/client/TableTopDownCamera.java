package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.card.client.RoundScreen;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/**
 * Shared client controller for toggling between default first-person tabletop view
 * and an overhead top-down view (bound to KeyBinding U by default) for Mahjong and Card tables.
 */
public final class TableTopDownCamera {

    public static final int KIND_NONE = 0;
    public static final int KIND_MAHJONG = 1;
    public static final int KIND_CARD = 2;
    public static final int KIND_XIANGQI = 3;

    /** Default U keybinding registered in BallSportsClient. */
    public static KeyBinding keyToggleTopDown;

    public static final class CameraOverride {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;

        public CameraOverride(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    private static final double SPECTATOR_MAX_DIST = 8.0D;
    private static final double SPECTATOR_MAX_DIST_SQ = SPECTATOR_MAX_DIST * SPECTATOR_MAX_DIST;

    private static final TableTopDownMath.State STATE = new TableTopDownMath.State();
    private static final TableTopDownMath.ZoomState ZOOM = new TableTopDownMath.ZoomState();
    private static TableTopDownMath.Pose lastTargetPose;
    private static Vec3d lastActiveCamPos;
    private static Vec3d lastActiveCamDir;
    private static long lastFrameNanos;
    private static long lastZoomFrameNanos;
    private static BlockPos zoomTablePos;
    private static int zoomTableKind;
    private static boolean zoomSpectator;

    private TableTopDownCamera() {
    }

    public static void reset() {
        STATE.reset();
        resetZoom();
        lastTargetPose = null;
        lastActiveCamPos = null;
        lastActiveCamDir = null;
        lastFrameNanos = 0L;
        lastZoomFrameNanos = 0L;
    }

    public static void resetZoom() {
        ZOOM.reset();
        zoomTablePos = null;
        zoomTableKind = KIND_NONE;
        zoomSpectator = false;
    }

    public static double getZoomFactor() {
        return ZOOM.currentZoom();
    }

    public static boolean isZoomed() {
        return ZOOM.isZoomed();
    }

    public static double applyZoomToFov(double baseFovDeg) {
        long now = System.nanoTime();
        if (lastZoomFrameNanos == 0L) {
            lastZoomFrameNanos = now;
            ZOOM.step(0.016D);
        } else {
            long elapsed = now - lastZoomFrameNanos;
            if (elapsed >= 500_000L) {
                lastZoomFrameNanos = now;
                ZOOM.step(MathHelper.clamp(elapsed * 1.0e-9D, 0.001D, 0.05D));
            }
        }
        return ZOOM.applyToFov(baseFovDeg);
    }

    public static boolean matchesToggleKey(int keyCode, int scanCode) {
        return keyToggleTopDown != null
                && !keyToggleTopDown.isUnbound()
                && keyToggleTopDown.matchesKey(keyCode, scanCode);
    }

    public static boolean isTopDownEnabled() {
        return STATE.isEnabled();
    }

    public static boolean isTopDownOrBlending() {
        return STATE.isEnabled() || STATE.blend() > 0.02F;
    }

    public static boolean isOverheadAimActive(MinecraftClient mc) {
        if (!STATE.isEnabled() || mc == null || mc.currentScreen != null || mc.player == null) {
            return false;
        }
        if (STATE.tableKind() == KIND_MAHJONG) {
            return mc.player.getVehicle() instanceof MahjongSeatEntity;
        }
        if (STATE.tableKind() == KIND_XIANGQI) {
            return mc.player.getVehicle() instanceof XiangqiSeatEntity;
        }
        return false;
    }

    public static boolean isMahjongOverheadAimActive(MinecraftClient mc) {
        return isOverheadAimActive(mc);
    }

    public static void onSeatSwapped(int kind, BlockPos pos, int newSeat) {
        if (pos == null) {
            return;
        }
        STATE.onSameTableSeatChanged(kind, pos.getX(), pos.getY(), pos.getZ(), newSeat);
        ZOOM.reset();
        lastTargetPose = null;
    }

    public static Vec3d getActiveAimOrigin(MinecraftClient mc, float tickDelta) {
        if (lastActiveCamPos != null) {
            return lastActiveCamPos;
        }
        if (mc != null && mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
            return mc.gameRenderer.getCamera().getPos();
        }
        return mc != null && mc.player != null ? mc.player.getCameraPosVec(tickDelta) : Vec3d.ZERO;
    }

    public static Vec3d getActiveAimDirection(MinecraftClient mc, float tickDelta) {
        if (lastActiveCamDir != null) {
            return lastActiveCamDir;
        }
        if (mc != null && mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
            double[] dir = TableTopDownMath.lookDirectionFromYawPitch(
                    mc.gameRenderer.getCamera().getYaw(),
                    mc.gameRenderer.getCamera().getPitch());
            return new Vec3d(dir[0], dir[1], dir[2]);
        }
        return mc != null && mc.player != null ? mc.player.getRotationVec(tickDelta) : new Vec3d(0.0D, -1.0D, 0.0D);
    }

    public static boolean toggle(MinecraftClient mc) {
        syncSession(mc);
        if (!STATE.isSeated()) {
            return false;
        }
        boolean wasEnabled = STATE.isEnabled();
        boolean next = STATE.toggle();
        if (wasEnabled && !next) {
            ZOOM.reset();
        }
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(PositionedSoundInstance.master(
                    SoundEvents.UI_BUTTON_CLICK, next ? 1.22F : 0.96F));
        }
        return true;
    }

    public static boolean onWorldMouseScroll(MinecraftClient mc, double vertical, boolean holdingSportsGear) {
        if (mc == null || mc.player == null || mc.world == null
                || vertical == 0.0D || !Double.isFinite(vertical)) {
            return false;
        }
        syncSession(mc);
        if (STATE.isSeated()) {
            if (STATE.tableKind() == KIND_MAHJONG || STATE.tableKind() == KIND_CARD) {
                return ZOOM.adjustByScroll(vertical);
            }
            return false;
        }
        if (holdingSportsGear || mc.player.isSneaking()) {
            return false;
        }
        FoundTable found = findSpectatedTable(mc);
        if (found != null) {
            if (!found.pos.equals(zoomTablePos) || zoomTableKind != found.kind || !zoomSpectator) {
                ZOOM.reset();
                zoomTablePos = found.pos;
                zoomTableKind = found.kind;
                zoomSpectator = true;
            }
            return ZOOM.adjustByScroll(vertical);
        }
        if (zoomSpectator && zoomTablePos != null && ZOOM.isZoomed()
                && isSpectatorViewStillValid(mc, zoomTablePos, zoomTableKind)) {
            return ZOOM.adjustByScroll(vertical);
        }
        return false;
    }

    public static boolean onCardRoundScroll(MinecraftClient mc, BlockPos tablePos, double vertical) {
        if (mc == null || mc.player == null || mc.world == null || tablePos == null
                || vertical == 0.0D || !Double.isFinite(vertical)) {
            return false;
        }
        syncSession(mc);
        if (STATE.isSeated() && STATE.tableKind() == KIND_CARD) {
            return ZOOM.adjustByScroll(vertical);
        }
        if (mc.player.squaredDistanceTo(Vec3d.ofCenter(tablePos)) > SPECTATOR_MAX_DIST_SQ) {
            resetZoom();
            return false;
        }
        if (!tablePos.equals(zoomTablePos) || zoomTableKind != KIND_CARD || !zoomSpectator) {
            ZOOM.reset();
            zoomTablePos = tablePos;
            zoomTableKind = KIND_CARD;
            zoomSpectator = true;
        }
        return ZOOM.adjustByScroll(vertical);
    }

    public static boolean onMahjongPopupScroll(MinecraftClient mc, BlockPos tablePos, double vertical) {
        if (mc == null || mc.player == null || mc.world == null || tablePos == null
                || vertical == 0.0D || !Double.isFinite(vertical)) {
            return false;
        }
        syncSession(mc);
        if (STATE.isSeated() && STATE.tableKind() == KIND_MAHJONG) {
            return ZOOM.adjustByScroll(vertical);
        }
        return false;
    }

    public static void onClientTick(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null) {
            reset();
            return;
        }
        syncSession(mc);
        if (mc.currentScreen == null && keyToggleTopDown != null) {
            while (keyToggleTopDown.wasPressed()) {
                if (STATE.isSeated()) {
                    toggle(mc);
                }
            }
        }
    }

    public static void onOverheadMouseDelta(MinecraftClient mc, double dx, double dy) {
        if (mc == null || !STATE.isEnabled()
                || (STATE.tableKind() != KIND_MAHJONG && STATE.tableKind() != KIND_XIANGQI)) {
            return;
        }
        double sens = mc.options != null ? mc.options.getMouseSensitivity().getValue() : 0.5D;
        double zoom = Math.max(1.0D, ZOOM.currentZoom());
        double scale = (0.0012D + sens * 0.0022D) / zoom;
        STATE.applyFocusDelta(dx * scale, dy * scale);
    }

    public static void onMahjongMouseDelta(MinecraftClient mc, double dx, double dy) {
        onOverheadMouseDelta(mc, dx, dy);
    }

    public static Text hudToggleHintText() {
        String keyName = keyToggleTopDown != null
                ? keyToggleTopDown.getBoundKeyLocalizedText().getString()
                : "U";
        String key = STATE.isEnabled()
                ? "hud.ballsports.view_hint.first_person"
                : "hud.ballsports.view_hint.topdown";
        return Text.translatable(key, keyName);
    }

    public static Text hudZoomHintText() {
        if (ZOOM.isZoomed()) {
            String mult = String.format(java.util.Locale.ROOT, "%.2f", ZOOM.targetZoom())
                    .replaceAll("0+$", "")
                    .replaceAll("\\.$", "");
            return Text.translatable("hud.ballsports.view_hint.zoom_level", mult);
        }
        return Text.translatable("hud.ballsports.view_hint.zoom");
    }

    public static CameraOverride computeCameraOverride(BlockView area,
                                                      Entity focusedEntity,
                                                      boolean thirdPerson,
                                                      Vec3d vanillaPos,
                                                      float vanillaYaw,
                                                      float vanillaPitch) {
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L
                ? 0.016D
                : MathHelper.clamp((now - lastFrameNanos) * 1.0e-9D, 0.001D, 0.05D);
        lastFrameNanos = now;

        STATE.stepBlend(dt);
        if (STATE.blend() <= 1.0e-4F || thirdPerson) {
            if (!STATE.isEnabled() && STATE.blend() <= 1.0e-4F) {
                lastTargetPose = null;
                lastActiveCamPos = null;
                lastActiveCamDir = null;
            }
            return null;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || focusedEntity != mc.player) {
            return null;
        }

        TableTopDownMath.Pose targetPose = computeTargetPoseForCurrentSeat(mc, area, focusedEntity);
        if (targetPose == null) {
            targetPose = lastTargetPose;
        } else {
            lastTargetPose = targetPose;
        }
        if (targetPose == null) {
            return null;
        }

        float s = STATE.smoothBlend();
        Vec3d targetPos = new Vec3d(targetPose.x, targetPose.y, targetPose.z);
        Vec3d blendedPos = vanillaPos.lerp(targetPos, s);
        float blendedYaw = MathHelper.lerpAngleDegrees(s, vanillaYaw, targetPose.yaw);
        float blendedPitch = MathHelper.lerp(s, vanillaPitch, targetPose.pitch);

        double[] look = TableTopDownMath.lookDirectionFromYawPitch(blendedYaw, blendedPitch);
        lastActiveCamPos = blendedPos;
        lastActiveCamDir = new Vec3d(look[0], look[1], look[2]);

        return new CameraOverride(blendedPos.x, blendedPos.y, blendedPos.z, blendedYaw, blendedPitch);
    }

    private static void syncSession(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null) {
            STATE.updateSession(false, KIND_NONE, 0, 0, 0, -1);
            resetZoom();
            return;
        }
        boolean prevSeated = STATE.isSeated();
        int prevKind = STATE.tableKind();
        int prevSeat = STATE.seatIndex();
        Entity vehicle = mc.player.getVehicle();
        if (vehicle instanceof MahjongSeatEntity) {
            MahjongSeatEntity seatEnt = (MahjongSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            if (pos != null && mc.world.isChunkLoaded(pos)) {
                BlockEntity be = mc.world.getBlockEntity(pos);
                if (be instanceof MahjongTableBlockEntity && !be.isRemoved()) {
                    int seatIdx = seatEnt.getSeatIndex();
                    STATE.updateSession(true, KIND_MAHJONG, pos.getX(), pos.getY(), pos.getZ(), seatIdx);
                    if (!prevSeated || prevKind != KIND_MAHJONG || prevSeat != seatIdx
                            || zoomSpectator || !pos.equals(zoomTablePos)) {
                        ZOOM.reset();
                    }
                    zoomTablePos = pos;
                    zoomTableKind = KIND_MAHJONG;
                    zoomSpectator = false;
                    return;
                }
            }
        } else if (vehicle instanceof CardSeatEntity) {
            CardSeatEntity seatEnt = (CardSeatEntity) vehicle;
            CardTableBlockEntity table = seatEnt.table();
            if (table != null && !table.isRemoved()) {
                int seatIdx = table.seat(mc.player.getUuid());
                if (seatIdx >= 0) {
                    BlockPos pos = table.getPos();
                    STATE.updateSession(true, KIND_CARD, pos.getX(), pos.getY(), pos.getZ(), seatIdx);
                    if (!prevSeated || prevKind != KIND_CARD || prevSeat != seatIdx
                            || zoomSpectator || !pos.equals(zoomTablePos)) {
                        ZOOM.reset();
                    }
                    zoomTablePos = pos;
                    zoomTableKind = KIND_CARD;
                    zoomSpectator = false;
                    return;
                }
            }
        } else if (vehicle instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            if (pos != null && mc.world.isChunkLoaded(pos)) {
                BlockEntity be = mc.world.getBlockEntity(pos);
                if (be instanceof XiangqiTableBlockEntity && !be.isRemoved()) {
                    STATE.updateSession(true, KIND_XIANGQI, pos.getX(), pos.getY(), pos.getZ(), seatEnt.getSeatIndex());
                    resetZoom();
                    return;
                }
            }
        }
        STATE.updateSession(false, KIND_NONE, 0, 0, 0, -1);
        if (prevSeated) {
            resetZoom();
            return;
        }
        if (zoomSpectator && zoomTablePos != null) {
            if (!isSpectatorSessionValid(mc, zoomTablePos, zoomTableKind)) {
                resetZoom();
            }
        }
    }

    private static final class FoundTable {
        final BlockPos pos;
        final int kind;

        FoundTable(BlockPos pos, int kind) {
            this.pos = pos;
            this.kind = kind;
        }
    }

    private static FoundTable findSpectatedTable(MinecraftClient mc) {
        if (mc.crosshairTarget instanceof BlockHitResult && mc.crosshairTarget.getType() == HitResult.Type.BLOCK) {
            FoundTable hit = resolveWatchableTableAt(mc, ((BlockHitResult) mc.crosshairTarget).getBlockPos());
            if (hit != null) {
                return hit;
            }
        }
        Vec3d eye = mc.player.getEyePos();
        Vec3d look = mc.player.getRotationVec(1.0F);
        BlockHitResult ray = mc.world.raycast(new RaycastContext(
                eye,
                eye.add(look.multiply(SPECTATOR_MAX_DIST)),
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE,
                mc.player));
        if (ray.getType() == HitResult.Type.BLOCK) {
            return resolveWatchableTableAt(mc, ray.getBlockPos());
        }
        return null;
    }

    private static FoundTable resolveWatchableTableAt(MinecraftClient mc, BlockPos hitPos) {
        if (hitPos == null || !mc.world.isChunkLoaded(hitPos)) {
            return null;
        }
        BlockState st = mc.world.getBlockState(hitPos);
        BlockPos center = null;
        int kind = KIND_NONE;
        if (st.getBlock() instanceof MahjongTableBlock) {
            center = hitPos;
            kind = KIND_MAHJONG;
        } else if (st.getBlock() instanceof MahjongTablePartBlock) {
            center = MahjongTablePartBlock.centerPosOf(hitPos, st);
            kind = KIND_MAHJONG;
        } else if (st.getBlock() instanceof CardTableBlock) {
            center = hitPos;
            kind = KIND_CARD;
        } else if (st.getBlock() instanceof CardTablePartBlock) {
            center = CardTablePartBlock.centerPosOf(hitPos, st);
            kind = KIND_CARD;
        }
        if (center == null || mc.player.squaredDistanceTo(Vec3d.ofCenter(center)) > SPECTATOR_MAX_DIST_SQ) {
            return null;
        }
        return isWatchableTable(mc, center, kind) ? new FoundTable(center, kind) : null;
    }

    private static boolean isWatchableTable(MinecraftClient mc, BlockPos center, int kind) {
        if (center == null || mc.world == null || !mc.world.isChunkLoaded(center)) {
            return false;
        }
        BlockEntity be = mc.world.getBlockEntity(center);
        if (be == null || be.isRemoved()) {
            return false;
        }
        if (kind == KIND_MAHJONG && be instanceof MahjongTableBlockEntity) {
            MahjongClientView view = MahjongNetwork.getClientView(center);
            return view != null && view.getPhase() != GamePhase.INIT;
        }
        if (kind == KIND_CARD && be instanceof CardTableBlockEntity) {
            CardTableBlockEntity card = (CardTableBlockEntity) be;
            return card.playing() || card.display() != null;
        }
        return false;
    }

    private static boolean isSpectatorSessionValid(MinecraftClient mc, BlockPos center, int kind) {
        if (mc.currentScreen instanceof RoundScreen) {
            RoundScreen rs = (RoundScreen) mc.currentScreen;
            return kind == KIND_CARD && center.equals(rs.tablePos())
                    && mc.player.squaredDistanceTo(Vec3d.ofCenter(center)) <= SPECTATOR_MAX_DIST_SQ;
        }
        if (mc.currentScreen != null) {
            return false;
        }
        return isSpectatorViewStillValid(mc, center, kind);
    }

    private static boolean isSpectatorViewStillValid(MinecraftClient mc, BlockPos center, int kind) {
        if (center == null || mc.player == null || mc.world == null) {
            return false;
        }
        if (mc.player.squaredDistanceTo(Vec3d.ofCenter(center)) > SPECTATOR_MAX_DIST_SQ) {
            return false;
        }
        if (!isWatchableTable(mc, center, kind)) {
            return false;
        }
        Vec3d toTable = Vec3d.ofCenter(center).subtract(mc.player.getEyePos());
        double len = toTable.length();
        if (len < 1.0e-4D) {
            return true;
        }
        Vec3d look = mc.player.getRotationVec(1.0F);
        return look.dotProduct(toTable.multiply(1.0D / len)) >= 0.15D;
    }

    private static TableTopDownMath.Pose computeTargetPoseForCurrentSeat(MinecraftClient mc,
                                                                        BlockView area,
                                                                        Entity focusedEntity) {
        if (mc == null || mc.player == null || !STATE.isSeated()) {
            return null;
        }
        Entity vehicle = mc.player.getVehicle();
        double centerX;
        double feltY;
        double centerZ;
        float seatFacingYaw;
        double desiredHeight;
        float basePitch;
        double lookBias;
        boolean mahjongAimPan;

        if (vehicle instanceof MahjongSeatEntity) {
            MahjongSeatEntity seatEnt = (MahjongSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            centerX = pos.getX() + 0.5D;
            feltY = pos.getY() + MahjongTableLayout.FELT_TOP_Y;
            centerZ = pos.getZ() + 0.5D;
            seatFacingYaw = MahjongSeatEntity.seatFacingYaw(seatEnt.getSeatIndex());
            desiredHeight = TableTopDownMath.MAHJONG_DESIRED_HEIGHT;
            basePitch = TableTopDownMath.MAHJONG_BASE_PITCH;
            lookBias = 0.16D;
            mahjongAimPan = true;
        } else if (vehicle instanceof CardSeatEntity) {
            CardSeatEntity seatEnt = (CardSeatEntity) vehicle;
            BlockPos pos = seatEnt.center();
            centerX = pos.getX() + 0.5D;
            feltY = pos.getY() + 0.96D;
            centerZ = pos.getZ() + 0.5D;
            seatFacingYaw = seatEnt.getYaw();
            desiredHeight = TableTopDownMath.CARD_DESIRED_HEIGHT;
            basePitch = TableTopDownMath.CARD_BASE_PITCH;
            lookBias = 0.12D;
            mahjongAimPan = false;
        } else if (vehicle instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            centerX = pos.getX() + 0.5D;
            feltY = pos.getY() + XiangqiVfx.BOARD_TOP_Y;
            centerZ = pos.getZ() + 0.5D;
            Direction facing = Direction.SOUTH;
            if (area != null && area.getBlockState(pos).contains(Properties.HORIZONTAL_FACING)) {
                facing = area.getBlockState(pos).get(Properties.HORIZONTAL_FACING);
            }
            seatFacingYaw = TableTopDownMath.xiangqiSeatFacingYaw(
                    facing.getOffsetX(), facing.getOffsetZ(), seatEnt.getSeatIndex());
            desiredHeight = TableTopDownMath.XIANGQI_DESIRED_HEIGHT;
            basePitch = TableTopDownMath.XIANGQI_BASE_PITCH;
            lookBias = 0.06D;
            mahjongAimPan = true;
        } else {
            return null;
        }

        // First compute nominal XZ without ceiling clamping so we can probe ceiling directly above camera too
        TableTopDownMath.Pose nominal = TableTopDownMath.computeTopDownPose(
                centerX, feltY, centerZ, seatFacingYaw, desiredHeight, Double.POSITIVE_INFINITY,
                TableTopDownMath.DEFAULT_CEILING_MARGIN, basePitch, lookBias,
                STATE.focusX(), STATE.focusZ(), mahjongAimPan);

        double ceilingY = Double.POSITIVE_INFINITY;
        if (area instanceof World) {
            World world = (World) area;
            double maxProbeY = feltY + desiredHeight + TableTopDownMath.DEFAULT_CEILING_MARGIN + 0.65D;
            ceilingY = Math.min(ceilingY, probeCeilingY(world, focusedEntity, centerX, feltY + 0.15D, centerZ, maxProbeY));
            ceilingY = Math.min(ceilingY, probeCeilingY(world, focusedEntity, nominal.x, feltY + 0.15D, nominal.z, maxProbeY));
        }

        TableTopDownMath.Pose pose = TableTopDownMath.computeTopDownPose(
                centerX, feltY, centerZ, seatFacingYaw, desiredHeight, ceilingY,
                TableTopDownMath.DEFAULT_CEILING_MARGIN, basePitch, lookBias,
                STATE.focusX(), STATE.focusZ(), mahjongAimPan);

        if (area instanceof World) {
            World world = (World) area;
            Vec3d rayStart = new Vec3d(centerX, feltY + 0.28D, centerZ);
            Vec3d camTarget = new Vec3d(pose.x, pose.y, pose.z);
            BlockHitResult los = world.raycast(new RaycastContext(
                    rayStart, camTarget,
                    RaycastContext.ShapeType.VISUAL,
                    RaycastContext.FluidHandling.NONE,
                    focusedEntity));
            if (los.getType() == HitResult.Type.BLOCK) {
                Vec3d safe = rayStart.lerp(los.getPos(), 0.85D);
                double safeY = Math.max(feltY + TableTopDownMath.MIN_SAFE_HEIGHT,
                        Math.min(pose.y, los.getPos().y - TableTopDownMath.DEFAULT_CEILING_MARGIN));
                pose = new TableTopDownMath.Pose(safe.x, safeY, safe.z, pose.yaw, pose.pitch, safeY - feltY);
            }
        }
        return pose;
    }

    private static double probeCeilingY(World world, Entity entity, double x, double startY, double z, double endY) {
        BlockHitResult hit = world.raycast(new RaycastContext(
                new Vec3d(x, startY, z),
                new Vec3d(x, endY, z),
                RaycastContext.ShapeType.VISUAL,
                RaycastContext.FluidHandling.NONE,
                entity));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getPos().y;
        }
        return Double.POSITIVE_INFINITY;
    }
}
