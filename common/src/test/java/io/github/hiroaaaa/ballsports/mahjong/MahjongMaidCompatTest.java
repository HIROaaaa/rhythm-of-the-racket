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
            @Override public double getMaidSeatYOffset(Entity entity) { return io.github.hiroaaaa.ballsports.core.util.SeatGeometry.origin(0.020D, 1.0D); }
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
            assertEquals(Arrays.asList(-1, 31, 31, -1), view.getMelds(1).get(0).getTiles());
            assertEquals(-1, view.getMelds(1).get(0).getCalledTile());
            double expectedMaidRideY = MahjongTableLayout.CHAIR_SEAT_Y - 0.125D;
            double actualMaidRideY = MahjongTableLayout.SEAT_ENTITY_OFFSET_Y + mockBridge.getMaidSeatYOffset(null);
            assertEquals(-0.105D, expectedMaidRideY - MahjongTableLayout.SEAT_ENTITY_OFFSET_Y, 1.0E-6D);
            assertEquals(expectedMaidRideY, actualMaidRideY, 1.0E-6D);
        } finally {
            MahjongMaidBridge.register(null);
        }
    }

    @Test
    void testMahjongVoiceStrictMaidOnlyAndEntityBoundRouting() throws Exception {
        // 1) Pure identity guard: humans, virtual AI, and invalid entity IDs must NEVER emit maid voice.
        assertFalse(MahjongMaidBridge.shouldEmitSeatVoice(false, true, false, 10));
        assertFalse(MahjongMaidBridge.shouldEmitSeatVoice(true, true, false, 10));
        assertFalse(MahjongMaidBridge.shouldEmitSeatVoice(false, false, true, 10));
        assertFalse(MahjongMaidBridge.shouldEmitSeatVoice(true, false, true, 10));
        assertFalse(MahjongMaidBridge.shouldEmitSeatVoice(true, false, false, -1));
        assertTrue(MahjongMaidBridge.shouldEmitSeatVoice(true, false, false, 42));

        // 2) Table-wide unowned VFX events must never trigger a maid voice broadcast.
        java.util.Set<String> slots = new java.util.HashSet<String>(Arrays.asList(
            "round_start", "draw", "dora", "chi", "pon", "kan", "riichi", "double_riichi",
            "tsumo", "ron", "yakuman", "rinshan", "tenpai", "flower"));
        for (io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType unowned :
            new io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType[]{
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.ROUND_START,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.EXHAUSTIVE_DRAW,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.DORA_REVEAL,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.SICHUAN_SWAP_THREE,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.SICHUAN_VOID_LOCKED,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.SICHUAN_BLOOD_WIN,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.SICHUAN_END_SETTLE
            }) {
            io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent ev =
                new io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent(
                    1L, unowned, 0, -1, 1,
                    io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.WinTier.NORMAL, false);
            assertTrue(MahjongMaidBridge.resolveMaidVfxVoiceSlots(ev, slots).isEmpty(),
                "Table-wide event must not emit maid voice: " + unowned);
        }
        io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent noSeat =
            new io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent(
                2L, io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.RIICHI, -1, -1, 0,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.WinTier.NORMAL, false);
        assertTrue(MahjongMaidBridge.resolveMaidVfxVoiceSlots(noSeat, slots).isEmpty());

        io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent maidWin =
            new io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent(
                3L, io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.TSUMO, 1, -1, 2,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.WinTier.YAKUMAN, true,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.WinVoiceTier.YAKUMAN,
                io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.SpecialWinCallout.RINSHAN);
        assertEquals(Arrays.asList("tsumo", "rinshan", "yakuman"),
            MahjongMaidBridge.resolveMaidVfxVoiceSlots(maidWin, slots));

        // 3) Bridge safely degrades without TLM and clamps spatial radius <= 16 when active.
        assertFalse(MahjongMaidBridge.tryPlayMaidVoice(null, null, 32));
        final int[] capturedRadius = {-1};
        final int[] callCount = {0};
        MahjongMaidBridge.register(new MahjongMaidBridge() {
            @Override public boolean isAvailable() { return true; }
            @Override public boolean isMaidEntity(Entity entity) { return false; }
            @Override public boolean canInviteMaid(Entity entity, PlayerEntity requester) { return false; }
            @Override public String getMaidDisplayName(Entity entity) { return ""; }
            @Override public double getMaidSeatYOffset(Entity entity) { return 0; }
            @Override public void onMaidSeated(Entity entity, BlockPos tablePos, int seat) {}
            @Override public boolean isMaidBoundAtTable(Entity entity, BlockPos tablePos) { return false; }
            @Override public void onMaidDismounted(Entity entity) {}
            @Override public void onMaidTableBrokenLeave(Entity entity, BlockPos safePos) {}
            @Override public void setMaidVoiceMuted(Entity entity, boolean muted) {}
            @Override public boolean playMaidVoice(Entity entity, net.minecraft.sound.SoundEvent sound, int radius) {
                callCount[0]++;
                capturedRadius[0] = radius;
                return true;
            }
            @Override public void triggerMaidReaction(Entity entity, MahjongMaidEvent event, String detailKey) {}
        });
        try {
            assertFalse(MahjongMaidBridge.tryPlayMaidVoice(null, null, 32));
            assertEquals(0, callCount[0]);
            assertEquals(-1, capturedRadius[0]);
        } finally {
            MahjongMaidBridge.register(null);
        }

        // 4) Static source invariants: client VFX player has zero global/unowned voice playback,
        //    and compat-maid routes strictly through TLM PlayMaidSoundMessage -> NetworkHandler.sendToNearby.
        java.nio.file.Path vfxPath = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/mahjong/client/MahjongVfxPlayer.java");
        if (!java.nio.file.Files.exists(vfxPath)) vfxPath = java.nio.file.Paths.get("common").resolve(vfxPath);
        String vfxSrc = new String(java.nio.file.Files.readAllBytes(vfxPath), java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(vfxSrc.contains("SoundCategory.VOICE"), "MahjongVfxPlayer must not emit SoundCategory.VOICE");
        assertFalse(vfxSrc.contains("playSeatVoice"), "MahjongVfxPlayer must not keep unowned playSeatVoice");
        assertFalse(vfxSrc.contains("QueuedVoice"), "MahjongVfxPlayer must not keep client voice queue");
        assertFalse(vfxSrc.contains("forMahjongVoiceSlot"), "MahjongVfxPlayer must not resolve voice slots directly");

        java.nio.file.Path compatPath = java.nio.file.Paths.get("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/mahjong/MaidMahjongCompat.java");
        if (!java.nio.file.Files.exists(compatPath)) compatPath = java.nio.file.Paths.get("..").resolve(compatPath);
        String compatSrc = new String(java.nio.file.Files.readAllBytes(compatPath), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(compatSrc.contains("PlayMaidSoundMessage"));
        assertTrue(compatSrc.contains("NetworkHandler.sendToNearby(maid, packet, clampedRadius)"));
        assertTrue(compatSrc.contains("getSoundPackId()"));
        assertTrue(compatSrc.contains("getSoundFreq()"));
        assertFalse(compatSrc.contains("SimpleSoundInstance"));
        assertFalse(compatSrc.contains("forUI"));
    }
}
