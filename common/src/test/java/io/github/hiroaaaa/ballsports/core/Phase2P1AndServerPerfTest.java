package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.util.ServerAiStagger;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase2P1AndServerPerfTest {

    private static String readSrc(String relativePath) throws Exception {
        return new String(Files.readAllBytes(Paths.get(relativePath)), StandardCharsets.UTF_8);
    }

    @Test
    void serverAiStaggerCapsOneHeavyAiPerTickAndSpreadsTablePhases() {
        ServerAiStagger.reset();
        assertTrue(ServerAiStagger.tryAcquireHeavyAiSlot(100L), "First table on tick 100 must acquire slot");
        assertFalse(ServerAiStagger.tryAcquireHeavyAiSlot(100L), "Second table on same tick must defer");
        assertFalse(ServerAiStagger.tryAcquireHeavyAiSlot(100L), "Third table on same tick must defer");
        assertTrue(ServerAiStagger.tryAcquireHeavyAiSlot(101L), "Next tick must reopen slot cleanly");

        Set<Integer> phases = new HashSet<Integer>();
        for (int i = 0; i < 32; i++) {
            int offset = ServerAiStagger.phaseOffset(new BlockPos(i * 7, 64, i * 11), 20);
            assertTrue(offset >= 0 && offset < 20);
            phases.add(Integer.valueOf(offset));
        }
        assertTrue(phases.size() >= 8, "Distinct table positions must spread across phases, got " + phases.size());
        ServerAiStagger.reset();
    }

    @Test
    void maidNewVoiceTrackerPrunesStaleEntriesAndRespectsCooldown() {
        MaidNewVoice.Tracker tracker = new MaidNewVoice.Tracker();
        for (int i = 0; i < 45; i++) {
            UUID id = new UUID(0L, 1000L + i);
            assertTrue(tracker.tryAcquireForMaid(id, i * 100L, true, false, MaidNewVoice.VOLLEY_RECEIVE, 40));
        }
        UUID fresh = new UUID(0L, 9999L);
        assertTrue(tracker.tryAcquireForMaid(fresh, 10000L, true, false, MaidNewVoice.VOLLEY_RECEIVE, 40));
        assertFalse(tracker.tryAcquireForMaid(fresh, 10010L, true, false, MaidNewVoice.VOLLEY_RECEIVE, 40));
        assertTrue(tracker.tryAcquireForMaid(fresh, 10060L, true, false, MaidNewVoice.VOLLEY_RECEIVE, 40));
    }

    @Test
    void phase2SportsAndBilliardsP1GuardsRemainIntact() throws Exception {
        String shuttle = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/entity/ShuttlecockEntity.java");
        assertTrue(shuttle.contains("ScoreboardMatchRegistry.setStamina((ServerWorld) this.getWorld(), sp.getUuid(), st.stamina)"),
                "P1-1: Badminton hit stamina drain must persist into ScoreboardMatchRegistry");
        String board = readSrc("src/main/java/io/github/hiroaaaa/ballsports/core/match/ScoreboardBlockEntity.java");
        assertTrue(shuttle.contains("!preMatchBoard.allowsRacketContact(hitter.getUuid(), this.serveOwnerUuid, wasServe)")
                && board.contains("this.phase != PHASE_PLAYING || !isParticipant(hitter)")
                && board.contains("if (!hitter.equals(thrower)) return false;"),
                "P1-5: Badminton must check the participant, phase and server before contact");
        assertTrue(shuttle.contains("activeRuled || isTeamHitLocked(preResolvedSide"),
                "P1-5: Badminton hit must block same-side pre-net double-hit");

        String mod = readSrc("src/main/java/io/github/hiroaaaa/ballsports/BallSportsMod.java");
        assertTrue(mod.contains("ScoreboardMatchRegistry.setStamina((net.minecraft.server.world.ServerWorld) world, player.getUuid(), state.stamina)"),
                "P1-1: Badminton serve stamina drain must persist into ScoreboardMatchRegistry");
        assertTrue(mod.contains("VolleyCourt.clearWorldCache(world)")
                && mod.contains("VolleyPractice.onWorldUnload(world)")
                && mod.contains("ServerAiStagger.reset()"),
                "Phase 2 server caches must clean up on world unload / server stop");

        assertTrue(board.contains("int cap = Math.max(1, getTargetPoints() - 1);")
                && board.contains("int deuceTotal = 2 * Math.max(1, winPts - 1);"),
                "P1-3: Deuce and doubles serve rotation must derive from target points");

        String modNet = readSrc("src/main/java/io/github/hiroaaaa/ballsports/core/net/ModNetworking.java");
        assertFalse(modNet.contains("boolean actualAirborne = airborne || !player.isOnGround();"),
                "P1-5: Badminton airborne flag must be server-authoritative");

        String ppBall = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/pingpong/entity/PingPongBallEntity.java");
        int tossStart = ppBall.indexOf("public static PingPongBallEntity tossFromMaid(");
        String toss = ppBall.substring(tossStart, ppBall.indexOf("@Override", tossStart));
        assertTrue(toss.contains("world.spawnEntity(ball)"));
        assertFalse(toss.contains(".discard(") || toss.contains(".discardFromMatchCleanup("),
                "P1-2: tossing must never remove a live ball, including other tables' match balls");
        assertTrue(ppBall.contains("this.physicsVelocity.y"),
                "P1-4: PingPong must pass velY to in-flight rules");

        String soccerBall = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/entity/SoccerBallEntity.java");
        assertTrue(soccerBall.contains("scoringTeam == matchMode.currentTurnTeam()"),
                "P1-6: Penalty shootout must never award own-goal to taker");

        String soccer = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/Soccer.java");
        assertTrue(soccer.contains("lostActiveMatchMode"),
                "P1-6: Soccer scoreboard sync must close stale match if chunk reload reset ball mode");

        String billiards = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/block/BilliardsTableBlockEntity.java");
        assertTrue(billiards.contains("TraceFirstHit") && billiards.contains("ActiveShotSnap")
                && billiards.contains("be.syncOnly()"),
                "P1-7 & Perf: Billiards must persist mid-shot trace/PreShotSnapshot and avoid 20Hz markDirty");
    }

    @Test
    void phase2TabletopP1AndMultiTableStaggerGuardsRemainIntact() throws Exception {
        String xq = readSrc("src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiTableBlockEntity.java");
        assertTrue(xq.contains("canConfigureTable(player, seat)")
                && xq.contains("undoRequesterSeat")
                && xq.contains("ServerAiStagger.tryAcquireHeavyAiSlot(now)"),
                "P1-8 & Perf: Xiangqi must guard bystander config, track undo requester seat, and stagger AI");

        String card = readSrc("src/main/java/io/github/hiroaaaa/ballsports/card/CardTableBlockEntity.java");
        assertTrue(card.contains("canConfigureTable(player, s)")
                && card.contains("isFullyIdle()")
                && card.contains("ServerAiStagger.tryAcquireHeavyAiSlot(now)"),
                "P1-9 & Perf: CardTable must guard bystander config, hibernate when idle, and stagger AI");

        String mahjong = readSrc("src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongTableBlockEntity.java");
        assertTrue(mahjong.contains("List<ItemStack> sharedCopy = new ArrayList<ItemStack>(realSharedPot);")
                && mahjong.contains("if (!wageringSession.isMatchActive() || wageringSession.isWindowActive())")
                && mahjong.contains("ServerAiStagger.tryAcquireHeavyAiSlot(nowTick)")
                && mahjong.contains("getPlayersWatchingChunk"),
                "P1-10 & Perf: Mahjong must refund shared pot on abort, block double-bet window, stagger AI, and sync chunk watchers");

        String volley = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/volleyball/VolleyPractice.java");
        int courtIdx = volley.indexOf("VolleyCourt court = VolleyCourt.find(world,p.getPos());");
        int entityIdx = volley.indexOf("LoadedArea.entities(world, MobEntity.class");
        assertTrue(courtIdx > 0 && entityIdx > courtIdx,
                "P1-P3: VolleyPractice must check cached VolleyCourt.find BEFORE scanning MobEntity boxes");
    }
}
