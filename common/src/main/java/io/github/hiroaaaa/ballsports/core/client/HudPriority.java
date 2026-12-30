package io.github.hiroaaaa.ballsports.core.client;

import java.util.Objects;

/**
 * Coordinates topmost 2D HUD rendering order and depth/matrix isolation.
 *
 * <p>MC 1.21.1 {@code GameRenderer.render} sets up an orthographic projection with
 * {@code zNear = 1000}, {@code zFar = ClientHooks.getGuiFarPlane() = 11000 + maxZ}
 * (where {@code maxZ >= 10000} and {@code maxZ >= 200 * gui.getLayerCount()}),
 * translates the model-view stack by {@code 10000 - zFar = -1000 - maxZ},
 * clears the depth buffer after {@code Gui.render(...)}, and only then renders {@code Screen}s.
 * Translating our HUD to {@link #resolveTopmostZ(float)} inside {@code RenderGuiEvent.Post}
 * at {@code EventPriority.LOWEST} keeps every mod 2D HUD above all vanilla/modded GuiLayers
 * and normal-priority overlays (such as Jade, Xaero's Minimap, and JourneyMap) while staying
 * strictly within the clip volume and underneath every {@code Screen} and its tooltips.
 */
public final class HudPriority {
    /** Baseline Z lift above up to 40 NeoForge GuiLayers (40 * 200 = 8000) with 2000 headroom below 10000. */
    public static final float TOPMOST_HUD_Z = 8000.0F;
    /** Headroom reserved below the orthographic near plane for nested item draws (+150) and tooltips (+400). */
    public static final float NEAR_PLANE_HEADROOM = 600.0F;
    /** NeoForge ClientHooks.getGuiFarPlane() base offset (11000 + maxZ). */
    public static final float GUI_FAR_PLANE_BASE = 11000.0F;
    /** Minimum maxZ guaranteed by ClientHooks.getGuiFarPlane() when no Screen layers are stacked. */
    public static final float MIN_GUI_MAX_Z = 10000.0F;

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
     * Computes a safe topmost PoseStack Z translation derived from {@code ClientHooks.getGuiFarPlane()}.
     * Always stays inside {@code [TOPMOST_HUD_Z, maxZ - NEAR_PLANE_HEADROOM]} when {@code maxZ} allows.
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
