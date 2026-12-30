package io.github.hiroaaaa.ballsports.folios.api.ai;

import io.github.hiroaaaa.ballsports.folios.api.Experimental;
import java.util.concurrent.CompletionStage;

/** Transport supplied by the host. Return immediately, never mutate a match on completion. */
@Experimental
@FunctionalInterface
public interface DecisionClient {
    CompletionStage<String> request(String prompt);
}
