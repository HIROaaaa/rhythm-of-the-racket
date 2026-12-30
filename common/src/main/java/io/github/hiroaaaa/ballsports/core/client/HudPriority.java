package io.github.hiroaaaa.ballsports.core.client;

import java.util.Objects;

/**
 * Coordinates topmost 2D HUD rendering order and depth/matrix isolation on MC 1.20.1 Forge.
 *
 * <p>MC 1.20.1 {@code GameRenderer.render} sets up an orthographic projection with
 * {@code zNear = 1000}, {@code zFar = ForgeHooksClient.getGuiFarPlane() = 1000 + 10000 * (1 + guiLayers.size())},
 * translates the model-view stack by {@code 1000 - zFar}, clears the depth buffer after
 * {@code InGameHud.render(...)}, and only then calls {@code ForgeHooksClient.drawScreen(...)}.
 * Hence the PoseStack near plane lies at {@code zFar - 2000} ({@code >= 9000} when no Screen is stacked).
 * Translating our HUD to {@link #resolveTopmostZ(float)} inside {@code RenderGuiEvent.Post}
 * at {@code EventPriority.LOWEST} keeps every mod 2D HUD above all vanilla/modded overlays
 * (such as Jade, Xaero's Minimap, and JourneyMap) while staying strictly inside the clip volume
 * and underneath every {@code Screen} and its tooltips.
 */
public final class HudPriority {
    /** Baseline Z lift inside MC 1.20.1's default [-1000, +9000] GUI PoseStack Z range. */
    public static final float TOPMOST_HUD_Z = 8000.0F;
    /** Headroom reserved below the orthographic near plane for nested item draws (+150) and tooltips (+400). */
    public static final float NEAR_PLANE_HEADROOM = 600.0F;
    /** Offset from ForgeHooksClient.getGuiFarPlane() to PoseStack near-plane Z (zFar - (zNear + 1000)). */
    public static final float GUI_FAR_PLANE_BASE = 2000.0F;
    /** Minimum PoseStack near-plane Z when guiLayers is empty (11000 - 2000 = 9000). */
    public static final float MIN_GUI_MAX_Z = 9000.0F;

    private HudPriority() {
    }

    /** Minimal graphics/GL state adapter so topmost flush/push/translate/depth/pop ordering is unit-testable. */
    public interface RenderStateOps {
        void flush();
        void pushPose();
        void translateZ(float z);
        boolean isDepthTestEnabled();
        boolean isDepthMaskEnabled();
        void setDepthTest(boolean enabled);
        void setDepthMask(boolean write);
        void popPose();
    }

    /**
     * Computes a safe topmost PoseStack Z translation derived from {@code ForgeHooksClient.getGuiFarPlane()}.
     * With default far plane {@code 11000}, returns {@code 8400} (600 units below the {@code 9000} near plane).
     */
    public static float resolveTopmostZ(float guiFarPlane) {
        if (!Float.isFinite(guiFarPlane)) {
            return TOPMOST_HUD_Z;
        }
        float maxZ = Math.max(MIN_GUI_MAX_Z, guiFarPlane - GUI_FAR_PLANE_BASE);
        return Math.max(TOPMOST_HUD_Z, maxZ - NEAR_PLANE_HEADROOM);
    }

    /**
     * Flushes prior overlays, raises PoseStack Z, disables depth test for 2D topmost compositing,
     * invokes {@code body}, then flushes and strictly restores matrix and depth state even on throw.
     */
    public static void renderTopmost(float zOffset, RenderStateOps ops, Runnable body) {
        Objects.requireNonNull(ops, "ops");
        Objects.requireNonNull(body, "body");
        float safeZ = Float.isFinite(zOffset) ? zOffset : TOPMOST_HUD_Z;
        boolean prevDepthTest = ops.isDepthTestEnabled();
        boolean prevDepthMask = ops.isDepthMaskEnabled();
        ops.flush();
        ops.pushPose();
        ops.translateZ(safeZ);
        ops.setDepthTest(false);
        try {
            body.run();
        } finally {
            try {
                ops.flush();
            } finally {
                ops.popPose();
                ops.setDepthMask(prevDepthMask);
                ops.setDepthTest(prevDepthTest);
            }
        }
    }
}
