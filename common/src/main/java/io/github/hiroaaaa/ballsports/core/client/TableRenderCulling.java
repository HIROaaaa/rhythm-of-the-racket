package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Unified O(1) zero-allocation client render distance culling for all tabletop, card,
 * board, and billiards games.
 *
 * <p>Uses squared Euclidean distance from the main rendering camera ({@code Camera.getPos()})
 * with zero {@code Math.sqrt} and zero per-frame allocations so overhead views, scroll zoom,
 * and shader shadow passes cull accurately without ever popping out table bodies or
 * hiding objects from an active participant.
 */
public final class TableRenderCulling {

    public static final double MIN_MULTIPLIER = 0.5D;
    public static final double MAX_MULTIPLIER = 4.0D;
    public static final double DEFAULT_MULTIPLIER = 1.0D;

    /** Per-game graded culling radii (blocks) for floating overlays and small dynamic props. */
    public enum TableKind {
        BILLIARDS(20.0D, 28.0D),
        XIANGQI(18.0D, 24.0D),
        MAHJONG(20.0D, 26.0D),
        CARD(18.0D, 24.0D),
        BOARD_GAME(20.0D, 26.0D);

        public final double overlayDistance;
        public final double detailDistance;

        TableKind(double overlayDistance, double detailDistance) {
            this.overlayDistance = overlayDistance;
            this.detailDistance = detailDistance;
        }
    }

    private TableRenderCulling() {
    }

    public static double sanitizeMultiplier(double multiplier) {
        if (!Double.isFinite(multiplier) || multiplier <= 0.0D) {
            return DEFAULT_MULTIPLIER;
        }
        if (multiplier < MIN_MULTIPLIER) {
            return MIN_MULTIPLIER;
        }
        if (multiplier > MAX_MULTIPLIER) {
            return MAX_MULTIPLIER;
        }
        return multiplier;
    }

    /**
     * Pure O(1) zero-allocation squared-distance predicate.
     * Participants and disabled culling always return {@code true}.
     */
    public static boolean shouldRender(double camX, double camY, double camZ,
                                       double targetX, double targetY, double targetZ,
                                       double baseDistance, boolean enabled,
                                       double multiplier, boolean isParticipant) {
        if (isParticipant || !enabled) {
            return true;
        }
        if (!(baseDistance > 0.0D) || !Double.isFinite(baseDistance)) {
            return false;
        }
        double eff = baseDistance * sanitizeMultiplier(multiplier);
        double dx = camX - targetX;
        double dy = camY - targetY;
        double dz = camZ - targetZ;
        return (dx * dx + dy * dy + dz * dz) <= (eff * eff);
    }

    public static boolean shouldRenderOverlay(double camX, double camY, double camZ,
                                              double targetX, double targetY, double targetZ,
                                              TableKind kind, boolean enabled,
                                              double multiplier, boolean isParticipant) {
        return kind == null || shouldRender(camX, camY, camZ, targetX, targetY, targetZ,
                kind.overlayDistance, enabled, multiplier, isParticipant);
    }

    public static boolean shouldRenderDetail(double camX, double camY, double camZ,
                                             double targetX, double targetY, double targetZ,
                                             TableKind kind, boolean enabled,
                                             double multiplier, boolean isParticipant) {
        return kind == null || shouldRender(camX, camY, camZ, targetX, targetY, targetZ,
                kind.detailDistance, enabled, multiplier, isParticipant);
    }

    public static boolean shouldRenderOverlay(BlockPos pos, TableKind kind, boolean isParticipant) {
        if (isParticipant || pos == null || kind == null) {
            return true;
        }
        return checkCamera(pos, kind.overlayDistance);
    }

    public static boolean shouldRenderDetail(BlockPos pos, TableKind kind, boolean isParticipant) {
        if (isParticipant || pos == null || kind == null) {
            return true;
        }
        return checkCamera(pos, kind.detailDistance);
    }

    private static boolean checkCamera(BlockPos pos, double baseDistance) {
        if (!BallSportsClientSettings.isTableCullingEnabled()) {
            return true;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.gameRenderer == null) {
            return true;
        }
        Camera cam = mc.gameRenderer.getCamera();
        if (cam == null) {
            return true;
        }
        Vec3d p = cam.getPos();
        return shouldRender(p.x, p.y, p.z,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                baseDistance, true, BallSportsClientSettings.getTableCullingMultiplier(), false);
    }
}
