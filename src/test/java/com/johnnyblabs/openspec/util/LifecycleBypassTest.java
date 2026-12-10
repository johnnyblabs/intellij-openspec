package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** {@link LifecycleBypass}'s own rules, beyond what a capture shows (the replay is {@code LifecycleBypassContractTest}). */
class LifecycleBypassTest {

    private static LifecycleActions.Action action(String id, String title) {
        return new LifecycleActions.Action(id, "auto", title, null, "Do " + id + ".");
    }

    @Test
    void anActionOnBothOfAnOperationsHooksIsNamedOnce() {
        LifecycleActions.Action validate = action("validate", "Validate strictly");
        LifecycleActions.Listed listed = new LifecycleActions.Listed(
                new CliOutputParser.ValidateRoot("/p", "nearest", null),
                List.of(new LifecycleActions.Hook("change.archive.before", List.of(validate, action("notes", "Notes"))),
                        new LifecycleActions.Hook("change.archive.completed", List.of(validate))));
        LifecycleBypass.Skipped skipped = assertInstanceOf(LifecycleBypass.Skipped.class,
                LifecycleBypass.select(listed, LifecycleBypass.ARCHIVE));
        assertEquals(3, skipped.entries().size());
        assertEquals(List.of("Validate strictly", "Notes"), skipped.titles());
    }

    @Test
    void aPrefixMatchesOnlyItsOperation() {
        LifecycleActions.Listed listed = new LifecycleActions.Listed(
                new CliOutputParser.ValidateRoot("/p", "nearest", null),
                List.of(new LifecycleActions.Hook("change.create.before", List.of(action("a", "A")))));
        assertInstanceOf(LifecycleBypass.None.class, LifecycleBypass.select(listed, LifecycleBypass.ARCHIVE));
        assertInstanceOf(LifecycleBypass.Skipped.class, LifecycleBypass.select(listed, LifecycleBypass.CREATE));
    }
}
