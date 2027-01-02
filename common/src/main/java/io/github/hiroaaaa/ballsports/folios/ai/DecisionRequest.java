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
    private FolioAiActionFilter.RejectionReason rejectedReason;
    private Action rejectedAction;

    public DecisionRequest(PlayerPrivateView view, AiDifficulty difficulty, DecisionClient client) {
        this(view, LlmPromptBuilder.candidateActions(view), difficulty, client);
    }

    /**
     * Explicit candidate-pool constructor allowing callers and tests to verify Layer-3 secondary
     * team-safety validation even when an external model selects an action from an unfiltered list.
     */
    public DecisionRequest(PlayerPrivateView view, List<Action> candidatePool,
                           AiDifficulty difficulty, DecisionClient client) {
        this.view = Objects.requireNonNull(view);
        this.difficulty = Objects.requireNonNull(difficulty);
        this.choices = Collections.unmodifiableList(new ArrayList<Action>(Objects.requireNonNull(candidatePool)));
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
                LlmDecisionParser.Decision parsed = LlmDecisionParser.parse(future.getNow(null), choices.size()).orElse(null);
                if (parsed == null) {
                    route = Route.INVALID;
                } else {
                    Action picked = choices.get(parsed.index);
                    List<Action> legal = view.legal();
                    FolioAiActionFilter.RejectionReason reason = FolioAiActionFilter.classify(view, picked);
                    if (!legal.contains(picked)) {
                        rejectedAction = picked;
                        route = Route.INVALID;
                    } else if (reason != FolioAiActionFilter.RejectionReason.ALLOWED
                            && FolioAiActionFilter.hasAllowed(view, legal)) {
                        rejectedReason = reason;
                        rejectedAction = picked;
                        route = Route.INVALID;
                    } else {
                        response = parsed;
                        route = Route.MODEL;
                    }
                }
            } catch (RuntimeException failure) {
                route = Route.ERROR;
            }
        }
        return true;
    }

    public Route route() { return route; }
    public String dialogue() { return response == null ? "" : response.dialogue; }
    public FolioAiActionFilter.RejectionReason rejectedReason() { return rejectedReason; }
    public Action rejectedAction() { return rejectedAction; }

    public String rejectedSummary() {
        if (rejectedReason == null) {
            return "";
        }
        return "seat=" + view.seat + " window=" + view.window + " reason=" + rejectedReason
                + " action=" + rejectedAction;
    }

    public Action choose(int noise) {
        if (route == null) throw new IllegalStateException("Pending decision");
        if (route == Route.ONLY) {
            return FolioAiActionFilter.validateOrFallback(view, choices.get(0), difficulty, noise);
        }
        if (route == Route.MODEL) {
            return FolioAiActionFilter.validateOrFallback(view, choices.get(response.index), difficulty, noise);
        }
        return BasicAi.choose(view, difficulty, noise);
    }
}
