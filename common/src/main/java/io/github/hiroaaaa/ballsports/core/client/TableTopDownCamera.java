package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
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

    private static final TableTopDownMath.State STATE = new TableTopDownMath.State();
    private static TableTopDownMath.Pose lastTargetPose;
    private static Vec3d lastActiveCamPos;
    private static Vec3d lastActiveCamDir;
    private static long lastFrameNanos;

    private TableTopDownCamera() {
    }

    public static void reset() {
        STATE.reset();
        lastTargetPose = null;
        lastActiveCamPos = null;
        lastActiveCamDir = null;
        lastFrameNanos = 0L;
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
        boolean next = STATE.toggle();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(PositionedSoundInstance.master(
                    SoundEvents.UI_BUTTON_CLICK, next ? 1.22F : 0.96F));
        }
        return true;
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
        double scale = (0.0012D + sens * 0.0022D);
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
            return;
        }
        Entity vehicle = mc.player.getVehicle();
        if (vehicle instanceof MahjongSeatEntity) {
            MahjongSeatEntity seatEnt = (MahjongSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            if (pos != null && mc.world.isChunkLoaded(pos)) {
                BlockEntity be = mc.world.getBlockEntity(pos);
                if (be instanceof MahjongTableBlockEntity && !be.isRemoved()) {
                    STATE.updateSession(true, KIND_MAHJONG, pos.getX(), pos.getY(), pos.getZ(), seatEnt.getSeatIndex());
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
                    return;
                }
            }
        }
        STATE.updateSession(false, KIND_NONE, 0, 0, 0, -1);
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
