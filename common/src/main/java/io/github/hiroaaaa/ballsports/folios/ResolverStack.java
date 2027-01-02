package io.github.hiroaaaa.ballsports.folios;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Consumer;

/** A suspended continuation owns exactly one input window. Only the match thread drives it. */
public final class ResolverStack {
    public enum Window { PLAY, DISCARD, BLOCK, RESCUE, MILK, FOLLOW_UP, HORDE, GUARD, PUNCH,
        REVIVE, PASSIVE, TELEPORT, TRADE, OFFER, PAYMENT, ARRANGE }

    private final Deque<Runnable> tasks = new ArrayDeque<>();
    private final Consumer<String> trace;
    private Consumer<Action> continuation;
    private Window window;
    private int seat = -1, target = -1;

    public ResolverStack(Consumer<String> trace) { this.trace = trace; }
    public Window window() { return window; }
    public int seat() { return seat; }
    public int target() { return target; }
    boolean noTasks() { return tasks.isEmpty(); }
    public boolean idle() { return tasks.isEmpty() && continuation == null; }

    public void push(String name, Runnable task) {
        trace.accept("push/" + name);
        tasks.push(() -> {
            trace.accept("pop/" + name);
            task.run();
        });
    }

    public void await(Window next, int actor, int subject, Consumer<Action> resume) {
        if (continuation != null) throw new IllegalStateException("Already suspended");
        continuation = Objects.requireNonNull(resume);
        window = Objects.requireNonNull(next);
        seat = actor;
        target = subject;
        trace.accept("wait/" + next + "/" + actor + "/" + subject);
    }

    public void drain() {
        while (continuation == null && !tasks.isEmpty()) tasks.pop().run();
    }

    public void resume(Action action) {
        if (continuation == null || action.seat != seat) throw new IllegalStateException("Unexpected response");
        Consumer<Action> callback = continuation;
        continuation = null;
        window = null;
        seat = target = -1;
        callback.accept(action);
        drain();
    }
}
