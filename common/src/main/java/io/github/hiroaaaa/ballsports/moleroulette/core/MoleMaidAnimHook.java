package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.Collection;
import java.util.Locale;

/**
 * Phase 2 extension hook for detecting Wine Fox maid models and tail bones.
 * In Phase 1, resolves to STANDARD / DOLL_SWAP / DODGE_TAUNT while keeping the
 * bone/skin inspection contract stable for seamless Phase 2 choreography integration.
 */
public final class MoleMaidAnimHook {
    private static final String[] TAIL_BONE_KEYS = {"tail", "mtail", "foxtail", "tail1", "tail_root"};

    private MoleMaidAnimHook() {
    }

    public static boolean isWineFoxModel(String modelId) {
        if (modelId == null || modelId.isEmpty()) {
            return false;
        }
        String norm = modelId.toLowerCase(Locale.ROOT);
        return norm.contains("winefox") || norm.contains("wine_fox") || norm.contains("snowfox");
    }

    public static boolean hasTailBone(Collection<String> boneNames) {
        if (boneNames == null || boneNames.isEmpty()) {
            return false;
        }
        for (String name : boneNames) {
            if (name == null) {
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            for (int i = 0; i < TAIL_BONE_KEYS.length; i++) {
                if (lower.contains(TAIL_BONE_KEYS[i])) {
                    return true;
                }
            }
        }
        return false;
    }

    public static AnimationVariant selectVariant(String modelId, boolean isHit, boolean substituteTriggered,
                                                 boolean enableWineFoxSpecials) {
        if (substituteTriggered) {
            return AnimationVariant.DOLL_SWAP;
        }
        if (enableWineFoxSpecials && isWineFoxModel(modelId)) {
            return isHit ? AnimationVariant.WINE_FOX_TAIL_WHIP : AnimationVariant.WINE_FOX_FLY_KICK;
        }
        return isHit ? AnimationVariant.STANDARD : AnimationVariant.DODGE_TAUNT;
    }
}
