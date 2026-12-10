package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.function.Supplier;

/** Test access to {@link GlobalSkillsCache}'s seams from other packages. */
public final class GlobalSkillsCacheTestSupport {

    private GlobalSkillsCacheTestSupport() {
    }

    /** Points the cache at {@code home} (never the real one), or back at the real home with {@code null}. */
    public static void setHome(GlobalSkillsCache cache, @Nullable Supplier<@Nullable Path> home) {
        cache.setHomeForTest(home);
    }

    /** The CLI environment the cache reads machine folders with (after {@link #setHome}, which resets it). */
    public static void setMachine(GlobalSkillsCache cache, @Nullable Supplier<CliMachineEnvironment> machine) {
        cache.setMachineForTest(machine);
    }

    /**
     * Holds the cache's background re-reads while a test looks at the stale state: {@code invalidate()} starts a
     * re-read at once, and on a fast runner it can finish before an assertion that the cache went stale. Reads pass
     * until {@link #hold}, then wait until {@link #release} (or {@link #close}). A wait that times out is recorded
     * ({@link #timedOut}) rather than hidden, and an interrupt fails the read instead of reading anyway.
     */
    public static final class ReadGate implements AutoCloseable {
        private final java.util.concurrent.atomic.AtomicBoolean holding = new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.concurrent.CountDownLatch open = new java.util.concurrent.CountDownLatch(1);
        private final java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean();

        /** From now on, a read waits until {@link #release}. */
        public void hold() {
            holding.set(true);
        }

        public void release() {
            open.countDown();
        }

        @Override
        public void close() {
            release();
        }

        /** Whether a held read gave up waiting, which would let it refresh the cache under the test's assertions. */
        public boolean timedOut() {
            return timedOut.get();
        }

        private @Nullable Path pass(@Nullable Path home) {
            if (!holding.get()) return home;
            try {
                if (!open.await(60, java.util.concurrent.TimeUnit.SECONDS)) timedOut.set(true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("a held read was interrupted", e);
            }
            return home;
        }
    }

    /** Points the cache at {@code home}, as {@link #setHome} does, through a {@link ReadGate} the test controls. */
    public static ReadGate gatedHome(GlobalSkillsCache cache, Supplier<@Nullable Path> home) {
        ReadGate gate = new ReadGate();
        cache.setHomeForTest(() -> gate.pass(home.get()));
        return gate;
    }

    public static boolean isCached(GlobalSkillsCache cache) {
        return cache.isFresh();
    }

    /** Runs {@code work} on a pooled thread and returns its result, pumping the EDT while it waits. */
    public static <T> T offEdt(java.util.concurrent.Callable<T> work) throws Exception {
        java.util.concurrent.Future<T> future =
                com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread(work);
        long end = System.currentTimeMillis() + 20_000;
        while (!future.isDone() && System.currentTimeMillis() < end) {
            com.intellij.testFramework.PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(5);
        }
        return future.get(1, java.util.concurrent.TimeUnit.SECONDS);
    }
}
