package com.johnnyblabs.openspec;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

import java.io.FileOutputStream;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Fails a test run fast when one test hangs, and says where it hung.
 * <p>
 * Registered for every JUnit Platform run of the test source set (META-INF/services), it acts only when the
 * {@value #TIMEOUT_PROPERTY} system property is set, which the build sets for {@code test} and {@code cliFixtureTest}
 * (not {@code cliMatrix} or uiSmoke, whose single tests run for minutes). A test still running after that many seconds
 * gets a full dump of every thread in the test JVM, printed to the process's real stderr (Gradle captures
 * {@code System.err}, and a cancelled CI job never writes the captured output anywhere) and written to
 * {@value #DUMP_DIR_PROPERTY}, and then the JVM halts, so Gradle fails the task within minutes instead of the CI job
 * waiting hours for a cancel.
 */
public final class HungTestWatchdog implements TestExecutionListener {

    static final String TIMEOUT_PROPERTY = "openspec.test.hangTimeoutSeconds";
    static final String DUMP_DIR_PROPERTY = "openspec.test.hangDumpDir";
    static final String DUMP_FILE = "hung-test-thread-dump.txt";

    private final Duration timeout;
    private final Consumer<String> report;
    private final Runnable onHang;
    /** The unique id of the last test any instance saw start: lets a test prove the platform's listener reached it. */
    private static volatile String lastStartedTest;
    private final Map<String, ScheduledFuture<?>> running = new ConcurrentHashMap<>();
    private volatile ScheduledExecutorService timer;

    /**
     * The instance the JUnit Platform loads: configured from system properties, off when no timeout is set and off under
     * a debugger, where a test paused at a breakpoint isn't hung.
     */
    public HungTestWatchdog() {
        this(debuggerAttached(ManagementFactory.getRuntimeMXBean().getInputArguments()) ? null
                        : timeoutFromProperty(System.getProperty(TIMEOUT_PROPERTY)),
                dump -> report(dump, System.getProperty(DUMP_DIR_PROPERTY),
                        new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8)),
                () -> Runtime.getRuntime().halt(1));
    }

    HungTestWatchdog(Duration timeout, Consumer<String> report, Runnable onHang) {
        this.timeout = timeout;
        this.report = report;
        this.onHang = onHang;
    }

    /** The bound this watchdog applies, or null when it is off. */
    Duration timeout() {
        return timeout;
    }

    /** Whether the JVM was started with a JDWP agent ({@code --debug-jvm}, an IDE debug run). */
    static boolean debuggerAttached(java.util.List<String> jvmArguments) {
        return jvmArguments.stream().anyMatch(a -> a.startsWith("-agentlib:jdwp") || a.startsWith("-Xrunjdwp"));
    }

    /** The configured timeout, or null (the watchdog is off) when the property is missing, not a number or not positive. */
    static Duration timeoutFromProperty(String value) {
        if (value == null) return null;
        try {
            long seconds = Long.parseLong(value.trim());
            return seconds > 0 ? Duration.ofSeconds(seconds) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public void executionStarted(TestIdentifier test) {
        if (test.isTest()) lastStartedTest = test.getUniqueId();
        if (timeout == null || !test.isTest()) return;
        String id = test.getUniqueId();
        running.put(id, timer().schedule(() -> hung(test), timeout.toMillis(), TimeUnit.MILLISECONDS));
    }

    @Override
    public void executionFinished(TestIdentifier test, TestExecutionResult result) {
        ScheduledFuture<?> pending = running.remove(test.getUniqueId());
        if (pending != null) pending.cancel(false);
    }

    static String lastStartedTest() {
        return lastStartedTest;
    }

    /** How many tests are being timed now. */
    int timedTests() {
        return running.size();
    }

    void hung(TestIdentifier test) {
        // A timer that fired as the test finished: cancel(false) can't stop a task already running.
        if (!running.containsKey(test.getUniqueId())) return;
        report.accept("HUNG TEST: " + test.getDisplayName() + " [" + test.getUniqueId() + "] was still running after "
                + timeout.toSeconds() + "s; stopping the test JVM.\n\n" + threadDump());
        onHang.run();
    }

    private ScheduledExecutorService timer() {
        ScheduledExecutorService t = timer;
        if (t == null) {
            synchronized (this) {
                if (timer == null) {
                    timer = Executors.newSingleThreadScheduledExecutor(r -> {
                        Thread thread = new Thread(r, "hung-test-watchdog");
                        thread.setDaemon(true);
                        return thread;
                    });
                }
                t = timer;
            }
        }
        return t;
    }

    /**
     * Stops the timer thread and waits for it to end. The registered watchdog lives as long as the test JVM; a test
     * that builds its own must close it, or the platform's thread-leak check (which also runs after plain JUnit 5
     * tests) waits on the leftover thread and initializes {@code UIUtil} outside a platform test, which breaks it for
     * every later platform test in that JVM.
     */
    /** Whether this watchdog's timer thread is still running. */
    boolean timerRunning() {
        ScheduledExecutorService t = timer;
        return t != null && !t.isTerminated();
    }

    void close() throws InterruptedException {
        ScheduledExecutorService t;
        synchronized (this) {
            t = timer;
            timer = null;
        }
        if (t == null) return;
        t.shutdownNow();
        if (!t.awaitTermination(10, TimeUnit.SECONDS)) throw new IllegalStateException("the watchdog's timer didn't stop");
    }

    /** Every thread's full stack with the locks it holds and waits on (ThreadInfo.toString stops at eight frames). */
    static String threadDump() {
        StringBuilder out = new StringBuilder();
        for (ThreadInfo info : ManagementFactory.getThreadMXBean().dumpAllThreads(true, true)) {
            out.append('"').append(info.getThreadName()).append("\" id=").append(info.getThreadId())
                    .append(info.isDaemon() ? " daemon" : "").append(' ').append(info.getThreadState());
            if (info.getLockName() != null) out.append(" on ").append(info.getLockName());
            if (info.getLockOwnerName() != null) {
                out.append(" owned by \"").append(info.getLockOwnerName()).append("\" id=").append(info.getLockOwnerId());
            }
            out.append('\n');
            StackTraceElement[] stack = info.getStackTrace();
            for (int i = 0; i < stack.length; i++) {
                out.append("\tat ").append(stack[i]).append('\n');
                for (MonitorInfo monitor : info.getLockedMonitors()) {
                    if (monitor.getLockedStackDepth() == i) out.append("\t- locked ").append(monitor).append('\n');
                }
            }
            LockInfo[] synchronizers = info.getLockedSynchronizers();
            if (synchronizers.length > 0) {
                out.append("\tLocked synchronizers:\n");
                for (LockInfo lock : synchronizers) out.append("\t- ").append(lock).append('\n');
            }
            out.append('\n');
        }
        return out.toString();
    }

    /**
     * Prints the dump to {@code stderr} (in the JVM, the process's own stderr, not System.err: Gradle replaces System.err
     * in the test JVM and keeps what it captures in result files that a cancelled job never writes) and writes it to
     * {@code dir} when one is given.
     */
    static void report(String dump, String dir, PrintStream stderr) {
        stderr.println(dump);
        stderr.flush();
        if (dir == null || dir.isBlank()) return;
        try {
            Path folder = Path.of(dir);
            Files.createDirectories(folder);
            Files.writeString(folder.resolve(DUMP_FILE), dump, StandardCharsets.UTF_8);
        } catch (IOException | InvalidPathException e) {
            stderr.println("could not write the thread dump to " + dir + ": " + e);
        }
    }
}
