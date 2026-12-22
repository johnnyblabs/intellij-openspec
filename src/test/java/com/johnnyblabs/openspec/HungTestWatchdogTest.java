package com.johnnyblabs.openspec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class HungTestWatchdogTest {

    private final List<String> reports = new CopyOnWriteArrayList<>();
    private final AtomicInteger halts = new AtomicInteger();
    private final CountDownLatch halted = new CountDownLatch(1);
    private final List<HungTestWatchdog> dogs = new CopyOnWriteArrayList<>();
    private final List<Thread> started = new CopyOnWriteArrayList<>();

    private HungTestWatchdog watchdog(Duration timeout) {
        HungTestWatchdog dog = new HungTestWatchdog(timeout, reports::add, () -> {
            halts.incrementAndGet();
            halted.countDown();
        });
        dogs.add(dog);
        return dog;
    }

    /**
     * No thread a test started outlives it. The platform's thread-leak check also runs after plain JUnit 5 tests, and
     * on finding one it waits through {@code UIUtil}, initializing it outside a platform test: every later platform
     * test in the JVM then fails with "Could not initialize class UIUtil" (seen on the Windows CI leg, where the
     * threads were slow to end). This runs first, so a leftover thread fails here, with its name.
     */
    @org.junit.jupiter.api.AfterEach
    void leavesNoThreadBehind() throws InterruptedException {
        // close() waits for each timer thread to end, and fails if one doesn't.
        for (HungTestWatchdog dog : dogs) dog.close();
        for (Thread thread : started) {
            thread.interrupt();
            thread.join(10_000);
        }
        List<String> alive = new java.util.ArrayList<>();
        for (Thread thread : started) if (thread.isAlive()) alive.add(thread.getName());
        for (HungTestWatchdog dog : dogs) if (dog.timerRunning()) alive.add("hung-test-watchdog");
        assertEquals(List.of(), alive, "threads this test left running");
    }


    @Test
    void aTestStillRunningAfterTheTimeoutIsReportedWithEveryThreadAndStopsTheJvm() throws Exception {
        Object lock = new Object();
        CountDownLatch holding = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            synchronized (lock) {
                holding.countDown();
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException ignored) {
                }
            }
        }, "holds-the-lock");
        Thread waiter = new Thread(() -> {
            synchronized (lock) {
                lock.notifyAll();
            }
        }, "waits-for-the-lock");
        holder.setDaemon(true);
        waiter.setDaemon(true);
        started.add(holder);
        started.add(waiter);
        holder.start();
        assertTrue(holding.await(10, TimeUnit.SECONDS));
        waiter.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (waiter.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.sleep(10);
        assertEquals(Thread.State.BLOCKED, waiter.getState());
        try {
            HungTestWatchdog dog = watchdog(Duration.ofMillis(200));
            dog.executionStarted(test("stuck"));

            assertTrue(halted.await(10, TimeUnit.SECONDS), "the JVM is stopped");
            assertEquals(1, reports.size());
            String report = reports.get(0);
            assertTrue(report.startsWith("HUNG TEST: stuck [[engine:watchdog]/[test:stuck]] was still running after 0s"),
                    report.lines().findFirst().orElse(""));
            assertTrue(report.contains("\"holds-the-lock\""), "every thread is dumped");
            assertTrue(report.contains("\"waits-for-the-lock\" id=" + waiter.getId() + " daemon BLOCKED on java.lang.Object@"),
                    "a blocked thread says what it waits on");
            assertTrue(report.contains("owned by \"holds-the-lock\""), "and who holds it");
            assertTrue(report.contains("- locked java.lang.Object@"), "a held monitor is shown at its frame");
            assertTrue(report.contains("java.lang.Thread.sleep"), "stacks are printed");
        } finally {
            holder.interrupt();
        }
    }

    @Test
    void aTestThatFinishesInTimeIsNotReported() throws Exception {
        HungTestWatchdog dog = watchdog(Duration.ofMillis(300));
        TestIdentifier quick = test("quick");
        dog.executionStarted(quick);
        dog.executionFinished(quick, TestExecutionResult.successful());

        assertFalse(halted.await(1, TimeUnit.SECONDS));
        assertEquals(List.of(), reports);
        assertEquals(0, dog.timedTests(), "a finished test is no longer timed");
    }

    /** The timer can fire just as the test finishes, too late for cancel(false) to stop it: nothing is reported. */
    @Test
    void aTimerFiringAfterItsTestFinishedReportsNothing() {
        HungTestWatchdog dog = watchdog(Duration.ofMinutes(5));
        TestIdentifier racing = test("racing");
        dog.executionStarted(racing);
        dog.executionFinished(racing, TestExecutionResult.successful());

        dog.hung(racing);

        assertEquals(List.of(), reports);
        assertEquals(0, halts.get());
    }

    @Test
    void aFailedTestStopsItsTimerToo() throws Exception {
        HungTestWatchdog dog = watchdog(Duration.ofMillis(300));
        TestIdentifier failing = test("failing");
        dog.executionStarted(failing);
        dog.executionFinished(failing, TestExecutionResult.failed(new AssertionError("no")));

        assertFalse(halted.await(1, TimeUnit.SECONDS));
        assertEquals(0, halts.get());
    }

    @Test
    void aContainerIsNotTimed() throws Exception {
        HungTestWatchdog dog = watchdog(Duration.ofMillis(100));
        dog.executionStarted(container("SomeTestClass"));

        assertFalse(halted.await(1, TimeUnit.SECONDS), "a class's tests together may run longer than one test");
    }

    @Test
    void withNoTimeoutNothingIsTimed() throws Exception {
        HungTestWatchdog dog = watchdog(null);
        dog.executionStarted(test("anything"));

        assertFalse(halted.await(1, TimeUnit.SECONDS));
        assertEquals(List.of(), reports);
    }

    @Test
    void theTimeoutPropertyIsSecondsAndAnythingElseTurnsTheWatchdogOff() {
        assertEquals(Duration.ofSeconds(300), HungTestWatchdog.timeoutFromProperty("300"));
        assertEquals(Duration.ofSeconds(5), HungTestWatchdog.timeoutFromProperty(" 5 "));
        assertNull(HungTestWatchdog.timeoutFromProperty(null));
        assertNull(HungTestWatchdog.timeoutFromProperty(""));
        assertNull(HungTestWatchdog.timeoutFromProperty("five"));
        assertNull(HungTestWatchdog.timeoutFromProperty("0"));
        assertNull(HungTestWatchdog.timeoutFromProperty("-1"));
    }

    @Test
    void theDumpIsPrintedAndWrittenWhereCiUploadsTestResults(@TempDir Path dir) throws Exception {
        Path folder = dir.resolve("test-results/test");
        java.io.ByteArrayOutputStream printed = new java.io.ByteArrayOutputStream();
        HungTestWatchdog.report("HUNG TEST: x\n", folder.toString(),
                new java.io.PrintStream(printed, true, java.nio.charset.StandardCharsets.UTF_8));

        assertEquals("HUNG TEST: x\n", Files.readString(folder.resolve(HungTestWatchdog.DUMP_FILE)));
        assertEquals("HUNG TEST: x\n" + System.lineSeparator(), printed.toString(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void withNoDumpFolderTheDumpIsOnlyPrinted() {
        java.io.ByteArrayOutputStream printed = new java.io.ByteArrayOutputStream();
        HungTestWatchdog.report("HUNG TEST: x", " ", new java.io.PrintStream(printed, true,
                java.nio.charset.StandardCharsets.UTF_8));

        assertEquals("HUNG TEST: x" + System.lineSeparator(),
                printed.toString(java.nio.charset.StandardCharsets.UTF_8));
        // java.io.File, not Path: a blank path name is invalid on Windows and Path.of throws there
        assertFalse(new java.io.File(" ", HungTestWatchdog.DUMP_FILE).exists());
    }

    /** A folder name the file system rejects is reported, not thrown: the JVM must still be stopped. */
    @Test
    void anUnusableDumpFolderIsReportedNotThrown() {
        java.io.ByteArrayOutputStream printed = new java.io.ByteArrayOutputStream();
        HungTestWatchdog.report("HUNG TEST: x", "bad\u0000folder", new java.io.PrintStream(printed, true,
                java.nio.charset.StandardCharsets.UTF_8));

        assertTrue(printed.toString(java.nio.charset.StandardCharsets.UTF_8)
                .contains("could not write the thread dump to bad"));
    }

    @Test
    void underADebuggerTheWatchdogIsOff() {
        assertTrue(HungTestWatchdog.debuggerAttached(
                List.of("-Xmx2g", "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=5005")));
        assertTrue(HungTestWatchdog.debuggerAttached(List.of("-Xrunjdwp:transport=dt_socket")));
        assertFalse(HungTestWatchdog.debuggerAttached(List.of("-Xmx2g", "-javaagent:jacocoagent.jar")));
        assertFalse(HungTestWatchdog.debuggerAttached(List.of()));
    }

    /** The platform finds the watchdog itself: without this registration the build's timeout does nothing. */
    @Test
    void theJunitPlatformLoadsTheWatchdog() {
        assertTrue(ServiceLoader.load(TestExecutionListener.class).stream()
                        .anyMatch(p -> p.type() == HungTestWatchdog.class),
                "META-INF/services registers " + HungTestWatchdog.class.getName());
    }

    /** The build turns it on for this suite, with a bound far above the slowest test (about 11s locally). */
    @Test
    void theBuildTurnsItOnForThisSuite() {
        assertEquals(Duration.ofMinutes(5), new HungTestWatchdog().timeout(),
                "the watchdog the platform builds (run through Gradle, not under a debugger)");
        String dir = System.getProperty(HungTestWatchdog.DUMP_DIR_PROPERTY);
        assertNotNull(dir);
        assertTrue(Path.of(dir).endsWith(Path.of("test-results", "test")), dir);
    }

    private static TestIdentifier test(String name) {
        return TestIdentifier.from(descriptor(name, "test", true));
    }

    private static TestIdentifier container(String name) {
        return TestIdentifier.from(descriptor(name, "class", false));
    }

    private static AbstractTestDescriptor descriptor(String name, String segment, boolean isTest) {
        UniqueId id = UniqueId.forEngine("watchdog").append(segment, name);
        return new AbstractTestDescriptor(id, name) {
            @Override
            public Type getType() {
                return isTest ? Type.TEST : Type.CONTAINER;
            }
        };
    }
}
