package io.github.hiroaaaa.ballsports.core;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class P0AuditRegressionTest {

    private static String readSrc(String relativePath) throws Exception {
        return new String(Files.readAllBytes(Paths.get(relativePath)), StandardCharsets.UTF_8);
    }

    @Test
    void serverPlayerMixinRestoresMoleHotbarAtCopyFromHeadWithoutRedirects() throws Exception {
        String src = readSrc("src/main/java/io/github/hiroaaaa/ballsports/mixin/ServerPlayerEntityMixin.java");
        assertFalse(src.contains("@Redirect"), "Must never use @Redirect");
        assertFalse(src.contains("@Overwrite"), "Must never use @Overwrite");
        int headCopy = src.indexOf("@Inject(method = \"copyFrom\", at = @At(\"HEAD\"))");
        int retCopy = src.indexOf("@Inject(method = \"copyFrom\", at = @At(\"RETURN\"))");
        assertTrue(headCopy > 0 && retCopy > headCopy, "copyFrom HEAD injection must precede RETURN");
        String headBlock = src.substring(headCopy, retCopy);
        assertTrue(headBlock.contains("MoleHotbar.active(old)") && headBlock.contains("MoleHotbar.restore(old)"),
                "copyFrom HEAD must restore active MoleHotbar before vanilla clones inventory");
    }

    @Test
    void tabletopForceEndAndWagerGuardsBlockPauseBypassAndDeadDelivery() throws Exception {
        String mahjong = readSrc("src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongTableBlockEntity.java");
        assertFalse(mahjong.contains("!pause.paused() && wageringSession.isMatchActive()"),
                "Mahjong wager force-end OP check must not be bypassed by pause.paused()");
        assertTrue(mahjong.contains("if (player != null && !player.isRemoved() && player.isAlive())"),
                "Mahjong giveOrDropItems must require player.isAlive()");
        assertTrue(mahjong.contains("MahjongLoanManager.isStackSafeForWager("),
                "Mahjong handleWagerConfirm must validate stacks via isStackSafeForWager");

        String mahjongNet = readSrc("src/main/java/io/github/hiroaaaa/ballsports/mahjong/network/MahjongNetwork.java");
        assertTrue(mahjongNet.contains("!player.isAlive() || player.isRemoved() || player.isSpectator()"),
                "MahjongNetwork must reject dead or spectator C2S packets");

        String card = readSrc("src/main/java/io/github/hiroaaaa/ballsports/card/CardTableBlockEntity.java");
        assertTrue(card.contains("absent &= ~(1 << s);"),
                "CardTableBlockEntity.join must clear absent bit on valid re-mount");
        assertFalse(card.contains("pause.paused() ? seat>=0 || isHost(id) || admin"),
                "CardTableBlockEntity.requestStop must not let unmounted non-host abort paused wagered match");

        String xiangqi = readSrc("src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiTableBlockEntity.java");
        assertFalse(xiangqi.contains("action == ACT_STOP && (seat >= 0 || isHost(player.getUuid()) || player.hasPermissionLevel(2))"),
                "XiangqiTableBlockEntity must not let unmounted non-host abort paused wagered match");
    }

    @Test
    void sportsSecurityAndLifecycleCleanupGuardsRemainIntact() throws Exception {
        String soccerCmd = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/SoccerCommands.java");
        assertTrue(soccerCmd.contains(".requires(src -> src.hasPermissionLevel(2))"),
                "Soccer admin commands must require permission level 2");

        String modNet = readSrc("src/main/java/io/github/hiroaaaa/ballsports/core/net/ModNetworking.java");
        assertTrue(modNet.contains("Float.isFinite(charge)") && modNet.contains("Float.isFinite(chargePower)")
                && modNet.contains("now >= last"),
                "ModNetworking must validate finite floats and guard cross-world cooldown clock resets");

        String billiardsNet = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/network/BilliardsNetwork.java");
        assertTrue(billiardsNet.contains("player.isSpectator() || !player.isAlive()"),
                "BilliardsNetwork must reject dead or spectator C2S packets");

        String whac = readSrc("src/main/java/io/github/hiroaaaa/ballsports/whacamole/WhacAMoleServer.java");
        assertTrue(whac.contains("new java.util.ArrayList<WhacAMoleMachineBlockEntity>(ACTIVE)"),
                "WhacAMoleServer disconnect handler must iterate a snapshot of ACTIVE to prevent CME");

        String mod = readSrc("src/main/java/io/github/hiroaaaa/ballsports/BallSportsMod.java");
        assertTrue(mod.contains("ScoreboardMatchRegistry.onServerStopping()")
                && mod.contains("MahjongTableBlockEntity.onServerStopping()")
                && mod.contains("BilliardsTableBlockEntity.onServerStopping()")
                && mod.contains("BadmintonCourtGeometry.clearWorld(world)")
                && mod.contains("TableGeometry.invalidateStandardTableCache(world)"),
                "BallSportsMod must clear all server-side static caches on world unload and server stop");
    }
}
