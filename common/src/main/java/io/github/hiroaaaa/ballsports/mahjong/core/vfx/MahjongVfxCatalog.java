package io.github.hiroaaaa.ballsports.mahjong.core.vfx;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;

import java.util.Objects;
import java.util.Set;

/**
 * 麻将牌桌纯 Java 特效事件目录与四规则和牌华丽度/语音播报分级工具（零 MC/NeoForge 依赖）。
 */
public final class MahjongVfxCatalog {

    public static final int MAX_RECENT_EVENTS = 4;

    public enum VfxType {
        ROUND_START(false),
        CHI(false),
        PON(false),
        KAN_OPEN(false),
        KAN_CONCEALED(false),
        TENPAI_LOCK(false),
        TSUMO(false),
        RON(false),
        EXHAUSTIVE_DRAW(false),
        RIICHI(true),
        DOUBLE_RIICHI(true),
        DORA_REVEAL(true),
        SICHUAN_SWAP_THREE(true),
        SICHUAN_VOID_LOCKED(true),
        SICHUAN_RAIN(true),
        SICHUAN_BLOOD_WIN(true),
        SICHUAN_END_SETTLE(true),
        FLOWER_REPLACE(true);

        private final boolean ruleSpecific;

        VfxType(boolean ruleSpecific) {
            this.ruleSpecific = ruleSpecific;
        }

        public boolean isRuleSpecific() {
            return ruleSpecific;
        }

        public static VfxType fromOrdinal(int ordinal) {
            VfxType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                return ROUND_START;
            }
            return vals[ordinal];
        }
    }

    public enum WinTier {
        NORMAL,
        MANGAN,
        YAKUMAN;

        public static WinTier fromOrdinal(int ordinal) {
            WinTier[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                return NORMAL;
            }
            return vals[ordinal];
        }

        public static WinTier max(WinTier a, WinTier b) {
            if (a == null) {
                return b == null ? NORMAL : b;
            }
            if (b == null) {
                return a;
            }
            return a.ordinal() >= b.ordinal() ? a : b;
        }
    }

    /**
     * 雀魂风格大牌番档语音分级（满贯 / 跳满 / 倍满 / 三倍满 / 役满）。
     */
    public enum WinVoiceTier {
        NONE,
        MANGAN,
        HANEMAN,
        BAIMAN,
        SANBAIMAN,
        YAKUMAN;

        public static WinVoiceTier fromOrdinal(int ordinal) {
            WinVoiceTier[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                return NONE;
            }
            return vals[ordinal];
        }

        public static WinVoiceTier max(WinVoiceTier a, WinVoiceTier b) {
            if (a == null) {
                return b == null ? NONE : b;
            }
            if (b == null) {
                return a;
            }
            return a.ordinal() >= b.ordinal() ? a : b;
        }
    }

    /**
     * 特殊和牌追加播报（岭上开花 / 抢杠 / 海底捞月或河底捞鱼）。
     */
    public enum SpecialWinCallout {
        NONE,
        RINSHAN,
        CHANKAN,
        HAITEI;

        public static SpecialWinCallout fromOrdinal(int ordinal) {
            SpecialWinCallout[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                return NONE;
            }
            return vals[ordinal];
        }
    }

    public static final class VfxEvent {
        private final long seq;
        private final VfxType type;
        private final int actorSeat;
        private final int sourceSeat;
        private final int actorMask;
        private final WinTier winTier;
        private final boolean specialBonus;
        private final WinVoiceTier winVoiceTier;
        private final SpecialWinCallout specialWinCallout;

        public VfxEvent(long seq,
                        VfxType type,
                        int actorSeat,
                        int sourceSeat,
                        int actorMask,
                        WinTier winTier,
                        boolean specialBonus) {
            this(seq, type, actorSeat, sourceSeat, actorMask, winTier, specialBonus,
                WinVoiceTier.NONE, SpecialWinCallout.NONE);
        }

        public VfxEvent(long seq,
                        VfxType type,
                        int actorSeat,
                        int sourceSeat,
                        int actorMask,
                        WinTier winTier,
                        boolean specialBonus,
                        WinVoiceTier winVoiceTier,
                        SpecialWinCallout specialWinCallout) {
            this.seq = seq;
            this.type = Objects.requireNonNull(type, "type");
            this.actorSeat = actorSeat;
            this.sourceSeat = sourceSeat;
            this.actorMask = actorMask & 0xF;
            this.winTier = winTier == null ? WinTier.NORMAL : winTier;
            this.specialBonus = specialBonus;
            this.winVoiceTier = winVoiceTier == null ? WinVoiceTier.NONE : winVoiceTier;
            this.specialWinCallout = specialWinCallout == null ? SpecialWinCallout.NONE : specialWinCallout;
        }

        public long getSeq() {
            return seq;
        }

        public VfxType getType() {
            return type;
        }

        public int getActorSeat() {
            return actorSeat;
        }

        public int getSourceSeat() {
            return sourceSeat;
        }

        public int getActorMask() {
            return actorMask;
        }

        public boolean hasActorSeatInMask(int seat) {
            return seat >= 0 && seat < 4 && (actorMask & (1 << seat)) != 0;
        }

        public WinTier getWinTier() {
            return winTier;
        }

        public boolean isSpecialBonus() {
            return specialBonus;
        }

        public WinVoiceTier getWinVoiceTier() {
            return winVoiceTier;
        }

        public SpecialWinCallout getSpecialWinCallout() {
            return specialWinCallout;
        }
    }

    private MahjongVfxCatalog() {
    }

    public static int seatBit(int seat) {
        return (seat >= 0 && seat < 4) ? (1 << seat) : 0;
    }

    public static WinTier classifyWinTier(MahjongRule rule, int fanOrHan, int fu, boolean isTopLimit) {
        String ruleId = rule != null ? rule.getRuleId() : "sichuan";
        return classifyWinTier(ruleId, fanOrHan, fu, isTopLimit);
    }

    public static WinTier classifyWinTier(String ruleId, int fanOrHan, int fu, boolean isTopLimit) {
        if (MahjongMode.isRiichi(ruleId)) {
            if (isTopLimit || fanOrHan >= 13) {
                return WinTier.YAKUMAN;
            }
            if (fanOrHan >= 5 || (fanOrHan == 4 && fu >= 40) || (fanOrHan == 3 && fu >= 70)) {
                return WinTier.MANGAN;
            }
            return WinTier.NORMAL;
        }
        if ("guobiao".equals(ruleId)) {
            if (isTopLimit || fanOrHan >= 64) {
                return WinTier.YAKUMAN;
            }
            if (fanOrHan >= 24) {
                return WinTier.MANGAN;
            }
            return WinTier.NORMAL;
        }
        if ("hk".equals(ruleId)) {
            if (isTopLimit || fanOrHan >= 8) {
                return WinTier.YAKUMAN;
            }
            if (fanOrHan >= 5) {
                return WinTier.MANGAN;
            }
            return WinTier.NORMAL;
        }
        if (isTopLimit || fanOrHan >= 6) {
            return WinTier.YAKUMAN;
        }
        if (fanOrHan >= 4) {
            return WinTier.MANGAN;
        }
        return WinTier.NORMAL;
    }

    public static WinVoiceTier classifyWinVoiceTier(MahjongRule rule,
                                                      int fanOrHan,
                                                      int fu,
                                                      boolean isYakumanOrTopLimit) {
        String ruleId = rule != null ? rule.getRuleId() : "sichuan";
        return classifyWinVoiceTier(ruleId, fanOrHan, fu, isYakumanOrTopLimit);
    }

    /**
     * 按四套规则精确划分大牌语音档位（NONE / MANGAN / HANEMAN / BAIMAN / SANBAIMAN / YAKUMAN）：
     * - riichi: >=13或役满 -> YAKUMAN；11~12 -> SANBAIMAN；8~10 -> BAIMAN；6~7 -> HANEMAN；5 / 4番40符+ / 3番70符+ -> MANGAN
     * - guobiao: >=64或顶格 -> YAKUMAN；48~63 -> BAIMAN；32~47 -> HANEMAN；24~31 -> MANGAN
     * - hk: >=10或封顶爆棚 -> YAKUMAN；8~9 -> BAIMAN；6~7 -> HANEMAN；5 -> MANGAN
     * - sichuan: >=6或极品满番 -> YAKUMAN；5 -> HANEMAN；4 -> MANGAN
     */
    public static WinVoiceTier classifyWinVoiceTier(String ruleId,
                                                      int fanOrHan,
                                                      int fu,
                                                      boolean isYakumanOrTopLimit) {
        if (MahjongMode.isRiichi(ruleId)) {
            if (isYakumanOrTopLimit || fanOrHan >= 13) {
                return WinVoiceTier.YAKUMAN;
            }
            if (fanOrHan >= 11) {
                return WinVoiceTier.SANBAIMAN;
            }
            if (fanOrHan >= 8) {
                return WinVoiceTier.BAIMAN;
            }
            if (fanOrHan >= 6) {
                return WinVoiceTier.HANEMAN;
            }
            if (fanOrHan >= 5 || (fanOrHan == 4 && fu >= 40) || (fanOrHan == 3 && fu >= 70)) {
                return WinVoiceTier.MANGAN;
            }
            return WinVoiceTier.NONE;
        }
        if ("guobiao".equals(ruleId)) {
            if (isYakumanOrTopLimit || fanOrHan >= 64) {
                return WinVoiceTier.YAKUMAN;
            }
            if (fanOrHan >= 48) {
                return WinVoiceTier.BAIMAN;
            }
            if (fanOrHan >= 32) {
                return WinVoiceTier.HANEMAN;
            }
            if (fanOrHan >= 24) {
                return WinVoiceTier.MANGAN;
            }
            return WinVoiceTier.NONE;
        }
        if ("hk".equals(ruleId)) {
            if (isYakumanOrTopLimit || fanOrHan >= 10) {
                return WinVoiceTier.YAKUMAN;
            }
            if (fanOrHan >= 8) {
                return WinVoiceTier.BAIMAN;
            }
            if (fanOrHan >= 6) {
                return WinVoiceTier.HANEMAN;
            }
            if (fanOrHan >= 5) {
                return WinVoiceTier.MANGAN;
            }
            return WinVoiceTier.NONE;
        }
        if (isYakumanOrTopLimit || fanOrHan >= 6) {
            return WinVoiceTier.YAKUMAN;
        }
        if (fanOrHan >= 5) {
            return WinVoiceTier.HANEMAN;
        }
        if (fanOrHan >= 4) {
            return WinVoiceTier.MANGAN;
        }
        return WinVoiceTier.NONE;
    }

    public static SpecialWinCallout classifySpecialWinCallout(boolean isRinshan,
                                                              boolean isRobbingKong,
                                                              boolean isLastTile) {
        if (isRobbingKong) {
            return SpecialWinCallout.CHANKAN;
        }
        if (isRinshan) {
            return SpecialWinCallout.RINSHAN;
        }
        if (isLastTile) {
            return SpecialWinCallout.HAITEI;
        }
        return SpecialWinCallout.NONE;
    }

    /**
     * 解析公开事件的基础日语播报槽位（含可降级映射：DOUBLE_RIICHI -> double_riichi / riichi；缺失文件返回 null）。
     */
    public static String resolveEventVoiceSlot(VfxType type, Set<String> availableSlots) {
        if (type == null || availableSlots == null || availableSlots.isEmpty()) {
            return null;
        }
        String preferred;
        switch (type) {
            case ROUND_START:
                preferred = "round_start";
                break;
            case CHI:
                preferred = "chi";
                break;
            case PON:
                preferred = "pon";
                break;
            case KAN_OPEN:
            case KAN_CONCEALED:
                preferred = "kan";
                break;
            case RIICHI:
                preferred = "riichi";
                break;
            case DOUBLE_RIICHI:
                if (availableSlots.contains("double_riichi")) {
                    return "double_riichi";
                }
                preferred = "riichi";
                break;
            case TENPAI_LOCK:
                preferred = "tenpai";
                break;
            case FLOWER_REPLACE:
                preferred = "flower";
                break;
            case DORA_REVEAL:
                preferred = "dora";
                break;
            case TSUMO:
                preferred = "tsumo";
                break;
            case RON:
                preferred = "ron";
                break;
            case EXHAUSTIVE_DRAW:
                preferred = "draw";
                break;
            case SICHUAN_RAIN:
                preferred = "rain";
                break;
            default:
                return null;
        }
        return availableSlots.contains(preferred) ? preferred : null;
    }

    public static String resolveSpecialWinVoiceSlot(SpecialWinCallout callout, Set<String> availableSlots) {
        if (callout == null || callout == SpecialWinCallout.NONE || availableSlots == null) {
            return null;
        }
        String slot;
        switch (callout) {
            case RINSHAN:
                slot = "rinshan";
                break;
            case CHANKAN:
                slot = "chankan";
                break;
            case HAITEI:
                slot = "haitei";
                break;
            default:
                return null;
        }
        return availableSlots.contains(slot) ? slot : null;
    }

    /**
     * 解析大牌番档语音槽位与平滑降级链：
     * - HANEMAN / BAIMAN 缺失时降级至 mangan；
     * - SANBAIMAN 缺失时依次尝试 yakuman -> mangan；
     * - YAKUMAN 缺失时降级至 mangan。
     */
    public static String resolveTierVoiceSlot(WinVoiceTier tier, Set<String> availableSlots) {
        if (tier == null || tier == WinVoiceTier.NONE || availableSlots == null || availableSlots.isEmpty()) {
            return null;
        }
        switch (tier) {
            case MANGAN:
                return availableSlots.contains("mangan") ? "mangan" : null;
            case HANEMAN:
                if (availableSlots.contains("haneman")) return "haneman";
                return availableSlots.contains("mangan") ? "mangan" : null;
            case BAIMAN:
                if (availableSlots.contains("baiman")) return "baiman";
                return availableSlots.contains("mangan") ? "mangan" : null;
            case SANBAIMAN:
                if (availableSlots.contains("sanbaiman")) return "sanbaiman";
                if (availableSlots.contains("yakuman")) return "yakuman";
                return availableSlots.contains("mangan") ? "mangan" : null;
            case YAKUMAN:
                if (availableSlots.contains("yakuman")) return "yakuman";
                return availableSlots.contains("mangan") ? "mangan" : null;
            default:
                return null;
        }
    }

    /**
     * 纯 Java 客户端本地自然听牌边沿检测状态机（0 泄密）：
     * - 仅追踪调用方有权限查看的座位（已入座玩家仅限本人；旁观显牌模式下可看可见座位）；
     * - 严格在 `!wasTenpai -> tenpai` 上升沿触发一次觉醒特效，立直或公开锁听同回合自动抑制重复播放。
     */
    public static final class LocalTenpaiEdgeTracker {
        private final boolean[] wasTenpai = new boolean[4];
        private boolean baselinePrimed = false;

        public void reset() {
            for (int i = 0; i < 4; i++) {
                wasTenpai[i] = false;
            }
            baselinePrimed = false;
        }

        public void onInactivePhase() {
            for (int i = 0; i < 4; i++) {
                wasTenpai[i] = false;
            }
            // 开局动画或刚结束等待态视为已就绪空基线，紧接进局首次自然听牌必定触发觉醒
            baselinePrimed = true;
        }

        public void markSuppressed(int seat) {
            if (seat >= 0 && seat < 4) {
                wasTenpai[seat] = true;
            }
        }

        public boolean isInTenpai(int seat) {
            return seat >= 0 && seat < 4 && wasTenpai[seat];
        }

        public boolean stepSeat(int seat, boolean nowTenpai, boolean suppressedByPublicLock) {
            if (seat < 0 || seat >= 4) {
                return false;
            }
            if (suppressedByPublicLock) {
                wasTenpai[seat] = true;
                return false;
            }
            boolean prev = wasTenpai[seat];
            wasTenpai[seat] = nowTenpai;
            if (!baselinePrimed) {
                return false;
            }
            return nowTenpai && !prev;
        }

        public void finishBaselineSync() {
            baselinePrimed = true;
        }

        public boolean isBaselinePrimed() {
            return baselinePrimed;
        }
    }
}
