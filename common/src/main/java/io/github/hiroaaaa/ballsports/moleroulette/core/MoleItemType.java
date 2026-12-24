package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.Random;

/**
 * Item catalog for Mole Roulette. Items are public in both players' HUDs, while their
 * phase and role restrictions are strictly enforced by {@link MoleRouletteEngine}.
 */
public enum MoleItemType {
    MAGNIFYING_GLASS(0, MoleRole.ATTACKER, false, "item.ballsports.mole_roulette.magnifying_glass", "M", 0xFF38BDF8),
    HOLE_BOARD(1, MoleRole.ATTACKER, true, "item.ballsports.mole_roulette.hole_board", "B", 0xFFD97706),
    HEAVY_MALLET(2, MoleRole.ATTACKER, false, "item.ballsports.mole_roulette.heavy_mallet", "H", 0xFFEF4444),
    DECOY_BELL(3, MoleRole.HIDER, true, "item.ballsports.mole_roulette.decoy_bell", "D", 0xFFFACC15),
    SUBSTITUTE_DOLL(4, MoleRole.HIDER, false, "item.ballsports.mole_roulette.substitute_doll", "S", 0xFFA855F7),
    SAFETY_HELMET(5, MoleRole.NONE, false, "item.ballsports.mole_roulette.safety_helmet", "A", 0xFF22C55E),
    HEALING_CARROT(6, MoleRole.NONE, false, "item.ballsports.mole_roulette.healing_carrot", "C", 0xFFFB923C),
    STEAL_GLOVE(7, MoleRole.NONE, false, "item.ballsports.mole_roulette.steal_glove", "G", 0xFFF43F5E),
    TREMOR_DRUM(8, MoleRole.ATTACKER, false, "item.ballsports.mole_roulette.tremor_drum", "T", 0xFF8B5CF6),
    THORN_VEST(9, MoleRole.HIDER, false, "item.ballsports.mole_roulette.thorn_vest", "V", 0xFFEC4899),
    FORTUNE_DICE(10, MoleRole.NONE, false, "item.ballsports.mole_roulette.fortune_dice", "F", 0xFF14B8A6);

    private final int id;
    /** NONE means universal (usable by whichever side currently holds the active turn). */
    private final MoleRole requiredRole;
    private final boolean needsTargetHole;
    private final String translationKey;
    private final String badgeCode;
    private final int badgeColor;

    MoleItemType(int id, MoleRole requiredRole, boolean needsTargetHole,
                 String translationKey, String badgeCode, int badgeColor) {
        this.id = id;
        this.requiredRole = requiredRole;
        this.needsTargetHole = needsTargetHole;
        this.translationKey = translationKey;
        this.badgeCode = badgeCode;
        this.badgeColor = badgeColor;
    }

    public int getId() {
        return id;
    }

    public MoleRole getRequiredRole() {
        return requiredRole;
    }

    public boolean needsTargetHole() {
        return needsTargetHole;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public String getBadgeCode() {
        return badgeCode;
    }

    public int getBadgeColor() {
        return badgeColor;
    }

    public boolean isUniversal() {
        return requiredRole == MoleRole.NONE;
    }

    public boolean isUsableIn(MolePhase phase, MoleRole role) {
        if (role == MoleRole.NONE) {
            return false;
        }
        if (phase == MolePhase.HIDE_PHASE) {
            if (this == HOLE_BOARD && role == MoleRole.ATTACKER) {
                return true;
            }
            if (role != MoleRole.HIDER) {
                return false;
            }
            return requiredRole == MoleRole.HIDER || requiredRole == MoleRole.NONE;
        }
        if (phase == MolePhase.ATTACK_PHASE) {
            if (role != MoleRole.ATTACKER) {
                return false;
            }
            return requiredRole == MoleRole.ATTACKER || requiredRole == MoleRole.NONE;
        }
        return false;
    }

    public static MoleItemType byId(int id) {
        MoleItemType[] values = values();
        for (int i = 0; i < values.length; i++) {
            if (values[i].id == id) {
                return values[i];
            }
        }
        return null;
    }

    public static MoleItemType drawRandom(Random rng) {
        MoleItemType[] values = values();
        return values[rng.nextInt(values.length)];
    }
}
