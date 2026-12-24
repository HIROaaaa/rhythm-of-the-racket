package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.Arrays;

/**
 * Role-scoped immutable snapshot produced by {@link MoleRouletteEngine#createView(int)}.
 *
 * <p>Anti-leak invariant: during {@link MolePhase#HIDE_PHASE} and {@link MolePhase#ATTACK_PHASE},
 * {@link #hiddenHole} and {@link #pendingHideHole} are always {@code -1} unless the viewer is
 * the hiding side. Both network serialization and Touhou Little Maid AI consume only this type.
 */
public final class MoleViewSnapshot {
    public final MoleGameMode mode;
    public final MolePhase phase;
    public final int viewerSide; // 0, 1, or -1 for spectator
    public final MoleRole viewerRole;
    public final int attackerSide;
    public final int roundNumber;
    public final int remainingTicks;
    public final int[] hp; // length 2
    public final MoleItemType[][] items; // [2][count], public for both sides
    public final boolean[] helmetActive; // length 2, public
    public final boolean heavyMalletActive; // public
    public final boolean substituteVisibleToViewer; // hidden from attacker until hit, visible to hider/resolve
    public final boolean substituteActivePublic; // only set after resolve/end reveal
    public final int blockedHole; // active blocked hole for current round (-1 if none)
    public final int pendingBlockedHole; // scheduled block for next round (-1 if none)
    public final int excludedMask; // bitmask of holes eliminated by MAGNIFYING_GLASS this round
    public final int suspiciousMask; // public sound/particle cue mask (decoy noise) in ATTACK_PHASE+
    /** Only populated for the hider during HIDE/ATTACK, or for everyone during RESOLVE/MATCH_END. */
    public final int hiddenHole;
    /** Only populated for the hider during HIDE_PHASE. */
    public final int pendingHideHole;
    public final int attackHole; // populated during RESOLVE_* / MATCH_END
    public final int decoyRevealedHole; // populated only during RESOLVE_* / MATCH_END
    public final int lastDamage;
    public final int lastDamagedSide; // -1 if none
    public final boolean lastSubstituteTriggered;
    public final boolean lastHelmetTriggered;
    public final int winnerSide; // -1 if ongoing
    public final AnimationVariant animationVariant;
    public final boolean hiderEntityHidden;
    public final boolean faceIntoWall;
    /** Public historical counts of revealed hide spots [side][hole] (updated ONLY on resolve!). */
    public final int[][] publicHideHistory;
    /** Public historical counts of attacks [side][hole] (updated ONLY on resolve!). */
    public final int[][] publicAttackHistory;
    public final int lastRevealedHideHole;
    public final int lastResolvedSide0HpDelta;
    public final int lastResolvedSide1HpDelta;
    public final MoleAiDifficulty aiDifficulty;
    public final int[] preResolveHp; // length 2: HP before current resolve animation reveals
    public final int hpRevealTick; // tick at which hp[] and outcome banner reveal
    public final int maxHp;
    public final int supplyItemCount;
    public final boolean isSpectator;
    public final int attackerAimHole; // populated ONLY for spectators during ATTACK_PHASE
    public final boolean hiderLocked; // populated for spectators
    public final int decoyHoleVisible; // populated for hider in HIDE, spectators, or reveal
    public final boolean thornVestVisibleToViewer; // hidden from attacker until hit
    public final boolean lastThornTriggered; // public on reveal
    public final boolean attackerDiceBonus; // FORTUNE_DICE 5-6 bonus +1 damage for attacker
    public final boolean attackerTailSlam; // wine fox attacker uses WINE_FOX_TAIL_SLAM (no spoiler)
    public final int resolveElapsedTicks;

    public MoleViewSnapshot(MoleGameMode mode,
                            MolePhase phase,
                            int viewerSide,
                            MoleRole viewerRole,
                            int attackerSide,
                            int roundNumber,
                            int remainingTicks,
                            int[] hp,
                            MoleItemType[][] items,
                            boolean[] helmetActive,
                            boolean heavyMalletActive,
                            boolean substituteVisibleToViewer,
                            boolean substituteActivePublic,
                            int blockedHole,
                            int pendingBlockedHole,
                            int excludedMask,
                            int suspiciousMask,
                            int hiddenHole,
                            int pendingHideHole,
                            int attackHole,
                            int decoyRevealedHole,
                            int lastDamage,
                            int lastDamagedSide,
                            boolean lastSubstituteTriggered,
                            boolean lastHelmetTriggered,
                            int winnerSide,
                            AnimationVariant animationVariant,
                            boolean hiderEntityHidden,
                            int[][] publicHideHistory,
                            int[][] publicAttackHistory,
                            int lastRevealedHideHole,
                            int lastResolvedSide0HpDelta,
                            int lastResolvedSide1HpDelta) {
        this(mode, phase, viewerSide, viewerRole, attackerSide, roundNumber, remainingTicks,
                hp, items, helmetActive, heavyMalletActive, substituteVisibleToViewer, substituteActivePublic,
                blockedHole, pendingBlockedHole, excludedMask, suspiciousMask,
                hiddenHole, pendingHideHole, attackHole, decoyRevealedHole,
                lastDamage, lastDamagedSide, lastSubstituteTriggered, lastHelmetTriggered,
                winnerSide, animationVariant, hiderEntityHidden,
                publicHideHistory, publicAttackHistory, lastRevealedHideHole,
                lastResolvedSide0HpDelta, lastResolvedSide1HpDelta, MoleAiDifficulty.NORMAL);
    }

    public MoleViewSnapshot(MoleGameMode mode,
                            MolePhase phase,
                            int viewerSide,
                            MoleRole viewerRole,
                            int attackerSide,
                            int roundNumber,
                            int remainingTicks,
                            int[] hp,
                            MoleItemType[][] items,
                            boolean[] helmetActive,
                            boolean heavyMalletActive,
                            boolean substituteVisibleToViewer,
                            boolean substituteActivePublic,
                            int blockedHole,
                            int pendingBlockedHole,
                            int excludedMask,
                            int suspiciousMask,
                            int hiddenHole,
                            int pendingHideHole,
                            int attackHole,
                            int decoyRevealedHole,
                            int lastDamage,
                            int lastDamagedSide,
                            boolean lastSubstituteTriggered,
                            boolean lastHelmetTriggered,
                            int winnerSide,
                            AnimationVariant animationVariant,
                            boolean hiderEntityHidden,
                            int[][] publicHideHistory,
                            int[][] publicAttackHistory,
                            int lastRevealedHideHole,
                            int lastResolvedSide0HpDelta,
                            int lastResolvedSide1HpDelta,
                            MoleAiDifficulty aiDifficulty) {
        this(mode, phase, viewerSide, viewerRole, attackerSide, roundNumber, remainingTicks,
                hp, items, helmetActive, heavyMalletActive, substituteVisibleToViewer, substituteActivePublic,
                blockedHole, pendingBlockedHole, excludedMask, suspiciousMask,
                hiddenHole, pendingHideHole, attackHole, decoyRevealedHole,
                lastDamage, lastDamagedSide, lastSubstituteTriggered, lastHelmetTriggered,
                winnerSide, animationVariant, hiderEntityHidden,
                publicHideHistory, publicAttackHistory, lastRevealedHideHole,
                lastResolvedSide0HpDelta, lastResolvedSide1HpDelta, aiDifficulty, false);
    }

    public MoleViewSnapshot(MoleGameMode mode,
                            MolePhase phase,
                            int viewerSide,
                            MoleRole viewerRole,
                            int attackerSide,
                            int roundNumber,
                            int remainingTicks,
                            int[] hp,
                            MoleItemType[][] items,
                            boolean[] helmetActive,
                            boolean heavyMalletActive,
                            boolean substituteVisibleToViewer,
                            boolean substituteActivePublic,
                            int blockedHole,
                            int pendingBlockedHole,
                            int excludedMask,
                            int suspiciousMask,
                            int hiddenHole,
                            int pendingHideHole,
                            int attackHole,
                            int decoyRevealedHole,
                            int lastDamage,
                            int lastDamagedSide,
                            boolean lastSubstituteTriggered,
                            boolean lastHelmetTriggered,
                            int winnerSide,
                            AnimationVariant animationVariant,
                            boolean hiderEntityHidden,
                            int[][] publicHideHistory,
                            int[][] publicAttackHistory,
                            int lastRevealedHideHole,
                            int lastResolvedSide0HpDelta,
                            int lastResolvedSide1HpDelta,
                            MoleAiDifficulty aiDifficulty, boolean faceIntoWall) {
        this(mode, phase, viewerSide, viewerRole, attackerSide, roundNumber, remainingTicks,
                hp, items, helmetActive, heavyMalletActive, substituteVisibleToViewer, substituteActivePublic,
                blockedHole, pendingBlockedHole, excludedMask, suspiciousMask,
                hiddenHole, pendingHideHole, attackHole, decoyRevealedHole,
                lastDamage, lastDamagedSide, lastSubstituteTriggered, lastHelmetTriggered,
                winnerSide, animationVariant, hiderEntityHidden,
                publicHideHistory, publicAttackHistory, lastRevealedHideHole,
                lastResolvedSide0HpDelta, lastResolvedSide1HpDelta, aiDifficulty, faceIntoWall,
                hp, 0, MoleRouletteEngine.DEFAULT_MAX_HP, MoleRouletteEngine.DEFAULT_SUPPLY_COUNT,
                false, -1, false, decoyRevealedHole, false, false, false, false, 0);
    }

    public MoleViewSnapshot(MoleGameMode mode,
                            MolePhase phase,
                            int viewerSide,
                            MoleRole viewerRole,
                            int attackerSide,
                            int roundNumber,
                            int remainingTicks,
                            int[] hp,
                            MoleItemType[][] items,
                            boolean[] helmetActive,
                            boolean heavyMalletActive,
                            boolean substituteVisibleToViewer,
                            boolean substituteActivePublic,
                            int blockedHole,
                            int pendingBlockedHole,
                            int excludedMask,
                            int suspiciousMask,
                            int hiddenHole,
                            int pendingHideHole,
                            int attackHole,
                            int decoyRevealedHole,
                            int lastDamage,
                            int lastDamagedSide,
                            boolean lastSubstituteTriggered,
                            boolean lastHelmetTriggered,
                            int winnerSide,
                            AnimationVariant animationVariant,
                            boolean hiderEntityHidden,
                            int[][] publicHideHistory,
                            int[][] publicAttackHistory,
                            int lastRevealedHideHole,
                            int lastResolvedSide0HpDelta,
                            int lastResolvedSide1HpDelta,
                            MoleAiDifficulty aiDifficulty,
                            boolean faceIntoWall,
                            int[] preResolveHp,
                            int hpRevealTick,
                            int maxHp,
                            int supplyItemCount,
                            boolean isSpectator,
                            int attackerAimHole,
                            boolean hiderLocked,
                            int decoyHoleVisible,
                            boolean thornVestVisibleToViewer,
                            boolean lastThornTriggered,
                            boolean attackerDiceBonus,
                            boolean attackerTailSlam,
                            int resolveElapsedTicks) {
        this.faceIntoWall = faceIntoWall;
        this.preResolveHp = preResolveHp != null && preResolveHp.length == 2
                ? Arrays.copyOf(preResolveHp, 2) : Arrays.copyOf(hp, 2);
        this.hpRevealTick = Math.max(0, hpRevealTick);
        this.maxHp = MoleRouletteEngine.clampMaxHp(maxHp);
        this.supplyItemCount = MoleRouletteEngine.clampSupplyItemCount(supplyItemCount);
        this.isSpectator = isSpectator;
        this.attackerAimHole = attackerAimHole;
        this.hiderLocked = hiderLocked;
        this.decoyHoleVisible = decoyHoleVisible;
        this.thornVestVisibleToViewer = thornVestVisibleToViewer;
        this.lastThornTriggered = lastThornTriggered;
        this.attackerDiceBonus = attackerDiceBonus;
        this.attackerTailSlam = attackerTailSlam;
        this.resolveElapsedTicks = Math.max(0, resolveElapsedTicks);
        this.mode = mode;
        this.phase = phase;
        this.viewerSide = viewerSide;
        this.viewerRole = viewerRole;
        this.attackerSide = attackerSide;
        this.roundNumber = roundNumber;
        this.remainingTicks = remainingTicks;
        this.hp = Arrays.copyOf(hp, 2);
        this.items = new MoleItemType[2][];
        this.items[0] = Arrays.copyOf(items[0], items[0].length);
        this.items[1] = Arrays.copyOf(items[1], items[1].length);
        this.helmetActive = Arrays.copyOf(helmetActive, 2);
        this.heavyMalletActive = heavyMalletActive;
        this.substituteVisibleToViewer = substituteVisibleToViewer;
        this.substituteActivePublic = substituteActivePublic;
        this.blockedHole = blockedHole;
        this.pendingBlockedHole = pendingBlockedHole;
        this.excludedMask = excludedMask;
        this.suspiciousMask = suspiciousMask;
        this.hiddenHole = hiddenHole;
        this.pendingHideHole = pendingHideHole;
        this.attackHole = attackHole;
        this.decoyRevealedHole = decoyRevealedHole;
        this.lastDamage = lastDamage;
        this.lastDamagedSide = lastDamagedSide;
        this.lastSubstituteTriggered = lastSubstituteTriggered;
        this.lastHelmetTriggered = lastHelmetTriggered;
        this.winnerSide = winnerSide;
        this.animationVariant = animationVariant == null ? AnimationVariant.STANDARD : animationVariant;
        this.hiderEntityHidden = hiderEntityHidden;
        this.publicHideHistory = new int[2][MoleRouletteGeometry.HOLE_COUNT];
        this.publicAttackHistory = new int[2][MoleRouletteGeometry.HOLE_COUNT];
        for (int s = 0; s < 2; s++) {
            System.arraycopy(publicHideHistory[s], 0, this.publicHideHistory[s], 0, MoleRouletteGeometry.HOLE_COUNT);
            System.arraycopy(publicAttackHistory[s], 0, this.publicAttackHistory[s], 0, MoleRouletteGeometry.HOLE_COUNT);
        }
        this.lastRevealedHideHole = lastRevealedHideHole;
        this.lastResolvedSide0HpDelta = lastResolvedSide0HpDelta;
        this.lastResolvedSide1HpDelta = lastResolvedSide1HpDelta;
        this.aiDifficulty = aiDifficulty != null ? aiDifficulty : MoleAiDifficulty.NORMAL;
    }

    public int hiderSide() {
        return 1 - attackerSide;
    }

    public boolean isResultRevealed(double animTick) {
        return !phase.isResolve() || animTick >= hpRevealTick;
    }

    public int displayedHp(int side, double animTick) {
        if (side < 0 || side > 1) {
            return 0;
        }
        return isResultRevealed(animTick) ? hp[side] : preResolveHp[side];
    }

    public boolean isHoleExcluded(int hole) {
        return hole >= 0 && hole < MoleRouletteGeometry.HOLE_COUNT && ((excludedMask & (1 << hole)) != 0);
    }

    public boolean isHoleSuspicious(int hole) {
        return hole >= 0 && hole < MoleRouletteGeometry.HOLE_COUNT && ((suspiciousMask & (1 << hole)) != 0);
    }

    public boolean isHoleBlocked(int hole) {
        return hole >= 0 && hole == blockedHole;
    }

    public boolean isHolePendingBlocked(int hole) {
        return hole >= 0 && hole == pendingBlockedHole;
    }

    public boolean hasItem(int side, MoleItemType type) {
        if (side < 0 || side > 1 || type == null) {
            return false;
        }
        MoleItemType[] inv = items[side];
        for (int i = 0; i < inv.length; i++) {
            if (inv[i] == type) {
                return true;
            }
        }
        return false;
    }

    public int findItemSlot(int side, MoleItemType type) {
        if (side < 0 || side > 1 || type == null) {
            return -1;
        }
        MoleItemType[] inv = items[side];
        for (int i = 0; i < inv.length; i++) {
            if (inv[i] == type) {
                return i;
            }
        }
        return -1;
    }
}
