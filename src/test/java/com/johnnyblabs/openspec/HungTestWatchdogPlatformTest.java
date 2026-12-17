package com.johnnyblabs.openspec;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;

/**
 * The hang this guards against was a JUnit 3 platform test, run on the EDT through the vintage engine under the IDE's
 * class loader. This is one: the watchdog the platform loaded saw it start, so it would time it.
 */
public class HungTestWatchdogPlatformTest extends BasePlatformTestCase {

    public void testTheWatchdogSeesAPlatformTestStart() {
        String id = HungTestWatchdog.lastStartedTest();
        assertNotNull("the watchdog saw no test start", id);
        assertTrue(id, id.contains("[engine:junit-vintage]"));
        assertTrue(id, id.contains("testTheWatchdogSeesAPlatformTestStart(" + getClass().getName() + ")"));
    }
}
