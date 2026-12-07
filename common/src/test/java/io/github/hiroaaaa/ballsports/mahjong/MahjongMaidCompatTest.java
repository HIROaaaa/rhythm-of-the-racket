package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongMaidBridge;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.netty.buffer.Unpooled;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 车万女仆麻将软依赖安全降级 & 自定义规则网络往返同步测试。
 */
class MahjongMaidCompatTest {

    @Test
    void testMaidBridgeDegradesGracefullyWithoutTouhouLittleMaid() {
        assertFalse(MahjongMaidBridge.isMaidSupportAvailable());
        assertFalse(MahjongMaidBridge.tryIsMaid(null));
        assertFalse(MahjongMaidBridge.tryCanInvite(null, null));
        assertEquals("", MahjongMaidBridge.tryGetDisplayName(null));
        assertEquals(0.0D, MahjongMaidBridge.tryGetMaidSeatYOffset(null));

        assertDoesNotThrow(() -> {
            MahjongMaidBridge.notifySeated(null, new BlockPos(0, 64, 0), 0);
            assertFalse(MahjongMaidBridge.tryIsBoundAtTable(null, new BlockPos(0, 64, 0)));
            MahjongMaidBridge.trySetMaidVoiceMuted(null, true);
            MahjongMaidBridge.notifyDismounted(null);
            MahjongMaidBridge.notifyTableBrokenLeave(null, new BlockPos(0, 64, 0));
            for (MahjongMaidBridge.MahjongMaidEvent ev : MahjongMaidBridge.MahjongMaidEvent.values()) {
                MahjongMaidBridge.notifyReaction(null, ev, "");
            }
        });
    }

    @Test
    void testRuleSettingsAndMaidPacketsRoundTripAndPreservePrivacy() {
        BlockPos pos = new BlockPos(12, 70, -8);

        assertTrue(MahjongRuleSettings.defaults().isMuteMaidVoice());
        assertFalse(MahjongRuleSettings.defaults().isHideHandsFromSpectators());
        assertEquals(MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT,
            MahjongRuleSettings.defaults().getAiActionSpeedPercent());

        C2SMahjongActionPacket setRule = C2SMahjongActionPacket.setRule(
            pos, "sichuan", 1, "EXPERT",
            MahjongRuleSettings.DealerRule.DICE_ROLL.ordinal(), false, false, false, true, 250
        );
        PacketByteBuf c2sBuf = new PacketByteBuf(Unpooled.buffer());
        setRule.write(c2sBuf);
        C2SMahjongActionPacket decodedRule = C2SMahjongActionPacket.read(c2sBuf);
        c2sBuf.release();

        assertEquals(C2SMahjongActionPacket.OP_SET_RULE, decodedRule.getOperation());
        assertEquals("sichuan", decodedRule.getRuleId());
        assertEquals(1, decodedRule.getHkMinFan());
        assertEquals("EXPERT", decodedRule.getAiDifficulty());
        assertEquals(MahjongRuleSettings.DealerRule.DICE_ROLL.ordinal(), decodedRule.getDealerRuleOrdinal());
        assertFalse(decodedRule.isAllowTenpaiChange());
        assertFalse(decodedRule.isSichuanExchangeTiles());
        assertFalse(decodedRule.isMuteMaidVoice());
        assertTrue(decodedRule.isHideHandsFromSpectators());
        assertEquals(250, decodedRule.getAiActionSpeedPercent());

        C2SMahjongActionPacket declarePkt = C2SMahjongActionPacket.declareTenpai(pos, 15);
        PacketByteBuf decBuf = new PacketByteBuf(Unpooled.buffer());
        declarePkt.write(decBuf);
        C2SMahjongActionPacket decodedDeclare = C2SMahjongActionPacket.read(decBuf);
        decBuf.release();
        assertEquals(C2SMahjongActionPacket.OP_DECLARE_TENPAI, decodedDeclare.getOperation());
        assertEquals(15, decodedDeclare.getDeclaredTenpaiTile());

        C2SMahjongActionPacket invitePkt = C2SMahjongActionPacket.inviteMaids(pos);
        PacketByteBuf invBuf = new PacketByteBuf(Unpooled.buffer());
        invitePkt.write(invBuf);
        assertEquals(C2SMahjongActionPacket.OP_INVITE_MAIDS, C2SMahjongActionPacket.read(invBuf).getOperation());
        invBuf.release();

        C2SMahjongActionPacket dismissPkt = C2SMahjongActionPacket.dismissMaids(pos);
        PacketByteBuf disBuf = new PacketByteBuf(Unpooled.buffer());
        dismissPkt.write(disBuf);
        assertEquals(C2SMahjongActionPacket.OP_DISMISS_MAIDS, C2SMahjongActionPacket.read(disBuf).getOperation());
        disBuf.release();

        C2SMahjongActionPacket forceEndPkt = C2SMahjongActionPacket.forceEndRound(pos);
        PacketByteBuf feBuf = new PacketByteBuf(Unpooled.buffer());
        forceEndPkt.write(feBuf);
        assertEquals(C2SMahjongActionPacket.OP_FORCE_END_ROUND, C2SMahjongActionPacket.read(feBuf).getOperation());
        feBuf.release();

        // 校验高倍速（400% -> threshold 1..2）到低倍速（25%）下预抬牌动画布尔守卫绝不漏触发且不重复触发
        int fastThreshold = Math.min(6, Math.max(1, MahjongRuleSettings.scaleAiDelayTicks(10, 400) - 1));
        assertTrue(io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity.shouldTriggerAiPreLift(
            io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DISCARD, 2, fastThreshold, false));
        assertTrue(io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity.shouldTriggerAiPreLift(
            io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DISCARD, 1, 1, false));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity.shouldTriggerAiPreLift(
            io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DISCARD, 1, fastThreshold, true));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity.shouldTriggerAiPreLift(
            io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DRAW, 1, fastThreshold, false));

        // 校验 S2C 同步包携带规则设置、静音开关、锁听隐私掩码、女仆真实姓名与 compat 可用标志
        MahjongGame game = new MahjongGame(
            new RiichiRule(),
            MahjongRuleSettings.defaults()
                .withDealerRule(MahjongRuleSettings.DealerRule.DICE_ROLL)
                .withAllowTenpaiChange(false)
                .withSichuanExchangeTiles(false)
                .withMuteMaidVoice(true)
                .withAiActionSpeedPercent(300)
        );
        game.startRound(1234L);
        game.applyAction(PlayerAction.draw(0));
        game.setTenpaiLockedForTest(0, true);
        game.setTenpaiLockedForTest(1, true); // 日麻下非立直锁听不得透视暴露给他人
        game.getHand(1).clear();
        for (int k = 0; k < 10; k++) {
            game.getHand(1).addClosedTile(k);
        }
        game.getHand(1).addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(31, 31, 31, 31), 1));

        boolean[] occ = {true, true, true, false};
        boolean[] human = {true, false, false, false};
        String[] names = {"Player0", "蕾米莉亚", "十六夜咲夜", "AI-北"};

        MahjongMaidBridge mockBridge = new MahjongMaidBridge() {
            @Override public boolean isAvailable() { return true; }
            @Override public boolean isMaidEntity(Entity entity) { return false; }
            @Override public boolean canInviteMaid(Entity entity, PlayerEntity requester) { return false; }
            @Override public String getMaidDisplayName(Entity entity) { return ""; }
            @Override public double getMaidSeatYOffset(Entity entity) { return +0.020D; }
            @Override public void onMaidSeated(Entity entity, BlockPos tablePos, int seat) {}
            @Override public boolean isMaidBoundAtTable(Entity entity, BlockPos tablePos) { return false; }
            @Override public void onMaidDismounted(Entity entity) {}
            @Override public void onMaidTableBrokenLeave(Entity entity, BlockPos safePos) {}
            @Override public void setMaidVoiceMuted(Entity entity, boolean muted) {}
            @Override public void triggerMaidReaction(Entity entity, MahjongMaidEvent event, String detailKey) {}
        };
        MahjongMaidBridge.register(mockBridge);
        try {
            MahjongClientView built = MahjongClientView.fromGame(
                pos, game, 0,
                3, "EXPERT",
                occ, human, names
            );
            S2CMahjongTableSyncPacket s2c = new S2CMahjongTableSyncPacket(built, false);
            PacketByteBuf s2cBuf = new PacketByteBuf(Unpooled.buffer());
            s2c.write(s2cBuf);
            MahjongClientView view = S2CMahjongTableSyncPacket.read(s2cBuf).getView();
            s2cBuf.release();

            assertEquals(MahjongRuleSettings.DealerRule.DICE_ROLL.ordinal(), view.getDealerRuleOrdinal());
            assertFalse(view.isAllowTenpaiChange());
            assertFalse(view.isSichuanExchangeTiles());
            assertTrue(view.isMuteMaidVoice());
            assertFalse(view.isHideHandsFromSpectators());
            assertEquals(300, view.getAiActionSpeedPercent());
            assertTrue(view.isMaidCompatAvailable());
            assertTrue(view.isTenpaiLocked(0));
            assertFalse(view.isTenpaiLocked(1), "Opponent non-Riichi locked state must stay masked under Riichi rule!");
            assertEquals("蕾米莉亚", view.getSeatName(1));
            assertFalse(view.isSeatHuman(1));
            for (int t : view.getClosedTiles(1)) {
                assertEquals(-1, t);
            }
            assertEquals(Arrays.asList(-1, -1, -1, -1), view.getMelds(1).get(0).getTiles());
            // TLM 1.5.3 (MC 1.20.1) sofa ride calibration:
            // Player: 0.645 + (-0.250) + (-0.350) = 0.045D
            double actualPlayerRideY = MahjongTableLayout.SEAT_ENTITY_OFFSET_Y
                + io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity.SEAT_BASE_MOUNTED_OFFSET_Y
                - 0.350D;
            assertEquals(0.045D, actualPlayerRideY, 1.0E-6D);

            // Maid: AnimalEntity.getHeightOffset() = +0.140D, TLM 1.5.3 EntityChair target delta = -0.110D
            double expectedMaidRideY = MahjongTableLayout.CHAIR_SEAT_Y - 0.110D;
            double baseMaidRideY = MahjongTableLayout.SEAT_ENTITY_OFFSET_Y
                + io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity.SEAT_BASE_MOUNTED_OFFSET_Y
                + 0.140D;
            double actualMaidRideY = baseMaidRideY + mockBridge.getMaidSeatYOffset(null);
            assertEquals(+0.020D, expectedMaidRideY - baseMaidRideY, 1.0E-6D);
            assertEquals(expectedMaidRideY, actualMaidRideY, 1.0E-6D);
        } finally {
            MahjongMaidBridge.register(null);
        }
    }
}
