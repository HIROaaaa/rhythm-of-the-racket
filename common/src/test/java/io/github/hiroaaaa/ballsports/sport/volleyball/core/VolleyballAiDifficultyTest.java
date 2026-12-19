package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballAiDifficultyTest {

    @Test void repeatedTicksDoNotRerollAttackDecision() {
        for (MaidPingPongDifficulty level : MaidPingPongDifficulty.values()) {
            VolleyballAiDifficulty ai = new VolleyballAiDifficulty(level);
            boolean attack = ai.attacks(42,18,100);
            for (int i=0; i<50; i++) assertEquals(attack,ai.attacks(42,18,100));
        }
    }

    @Test void legalProgression() {
        VolleyballAiDifficulty prev = null;
        assertArrayEquals(new String[]{"EASY","NORMAL","HARD","LUNATIC","GODLIKE"},
                java.util.Arrays.stream(MaidPingPongDifficulty.values()).map(Enum::name).toArray(String[]::new));
        for (MaidPingPongDifficulty d : MaidPingPongDifficulty.values()) {
            VolleyballAiDifficulty ai = new VolleyballAiDifficulty(d);
            assertTrue(ai.reaction>0 && ai.error>0 && ai.speed<.35 && ai.spike<=1 && ai.combination<=1);
            if (prev!=null) {
                assertTrue(prev.speed<ai.speed && prev.reaction>ai.reaction && prev.error>ai.error);
                assertTrue(prev.spike<ai.spike && prev.combination<ai.combination);
            }
            prev = ai;
        }
    }
}
