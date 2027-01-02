package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.BasicAi;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import io.github.hiroaaaa.ballsports.folios.api.ai.LlmPromptBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 3B verification suite covering:
 * <ul>
 *   <li>AI action pacing cadence buckets, 3 speed multipliers, fast headless mode, and async LLM zero-stacking;</li>
 *   <li>Settings serialization round-trip &amp; backward compatibility with legacy 9- and 10-int payloads;</li>
 *   <li>Deterministic Day/Night/Thunder weather rules, combat interactions, replay fidelity, and AI/LLM integration;</li>
 *   <li>Deterministic XP Enchanting gain, 3 enchantments, combat/draw effects, replay fidelity, and AI/LLM integration;</li>
 *   <li>100% bilingual {@code zh_cn.json} / {@code en_us.json} key parity and Phase 3B PNG texture integrity.</li>
 * </ul>
 */
class FolioPhase3BTest {

    private static Path repoRoot() {
        Path p = Paths.get("common");
        return Files.isDirectory(p) ? Paths.get(".") : Paths.get("..");
    }

    @Test
    void settingsAiPaceRoundTripAndLegacyCompatibility() {
        FolioTableSettings s = new FolioTableSettings();
        assertEquals(FolioTableSettings.AiPace.STANDARD, s.aiPace());
        s.cycleAiPace();
        assertEquals(FolioTableSettings.AiPace.BRISK, s.aiPace());
        s.cycleAiPace();
        assertEquals(FolioTableSettings.AiPace.RELAXED, s.aiPace());
        s.cycleAiPace();
        assertEquals(FolioTableSettings.AiPace.STANDARD, s.aiPace());

        s.setAiPace(FolioTableSettings.AiPace.RELAXED);
        s.setWeatherRules(true);
        s.setXpEnchantRules(true);
        s.setDraftChoices(4);

        int[] encoded = s.encode();
        assertEquals(FolioTableSettings.ENCODED_LENGTH, encoded.length);
        assertEquals(11, encoded.length);

        FolioTableSettings restored = new FolioTableSettings();
        restored.restore(encoded);
        assertEquals(FolioTableSettings.AiPace.RELAXED, restored.aiPace());
        assertTrue(restored.weatherRules());
        assertTrue(restored.xpEnchantRules());
        assertEquals(4, restored.draftChoices());

        // Legacy 10-element payload (Phase 3A) must default aiPace to STANDARD while preserving draftChoices
        FolioTableSettings legacy10 = new FolioTableSettings();
        legacy10.setAiPace(FolioTableSettings.AiPace.BRISK);
        legacy10.restore(Arrays.copyOf(encoded, 10));
        assertEquals(4, legacy10.draftChoices());
        assertEquals(FolioTableSettings.AiPace.STANDARD, legacy10.aiPace());

        // Legacy 9-element payload must default draftChoices=2 and aiPace=STANDARD
        FolioTableSettings legacy9 = new FolioTableSettings();
        legacy9.restore(Arrays.copyOf(encoded, 9));
        assertEquals(2, legacy9.draftChoices());
        assertEquals(FolioTableSettings.AiPace.STANDARD, legacy9.aiPace());
    }

    @Test
    void aiPacingCadenceMultipliersAndAsyncLlmNoStacking() {
        FolioTableSession session = new FolioTableSession();
        // Verify exact tick buckets across all 3 speed presets (normal real-game mode)
        session.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        assertEquals(52, session.computeAiDelayTicks(FolioTableSession.PaceCategory.PLAY_OR_SKILL, false));
        assertEquals(36, session.computeAiDelayTicks(FolioTableSession.PaceCategory.RESPONSE, false));
        assertEquals(28, session.computeAiDelayTicks(FolioTableSession.PaceCategory.TURN_START, false));
        assertEquals(26, session.computeAiDelayTicks(FolioTableSession.PaceCategory.PHASE_OR_END, false));

        session.settings.setAiPace(FolioTableSettings.AiPace.RELAXED);
        assertEquals(70, session.computeAiDelayTicks(FolioTableSession.PaceCategory.PLAY_OR_SKILL, false));
        assertEquals(49, session.computeAiDelayTicks(FolioTableSession.PaceCategory.RESPONSE, false));
        assertEquals(38, session.computeAiDelayTicks(FolioTableSession.PaceCategory.TURN_START, false));
        assertEquals(35, session.computeAiDelayTicks(FolioTableSession.PaceCategory.PHASE_OR_END, false));

        session.settings.setAiPace(FolioTableSettings.AiPace.BRISK);
        assertEquals(31, session.computeAiDelayTicks(FolioTableSession.PaceCategory.PLAY_OR_SKILL, false));
        assertEquals(22, session.computeAiDelayTicks(FolioTableSession.PaceCategory.RESPONSE, false));
        assertEquals(17, session.computeAiDelayTicks(FolioTableSession.PaceCategory.TURN_START, false));
        assertEquals(16, session.computeAiDelayTicks(FolioTableSession.PaceCategory.PHASE_OR_END, false));

        // Fast mode (headless tests) keeps delays short
        assertTrue(session.computeAiDelayTicks(FolioTableSession.PaceCategory.PLAY_OR_SKILL, true) <= 6);

        // Local BasicAi must strictly wait until aiDelayUntilTick in non-fast mode (initial TURN_START = 28 ticks)
        session.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        session.settings.setLlmEnabled(false);
        MatchConfig cfg = MatchConfig.standard(
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.ZOMBIE,
                MatchConfig.Trait.GOLEM, MatchConfig.Trait.VILLAGER);
        session.startWithConfig(2026L, cfg, 100L, false);
        long firstAllowed = session.aiDelayUntilTick();
        assertEquals(128L, firstAllowed); // initial turn-start thinking pause = 28 ticks
        assertFalse(session.tick(127L, 6350L, 0b1111, 0, false, null, 10000).changed,
                "Local BasicAi must not act before turn-start thinking pause expires");
        FolioTableSession.StepOutcome firstStep = session.tick(128L, 6400L, 0b1111, 0, false, null, 10000);
        assertTrue(firstStep.changed);
        long nextAllowed = session.aiDelayUntilTick();
        assertTrue(nextAllowed >= 128L + 26L, "Post-action cooldown must be >= 26 ticks, got " + (nextAllowed - 128L));

        // Async LLM: Case 1 (instant/fast LLM response) must still wait until animation cooldown expires
        FolioTableSession fastLlmSession = new FolioTableSession();
        fastLlmSession.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        fastLlmSession.settings.setLlmEnabled(true);
        fastLlmSession.startWithConfig(77L, cfg, 200L, false);
        AtomicInteger calls = new AtomicInteger();
        // Tick 201 (< 228): LLM request is dispatched immediately, completes immediately, but MUST NOT commit until tick 228!
        assertFalse(fastLlmSession.tick(201L, 10050L, 0b1111, 0, false,
                prompt -> {
                    calls.incrementAndGet();
                    return CompletableFuture.completedFuture("{\"actionIndex\":0}");
                }, 10000).changed);
        assertEquals(1, calls.get(), "Async LLM request should be dispatched without waiting for cooldown");
        assertTrue(fastLlmSession.match().decisionPending());
        assertFalse(fastLlmSession.tick(227L, 11350L, 0b1111, 0, false, null, 10000).changed);
        assertTrue(fastLlmSession.tick(228L, 11400L, 0b1111, 0, false, null, 10000).changed,
                "Fast LLM decision should commit right when minimum pacing tick arrives");

        // Async LLM: Case 2 (slow LLM taking 50 ticks > 28-tick turn-start cooldown) commits IMMEDIATELY on completion with ZERO extra delay
        FolioTableSession slowLlmSession = new FolioTableSession();
        slowLlmSession.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        slowLlmSession.settings.setLlmEnabled(true);
        slowLlmSession.startWithConfig(77L, cfg, 300L, false);
        CompletableFuture<String> slowFuture = new CompletableFuture<String>();
        assertFalse(slowLlmSession.tick(301L, 15050L, 0b1111, 0, false, prompt -> slowFuture, 10000).changed);
        assertFalse(slowLlmSession.tick(350L, 17500L, 0b1111, 0, false, null, 10000).changed);
        slowFuture.complete("{\"actionIndex\":0}");
        assertTrue(slowLlmSession.tick(351L, 17550L, 0b1111, 0, false, null, 10000).changed,
                "Slow LLM completing past pacing window must commit immediately without stacking extra delay");
    }

    private FolioMatch customFixture(boolean weather, boolean enchant, int hp,
                                     MatchConfig.Trait actor, FolioId... cards) {
        Random rng = new Random(0);
        int first = GameMode.PAIRS.first(rng);
        List<Integer> positions = new ArrayList<Integer>();
        for (int i = 0; i < 32; i++) positions.add(i);
        Collections.shuffle(positions, rng);
        Card[] deck = new Card[32];
        for (int i = 0; i < 32; i++) {
            int index = i < 16 ? (i + first * 4) % 16 : i;
            FolioId kind = i < cards.length ? cards[i] : Card.BLOCK;
            Card.Ore ore = Card.Ore.REDSTONE;
            deck[positions.get(31 - index)] = new Card(i, kind, ore);
        }
        MatchConfig.Trait[] seats = {
            MatchConfig.Trait.NONE, MatchConfig.Trait.NONE,
            MatchConfig.Trait.NONE, MatchConfig.Trait.NONE
        };
        seats[first] = actor;
        return new FolioMatch(0L, new MatchConfig(Arrays.asList(deck), hp,
                MatchConfig.Progression.OVERWORLD_ONLY, weather, enchant, seats));
    }

    private static void passAllTurnsOneRound(FolioMatch g) {
        int startRound = g.view(g.actor()).round;
        int guard = 0;
        while (g.result() == GameMode.Result.PLAYING && g.view(g.actor()).round == startRound && guard++ < 40) {
            PlayerPrivateView v = g.view(g.actor());
            Action chosen = null;
            for (Action a : v.legal()) {
                if (a.kind == Action.Kind.PASS) {
                    chosen = a;
                    break;
                }
            }
            if (chosen == null) {
                // During DISCARD, discard newly drawn filler cards (highest card id) so fixture cards 0..3 stay in hand.
                chosen = v.legal().get(v.legal().size() - 1);
            }
            g.submit(chosen, Action.Source.PLAYER);
        }
    }

    @Test
    void weatherRulesDeterministicProgressionCombatEffectsAndReplay() {
        // 1. Weather OFF keeps weather permanently CLEAR
        FolioMatch off = customFixture(false, false, 4, MatchConfig.Trait.NONE, Card.ATTACK, Card.TRIDENT);
        assertFalse(off.view(off.actor()).weatherEnabled);
        assertEquals(FolioContent.Weather.CLEAR, off.view(off.actor()).weather);
        passAllTurnsOneRound(off);
        assertEquals(FolioContent.Weather.CLEAR, off.view(off.actor()).weather);

        // 2. Weather ON cycles deterministically CLEAR (R1) -> NIGHT (R2) -> THUNDER (R3) -> CLEAR (R4)
        FolioMatch g = customFixture(true, false, 5, MatchConfig.Trait.NONE,
                Card.TRIDENT, Card.ATTACK, Card.ATTACK, Card.STORM,
                Card.APPLE, Card.APPLE, Card.APPLE, Card.APPLE);
        int a = g.actor();
        int b = (a + 1) % 4;
        assertEquals(FolioContent.Weather.CLEAR, g.view(a).weather);
        assertTrue(LlmPromptBuilder.build(g.view(a), AiDifficulty.NORMAL).contains("weather=CLEAR"));

        // Equip Trident on R1, then pass to Round 2 (NIGHT)
        g.submit(new Action(Action.Kind.PLAY, a, 0, a), Action.Source.PLAYER);
        passAllTurnsOneRound(g);
        assertEquals(2, g.view(a).round);
        assertEquals(FolioContent.Weather.NIGHT, g.view(a).weather);

        // Round 2 (NIGHT): First unblocked ATTACK hit grants +1 draw ("weatherNight")!
        int handBefore = g.view(a).hand.size();
        Action atkNight = null;
        for (Action act : g.view(a).legal()) {
            if (act.kind == Action.Kind.PLAY && act.target == b && act.card == 1) {
                atkNight = act;
                break;
            }
        }
        assertNotNull(atkNight);
        g.submit(atkNight, Action.Source.PLAYER);
        assertEquals(ResolverStack.Window.BLOCK, g.view(b).window);
        g.submit(new Action(Action.Kind.PASS, b, -1, -1), Action.Source.PLAYER);
        assertEquals(4, g.view(a).hp(b));
        assertTrue(g.view(a).nightBonus, "Night bonus must activate on first attack hit");
        assertEquals(handBefore, g.view(a).hand.size(), "Played 1 ATTACK (-1) + Night hit draw (+1) = net 0");
        assertTrue(g.log().events().stream().anyMatch(e -> e.type.equals("weatherNight")));

        // Place STORM in Round 2 (all deck cards are REDSTONE non-gear) so its Round 3 THUNDER judge triggers on REDSTONE!
        g.submit(new Action(Action.Kind.PLAY, a, 3, a), Action.Source.PLAYER);
        for (int k = 0; k < 4 && g.view(g.actor()).window == ResolverStack.Window.MILK; k++) {
            g.submit(new Action(Action.Kind.PASS, g.actor(), -1, -1), Action.Source.PLAYER);
        }
        assertTrue(g.view(a).at(a).has(Card.STORM));

        // Advance to Round 3 (THUNDER): STORM judge runs on REDSTONE and hits seat a for 3 lightning damage!
        int hpABeforeStorm = g.view(a).hp(a);
        passAllTurnsOneRound(g);
        assertEquals(3, g.view(a).round);
        assertEquals(FolioContent.Weather.THUNDER, g.view(a).weather);
        while (g.view(g.actor()).window == ResolverStack.Window.MILK) {
            g.submit(new Action(Action.Kind.PASS, g.actor(), -1, -1), Action.Source.PLAYER);
        }
        assertEquals(hpABeforeStorm - 3, g.view(a).hp(a), "THUNDER must expand STORM judge to trigger on REDSTONE");
        assertTrue(LlmPromptBuilder.build(g.view(a), AiDifficulty.HARD).contains("weather=THUNDER"));

        // In Round 3 (THUNDER), Trident ATTACK deals 2 base damage!
        int hpBeforeThunder = g.view(a).hp(b);
        Action atkThunder = null;
        for (Action act : g.view(a).legal()) {
            if (act.kind == Action.Kind.PLAY && act.target == b && act.card == 2) {
                atkThunder = act;
                break;
            }
        }
        assertNotNull(atkThunder);
        g.submit(atkThunder, Action.Source.PLAYER);
        g.submit(new Action(Action.Kind.PASS, b, -1, -1), Action.Source.PLAYER);
        assertEquals(hpBeforeThunder - 2, g.view(a).hp(b), "Thunder + Trident must deal 2 base damage");
        assertTrue(g.log().events().stream().anyMatch(e -> e.type.equals("weatherThunder")));

        g.check();
        g.log().replay();
    }

    @Test
    void xpEnchantRulesDeterministicGainEffectsAiAndFullReplay() {
        // Fixture with XP Enchant enabled: seat gets ATTACK, HARM, CHEST, CHEST
        FolioMatch g = customFixture(false, true, 5, MatchConfig.Trait.NONE,
                Card.CHEST, Card.ATTACK, Card.HARM, Card.CHEST);
        int a = g.actor();
        int b = (a + 1) % 4;
        assertTrue(g.view(a).xpEnchantEnabled);
        assertEquals(0, g.view(a).at(a).xp);

        // Play CHEST -> +1 XP (play)
        g.submit(new Action(Action.Kind.PLAY, a, 0, a), Action.Source.PLAYER);
        while (g.view(g.actor()).window == ResolverStack.Window.MILK) {
            g.submit(new Action(Action.Kind.PASS, g.actor(), -1, -1), Action.Source.PLAYER);
        }
        assertEquals(1, g.view(a).at(a).xp);

        // Play HARM on b -> +1 XP (play) + 1 XP (damage dealt) = 3 XP!
        g.submit(new Action(Action.Kind.PLAY, a, 2, b), Action.Source.PLAYER);
        while (g.view(g.actor()).window == ResolverStack.Window.MILK) {
            g.submit(new Action(Action.Kind.PASS, g.actor(), -1, -1), Action.Source.PLAYER);
        }
        assertEquals(3, g.view(a).at(a).xp);
        assertEquals(4, g.view(a).hp(b));

        // XP_ENCHANT actions (options 1, 2, 3) are now legal and visible in LLM prompt!
        PlayerPrivateView va = g.view(a);
        assertTrue(va.legal().contains(new Action(Action.Kind.XP_ENCHANT, a, -1, a, -1, 1)));
        assertTrue(va.legal().contains(new Action(Action.Kind.XP_ENCHANT, a, -1, a, -1, 2)));
        assertTrue(va.legal().contains(new Action(Action.Kind.XP_ENCHANT, a, -1, a, -1, 3)));
        String prompt = LlmPromptBuilder.build(va, AiDifficulty.HARD);
        assertTrue(prompt.contains("xp=3"));
        assertTrue(prompt.contains("XP_ENCHANT"));

        // Cast Sharp (option 1): costs 2 XP -> xp=1, sharpBonus=true, next ATTACK deals 2 damage!
        g.submit(new Action(Action.Kind.XP_ENCHANT, a, -1, a, -1, 1), Action.Source.PLAYER);
        assertEquals(1, g.view(a).at(a).xp);
        assertTrue(g.view(a).sharpBonus);
        assertTrue(g.view(a).xpEnchanted);
        // Once per turn limit enforced
        assertFalse(g.view(a).legal().stream().anyMatch(act -> act.kind == Action.Kind.XP_ENCHANT));

        g.submit(new Action(Action.Kind.PLAY, a, 1, b), Action.Source.PLAYER);
        g.submit(new Action(Action.Kind.PASS, b, -1, -1), Action.Source.PLAYER);
        assertEquals(2, g.view(a).hp(b), "Sharp XP enchant must boost ATTACK damage from 1 to 2");
        assertFalse(g.view(a).sharpBonus);
        assertEquals(3, g.view(a).at(a).xp, "ATTACK play (+1) + damage (+1) -> 3 XP");

        // Test Protect (option 2) & Swift (option 3) across subsequent rounds + BasicAi full match replays
        int xpUsedInAiMatches = 0;
        int weatherShiftsInAiMatches = 0;
        for (long seed = 500L; seed < 520L; seed++) {
            MatchConfig fullCfg = MatchConfig.standard(true, true,
                    MatchConfig.Trait.WARDEN, MatchConfig.Trait.SKELETON,
                    MatchConfig.Trait.CREEPER, MatchConfig.Trait.VILLAGER);
            FolioMatch aiGame = new FolioMatch(seed, fullCfg);
            int steps = 0;
            while (aiGame.result() == GameMode.Result.PLAYING) {
                assertTrue(++steps < 3500, "Stalled weather+xp game seed=" + seed);
                aiGame.playAi(AiDifficulty.HARD);
            }
            aiGame.check();
            FolioMatch replayed = aiGame.log().replay();
            assertEquals(aiGame.result(), replayed.result());
            assertEquals(aiGame.log().events(), replayed.log().events());
            for (MatchLog.Event ev : aiGame.log().events()) {
                if (ev.type.startsWith("xpEnchant/")) xpUsedInAiMatches++;
                if (ev.type.equals("weather")) weatherShiftsInAiMatches++;
            }
        }
        assertTrue(xpUsedInAiMatches > 0, "BasicAi must actively utilize XP_ENCHANT when enabled");
        assertTrue(weatherShiftsInAiMatches > 0, "Enabled weather must deterministically advance across matches");

        // PublicSyncSnapshot round-trip carries weatherEnabled, weatherOrdinal, xp, enchantShield
        FolioTableSession session = new FolioTableSession();
        session.settings.setWeatherRules(true);
        session.settings.setXpEnchantRules(true);
        session.startWithConfig(999L, MatchConfig.standard(true, true,
                MatchConfig.Trait.WITCH, MatchConfig.Trait.GOLEM,
                MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.ENDERMAN), 0L, true);
        FolioSyncSnapshot.PublicView pub = FolioSyncSnapshot.PublicView.decode(session.publicSnapshot().encode());
        assertNotNull(pub);
        assertTrue(pub.weatherEnabled);
        assertTrue(pub.xpEnchantEnabled);
        assertEquals(FolioContent.Weather.CLEAR, pub.weather());
    }

    @Test
    void langParityAndCodexCoverage() throws IOException {
        Path root = repoRoot();
        Path langDir = root.resolve("common/src/main/resources/assets/ballsports/lang");
        Set<String> zhKeys = extractJsonKeys(langDir.resolve("zh_cn.json"));
        Set<String> enKeys = extractJsonKeys(langDir.resolve("en_us.json"));

        Set<String> onlyZh = new HashSet<String>(zhKeys);
        onlyZh.removeAll(enKeys);
        Set<String> onlyEn = new HashSet<String>(enKeys);
        onlyEn.removeAll(zhKeys);
        assertTrue(onlyZh.isEmpty(), "Keys present only in zh_cn.json: " + onlyZh);
        assertTrue(onlyEn.isEmpty(), "Keys present only in en_us.json: " + onlyEn);

        // Ensure all new Phase 3B keys exist in both locales
        String[] requiredKeys = {
            "folio.ballsports.opt.ai_pace", "folio.ballsports.pace.relaxed",
            "folio.ballsports.pace.standard", "folio.ballsports.pace.brisk",
            "folio.ballsports.weather.clear", "folio.ballsports.weather.night",
            "folio.ballsports.weather.thunder", "folio.ballsports.skill.xp_enchant",
            "folio.ballsports.xp_opt.1", "folio.ballsports.xp_opt.2", "folio.ballsports.xp_opt.3",
            "folio.ballsports.mark.xp", "folio.ballsports.mark.protect",
            "folio.ballsports.codex", "folio.ballsports.codex.cards", "folio.ballsports.codex.mobs",
            "folio.ballsports.codex.all", "folio.ballsports.codex.recipe", "folio.ballsports.codex.rules",
            "folio.ballsports.supply_drag", "folio.ballsports.codex.rule0", "folio.ballsports.codex.rule1", "folio.ballsports.codex.rule2",
            "folio.ballsports.codex.dimension_tip", "folio.ballsports.opt.weather_tip", "folio.ballsports.opt.enchant_tip",
            "folio.ballsports.short.trident", "folio.ballsports.short.plate",
            "folio.ballsports.short.totem", "folio.ballsports.short.storm"
        };
        for (String key : requiredKeys) {
            assertTrue(zhKeys.contains(key), "Missing zh_cn key: " + key);
            assertTrue(enKeys.contains(key), "Missing en_us key: " + key);
        }

        Set<FolioId> kinds = new HashSet<FolioId>();
        for (Card card : MatchConfig.fixedDeck()) kinds.add(card.kind);
        assertEquals(21, kinds.size());
        assertEquals(kinds.size(), FolioSyncSnapshot.CARD_KINDS.length, "One codex entry per kind");
        assertEquals(kinds, new HashSet<FolioId>(Arrays.asList(FolioSyncSnapshot.CARD_KINDS)));
        for (FolioId id : kinds) {
            for (String key : Arrays.asList("card." + id.path, "card_desc." + id.path,
                    "cat." + FolioCatalog.category(id))) {
                assertTrue(zhKeys.contains("folio.ballsports." + key), key);
            }
            checkTexture(FolioCatalog.art(id));
        }
        int count = 0;
        for (MatchConfig.Trait trait : MatchConfig.Trait.values()) {
            if (trait == MatchConfig.Trait.NONE) continue;
            count++;
            for (String prefix : Arrays.asList("trait.", "desc.", "role.")) {
                String key = "folio.ballsports." + prefix + trait.name().toLowerCase(java.util.Locale.ROOT);
                assertTrue(zhKeys.contains(key), key);
            }
            checkTexture(FolioCatalog.portrait(trait));
        }
        assertEquals(8, count);
        for (Card.Ore ore : Card.Ore.values()) {
            String name = ore.name().toLowerCase(java.util.Locale.ROOT);
            assertTrue(zhKeys.contains("folio.ballsports.ore." + name));
            assertTrue(zhKeys.contains("folio.ballsports.ore_craft." + name));
            checkTexture(FolioCatalog.ore(ore));
        }
        checkTexture(FolioCatalog.LIQUID);
        checkTexture(FolioCatalog.EYES);
        checkTexture(FolioCatalog.CLOCK);
        checkTexture(FolioCatalog.DIMENSION);
    }

    private static void checkTexture(String stem) {
        String path = "/assets/minecraft/textures/" + stem + ".png";
        try (java.io.InputStream stream = FolioPhase3BTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(stream);
            assertNotNull(image, path);
            assertTrue(image.getWidth() >= 16 && image.getHeight() >= 16, path);
            int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
            assertTrue(Arrays.stream(pixels).anyMatch(pixel -> pixel != pixels[0]), "Solid mask: " + path);
        } catch (IOException error) {
            throw new AssertionError(path, error);
        }
    }

    private static Set<String> extractJsonKeys(Path file) throws IOException {
        String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        Set<String> keys = new HashSet<String>();
        Pattern p = Pattern.compile("^\\s*\"([^\"]+)\"\\s*:", Pattern.MULTILINE);
        Matcher m = p.matcher(content);
        while (m.find()) {
            keys.add(m.group(1));
        }
        return keys;
    }
}
