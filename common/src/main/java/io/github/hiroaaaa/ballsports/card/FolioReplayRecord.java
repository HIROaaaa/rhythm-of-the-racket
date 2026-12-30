package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Retained deterministic reproduction triple ({@code seed + initial config + structured log})
 * captured when a Spirit Folios match finishes.
 */
public final class FolioReplayRecord {
    public final long seed;
    public final MatchConfig initial;
    public final List<MatchLog.Event> events;
    public final GameMode.Result result;
    public final FolioTableSettings settingsSnapshot;
    public final long finishedAtEpochMs;
    private final MatchLog sourceLog;

    private FolioReplayRecord(MatchLog log, GameMode.Result result,
                              FolioTableSettings settingsSnapshot, long finishedAtEpochMs) {
        this.sourceLog = log;
        this.seed = log.seed;
        this.initial = log.initial;
        this.events = Collections.unmodifiableList(new ArrayList<MatchLog.Event>(log.events()));
        this.result = result;
        this.settingsSnapshot = settingsSnapshot.copy();
        this.finishedAtEpochMs = finishedAtEpochMs;
    }

    public static FolioReplayRecord capture(MatchLog log, GameMode.Result result,
                                            FolioTableSettings settings, long finishedAtEpochMs) {
        return new FolioReplayRecord(log, result, settings, finishedAtEpochMs);
    }

    /** Deterministically replays the completed match from its seed, config, and structured log. */
    public FolioMatch replay() {
        return sourceLog.replay();
    }
}
