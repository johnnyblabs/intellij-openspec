package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.testFramework.PlatformTestUtil;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs Explore's background tasks asynchronously in tests, then waits for them with a bound.
 *
 * <p>In a headless test, {@code ProgressManager.run(Task.Backgroundable)} runs the task synchronously behind a modal
 * progress loop on the EDT. That loop can miss the wake-up when the task ends, most visibly by cancellation, and then
 * waits for ever: a CI run caught the EDT parked in {@code ProgressWindow.startBlocking} with every pooled thread idle.
 * The real IDE runs the task in the background with no such loop. Here the platform still runs the task and chooses
 * its {@code onSuccess}, {@code onCancel} or {@code onThrowable}; the wrapper only counts {@code onFinished}.
 */
final class ExploreTaskRunnerTestSupport {
    private static final int TIMEOUT_SECONDS = 60;
    /** {@link Task} hooks the wrapper leaves at the platform's defaults. */
    private static final java.util.List<String> UNFORWARDED_HOOKS = java.util.List.of("whereToRunCallbacks",
            "shouldStartInBackground", "isConditionalModal", "getNotificationInfo", "processSentToBackground",
            "isHeadless", "onSuccessOrCancelOrThrowable");

    private final AtomicInteger started = new AtomicInteger();
    private final AtomicInteger finished = new AtomicInteger();

    /** Starts every Explore task this way until {@link ExploreContextAction#setTaskRunnerForTest} is reset. */
    static ExploreTaskRunnerTestSupport install() {
        ExploreTaskRunnerTestSupport support = new ExploreTaskRunnerTestSupport();
        ExploreContextAction.setTaskRunnerForTest(support::start);
        return support;
    }

    private void start(Task.Backgroundable task) {
        started.incrementAndGet();
        ProgressManager.getInstance().runProcessWithProgressAsynchronously(new Observed(task), new EmptyProgressIndicator());
    }

    /** Dispatches the EDT until every started task has finished, then once more for what its callbacks posted. */
    void awaitAll() {
        try {
            PlatformTestUtil.waitWithEventsDispatching("an Explore task didn't finish within " + TIMEOUT_SECONDS + " s",
                    () -> finished.get() >= started.get(), TIMEOUT_SECONDS);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
    }

    /** Forwards every callback to the real task, and counts the last one. */
    private final class Observed extends Task.Backgroundable {
        private final Task.Backgroundable task;

        Observed(Task.Backgroundable task) {
            super(task.getProject(), task.getTitle(), task.isCancellable());
            this.task = task;
            // The wrapper forwards only the callbacks below; a task that also changed another of the platform's hooks
            // would lose it here, and the test would no longer run the task as the IDE does.
            for (String hook : UNFORWARDED_HOOKS) {
                for (java.lang.reflect.Method m : task.getClass().getMethods()) {
                    if (m.getName().equals(hook) && !m.getDeclaringClass().getName().startsWith("com.intellij.")) {
                        throw new AssertionError(task.getClass().getName() + " overrides " + hook
                                + ", which ExploreTaskRunnerTestSupport doesn't forward; forward it there");
                    }
                }
            }
        }

        @Override
        public void run(@NotNull ProgressIndicator indicator) {
            task.run(indicator);
        }

        @Override
        public void onSuccess() {
            task.onSuccess();
        }

        @Override
        public void onCancel() {
            task.onCancel();
        }

        @Override
        public void onThrowable(@NotNull Throwable error) {
            task.onThrowable(error);
        }

        @Override
        public void onFinished() {
            try {
                task.onFinished();
            } finally {
                finished.incrementAndGet();
            }
        }
    }
}
