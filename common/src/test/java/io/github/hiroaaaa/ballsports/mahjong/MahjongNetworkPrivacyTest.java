package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import io.netty.buffer.Unpooled;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 防透视网络裁剪单元测试：
 * 断言 S2CMahjongTableSyncPacket 经过完整序列化/反序列化后，
 * 对手暗牌 ID、对手摸入牌及暗杠扣牌在接收端均严格脱敏为 -1。
 */
class MahjongNetworkPrivacyTest {
    @Test
    void spiritSecretsAreViewerScopedAcrossCodec() {
        for (MahjongSkill skill : Arrays.asList(MahjongSkill.CLEAR_MIRROR, MahjongSkill.ANVIL_REFORGE)) {
            MahjongGame g = new MahjongGame(new RiichiRule(true));
            g.skills().select(0, skill);
            for (int i = 1; i < 4; i++) g.skills().select(i, MahjongSkill.TWIN_PATROL);
            g.startRound(529L);
            g.applyAction(PlayerAction.draw(0));
            for (int viewer = -1; viewer < 4; viewer++) {
                PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
                try {
                    boolean[] occupied = {true, true, true, true};
                    S2CMahjongTableSyncPacket.createForSeat(BlockPos.ORIGIN, g, viewer, 3, "NORMAL",
                        occupied, occupied, new String[]{"A","B","C","D"}, false).write(buf);
                    MahjongClientView view = S2CMahjongTableSyncPacket.read(buf).getView();
                    assertEquals(skill, view.skill(0));
                    assertEquals("spirit_riichi", view.getRuleId());
                    boolean mirror = viewer == 0 && skill == MahjongSkill.CLEAR_MIRROR;
                    boolean active = viewer == 0 && skill == MahjongSkill.ANVIL_REFORGE;
                    assertEquals(mirror ? g.getStandardShanten(0) : -2, view.shanten());
                    assertEquals(mirror, view.recommendation() >= 0);
                    assertEquals(active, view.skillAvailable());
                    assertEquals(active ? 3 : 0, view.charges());
                    assertEquals(viewer == 0 ? g.skills().feedback(0) : 0, view.skillFeedback());
                    assertEquals(viewer == 0 ? g.skills().effectTile(0) : -1, view.effectTile());
                    assertEquals(0, buf.readableBytes());
                } finally {
                    buf.release();
                }
            }
        }
    }


    @Test
    void reforgeFeedbackNeverRevealsTheIncomingTileToRivalsOrSpectators() {
        MahjongGame g = new MahjongGame(new RiichiRule(true));
        g.skills().select(0, MahjongSkill.ANVIL_REFORGE);
        for (int i = 1; i < 4; i++) g.skills().select(i, MahjongSkill.TWIN_PATROL);
        g.startRound(529L);
        g.applyAction(PlayerAction.draw(0));
        assertTrue(g.tryActivateSkill(0, 13, -1, -1));
        assertNotEquals(0, g.skills().feedback(0));
        int incoming = g.getHand(0).getDrawnTile();
        assertTrue(incoming >= 0);
        boolean[] occupied = {true, true, true, true};
        for (int viewer = -1; viewer < 4; viewer++) {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
            try {
                S2CMahjongTableSyncPacket.createForSeat(BlockPos.ORIGIN, g, viewer, 3, "NORMAL",
                    occupied, occupied, new String[]{"A","B","C","D"}, false).write(buf);
                MahjongClientView view = S2CMahjongTableSyncPacket.read(buf).getView();
                assertEquals(viewer == 0 ? g.skills().feedback(0) : 0, view.skillFeedback());
                assertEquals(viewer == 0 ? incoming : -1, view.effectTile());
                assertEquals(viewer == 0 ? 2 : 0, view.charges());
                assertFalse(view.skillAvailable());
                assertEquals(0, buf.readableBytes());
            } finally {
                buf.release();
            }
        }
    }

    @Test
    void testSyncPacketMasksOpponentClosedTilesAndDarkKong() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(2026L);
        game.applyAction(PlayerAction.draw(0));

        // 给座位 1 制造一个暗杠（9,9,9,9），并记录座位 0/1 的真实暗牌
        game.getHand(1).clear();
        for (int k = 0; k < 10; k++) {
            game.getHand(1).addClosedTile(k);
        }
        game.getHand(1).addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(31, 31, 31, 31), 1));
        List<Integer> seat0ActualClosed = game.getHand(0).toSortedClosedList();
        int seat0ActualDrawn = game.getHand(0).getDrawnTile();

        boolean[] occ = {true, true, false, false};
        boolean[] human = {true, true, false, false};
        String[] names = {"P0", "P1", "AI-西", "AI-北"};

        // 为座位 0 构建并经 PacketByteBuf 往返编解码
        S2CMahjongTableSyncPacket pktFor0 = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(10, 64, 10), game, 0, 3, "NORMAL", occ, human, names, true);
        PacketByteBuf buf0 = new PacketByteBuf(Unpooled.buffer());
        pktFor0.write(buf0);
        S2CMahjongTableSyncPacket decodedFor0 = S2CMahjongTableSyncPacket.read(buf0);
        buf0.release();

        MahjongClientView v0 = decodedFor0.getView();
        // 本人可见自己的全部暗牌与摸牌
        assertEquals(seat0ActualClosed, v0.getClosedTiles(0));
        assertEquals(seat0ActualDrawn, v0.getDrawnTile(0));
        assertFalse(v0.getLegalActions().isEmpty());

        // 其余 3 家的暗牌全部脱敏为 -1，立直暗杠仅公开中间两张
        for (int opp = 1; opp <= 3; opp++) {
            assertEquals(v0.getClosedCount(opp), v0.getClosedTiles(opp).size());
            for (int t : v0.getClosedTiles(opp)) {
                assertEquals(-1, t, "Opponent seat " + opp + " closed tile leaked!");
            }
            assertEquals(-1, v0.getDrawnTile(opp), "Opponent drawn tile leaked!");
        }
        assertEquals(1, v0.getMelds(1).size());
        assertEquals(Arrays.asList(-1, 31, 31, -1), v0.getMelds(1).get(0).getTiles());

        // 默认 hideHandsFromSpectators = false：已入座玩家仍然绝对无法看到他家暗牌；未入座观战者默认可看到四家真实手牌
        S2CMahjongTableSyncPacket pktSpecOpen = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(10, 64, 10), game, -1, 3, "NORMAL", occ, human, names, false);
        PacketByteBuf bufSpecOpen = new PacketByteBuf(Unpooled.buffer());
        pktSpecOpen.write(bufSpecOpen);
        MahjongClientView vSpecOpen = S2CMahjongTableSyncPacket.read(bufSpecOpen).getView();
        bufSpecOpen.release();

        assertFalse(vSpecOpen.isHideHandsFromSpectators());
        assertEquals(seat0ActualClosed, vSpecOpen.getClosedTiles(0));
        assertEquals(seat0ActualDrawn, vSpecOpen.getDrawnTile(0));
        assertEquals(Arrays.asList(31, 31, 31, 31), vSpecOpen.getMelds(1).get(0).getTiles());
        assertTrue(vSpecOpen.getLegalActions().isEmpty());
        assertEquals(-1, vSpecOpen.getLegalHuTile());
        assertEquals(0, vSpecOpen.getLegalHuFan());
        assertTrue(vSpecOpen.getLegalHuYaku().isEmpty());

        // 开启 hideHandsFromSpectators = true：
        // 1) 已入座玩家 0..3 依旧严禁互相看到对手暗牌；2) 未入座观战者四家暗牌与摸牌全部脱敏为 -1
        game.setRuleSettings(game.getRuleSettings().withHideHandsFromSpectators(true));
        S2CMahjongTableSyncPacket pktFor0Hidden = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(10, 64, 10), game, 0, 3, "NORMAL", occ, human, names, false);
        PacketByteBuf buf0Hidden = new PacketByteBuf(Unpooled.buffer());
        pktFor0Hidden.write(buf0Hidden);
        MahjongClientView v0Hidden = S2CMahjongTableSyncPacket.read(buf0Hidden).getView();
        buf0Hidden.release();
        for (int opp = 1; opp <= 3; opp++) {
            for (int t : v0Hidden.getClosedTiles(opp)) {
                assertEquals(-1, t, "Opponent seat " + opp + " closed tile leaked!");
            }
            assertEquals(-1, v0Hidden.getDrawnTile(opp));
        }

        S2CMahjongTableSyncPacket pktSpectator = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(10, 64, 10), game, -1, 3, "NORMAL", occ, human, names, false);
        PacketByteBuf bufSpec = new PacketByteBuf(Unpooled.buffer());
        pktSpectator.write(bufSpec);
        MahjongClientView vSpec = S2CMahjongTableSyncPacket.read(bufSpec).getView();
        bufSpec.release();

        assertTrue(vSpec.isHideHandsFromSpectators());
        for (int s = 0; s < 4; s++) {
            for (int t : vSpec.getClosedTiles(s)) {
                assertEquals(-1, t, "Spectator view leaked closed tile at seat " + s);
            }
            assertEquals(-1, vSpec.getDrawnTile(s));
        }
        assertEquals(Arrays.asList(-1, 31, 31, -1), vSpec.getMelds(1).get(0).getTiles());
        assertTrue(vSpec.hasDrawnTile(0)); // 可见摸牌张数状态，但不知牌面 ID
        assertTrue(vSpec.getLegalActions().isEmpty());
        assertEquals(-1, vSpec.getLegalHuTile());
        assertEquals(0, vSpec.getLegalHuFan());
        assertTrue(vSpec.getLegalHuYaku().isEmpty());
    }

    @Test
    void concealedKongStaysPrivateOutsideRiichi() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        game.startRound(2026L);
        game.getHand(1).addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(7, 7, 7, 7), 1));
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(BlockPos.ORIGIN, game, 0, 3, "NORMAL",
            new boolean[4], new boolean[4], new String[]{"A","B","C","D"}, false).write(buf);
        MahjongClientView.MeldView kong = S2CMahjongTableSyncPacket.read(buf).getView().getMelds(1).get(0);
        buf.release();
        assertEquals(Arrays.asList(-1, -1, -1, -1), kong.getTiles());
        assertEquals(-1, kong.getCalledTile());
    }

    @Test
    void testMultiChiOptionsAndExactPairDeductionAndHuPrivacy() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(777L);
        game.applyAction(PlayerAction.draw(0));

        // 构造座位 0 持有 4万(id=3) 用于打出；座位 1 持有 2,3,5,6万 + 111条 444饼 55中 + 789条 的听牌/多吃手牌
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int k = 0; k < 13; k++) {
            h0.addClosedTile(9 + (k % 9));
        }
        h0.setDrawnTile(3); // 四万

        PlayerHand h1 = game.getHand(1);
        h1.clear();
        // 2,3,5,6万 (1,2,4,5) + 111条 (9,9,9) + 111饼 (18,18,18) + 22饼 (19,19) + 33中 (31,31) = 13 张
        int[] s1Tiles = {1, 2, 4, 5, 9, 9, 9, 18, 18, 18, 19, 19, 31};
        for (int t : s1Tiles) {
            h1.addClosedTile(t);
        }

        // 确保座位 2/3 无碰/和干扰，先清空并填入无关花字牌
        for (int opp = 2; opp <= 3; opp++) {
            game.getHand(opp).clear();
            for (int k = 0; k < 13; k++) {
                game.getHand(opp).addClosedTile(27 + (k % 4));
            }
        }

        assertTrue(game.applyAction(PlayerAction.discard(0, 3)).isAccepted());

        // 座位 1 应同时收到全部 3 种吃 4万 候选：[1,2,3], [2,3,4], [3,4,5]
        boolean[] occ = {true, true, true, true};
        boolean[] human = {true, true, false, false};
        String[] names = {"P0", "P1", "AI-2", "AI-3"};
        PacketByteBuf buf1 = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0), game, 1, 3, "NORMAL", occ, human, names, false).write(buf1);
        MahjongClientView view1 = S2CMahjongTableSyncPacket.read(buf1).getView();
        buf1.release();

        // 旁观者 / 座位 0 看不到座位 1 的暗牌或胡/吃动作
        assertEquals(-1, S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0), game, 0, 3, "NORMAL", occ, human, names, false).getView().getLegalHuTile());

        List<List<Integer>> chiCombos = new ArrayList<List<Integer>>();
        for (PlayerAction a : view1.getLegalActions()) {
            if (a.getType() == ActionType.CHI) {
                chiCombos.add(a.getTiles());
            }
        }
        assertEquals(3, chiCombos.size());
        assertTrue(chiCombos.contains(Arrays.asList(1, 2, 3)));
        assertTrue(chiCombos.contains(Arrays.asList(2, 3, 4)));
        assertTrue(chiCombos.contains(Arrays.asList(3, 4, 5)));

        // 精准选中 [2, 3, 4]（用手里 3万+5万 吃 4万），校验扣除了 3万(2) 与 5万(4)，保留 2万(1) 与 6万(5)
        assertTrue(game.applyAction(PlayerAction.chi(1, 3, Arrays.asList(2, 3, 4))).isAccepted());
        assertEquals(0, h1.getClosedCount(2));
        assertEquals(0, h1.getClosedCount(4));
        assertEquals(1, h1.getClosedCount(1));
        assertEquals(1, h1.getClosedCount(5));
        assertEquals(1, h1.getMeldCount());
        assertEquals(Arrays.asList(2, 3, 4), h1.getMelds().get(0).getTiles());
        PacketByteBuf afterChi = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            BlockPos.ORIGIN, game, 0, 3, "NORMAL", occ, human, names, false).write(afterChi);
        MahjongClientView snapshot = S2CMahjongTableSyncPacket.read(afterChi).getView();
        afterChi.release();
        assertEquals(3, snapshot.getMelds(1).get(0).getCalledTile());
        assertEquals(1, snapshot.getMeldLayout(1).getTiles().get(0).getTileIndex());
    }

    @Test
    void testHoveredHandIndexSyncDoesNotLeakTiles() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(909L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        boolean[] occ = {true, true, true, true};
        boolean[] human = {true, true, true, false};
        String[] names = {"P0", "P1", "P2", "AI-3"};
        int[] riichiIndices = {-1, -1, -1, -1};
        int[] hoveredSlots = {2, 13, -1, 0};

        S2CMahjongTableSyncPacket pktFor1 = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(5, 70, 5), game, 1, 3, "NORMAL", occ, human, names,
            riichiIndices, hoveredSlots, TableAnimState.PLAYING, 0, 0, 2, 5, 0, 11, 0, false);

        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        pktFor1.write(buf);
        MahjongClientView decodedFor1 = S2CMahjongTableSyncPacket.read(buf).getView();
        buf.release();

        // 所有座位都能看到彼此的“悬浮抬牌槽位索引”(-1..13)，用于渲染实体手牌抬起动画
        assertEquals(2, decodedFor1.getHoveredHandIndex(0));
        assertEquals(13, decodedFor1.getHoveredHandIndex(1));
        assertEquals(-1, decodedFor1.getHoveredHandIndex(2));
        assertEquals(0, decodedFor1.getHoveredHandIndex(3));

        // 严格防透视校验：接收方座位 1 看不到座位 0/2/3 的任何暗牌或摸入牌 ID
        for (int opp : new int[]{0, 2, 3}) {
            for (int t : decodedFor1.getClosedTiles(opp)) {
                assertEquals(-1, t, "Hover sync packet leaked opponent closed tile at seat " + opp);
            }
            assertEquals(-1, decodedFor1.getDrawnTile(opp), "Hover sync packet leaked opponent drawn tile at seat " + opp);
        }
        // 本人座位 1 保留自身真实暗牌
        assertEquals(game.getHand(1).toSortedClosedList(), decodedFor1.getClosedTiles(1));
    }

    @Test
    void testTenpaiSyncPrivacyAcrossRiichiDamatenAndPublicTenpaiRules() {
        boolean[] occ = {true, true, true, true};
        boolean[] human = {true, true, false, false};
        String[] names = {"P0", "P1", "AI-2", "AI-3"};
        int[] zeroArr = {-1, -1, -1, -1};

        // 1. 日本立直：座位 0 处于默听（未宣言立直），即便服务端标记阵元传入 true 也必须对他人强制隐藏
        MahjongGame riichi = new MahjongGame(new RiichiRule());
        riichi.startRound(1201L);
        assertTrue(riichi.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand h0 = riichi.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 1, 2, 12, 13, 14, 15, 16, 17, 19, 20, 31, 31}) {
            h0.addClosedTile(t);
        }
        assertFalse(riichi.isRiichi(0));

        boolean[] badTenpaiAttempt = {true, false, false, false};
        S2CMahjongTableSyncPacket riichiFor1 = S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0), riichi, 1, 3, "NORMAL", occ, human, names,
            zeroArr, zeroArr, badTenpaiAttempt,
            TableAnimState.PLAYING, 0, 0, 1, 1, 0, 5, 0,
            0, MahjongClientView.NOTICE_NONE, -1,
            0, MahjongClientView.NOTICE_NONE, false);
        PacketByteBuf rBuf = new PacketByteBuf(Unpooled.buffer());
        riichiFor1.write(rBuf);
        MahjongClientView rView1 = S2CMahjongTableSyncPacket.read(rBuf).getView();
        rBuf.release();

        assertFalse(rView1.isRiichi(0));
        assertFalse(rView1.isSeatTenpai(0), "Riichi damaten must never leak seatTenpai to opponent");
        assertEquals(MahjongClientView.NOTICE_NONE, rView1.getPrivateNoticeKind());
        for (int t : rView1.getClosedTiles(0)) {
            assertEquals(-1, t);
        }

        // 2. 四川血战/非立直规则：座位 0 公开下叫仅同步布尔标志 seatTenpai，绝不泄露听牌或暗牌，且换听私密提示仅本家可见
        MahjongGame sc = new MahjongGame(new SichuanRule());
        sc.startRound(1202L);
        boolean[] scTenpai = {true, false, false, false};

        PacketByteBuf sBufOpp = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0), sc, 1, 3, "NORMAL", occ, human, names,
            zeroArr, zeroArr, scTenpai,
            TableAnimState.PLAYING, 0, 0, 2, 3, 0, 9, 0,
            3, MahjongClientView.NOTICE_TENPAI_FIRST, 0,
            0, MahjongClientView.NOTICE_NONE, false).write(sBufOpp);
        MahjongClientView scViewOpp = S2CMahjongTableSyncPacket.read(sBufOpp).getView();
        sBufOpp.release();

        assertTrue(scViewOpp.isSeatTenpai(0));
        assertEquals(MahjongClientView.NOTICE_TENPAI_FIRST, scViewOpp.getPublicNoticeKind());
        assertEquals(MahjongClientView.NOTICE_NONE, scViewOpp.getPrivateNoticeKind());
        for (int t : scViewOpp.getClosedTiles(0)) {
            assertEquals(-1, t, "Public tenpai flag must never expose closed tiles");
        }
        assertEquals(-1, scViewOpp.getDrawnTile(0));
        assertEquals(-1, scViewOpp.getLegalHuTile());

        PacketByteBuf sBufSelf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0), sc, 0, 3, "NORMAL", occ, human, names,
            zeroArr, zeroArr, scTenpai,
            TableAnimState.PLAYING, 0, 0, 2, 3, 0, 10, 0,
            3, MahjongClientView.NOTICE_TENPAI_FIRST, 0,
            4, MahjongClientView.NOTICE_WAIT_SWITCH, false).write(sBufSelf);
        MahjongClientView scViewSelf = S2CMahjongTableSyncPacket.read(sBufSelf).getView();
        sBufSelf.release();

        assertEquals(MahjongClientView.NOTICE_WAIT_SWITCH, scViewSelf.getPrivateNoticeKind());
    }

    @Test
    void testSpectatorReceivesFullPublicBoardStateWhileClosedTilesMasked() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        game.startRound(1404L);
        for (int s = 0; s < 4; s++) {
            game.applyAction(game.getLegalActionsForSeat(s).get(0));
        }
        for (int s = 0; s < 4; s++) {
            game.applyAction(PlayerAction.selectLack(s, io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit.WAN));
        }
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
        // 构造公开明碰 + 弃牌河
        PlayerHand h1 = game.getHand(1);
        h1.addMeld(new Meld(MeldType.PENG, Arrays.asList(19, 19, 19), 0));
        int discardTile = game.getLegalActionsForSeat(0).stream()
            .filter(a -> a.getType() == ActionType.DISCARD)
            .findFirst().orElseThrow(AssertionError::new).getTile();
        assertTrue(game.applyAction(PlayerAction.discard(0, discardTile)).isAccepted());

        boolean[] occ = {true, false, false, false};
        boolean[] human = {true, false, false, false};
        String[] names = {"P0", "AI-南", "AI-西", "AI-北"};
        int[] zeroArr = {-1, -1, -1, -1};
        boolean[] tenpai = {false, false, false, false};

        // 默认 hideHandsFromSpectators == false 时，未入座旁观者可完整读取公开状态与四家手牌
        PacketByteBuf specOpenBuf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(12, 65, 12), game, -1, 3, "NORMAL", occ, human, names,
            zeroArr, zeroArr, tenpai,
            TableAnimState.PLAYING, 0, 1, 3, 5, 0, 15, ActionType.DISCARD.ordinal(),
            0, MahjongClientView.NOTICE_NONE, -1,
            0, MahjongClientView.NOTICE_NONE, false).write(specOpenBuf);
        MahjongClientView specOpenView = S2CMahjongTableSyncPacket.read(specOpenBuf).getView();
        specOpenBuf.release();

        assertFalse(specOpenView.isHideHandsFromSpectators());
        assertEquals(game.getRemainingLiveWallTiles(), specOpenView.getRemainingWallTiles());
        assertEquals(3, specOpenView.getDice1());
        assertEquals(5, specOpenView.getDice2());
        assertEquals(TableAnimState.PLAYING, specOpenView.getAnimState());
        assertEquals(Arrays.asList(discardTile), specOpenView.getRiver(0));
        assertEquals(1, specOpenView.getMelds(1).size());
        assertEquals(Arrays.asList(19, 19, 19), specOpenView.getMelds(1).get(0).getTiles());
        for (int s = 0; s < 4; s++) {
            assertEquals(game.getHand(s).toSortedClosedList(), specOpenView.getClosedTiles(s));
        }

        // 但同桌已入座玩家 1 绝对看不到座位 0/2/3 的暗牌（即使 hideHandsFromSpectators == false）
        PacketByteBuf p1Buf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(12, 65, 12), game, 1, 3, "NORMAL", occ, human, names,
            zeroArr, zeroArr, tenpai,
            TableAnimState.PLAYING, 0, 1, 3, 5, 0, 15, ActionType.DISCARD.ordinal(),
            0, MahjongClientView.NOTICE_NONE, -1,
            0, MahjongClientView.NOTICE_NONE, false).write(p1Buf);
        MahjongClientView p1View = S2CMahjongTableSyncPacket.read(p1Buf).getView();
        p1Buf.release();
        for (int t : p1View.getClosedTiles(0)) {
            assertEquals(-1, t, "Seated player 1 must never see seat 0 closed tiles");
        }

        // 开启 hideHandsFromSpectators = true：旁观者依然拿到公开牌河/牌墙/副露/骰子，但四家暗牌严格掩码为 -1
        game.setRuleSettings(game.getRuleSettings().withHideHandsFromSpectators(true));
        PacketByteBuf specBuf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(12, 65, 12), game, -1, 3, "NORMAL", occ, human, names,
            zeroArr, zeroArr, tenpai,
            TableAnimState.PLAYING, 0, 1, 3, 5, 0, 15, ActionType.DISCARD.ordinal(),
            0, MahjongClientView.NOTICE_NONE, -1,
            0, MahjongClientView.NOTICE_NONE, false).write(specBuf);
        MahjongClientView specView = S2CMahjongTableSyncPacket.read(specBuf).getView();
        specBuf.release();

        assertTrue(specView.isHideHandsFromSpectators());
        assertEquals(game.getRemainingLiveWallTiles(), specView.getRemainingWallTiles());
        assertEquals(3, specView.getDice1());
        assertEquals(5, specView.getDice2());
        assertEquals(TableAnimState.PLAYING, specView.getAnimState());
        assertEquals(Arrays.asList(discardTile), specView.getRiver(0));
        assertEquals(1, specView.getMelds(1).size());
        assertEquals(Arrays.asList(19, 19, 19), specView.getMelds(1).get(0).getTiles());

        for (int s = 0; s < 4; s++) {
            assertTrue(specView.getClosedCount(s) > 0);
            for (int t : specView.getClosedTiles(s)) {
                assertEquals(-1, t, "Spectator view leaked closed tile at seat " + s);
            }
            assertEquals(-1, specView.getDrawnTile(s));
        }
        assertTrue(specView.getLegalActions().isEmpty());
    }

    @Test
    void testAutoDiscardSyncFlagIsViewerScopedOnly() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(1515L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 1, 2, 12, 13, 14, 15, 16, 17, 19, 20, 31, 31}) {
            h0.addClosedTile(t);
        }
        assertTrue(game.isAutoDiscardEligible(0));
        assertTrue(game.setAutoDiscard(0, true).isAccepted());

        boolean[] occ = {true, true, false, false};
        boolean[] human = {true, true, false, false};
        String[] names = {"P0", "P1", "AI-W", "AI-N"};

        PacketByteBuf selfBuf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            BlockPos.ORIGIN, game, 0, 3, "NORMAL", occ, human, names, false).write(selfBuf);
        MahjongClientView selfView = S2CMahjongTableSyncPacket.read(selfBuf).getView();
        selfBuf.release();
        assertTrue(selfView.isViewerAutoDiscard());
        assertTrue(selfView.isViewerAutoDiscardEligible());

        PacketByteBuf oppBuf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            BlockPos.ORIGIN, game, 1, 3, "NORMAL", occ, human, names, false).write(oppBuf);
        MahjongClientView oppView = S2CMahjongTableSyncPacket.read(oppBuf).getView();
        oppBuf.release();
        assertFalse(oppView.isViewerAutoDiscard(), "Auto-discard flag must never leak to opponents");
        assertFalse(oppView.isViewerAutoDiscardEligible(), "Opponent tenpai eligibility must never leak");

        PacketByteBuf specBuf = new PacketByteBuf(Unpooled.buffer());
        S2CMahjongTableSyncPacket.createForSeat(
            BlockPos.ORIGIN, game, -1, 3, "NORMAL", occ, human, names, false).write(specBuf);
        MahjongClientView specView = S2CMahjongTableSyncPacket.read(specBuf).getView();
        specBuf.release();
        assertFalse(specView.isViewerAutoDiscard());
        assertFalse(specView.isViewerAutoDiscardEligible());
    }
}
