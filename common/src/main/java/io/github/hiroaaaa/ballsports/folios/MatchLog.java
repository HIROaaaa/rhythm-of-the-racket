package io.github.hiroaaaa.ballsports.folios;

import java.util.*;

/** Server-only replay, including every externally chosen pass and discard. */
public final class MatchLog {
    public static final class Event {
        public final int turn;
        public final String type;
        public final int seat, value;
        public final Action.Source source;
        public final Action action;

        Event(int turn, String type, int seat, int value, Action.Source source, Action action) {
            this.turn = turn;
            this.type = type;
            this.seat = seat;
            this.value = value;
            this.source = source;
            this.action = action;
        }

        @Override public boolean equals(Object obj) {
            if (!(obj instanceof Event)) return false;
            Event e = (Event) obj;
            return turn == e.turn && type.equals(e.type) && seat == e.seat && value == e.value
                    && source == e.source && Objects.equals(action, e.action);
        }
        @Override public int hashCode() { return Objects.hash(turn, type, seat, value, source, action); }
    }

    public final long seed;
    public final MatchConfig initial;
    private final List<Event> events = new ArrayList<>();

    MatchLog(long seed, MatchConfig initial) {
        this.seed = seed;
        this.initial = initial;
    }

    void add(int turn, String type, int seat, int value) {
        events.add(new Event(turn, type, seat, value, null, null));
    }

    void input(int turn, Action.Source source, Action action) {
        events.add(new Event(turn, "input", action.seat, action.card, source, action));
    }

    public List<Event> events() { return Collections.unmodifiableList(events); }

    public FolioMatch replay() {
        FolioMatch copy = new FolioMatch(seed, initial);
        for (Event event : events) {
            if (event.type.startsWith("decision/")) copy.recordDecision(event.type, event.value == 1);
            if (event.action != null) copy.submit(event.action, event.source);
        }
        if (!events.equals(copy.log().events)) throw new IllegalStateException("Replay diverged");
        return copy;
    }
}
