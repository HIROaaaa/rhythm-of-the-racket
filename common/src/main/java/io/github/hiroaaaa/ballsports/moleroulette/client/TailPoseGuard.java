package io.github.hiroaaaa.ballsports.moleroulette.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * Thread-local frame stack recording the exact number of PoseStack/MatrixStack pushes
 * performed per EntityRenderDispatcher.render invocation. Pops never depend on mutable
 * animator tracking state and unwind strictly to zero across hidden/culled entities,
 * nested/re-entrant YSM/Oculus/Embeddium passes, early returns, and exceptions.
 */
public final class TailPoseGuard {
    private static final class Frame {
        final int entityId;
        final Object stackRef;
        final Runnable popAction;
        final Runnable finishAction;
        int pushCount;
        boolean finished;

        Frame(int entityId, Object stackRef, Runnable popAction, Runnable finishAction) {
            this.entityId = entityId;
            this.stackRef = stackRef;
            this.popAction = popAction;
            this.finishAction = finishAction;
        }
    }

    private static final ThreadLocal<Deque<Frame>> FRAMES =
            new ThreadLocal<Deque<Frame>>() {
                @Override
                protected Deque<Frame> initialValue() {
                    return new ArrayDeque<Frame>();
                }
            };

    private TailPoseGuard() {
    }

    /**
     * Opens a render frame for (entityId, stackRef). Calls pushAction only when shouldPush is true,
     * records the exact push count, and runs transformAction. If transformAction throws, unwinds
     * this frame immediately (popping exact pushes and calling finishAction) before rethrowing.
     */
    public static void enter(int entityId, Object stackRef, boolean shouldPush,
                             Runnable pushAction, Runnable popAction,
                             Runnable transformAction, Runnable finishAction) {
        if (stackRef == null || pushAction == null || popAction == null) {
            return;
        }
        Frame frame = new Frame(entityId, stackRef, popAction, finishAction);
        FRAMES.get().push(frame);
        if (shouldPush) {
            try {
                pushAction.run();
                frame.pushCount = 1;
                if (transformAction != null) {
                    transformAction.run();
                }
            } catch (Throwable t) {
                exitFrame(frame);
                throw t;
            }
        }
    }

    /**
     * Exits the active frame for (entityId, stackRef), popping strictly the recorded push count
     * (and unwinding any orphaned inner frames sharing the same stackRef). Always runs finishAction.
     */
    public static void exit(int entityId, Object stackRef, Runnable fallbackFinish) {
        Deque<Frame> deque = FRAMES.get();
        if (deque.isEmpty()) {
            if (fallbackFinish != null) {
                fallbackFinish.run();
            }
            return;
        }
        Frame top = deque.peek();
        if (top.entityId == entityId && top.stackRef == stackRef) {
            deque.pop();
            unwindFrame(top);
            return;
        }
        if (!unwindToMatching(deque, entityId, stackRef) && fallbackFinish != null) {
            fallbackFinish.run();
        }
    }

    /**
     * Safety net invoked at EntityRenderDispatcher.render RETURN: no-op on the normal path where
     * exit() already popped the frame; otherwise unwinds the open frame for (entityId, stackRef).
     */
    public static void unwindIfOpen(int entityId, Object stackRef) {
        Deque<Frame> deque = FRAMES.get();
        if (deque.isEmpty()) {
            return;
        }
        unwindToMatching(deque, entityId, stackRef);
    }

    public static int openFrameCount() {
        return FRAMES.get().size();
    }

    public static int openPushCount() {
        int total = 0;
        for (Frame f : FRAMES.get()) {
            total += f.pushCount;
        }
        return total;
    }

    public static void clearForTest() {
        FRAMES.get().clear();
    }

    private static void exitFrame(Frame frame) {
        Deque<Frame> deque = FRAMES.get();
        if (deque.peek() == frame) {
            deque.pop();
        } else {
            deque.removeFirstOccurrence(frame);
        }
        unwindFrame(frame);
    }

    private static boolean unwindToMatching(Deque<Frame> deque, int entityId, Object stackRef) {
        boolean found = false;
        for (Frame f : deque) {
            if (f.entityId == entityId && f.stackRef == stackRef) {
                found = true;
                break;
            }
        }
        if (!found) {
            return false;
        }
        RuntimeException firstError = null;
        // Unwind LIFO inner frames sharing this stackRef first, then close the matching frame.
        Iterator<Frame> it = deque.iterator();
        while (it.hasNext()) {
            Frame f = it.next();
            boolean isTarget = (f.entityId == entityId && f.stackRef == stackRef);
            if (isTarget || f.stackRef == stackRef) {
                it.remove();
                try {
                    unwindFrame(f);
                } catch (RuntimeException e) {
                    if (firstError == null) {
                        firstError = e;
                    }
                }
                if (isTarget) {
                    break;
                }
            }
        }
        if (firstError != null) {
            throw firstError;
        }
        return true;
    }

    private static void unwindFrame(Frame frame) {
        RuntimeException firstError = null;
        while (frame.pushCount > 0) {
            frame.pushCount--;
            try {
                frame.popAction.run();
            } catch (RuntimeException e) {
                if (firstError == null) {
                    firstError = e;
                }
            }
        }
        if (!frame.finished) {
            frame.finished = true;
            if (frame.finishAction != null) {
                try {
                    frame.finishAction.run();
                } catch (RuntimeException e) {
                    if (firstError == null) {
                        firstError = e;
                    }
                }
            }
        }
        if (firstError != null) {
            throw firstError;
        }
    }
}
