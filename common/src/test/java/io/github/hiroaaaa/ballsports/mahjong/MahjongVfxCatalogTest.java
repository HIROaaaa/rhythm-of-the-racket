package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 麻将四规则 3D 粒子与音效系统核心单测：
 * 验证四套规则 3 档华丽度分级、公开事件去重队列与隐私门禁、川麻血战多响、坐标逆变换、包序列化与开关默认值。
 */
class MahjongVfxCatalogTest {

    @Test
    void testWinTierClassificationAcrossAllFourRules() {
        RiichiRule riichi = new RiichiRule();
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(riichi, 1, 30, false));
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(riichi, 3, 60, false));
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(riichi, 4, 30, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(riichi, 3, 70, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(riichi, 4, 40, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(riichi, 5, 30, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(riichi, 12, 30, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(riichi, 13, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(riichi, 1, 30, true));

        McrRule mcr = new McrRule();
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(mcr, 8, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(mcr, 23, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(mcr, 24, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(mcr, 63, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(mcr, 64, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(mcr, 88, 0, false));

        HongKongRule hk = new HongKongRule(1, 8);
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(hk, 1, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(hk, 4, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(hk, 5, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(hk, 7, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(hk, 8, 0, false));

        SichuanRule sc = new SichuanRule();
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(sc, 0, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.NORMAL, MahjongVfxCatalog.classifyWinTier(sc, 3, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(sc, 4, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.MANGAN, MahjongVfxCatalog.classifyWinTier(sc, 5, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(sc, 6, 0, false));
        assertEquals(MahjongVfxCatalog.WinTier.YAKUMAN, MahjongVfxCatalog.classifyWinTier(sc, 2, 0, true));
    }

    @Test
    void testSichuanSetupPrivacyAndMultiRonBloodWinEvents() {
        MahjongRuleSettings settings = MahjongRuleSettings.defaults()
            .withSichuanExchangeTiles(true)
            .withAllowTenpaiChange(false);
        MahjongGame game = new MahjongGame(new SichuanRule(), settings);
        game.startRound(12345L);

        List<MahjongVfxCatalog.VfxEvent> initEvents = game.getRecentVfxEvents();
        assertEquals(1, initEvents.size());
        assertEquals(MahjongVfxCatalog.VfxType.ROUND_START, initEvents.get(0).getType());

        // 换三张未集齐 4 家前不得泄露/提前发出 SICHUAN_SWAP_THREE
        for (int s = 0; s < 3; s++) {
            List<PlayerAction> acts = game.getLegalActionsForSeat(s);
            assertFalse(acts.isEmpty());
            assertTrue(game.applyAction(acts.get(0)).isAccepted());
            assertEquals(1, game.getRecentVfxEvents().size());
        }
        List<PlayerAction> lastEx = game.getLegalActionsForSeat(3);
        assertTrue(game.applyAction(lastEx.get(0)).isAccepted());
        assertEquals(MahjongVfxCatalog.VfxType.SICHUAN_SWAP_THREE, latest(game).getType());

        // 定缺未全部落定前不得泄露个体定缺花色或提前触发 SICHUAN_VOID_LOCKED
        long seqBeforeLack = latest(game).getSeq();
        for (int s = 0; s < 3; s++) {
            assertTrue(game.applyAction(PlayerAction.selectLack(s, TileSuit.WAN)).isAccepted());
            assertEquals(seqBeforeLack, latest(game).getSeq());
        }
        assertTrue(game.applyAction(PlayerAction.selectLack(3, TileSuit.WAN)).isAccepted());
        assertEquals(MahjongVfxCatalog.VfxType.SICHUAN_VOID_LOCKED, latest(game).getType());

        // 构造川麻一炮多响 + 血战继续：座位 1 和座位 2 同听 10(2条)，座位 0 打出 10 后双响继续
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
        setupSichuanHand(game.getHand(1), TileSuit.WAN, new int[]{9, 9, 9, 11, 11, 11, 12, 13, 14, 15, 16, 17, 10});
        setupSichuanHand(game.getHand(2), TileSuit.WAN, new int[]{18, 18, 18, 19, 19, 19, 20, 21, 22, 23, 24, 25, 10});
        game.getHand(0).clear();
        setupSichuanHand(game.getHand(0), TileSuit.WAN, new int[]{9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21});
        game.getHand(0).setDrawnTile(10);

        assertTrue(game.applyAction(PlayerAction.discard(0, 10)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.hu(1)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.hu(2)).isAccepted());

        List<MahjongVfxCatalog.VfxEvent> afterMultiRon = game.getRecentVfxEvents();
        MahjongVfxCatalog.VfxEvent bloodWin = afterMultiRon.get(afterMultiRon.size() - 1);
        MahjongVfxCatalog.VfxEvent ronEv = afterMultiRon.get(afterMultiRon.size() - 2);
        assertEquals(MahjongVfxCatalog.VfxType.RON, ronEv.getType());
        assertEquals(0, ronEv.getSourceSeat());
        assertFalse(ronEv.hasActorSeatInMask(0));
        assertTrue(ronEv.hasActorSeatInMask(1));
        assertTrue(ronEv.hasActorSeatInMask(2));
        assertFalse(ronEv.hasActorSeatInMask(3));
        assertEquals(MahjongVfxCatalog.VfxType.SICHUAN_BLOOD_WIN, bloodWin.getType());
        assertTrue(bloodWin.hasActorSeatInMask(1));
        assertTrue(bloodWin.hasActorSeatInMask(2));
    }

    @Test
    void testRiichiDoubleRiichiAndPacketRoundTripPreservesVfxEvents() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(777L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // 给座位 0 造一个可直接两立直的门清听牌手牌（打 26 筒听 0/3 万）
        setupBasicHand(game.getHand(0), new int[]{0, 0, 1, 2, 9, 10, 11, 18, 19, 20, 27, 27, 27}, 26);
        assertTrue(game.applyAction(PlayerAction.riichi(0, 26)).isAccepted());
        for (int s = 1; s < 4; s++) {
            for (PlayerAction a : game.getLegalActionsForSeat(s)) {
                if (a.getType() == io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType.PASS) {
                    game.applyAction(a);
                    break;
                }
            }
        }
        MahjongVfxCatalog.VfxEvent ev = latest(game);
        assertEquals(MahjongVfxCatalog.VfxType.DOUBLE_RIICHI, ev.getType());
        assertEquals(0, ev.getActorSeat());
        assertTrue(ev.getSeq() >= 2L);

        // 队列容量严格 <= 4 且 S2CMahjongTableSyncPacket 完整往返保留 seq/type/mask/tier
        boolean[] occ = {true, true, true, true};
        boolean[] human = {true, false, false, false};
        String[] names = {"P0", "M1", "M2", "M3"};
        S2CMahjongTableSyncPacket pkt = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(10, 65, -20), game, 0, 1, "NORMAL", occ, human, names, false);
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        pkt.write(buf);
        S2CMahjongTableSyncPacket decoded = S2CMahjongTableSyncPacket.read(buf);
        MahjongClientView view = decoded.getView();
        assertNotNull(view);
        assertTrue(view.getRecentVfxEvents().size() <= MahjongVfxCatalog.MAX_RECENT_EVENTS);
        MahjongVfxCatalog.VfxEvent syncedLatest = view.getRecentVfxEvents().get(view.getRecentVfxEvents().size() - 1);
        assertEquals(ev.getSeq(), syncedLatest.getSeq());
        assertEquals(MahjongVfxCatalog.VfxType.DOUBLE_RIICHI, syncedLatest.getType());
        assertEquals(0, syncedLatest.getActorSeat());
        assertEquals(MahjongVfxCatalog.seatBit(0), syncedLatest.getActorMask());
    }

    @Test
    void testTableLayoutInverseRotationAndSettingsDefault() {
        double[] local = new double[2];
        float[] world = new float[2];
        for (int s = 0; s < 4; s++) {
            MahjongTableLayout.seatLocalToWorldXZ(s, 0.42F, -0.73F, world);
            MahjongTableLayout.toSeatLocalXZ(s, world[0], world[1], local);
            assertEquals(0.42D, local[0], 1e-5);
            assertEquals(-0.73D, local[1], 1e-5);
        }

        BallSportsClientSettings.Data defaults = new BallSportsClientSettings.Data();
        assertTrue(defaults.mahjongParticleEffectsEnabled);
        assertTrue(defaults.mahjongVoiceEnabled);
        assertFalse(defaults.pingPongBallTrailEnabled);
        assertFalse(defaults.pingPongHitParticlesEnabled);
    }

    @Test
    void testWinVoiceTierClassificationAndFallbackResolution() {
        RiichiRule riichi = new RiichiRule();
        assertEquals(MahjongVfxCatalog.WinVoiceTier.NONE, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 3, 60, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.MANGAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 3, 70, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.MANGAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 4, 40, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.MANGAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 5, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.HANEMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 6, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.HANEMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 7, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.BAIMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 8, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.BAIMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 10, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.SANBAIMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 11, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.SANBAIMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 12, 30, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 13, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, MahjongVfxCatalog.classifyWinVoiceTier(riichi, 1, 30, true));

        McrRule mcr = new McrRule();
        assertEquals(MahjongVfxCatalog.WinVoiceTier.NONE, MahjongVfxCatalog.classifyWinVoiceTier(mcr, 23, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.MANGAN, MahjongVfxCatalog.classifyWinVoiceTier(mcr, 24, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.HANEMAN, MahjongVfxCatalog.classifyWinVoiceTier(mcr, 32, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.BAIMAN, MahjongVfxCatalog.classifyWinVoiceTier(mcr, 48, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, MahjongVfxCatalog.classifyWinVoiceTier(mcr, 64, 0, false));

        HongKongRule hk = new HongKongRule(1, 8);
        assertEquals(MahjongVfxCatalog.WinVoiceTier.NONE, MahjongVfxCatalog.classifyWinVoiceTier(hk, 4, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.MANGAN, MahjongVfxCatalog.classifyWinVoiceTier(hk, 5, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.HANEMAN, MahjongVfxCatalog.classifyWinVoiceTier(hk, 6, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.BAIMAN, MahjongVfxCatalog.classifyWinVoiceTier(hk, 8, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, MahjongVfxCatalog.classifyWinVoiceTier(hk, 10, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, MahjongVfxCatalog.classifyWinVoiceTier(hk, 8, 0, true));

        SichuanRule sc = new SichuanRule();
        assertEquals(MahjongVfxCatalog.WinVoiceTier.NONE, MahjongVfxCatalog.classifyWinVoiceTier(sc, 3, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.MANGAN, MahjongVfxCatalog.classifyWinVoiceTier(sc, 4, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.HANEMAN, MahjongVfxCatalog.classifyWinVoiceTier(sc, 5, 0, false));
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, MahjongVfxCatalog.classifyWinVoiceTier(sc, 6, 0, false));

        assertEquals(MahjongVfxCatalog.SpecialWinCallout.CHANKAN, MahjongVfxCatalog.classifySpecialWinCallout(false, true, false));
        assertEquals(MahjongVfxCatalog.SpecialWinCallout.RINSHAN, MahjongVfxCatalog.classifySpecialWinCallout(true, false, true));
        assertEquals(MahjongVfxCatalog.SpecialWinCallout.HAITEI, MahjongVfxCatalog.classifySpecialWinCallout(false, false, true));
        assertEquals(MahjongVfxCatalog.SpecialWinCallout.NONE, MahjongVfxCatalog.classifySpecialWinCallout(false, false, false));

        // 完整包 vs 缺省降级链验证
        Set<String> partial = new HashSet<String>(Arrays.asList("riichi", "mangan", "yakuman", "tsumo", "ron"));
        assertEquals("riichi", MahjongVfxCatalog.resolveEventVoiceSlot(MahjongVfxCatalog.VfxType.DOUBLE_RIICHI, partial));
        assertNull(MahjongVfxCatalog.resolveEventVoiceSlot(MahjongVfxCatalog.VfxType.SICHUAN_RAIN, partial));
        assertEquals("mangan", MahjongVfxCatalog.resolveTierVoiceSlot(MahjongVfxCatalog.WinVoiceTier.HANEMAN, partial));
        assertEquals("mangan", MahjongVfxCatalog.resolveTierVoiceSlot(MahjongVfxCatalog.WinVoiceTier.BAIMAN, partial));
        assertEquals("yakuman", MahjongVfxCatalog.resolveTierVoiceSlot(MahjongVfxCatalog.WinVoiceTier.SANBAIMAN, partial));
        assertNull(MahjongVfxCatalog.resolveSpecialWinVoiceSlot(MahjongVfxCatalog.SpecialWinCallout.RINSHAN, partial));

        Set<String> manganOnly = new HashSet<String>(Arrays.asList("mangan"));
        assertEquals("mangan", MahjongVfxCatalog.resolveTierVoiceSlot(MahjongVfxCatalog.WinVoiceTier.SANBAIMAN, manganOnly));
        assertEquals("mangan", MahjongVfxCatalog.resolveTierVoiceSlot(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, manganOnly));
    }

    @Test
    void testWinPacketRoundTripPreservesVoiceTierAndSpecialCallout() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(888L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
        // 国士无双门清自摸 -> YAKUMAN 档位 + 天和特殊加分；并验证 S2CMahjongTableSyncPacket 完整还原 WinVoiceTier 与 SpecialWinCallout
        setupBasicHand(game.getHand(0), new int[]{0, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 32, 33}, 0);
        assertTrue(game.applyAction(PlayerAction.hu(0)).isAccepted());

        MahjongVfxCatalog.VfxEvent ev = latest(game);
        assertEquals(MahjongVfxCatalog.VfxType.TSUMO, ev.getType());
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, ev.getWinVoiceTier());
        assertEquals(MahjongVfxCatalog.SpecialWinCallout.NONE, ev.getSpecialWinCallout());

        boolean[] occ = {true, true, true, true};
        boolean[] human = {true, false, false, false};
        String[] names = {"P0", "M1", "M2", "M3"};
        S2CMahjongTableSyncPacket pkt = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(1, 64, 1), game, 0, 1, "NORMAL", occ, human, names, false);
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        pkt.write(buf);
        MahjongClientView view = S2CMahjongTableSyncPacket.read(buf).getView();
        MahjongVfxCatalog.VfxEvent decoded = view.getRecentVfxEvents().get(view.getRecentVfxEvents().size() - 1);
        assertEquals(MahjongVfxCatalog.WinVoiceTier.YAKUMAN, decoded.getWinVoiceTier());
        assertEquals(MahjongVfxCatalog.SpecialWinCallout.NONE, decoded.getSpecialWinCallout());
    }

    @Test
    void tenpaiDeclarationRejectsRiichiAndFreeChangeModesWithoutDiscarding() {
        MahjongRuleSettings settings = MahjongRuleSettings.defaults();
        MahjongGame[] games = {
            new MahjongGame(new RiichiRule(), settings.withAllowTenpaiChange(false)),
            new MahjongGame(new HongKongRule(0, 8), settings.withAllowTenpaiChange(true))
        };
        for (MahjongGame game : games) {
            game.startRound(1069L);
            assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
            setupBasicHand(game.getHand(0), new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 18, 19, 20, 27}, 28);
            assertFalse(game.applyLockedTenpaiDiscard(0, 28).isAccepted());
            assertFalse(game.isTenpaiLocked(0));
            assertEquals(28, game.getHand(0).getDrawnTile());
            assertEquals(0, game.getCurrentSeat());
        }
    }

    @Test
    void testMcrHongKongSichuanTenpaiLockVfxAndLocalNaturalTenpaiEdgeTracker() {
        // 1. 公开报听路径（国标 MCR / 港麻 / 川麻）关闭允许换听时均正常入队 TENPAI_LOCK
        MahjongRuleSettings lockedCfg = MahjongRuleSettings.defaults().withAllowTenpaiChange(false);

        MahjongGame mcr = new MahjongGame(new McrRule(), lockedCfg);
        mcr.startRound(1001L);
        assertTrue(mcr.applyAction(PlayerAction.draw(0)).isAccepted());
        setupBasicHand(mcr.getHand(0), new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 18, 19, 20, 27}, 28);
        assertTrue(mcr.applyLockedTenpaiDiscard(0, 28).isAccepted());
        assertEquals(MahjongVfxCatalog.VfxType.TENPAI_LOCK, latest(mcr).getType());

        MahjongGame hk = new MahjongGame(new HongKongRule(0, 8), lockedCfg);
        hk.startRound(1002L);
        assertTrue(hk.applyAction(PlayerAction.draw(0)).isAccepted());
        setupBasicHand(hk.getHand(0), new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 18, 19, 20, 27}, 28);
        assertTrue(hk.applyLockedTenpaiDiscard(0, 28).isAccepted());
        assertEquals(MahjongVfxCatalog.VfxType.TENPAI_LOCK, latest(hk).getType());

        MahjongGame sc = new MahjongGame(new SichuanRule(), lockedCfg.withSichuanExchangeTiles(false));
        sc.startRound(1003L);
        assertTrue(sc.applyAction(PlayerAction.selectLack(0, TileSuit.BING)).isAccepted());
        assertTrue(sc.applyAction(PlayerAction.selectLack(1, TileSuit.BING)).isAccepted());
        assertTrue(sc.applyAction(PlayerAction.selectLack(2, TileSuit.BING)).isAccepted());
        assertTrue(sc.applyAction(PlayerAction.selectLack(3, TileSuit.BING)).isAccepted());
        assertTrue(sc.applyAction(PlayerAction.draw(0)).isAccepted());
        setupBasicHand(sc.getHand(0), new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 12, 13, 14, 15}, 16);
        assertTrue(sc.applyLockedTenpaiDiscard(0, 16).isAccepted());
        assertEquals(MahjongVfxCatalog.VfxType.TENPAI_LOCK, latest(sc).getType());

        // 2. 本地自然听牌边沿检测状态机（0 泄密，严格仅在 !wasTenpai -> tenpai 上升沿触发一次，持续态不刷屏）
        MahjongVfxCatalog.LocalTenpaiEdgeTracker edge = new MahjongVfxCatalog.LocalTenpaiEdgeTracker();
        edge.onInactivePhase();
        assertTrue(edge.isBaselinePrimed());

        assertFalse(edge.stepSeat(0, false, false));
        assertTrue(edge.stepSeat(0, true, false), "First transition into natural tenpai must trigger once");
        assertTrue(edge.isInTenpai(0));
        assertFalse(edge.stepSeat(0, true, false), "Staying in natural tenpai must not re-trigger");

        // 退出听牌后再重新听牌可再次正常触发
        assertFalse(edge.stepSeat(0, false, false));
        assertFalse(edge.isInTenpai(0));
        assertTrue(edge.stepSeat(0, true, false));

        // 公开立直 / TENPAI_LOCK 当回合抑止自然听牌重复触发
        assertFalse(edge.stepSeat(1, true, true));
        assertFalse(edge.stepSeat(1, true, false));

        // 结算或强退清空状态
        edge.onInactivePhase();
        assertFalse(edge.isInTenpai(0));
        assertFalse(edge.isInTenpai(1));
    }

    private static MahjongVfxCatalog.VfxEvent latest(MahjongGame game) {
        List<MahjongVfxCatalog.VfxEvent> list = game.getRecentVfxEvents();
        return list.get(list.size() - 1);
    }

    private static void setupSichuanHand(PlayerHand hand, TileSuit lack, int[] closed) {
        hand.clear();
        for (int t : closed) {
            hand.addClosedTile(t);
        }
    }

    private static void setupBasicHand(PlayerHand hand, int[] closed, int drawn) {
        hand.clear();
        for (int t : closed) {
            hand.addClosedTile(t);
        }
        hand.setDrawnTile(drawn);
    }
}
