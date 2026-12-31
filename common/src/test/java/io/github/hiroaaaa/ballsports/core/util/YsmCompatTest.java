package io.github.hiroaaaa.ballsports.core.util;

import com.google.gson.Gson;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YsmCompatTest {
    @Test
    void sportsUseRootForYsmMaidsAndPlayersWithoutAnExposedFlagOnly() {
        assertTrue(YsmBridge.sportsRoot(false, true, true, true));
        assertFalse(YsmBridge.sportsRoot(false, false, true, false));
        assertTrue(YsmBridge.sportsRoot(true, false, true, false));
        assertTrue(YsmBridge.sportsRoot(true, true, true, true));
        assertFalse(YsmBridge.sportsRoot(true, false, true, true));
        assertFalse(YsmBridge.sportsRoot(true, false, false, false));
        assertFalse(YsmBridge.usesSportsRoot(null));
    }

    @AfterEach
    void tearDown() {
        YsmSeatOffsetConfig.clear();
        YsmBridge.resetForTest();
    }

    private static Path repoPath(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    private static String readUtf8(String rel) throws Exception {
        return new String(Files.readAllBytes(repoPath(rel)), StandardCharsets.UTF_8);
    }

    @Test
    void maidDynamicYsmHeightsCoverSmallDefaultTallAndNativeTlmUnchanged() {
        double cushion = 0.020D;
        // Native TLM maids remain 100% untouched.
        assertEquals(cushion - 0.125D, SeatGeometry.origin(cushion, 1.0D, false), 1e-9);
        assertEquals(cushion - 0.125D * 0.65D, SeatGeometry.origin(cushion, 0.65D, false), 1e-9);

        // Built-in and third-party YSM scales (chibi, default/wine_fox 0.7, matured 0.8, vanilla 1.0, tall 1.4).
        assertEquals(cushion - 0.60D * 0.25D, SeatGeometry.ysmMaidOrigin(cushion, 0.10D, 0.0D), 1e-9);
        assertEquals(cushion - 0.60D * 0.60D, SeatGeometry.ysmMaidOrigin(cushion, 0.60D, 0.0D), 1e-9);
        assertEquals(cushion - 0.60D * 0.70D, SeatGeometry.ysmMaidOrigin(cushion, 0.70D, 0.0D), 1e-9);
        assertEquals(cushion - 0.60D * 0.80D, SeatGeometry.ysmMaidOrigin(cushion, 0.80D, 0.0D), 1e-9);
        assertEquals(cushion - 0.60D * 1.00D, SeatGeometry.ysmMaidOrigin(cushion, 1.00D, 0.0D), 1e-9);
        assertEquals(cushion - 0.60D * 1.40D, SeatGeometry.ysmMaidOrigin(cushion, 1.40D, 0.0D), 1e-9);
        assertEquals(cushion - 0.60D * 2.50D, SeatGeometry.ysmMaidOrigin(cushion, 4.00D, 0.0D), 1e-9);
        assertEquals(cushion, SeatGeometry.ysmMaidOrigin(cushion, 0.0D, 0.0D), 1e-9);
        assertEquals(cushion, SeatGeometry.ysmMaidOrigin(cushion, Double.NaN, 0.0D), 1e-9);

        // Custom per-model offset applies and clamps safely to [-1.5, +1.5].
        assertEquals(cushion - 0.42D - 0.35D, SeatGeometry.ysmMaidOrigin(cushion, 0.70D, -0.35D), 1e-9);
        assertEquals(cushion - 0.42D + 1.50D, SeatGeometry.ysmMaidOrigin(cushion, 0.70D, 9.99D), 1e-9);
        assertEquals(cushion - 0.42D - 1.50D, SeatGeometry.ysmMaidOrigin(cushion, 0.70D, -9.99D), 1e-9);
    }

    @Test
    void playerYsmOffsetCompensatesScaleMismatchWithoutDoubleAdjustingVanillaOrAttributeScaled() {
        // YSM absent: always zero even with offset or non-unit scale.
        assertEquals(0.0D, SeatGeometry.playerSeatYOffset(0.70D, 0.60D, false, 0.50D), 1e-9);

        // YSM installed, vanilla Steve/Alex (scale=1.0, attach=0.60): zero.
        assertEquals(0.0D, SeatGeometry.playerSeatYOffset(1.0D, 0.60D, true, 0.0D), 1e-9);

        // YSM installed, MC 1.21.1 Attributes.SCALE=0.7 (attach already scaled to 0.42): zero (no double adjustment).
        assertEquals(0.0D, SeatGeometry.playerSeatYOffset(0.70D, 0.42D, true, 0.0D), 1e-9);

        // YSM installed, standing height shrunk to 0.7 while vehicle attachment stayed at 0.60: lift +0.18.
        assertEquals(0.18D, SeatGeometry.playerSeatYOffset(0.70D, 0.60D, true, 0.0D), 1e-9);

        // YSM installed, tall third-party 1.4 model while vehicle attachment stayed at 0.60: lower -0.24.
        assertEquals(-0.24D, SeatGeometry.playerSeatYOffset(1.40D, 0.60D, true, 0.0D), 1e-9);

        // Custom per-model override adds cleanly on top and clamps.
        assertEquals(0.18D - 0.25D, SeatGeometry.playerSeatYOffset(0.70D, 0.60D, true, -0.25D), 1e-9);
        assertEquals(1.50D, SeatGeometry.playerSeatYOffset(0.70D, 0.60D, true, 5.0D), 1e-9);
    }

    @Test
    void offsetConfigNormalizesPrecedenceSanitizesAndPersistsViaJson() {
        Map<String, Double> raw = new LinkedHashMap<String, Double>();
        raw.put("  Wine_Fox\\17_Mini.YSM  ", Double.valueOf(-0.40D));
        raw.put("bai_lu", Double.valueOf(0.22D));
        raw.put("player", Double.valueOf(-0.15D));
        raw.put("maid", Double.valueOf(-0.10D));
        raw.put("*", Double.valueOf(0.05D));
        raw.put("bad_nan", Double.valueOf(Double.NaN));
        raw.put("bad_inf", Double.valueOf(Double.POSITIVE_INFINITY));
        raw.put("   ", Double.valueOf(0.30D));
        raw.put("clamped_hi", Double.valueOf(3.0D));

        YsmSeatOffsetConfig.setOverrides(raw);

        // Inactive entity never picks up overrides.
        assertEquals(0.0D, YsmSeatOffsetConfig.lookup("wine_fox/17_mini", false, false), 1e-9);
        assertEquals(0.0D, YsmSeatOffsetConfig.lookup("any_model", true, false), 1e-9);

        // Built-in normalized exact match.
        assertEquals(-0.40D, YsmSeatOffsetConfig.lookup("wine_fox/17_mini", false, true), 1e-9);
        // Third-party pack basename match (path / namespace / .ysm stripped).
        assertEquals(0.22D, YsmSeatOffsetConfig.lookup("custom:packs/bai_lu.ysm", false, true), 1e-9);
        assertEquals(0.22D, YsmSeatOffsetConfig.lookup("BAI_LU", true, true), 1e-9);
        // Role fallback when model ID is unknown/obfuscated.
        assertEquals(-0.15D, YsmSeatOffsetConfig.lookup("", true, true), 1e-9);
        assertEquals(-0.10D, YsmSeatOffsetConfig.lookup("unknown_third_party", false, true), 1e-9);
        // Clamped value and dropped invalid entries.
        assertEquals(1.50D, YsmSeatOffsetConfig.lookup("clamped_hi", false, true), 1e-9);
        assertFalse(YsmSeatOffsetConfig.snapshot().containsKey("bad_nan"));
        assertFalse(YsmSeatOffsetConfig.snapshot().containsKey("bad_inf"));
        assertFalse(YsmSeatOffsetConfig.snapshot().containsKey(""));

        // Wildcard fallback applies when role keys are absent.
        Map<String, Double> wildOnly = new LinkedHashMap<String, Double>();
        wildOnly.put("*", Double.valueOf(-0.20D));
        YsmSeatOffsetConfig.setOverrides(wildOnly);
        assertEquals(-0.20D, YsmSeatOffsetConfig.lookup("miku", false, true), 1e-9);
        assertEquals(-0.20D, YsmSeatOffsetConfig.lookup("", true, true), 1e-9);

        // Client settings JSON defaults to empty map and round-trips cleanly.
        Gson gson = new Gson();
        BallSportsClientSettings.Data defaults = new BallSportsClientSettings.Data();
        assertNotNull(defaults.ysmSeatYOffsets);
        assertTrue(defaults.ysmSeatYOffsets.isEmpty());
        BallSportsClientSettings.Data legacy = gson.fromJson("{\"serveMode\":false}", BallSportsClientSettings.Data.class);
        assertTrue(YsmSeatOffsetConfig.sanitize(legacy.ysmSeatYOffsets).isEmpty());
        String json = "{\"ysmSeatYOffsets\":{\"miku.ysm\":-0.18,\"bai_lu\":0.12}}";
        BallSportsClientSettings.Data parsed = gson.fromJson(json, BallSportsClientSettings.Data.class);
        Map<String, Double> clean = YsmSeatOffsetConfig.sanitize(parsed.ysmSeatYOffsets);
        assertEquals(-0.18D, clean.get("miku"), 1e-9);
        assertEquals(0.12D, clean.get("bai_lu"), 1e-9);
    }

    @Test
    void softBridgeGracefullyHandlesAbsentYsm() {
        YsmBridge.setInstalledOverrideForTest(() -> false);
        assertFalse(YsmBridge.isYsmInstalled());
        assertEquals(0.0D, YsmBridge.resolvePlayerSeatYOffset(null, null, 1.0F), 1e-9);
        assertFalse(YsmBridge.hasExplicitYsmModel(null));
        assertSame(YsmBridge.YsmEntityInfo.NONE, YsmBridge.inspect(null));
    }

    @Test
    void allSeatsAndMaidCompatYieldSafelyForYsmWithoutHardDependencies() throws Exception {
        for (String seatPath : new String[]{
                "common/src/main/java/io/github/hiroaaaa/ballsports/card/CardSeatEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongSeatEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiSeatEntity.java"
        }) {
            String src = readUtf8(seatPath);
            assertTrue(src.contains("YsmBridge.resolvePlayerSeatYOffset"), seatPath + " must route player seat offset via YsmBridge");
            assertFalse(src.contains("com.elfmcys.yesstevemodel"), seatPath + " must have zero hard YSM imports");
        }

        String moleCompat = readUtf8("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/moleroulette/MaidMoleRouletteCompat.java");
        assertTrue(moleCompat.contains("effectiveModelId("));
        assertTrue(moleCompat.contains("!m.isYsmModel() && MoleMaidAnimHook.isWineFoxModel"));
        assertTrue(moleCompat.contains("selectVariant(effectiveModelId(m), isHit, substituteTriggered, !ysm)"));

        String boneHelper = readUtf8("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidBoneAnimHelper.java");
        assertTrue(boneHelper.contains("isYsmModel()"));

        String batRenderer = readUtf8("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidBatRenderer.java");
        assertTrue(batRenderer.contains("isYsmModel()"));

        String malletHelper = readUtf8("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidMoleMalletHelper.java");
        assertTrue(malletHelper.contains("isYsmMaid(entity)"));

        String playerMixin = readUtf8("common/src/main/java/io/github/hiroaaaa/ballsports/mixin/PlayerEntityModelMixin.java");
        assertTrue(playerMixin.contains("YsmBridge.hasExplicitYsmModel(player)"));

        String clientCompat = readUtf8("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidPingPongClientCompat.java");
        assertTrue(clientCompat.contains("YsmBridge.registerMaidDetector"));
        assertTrue(clientCompat.contains("maid.isYsmModel() ? \"\" : maid.getModelId()"));

        String serverCompat = readUtf8("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidPingPongCompat.java");
        assertTrue(serverCompat.contains("YsmBridge.registerMaidDetector"));
    }
}
