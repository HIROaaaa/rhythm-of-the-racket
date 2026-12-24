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
        if (norm.contains("winefox_astronaut")) return false;
        return norm.equals("geckolib:foxmaid") || norm.contains("winefox") || norm.contains("wine_fox") || norm.contains("snowfox");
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

    public static <B> int tailDepth(B bone, java.util.Set<B> chain, java.util.function.Function<B, B> parent) {
        int depth = 0;
        B cursor = parent.apply(bone);
        for (int i = 0; cursor != null && i < 32; i++, cursor = parent.apply(cursor)) {
            if (chain.contains(cursor)) depth++;
        }
        return depth;
    }

    /** Local pitch corrections follow the sloping pivot-to-pivot vectors of the winefox rig. */
    private static final float[] PITCH = {.18F, .38F, 1.12F, -.42F, -.78F, -.32F, -.18F, .03F};

    public static float whipPitch(int depth, float t) {
        float lift = MoleAnimationTimeline.progress(t, MoleAnimationTimeline.WHIP_EMERGE, MoleAnimationTimeline.WHIP_PLANT)
                * (1 - MoleAnimationTimeline.progress(t, MoleAnimationTimeline.WHIP_LAUNCH, MoleAnimationTimeline.WHIP_LAND));
        return depth < PITCH.length ? PITCH[depth] * lift + (depth == 0 ? .19F * MoleAnimationTimeline.pride(t) : 0) : 0;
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
