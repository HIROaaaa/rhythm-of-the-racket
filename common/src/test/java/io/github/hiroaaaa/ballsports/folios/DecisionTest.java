package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.api.ai.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static org.junit.jupiter.api.Assertions.*;

class DecisionTest {
    private FolioMatch match() {
        return new FolioMatch(34, MatchConfig.standard(WARDEN, SKELETON, WITCH, CREEPER));
    }

    @Test void boundedStrictJson() {
        assertEquals(1, LlmDecisionParser.parse("{\"actionIndex\":1}", 2).get().index);
        assertEquals("", LlmDecisionParser.parse("{\"actionIndex\":1}", 2).get().dialogue);
        // Optional legacy dialogue strings are accepted syntactically and discarded (no AI-generated dialogue).
        LlmDecisionParser.Decision withLegacyDialogue = LlmDecisionParser.parse(
                "{\"dialogue\":\"Hello\\n§a世界!\", \"actionIndex\":0}", 1).get();
        assertEquals(0, withLegacyDialogue.index);
        assertEquals("", withLegacyDialogue.dialogue);
        for (String invalid : Arrays.asList("{}", "null", "not-json", "{\"actionIndex\":1.0}",
                "{\"actionIndex\":-1}", "{\"actionIndex\":2}", "{\"actionIndex\":00}",
                "{\"actionIndex\":0,\"actionIndex\":1}", "{\"actionIndex\":0}junk",
                "{\"actionIndex\":0,\"extra\":1}", "{\"actionIndex\":0,\"dialogue\":false}")) {
            assertFalse(LlmDecisionParser.parse(invalid, 2).isPresent(), invalid);
        }
    }

    @Test void pendingDoesNotAdvanceUntilPolled() {
        FolioMatch g = match();
        CompletableFuture<String> answer = new CompletableFuture<>();
        PlayerPrivateView v = g.view(g.actor());
        List<Action> candidates = LlmPromptBuilder.candidateActions(v);
        int last = candidates.size() - 1;
        assertTrue(last > 0);
        assertFalse(g.beginDecision(HARD, prompt -> answer));
        assertFalse(g.pollDecision(false));
        assertThrows(IllegalStateException.class, () -> g.playAi(NORMAL));
        answer.complete("{\"actionIndex\":" + last + "}");
        assertEquals(v.seat, g.actor());
        assertTrue(g.pollDecision(false));
        assertEquals("", g.dialogue());
        assertEquals(candidates.get(last), firstInput(g));
        g.log().replay();
    }

    private Action firstInput(FolioMatch g) {
        return g.log().events().stream().filter(e -> e.action != null).findFirst().get().action;
    }

    @Test void invalidOutOfBoundsErrorAndTimeoutUseSameDifficultyWithoutLoggingPayload() {
        for (AiDifficulty level : AiDifficulty.values()) {
            FolioMatch reference = match();
            reference.playAi(level);
            for (String reply : Arrays.asList("broken secret_text", "{\"actionIndex\":9999}", "timeout", "error")) {
                FolioMatch g = match();
                CompletableFuture<String> future = new CompletableFuture<>();
                if (reply.equals("error")) future.completeExceptionally(new RuntimeException("secret_text"));
                else if (!reply.equals("timeout")) future.complete(reply);
                boolean resolved = g.beginDecision(level, prompt -> future);
                if (reply.equals("timeout")) {
                    assertFalse(resolved);
                    assertTrue(g.pollDecision(true));
                    future.complete("{\"actionIndex\":0}");
                } else assertTrue(resolved);
                assertEquals(firstInput(reference), firstInput(g));
                String reason = reply.equals("timeout") ? "TIMEOUT" : reply.equals("error") ? "ERROR" : "INVALID";
                assertTrue(g.log().events().stream().anyMatch(e -> e.type.equals("decision/" + level + "/" + reason)));
                assertFalse(g.log().events().stream().anyMatch(e -> e.type.contains("secret_text")));
                assertEquals("", g.dialogue());
                g.log().replay();
            }
        }
    }

    @Test void solePassShortCircuitsModelAndPrivateZonesStayHidden() {
        FolioMatch g = match();
        PlayerPrivateView v = g.view(g.actor());
        String prompt = LlmPromptBuilder.build(v, HARD);
        assertTrue(prompt.contains("HARD"));
        assertTrue(prompt.contains("{\"actionIndex\":int}"));
        assertFalse(prompt.contains("\"dialogue\""));
        assertTrue(prompt.contains("0=" + LlmPromptBuilder.candidateActions(v).get(0)));
        for (int i = 0; i < 4; i++) {
            for (Card c : g.view(i).hand) {
                assertEquals(i == v.seat, prompt.matches("(?s).*(?<![0-9])" + c.instance + "/" + c.kind + "/.*"));
            }
        }
        for (Card c : g.b.draw) {
            assertFalse(prompt.matches("(?s).*(?<![0-9])" + c.instance + "/" + c.kind + "/.*"));
        }
        AtomicInteger calls = new AtomicInteger();
        for (int i = 0; i < 300 && g.view(g.actor()).legal().size() != 1; i++) g.playAi(NORMAL);
        assertEquals(1, g.view(g.actor()).legal().size());
        assertTrue(g.beginDecision(EASY, p -> {
            calls.incrementAndGet();
            return new CompletableFuture<>();
        }));
        assertEquals(0, calls.get());
        g.log().replay();
    }

    @Test void matchedDifficultySides() {
        Random rng = new Random(140002);
        int hardWins = 0, easyWins = 0, pairsWon = 0, pairsLost = 0;
        List<MatchConfig.Trait> pool = new ArrayList<>(Arrays.asList(MatchConfig.Trait.values()));
        pool.remove(NONE);
        for (int i = 0; i < 100; i++) {
            Collections.shuffle(pool, rng);
            MatchConfig cfg = MatchConfig.standard(pool.subList(0, 4).toArray(new MatchConfig.Trait[4]));
            long seed = rng.nextLong();
            int score = 0;
            for (int team = 0; team < 2; team++) {
                FolioMatch g = new FolioMatch(seed, cfg);
                int decisions = 0;
                while (g.result() == GameMode.Result.PLAYING) {
                    assertTrue(++decisions < 5000);
                    g.playAi(GameMode.PAIRS.team(g.actor()) == team ? HARD : EASY);
                }
                assertEquals(g.result(), g.log().replay().result());
                if (g.result() == GameMode.Result.DRAW) continue;
                if ((g.result() == GameMode.Result.RED) == (team == 0)) {
                    hardWins++;
                    score++;
                } else {
                    easyWins++;
                    score--;
                }
            }
            if (score == 2) pairsWon++;
            if (score == -2) pairsLost++;
        }
        System.out.println("DIFFICULTY hard=" + hardWins + " easy=" + easyWins
                + " pairSweeps=" + pairsWon + " pairLosses=" + pairsLost);
        assertTrue(hardWins > easyWins);
        // One-sided exact sign test on paired sweeps; tied pairs carry no directional evidence.
        int n = pairsWon + pairsLost;
        double mass = Math.pow(0.5, n), probability = mass;
        for (int k = 1; k <= pairsLost; k++) {
            mass *= (n - k + 1.0) / k;
            probability += mass;
        }
        assertTrue(probability < 0.05, "p=" + probability);
    }
}
