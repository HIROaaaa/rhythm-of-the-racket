package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import java.util.List;
import java.util.Random;

/**
 * Pure Java 8 table-level voice arbiter for Spirit Folios.
 *
 * <p>Resolves settlement-node voice candidates to at most one real-maid speaker per step,
 * enforces table-wide anti-overlap cooldowns (preventing TNT/End-pulse AOE hit overlap),
 * lets highlight events (totem, mob skills, dimension shift, KO, win/lose) preempt routine
 * lines, applies low probability + independent long cooldown to {@code folio_turn}, and
 * strictly ignores humans and empty-seat virtual AI.</p>
 */
public final class FolioVoiceArbiter {
    public static final int RANK_RESULT = 100;
    public static final int RANK_KO = 95;
    public static final int RANK_TOTEM = 92;
    public static final int RANK_DIMENSION = 88;
    public static final int RANK_SKILL = 82;
    public static final int RANK_TNT = 78;
    public static final int RANK_STORM = 76;
    public static final int RANK_LOW_HP = 74;
    public static final int RANK_MILK = 68;
    public static final int RANK_CRAFT = 66;
    public static final int RANK_START = 65;
    public static final int RANK_CONTROL = 62;
    public static final int RANK_EQUIP = 58;
    public static final int RANK_HEAL_RESCUE = 56;
    public static final int RANK_HEAL = 55;
    public static final int RANK_STORM_AMBIENT = 54;
    public static final int RANK_HEAL_FALLBACK = 53;
    public static final int RANK_BLOCK = 52;
    public static final int RANK_HIT = 46;
    public static final int RANK_ATTACK = 40;
    public static final int RANK_TURN = 15;

    /** Minimum table-wide spacing for routine (LOW/MEDIUM) lines (4.0s floor, stretched to clip length). */
    public static final int TABLE_GLOBAL_COOLDOWN_TICKS = 80;
    /** Minimum gap before a strictly higher-priority/tier highlight may preempt an active line (1.0s). */
    public static final int HIGH_PREEMPT_COOLDOWN_TICKS = 20;
    /** Table-wide spacing between equal-or-lower-rank HIGH events (e.g. AOE multi-low-HP) (3.0s). */
    public static final int HIGH_SAME_TIER_COOLDOWN_TICKS = 60;
    /** Per-maid routine spacing so multiple seated maids alternate naturally (5.0s). */
    public static final int PER_MAID_ROUTINE_COOLDOWN_TICKS = 100;
    /** Independent long cooldown for routine turn-start announcements (18.0s). */
    public static final int TURN_INDEPENDENT_COOLDOWN_TICKS = 360;
    /** Low trigger probability for routine turn-start announcements. */
    public static final double TURN_TRIGGER_PROBABILITY = 0.22;

    public static final class Candidate {
        public final int seat;
        public final MaidNewVoice voice;
        public final int rank;
        public final boolean tableWide;
        public final int winningTeam;

        private Candidate(int seat, MaidNewVoice voice, int rank, boolean tableWide, int winningTeam) {
            this.seat = seat;
            this.voice = voice;
            this.rank = rank;
            this.tableWide = tableWide;
            this.winningTeam = winningTeam;
        }

        public static Candidate seat(int seat, MaidNewVoice voice) {
            return new Candidate(seat, voice, rankOf(voice), false, -1);
        }

        public static Candidate seat(int seat, MaidNewVoice voice, int rank) {
            return new Candidate(seat, voice, rank, false, -1);
        }

        public static Candidate tableWide(MaidNewVoice voice, int preferredSeat) {
            return new Candidate(preferredSeat, voice, rankOf(voice), true, -1);
        }

        public static Candidate tableWide(MaidNewVoice voice, int preferredSeat, int rank) {
            return new Candidate(preferredSeat, voice, rank, true, -1);
        }

        public static Candidate matchResult(int winningTeam, int preferredSeat) {
            return new Candidate(preferredSeat, MaidNewVoice.FOLIO_WIN, RANK_RESULT, true, winningTeam);
        }
    }

    public static final class Cue {
        public final int seat;
        public final MaidNewVoice voice;
        public final int rank;

        public Cue(int seat, MaidNewVoice voice, int rank) {
            this.seat = seat;
            this.voice = voice;
            this.rank = rank;
        }
    }

    private long lastTableTick = -10000L;
    private int lastPriority = 0;
    private int lastRank = 0;
    private int lastAudioTicks = 0;
    private long lastTurnTick = -10000L;
    private final long[] lastSeatTick = new long[] { -10000L, -10000L, -10000L, -10000L };
    private int lowHpAnnouncedMask = 0;
    private boolean startEmitted = false;

    public static int rankOf(MaidNewVoice voice) {
        if (voice == null) return 0;
        switch (voice) {
            case FOLIO_WIN:
            case FOLIO_LOSE:
                return RANK_RESULT;
            case FOLIO_KO:
                return RANK_KO;
            case FOLIO_TOTEM:
                return RANK_TOTEM;
            case FOLIO_DIMENSION:
                return RANK_DIMENSION;
            case FOLIO_SKILL_CREEPER:
            case FOLIO_SKILL_SKELETON:
            case FOLIO_SKILL_ENDERMAN:
            case FOLIO_SKILL_GOLEM:
            case FOLIO_SKILL_VILLAGER:
            case FOLIO_SKILL_WITCH:
            case FOLIO_SKILL_ZOMBIE:
            case FOLIO_SKILL_WARDEN:
                return RANK_SKILL;
            case FOLIO_TNT:
                return RANK_TNT;
            case FOLIO_STORM:
                return RANK_STORM;
            case FOLIO_LOW_HP:
                return RANK_LOW_HP;
            case FOLIO_MILK:
                return RANK_MILK;
            case FOLIO_CRAFT:
                return RANK_CRAFT;
            case FOLIO_START:
                return RANK_START;
            case FOLIO_CONTROL:
                return RANK_CONTROL;
            case FOLIO_EQUIP:
                return RANK_EQUIP;
            case FOLIO_HEAL:
                return RANK_HEAL;
            case FOLIO_BLOCK:
                return RANK_BLOCK;
            case FOLIO_HIT:
                return RANK_HIT;
            case FOLIO_ATTACK:
                return RANK_ATTACK;
            case FOLIO_TURN:
                return RANK_TURN;
            default:
                return voice.priority() * 20;
        }
    }

    public static int teamOfSeat(int seat) {
        return (seat == 0 || seat == 3) ? 0 : 1;
    }

    public void reset() {
        reset(false);
    }

    public void reset(boolean preserveStartEmitted) {
        lastTableTick = -10000L;
        lastPriority = 0;
        lastRank = 0;
        lastAudioTicks = 0;
        lastTurnTick = -10000L;
        for (int i = 0; i < 4; i++) {
            lastSeatTick[i] = -10000L;
        }
        lowHpAnnouncedMask = 0;
        if (!preserveStartEmitted) {
            startEmitted = false;
        }
    }

    public void shiftPause(long elapsedTicks) {
        if (elapsedTicks <= 0L) return;
        if (lastTableTick > -5000L) lastTableTick += elapsedTicks;
        if (lastTurnTick > -5000L) lastTurnTick += elapsedTicks;
        for (int i = 0; i < 4; i++) {
            if (lastSeatTick[i] > -5000L) lastSeatTick[i] += elapsedTicks;
        }
    }

    public void syncSeatHp(int seat, boolean alive, int hp) {
        if (seat < 0 || seat >= 4) return;
        if (!alive || hp >= 2) {
            lowHpAnnouncedMask &= ~(1 << seat);
        }
    }

    public boolean isLowHpAnnounced(int seat) {
        return seat >= 0 && seat < 4 && (lowHpAnnouncedMask & (1 << seat)) != 0;
    }

    public boolean startEmitted() {
        return startEmitted;
    }

    public Cue selectStart(int realMaidMask, long nowTick, Random rng) {
        if (startEmitted || (realMaidMask & 0b1111) == 0) {
            return null;
        }
        int startSeat = pickSeatFromMask(realMaidMask & 0b1111, -1, rng);
        if (startSeat < 0) return null;
        if (!canSpeak(nowTick, startSeat, MaidNewVoice.FOLIO_START, RANK_START, rng)) {
            return null;
        }
        return new Cue(startSeat, MaidNewVoice.FOLIO_START, RANK_START);
    }

    public Cue select(List<Candidate> candidates, int realMaidMask, int aliveMask, long nowTick, Random rng) {
        int eligibleMask = realMaidMask & 0b1111;
        if (eligibleMask == 0 || candidates == null || candidates.isEmpty()) {
            return null;
        }
        Cue best = null;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate c = candidates.get(i);
            if (c == null || c.voice == null) continue;
            Cue resolved = resolveCandidate(c, eligibleMask, aliveMask, rng);
            if (resolved == null) continue;
            if (best == null || resolved.rank > best.rank
                    || (resolved.rank == best.rank && lastSeatTick[resolved.seat] < lastSeatTick[best.seat])) {
                best = resolved;
            }
        }
        if (best == null) {
            return null;
        }
        if (!canSpeak(nowTick, best.seat, best.voice, best.rank, rng)) {
            return null;
        }
        return best;
    }

    private Cue resolveCandidate(Candidate c, int eligibleMask, int aliveMask, Random rng) {
        if (c.winningTeam >= 0) {
            int winMask = teamMask(c.winningTeam) & eligibleMask;
            if (winMask != 0) {
                int aliveWin = winMask & aliveMask;
                int speaker = pickSeatFromMask(aliveWin != 0 ? aliveWin : winMask, c.seat, rng);
                return speaker >= 0 ? new Cue(speaker, MaidNewVoice.FOLIO_WIN, RANK_RESULT) : null;
            }
            int loseMask = teamMask(1 - c.winningTeam) & eligibleMask;
            if (loseMask != 0) {
                int speaker = pickSeatFromMask(loseMask, c.seat, rng);
                return speaker >= 0 ? new Cue(speaker, MaidNewVoice.FOLIO_LOSE, RANK_RESULT) : null;
            }
            return null;
        }
        if (c.tableWide) {
            int pool = (eligibleMask & aliveMask) != 0 ? (eligibleMask & aliveMask) : eligibleMask;
            int speaker = pickSeatFromMask(pool, c.seat, rng);
            return speaker >= 0 ? new Cue(speaker, c.voice, c.rank) : null;
        }
        if (c.seat < 0 || c.seat >= 4 || (eligibleMask & (1 << c.seat)) == 0) {
            return null;
        }
        return new Cue(c.seat, c.voice, c.rank);
    }

    public boolean canSpeak(long nowTick, int seat, MaidNewVoice voice, int rank, Random rng) {
        if (voice == null || seat < 0 || seat >= 4) {
            return false;
        }
        if (voice.folioResult()) {
            return true;
        }
        if (voice == MaidNewVoice.FOLIO_TURN) {
            long turnElapsed = nowTick - lastTurnTick;
            if (turnElapsed >= 0L && turnElapsed < TURN_INDEPENDENT_COOLDOWN_TICKS) {
                return false;
            }
        }
        long tableElapsed = nowTick - lastTableTick;
        if (tableElapsed >= 0L) {
            int prio = voice.priority();
            if (prio >= MaidNewVoice.HIGH) {
                boolean preempts = prio > lastPriority
                        || (rank >= RANK_DIMENSION && lastRank < RANK_DIMENSION);
                long minGap = preempts ? HIGH_PREEMPT_COOLDOWN_TICKS : HIGH_SAME_TIER_COOLDOWN_TICKS;
                if (tableElapsed < minGap) {
                    return false;
                }
            } else {
                long normalGap = Math.max(TABLE_GLOBAL_COOLDOWN_TICKS, lastAudioTicks);
                if (tableElapsed < normalGap) {
                    return false;
                }
                long maidElapsed = nowTick - lastSeatTick[seat];
                if (maidElapsed >= 0L && maidElapsed < PER_MAID_ROUTINE_COOLDOWN_TICKS) {
                    return false;
                }
            }
        }
        if (voice == MaidNewVoice.FOLIO_TURN) {
            double roll = rng == null ? 0.0 : rng.nextDouble();
            if (roll >= TURN_TRIGGER_PROBABILITY) {
                return false;
            }
        }
        return true;
    }

    public void commit(Cue cue, long nowTick) {
        if (cue == null || cue.voice == null || cue.seat < 0 || cue.seat >= 4) {
            return;
        }
        lastTableTick = nowTick;
        lastPriority = cue.voice.priority();
        lastRank = cue.rank;
        lastAudioTicks = Math.max(0, cue.voice.audioTicks());
        lastSeatTick[cue.seat] = nowTick;
        if (cue.voice == MaidNewVoice.FOLIO_START) {
            startEmitted = true;
        } else if (cue.voice == MaidNewVoice.FOLIO_TURN) {
            lastTurnTick = nowTick;
        } else if (cue.voice == MaidNewVoice.FOLIO_LOW_HP) {
            lowHpAnnouncedMask |= (1 << cue.seat);
        }
    }

    private static int teamMask(int team) {
        return team == 0 ? ((1 << 0) | (1 << 3)) : ((1 << 1) | (1 << 2));
    }

    private int pickSeatFromMask(int mask, int preferredSeat, Random rng) {
        if (mask == 0) return -1;
        if (preferredSeat >= 0 && preferredSeat < 4 && (mask & (1 << preferredSeat)) != 0) {
            return preferredSeat;
        }
        int best = -1;
        long oldest = Long.MAX_VALUE;
        int offset = rng == null ? 0 : rng.nextInt(4);
        for (int k = 0; k < 4; k++) {
            int s = (offset + k) & 3;
            if ((mask & (1 << s)) == 0) continue;
            if (lastSeatTick[s] < oldest) {
                oldest = lastSeatTick[s];
                best = s;
            }
        }
        return best;
    }
}
