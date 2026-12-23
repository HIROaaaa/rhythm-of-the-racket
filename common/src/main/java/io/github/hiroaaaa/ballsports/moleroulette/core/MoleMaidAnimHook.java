package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.Collection;
import java.util.Locale;

public final class MoleMaidAnimHook {
    private static final String[] TAIL_BONE_KEYS = {"tail", "mtail", "foxtail", "tail1", "tail_root", "weiba"};
    private static final String[] HAIR_EXCLUSIONS = {"pigtail", "ponytail", "twintail", "sidetail", "hair", "braid"};

    private MoleMaidAnimHook() {
    }

    public static boolean isWineFoxModel(String modelId) {
        if (modelId == null || modelId.isEmpty()) {
            return false;
        }
        String norm = modelId.toLowerCase(Locale.ROOT);
        return norm.contains("winefox") || norm.contains("wine_fox") || norm.contains("snowfox");
    }

    /** True only for actual tail bones, excluding hairstyle bones like pigtail/ponytail/twintail. */
    public static boolean isTailBoneName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT).replace("-", "_");
        for (int i = 0; i < HAIR_EXCLUSIONS.length; i++) {
            if (lower.contains(HAIR_EXCLUSIONS[i])) {
                return false;
            }
        }
        for (int i = 0; i < TAIL_BONE_KEYS.length; i++) {
            if (lower.contains(TAIL_BONE_KEYS[i])) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasTailBone(Collection<String> boneNames) {
        if (boneNames == null || boneNames.isEmpty()) {
            return false;
        }
        for (String name : boneNames) {
            if (isTailBoneName(name)) {
                return true;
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
            return isHit ? AnimationVariant.WINE_FOX_TAIL_PULL : AnimationVariant.WINE_FOX_TAIL_WHIP;
        }
        return isHit ? AnimationVariant.STANDARD : AnimationVariant.DODGE_TAUNT;
    }
}
