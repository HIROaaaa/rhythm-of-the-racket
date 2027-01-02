package io.github.hiroaaaa.ballsports.folios.ai;

import io.github.hiroaaaa.ballsports.folios.*;
import io.github.hiroaaaa.ballsports.folios.api.ai.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Immutable input and one nonblocking result. Only the match thread polls. */
public final class DecisionRequest {
    public enum Route { ONLY, BUILTIN, MODEL, INVALID, TIMEOUT, ERROR }

    public final AiDifficulty difficulty;
    public final PlayerPrivateView view;
    public final List<Action> choices;
    private CompletableFuture<String> future;
    private Route route;
    private LlmDecisionParser.Decision response;

    public DecisionRequest(PlayerPrivateView view, AiDifficulty difficulty, DecisionClient client) {
        this.view = view;
        this.difficulty = Objects.requireNonNull(difficulty);
        choices = Collections.unmodifiableList(view.legal());
        if (choices.isEmpty()) throw new IllegalStateException("No decision");
        if (choices.size() == 1) route = Route.ONLY;
        else if (client == null) route = Route.BUILTIN;
        else {
            String prompt = LlmPromptBuilder.build(view, difficulty);
            try {
                future = Objects.requireNonNull(client.request(prompt).toCompletableFuture());
            } catch (RuntimeException failure) {
                route = Route.ERROR;
            }
        }
    }

    public boolean ready(boolean expired) {
        if (route != null) return true;
        if (expired) route = Route.TIMEOUT;
        else if (!future.isDone()) return false;
        else {
            try {
                response = LlmDecisionParser.parse(future.getNow(null), choices.size()).orElse(null);
                route = response == null ? Route.INVALID : Route.MODEL;
            } catch (RuntimeException failure) {
                route = Route.ERROR;
            }
        }
        return true;
    }

    public Route route() { return route; }
    public String dialogue() { return response == null ? "" : response.dialogue; }

    public Action choose(int noise) {
        if (route == null) throw new IllegalStateException("Pending decision");
        if (route == Route.ONLY) return choices.get(0);
        if (route == Route.MODEL) return choices.get(response.index);
        return BasicAi.choose(view, difficulty, noise);
    }
}
