package com.johnnyblabs.openspec.root;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The wording every store surface shows, per source and for a root inside or outside the project. */
class RootProvenanceTest {

    @TempDir
    Path tmp;
    Path project;
    Path store;

    @BeforeEach
    void setUp() throws IOException {
        Path w = tmp.toRealPath();
        project = Files.createDirectories(w.resolve("app"));
        store = Files.createDirectories(w.resolve("stores/demo"));
    }

    @Test
    void aDeclaredStoreIsNamedWithItsSource() {
        RootResolution r = new RootResolution(store, RootResolution.Source.DECLARED, "demo", null, null);

        assertEquals("OpenSpec · store demo (declared)", RootProvenance.treeLabel(r, project));
        assertEquals("Specs live in " + store.resolve("openspec") + ", outside this project. "
                + "Commit changes from the store's own repository.", RootProvenance.treeTooltip(r, project));
        assertEquals("This file is in OpenSpec store 'demo', outside this project. "
                + "Commit changes from the store's own repository.", RootProvenance.bannerText(r));
    }

    @Test
    void theGlobalDefaultReadsGlobalDefault() {
        RootResolution r = new RootResolution(store, RootResolution.Source.GLOBAL_DEFAULT, "demo", null, null);

        assertEquals("OpenSpec · store demo (global default)", RootProvenance.treeLabel(r, project));
    }

    @Test
    void aParentFolderIsNamedWithoutAStore() {
        Path parent = project.getParent();
        RootResolution r = new RootResolution(parent, RootResolution.Source.NEAREST, null, null, null);

        assertEquals("OpenSpec · parent folder", RootProvenance.treeLabel(r, project));
        assertEquals("Specs live in " + parent.resolve("openspec") + ", outside this project. "
                + "Commit changes from that folder's own repository.", RootProvenance.treeTooltip(r, project));
        assertEquals("This file is in the OpenSpec folder " + parent.resolve("openspec") + ", outside this project. "
                + "Commit changes from that folder's own repository.", RootProvenance.bannerText(r));
    }

    @Test
    void aProjectsOwnRootHasNoProvenance() {
        RootResolution r = new RootResolution(project, RootResolution.Source.NEAREST, null, null, null);

        assertEquals("OpenSpec", RootProvenance.treeLabel(r, project));
        assertNull(RootProvenance.treeTooltip(r, project));
        assertTrue(RootProvenance.isLocal(r, project));
    }

    @Test
    void noRootHasNoProvenance() {
        assertEquals("OpenSpec", RootProvenance.treeLabel(RootResolution.none(), project));
        assertNull(RootProvenance.treeTooltip(RootResolution.none(), project));
    }

    @Test
    void anIgnoredPointerNamesTheStore() {
        RootResolution r = new RootResolution(project, RootResolution.Source.NEAREST, null, null, "warn", "demo");

        assertEquals("config.yaml names store 'demo', but this project has its own openspec/ tree, "
                + "so the store is ignored.", RootProvenance.ignoredPointerText(r));
        assertNull(RootProvenance.ignoredPointerText(new RootResolution(project, RootResolution.Source.NEAREST,
                null, null, null)));
    }

    @Test
    void aProblemIsTitledWithItsStoreWhenKnown() {
        assertEquals("The OpenSpec store 'sick' can't be used", RootProvenance.problemTitle(
                new RootResolution.Problem("unhealthy_store_root", "m", "f", "sick")));
        assertEquals("The OpenSpec store can't be used", RootProvenance.problemTitle(
                new RootResolution.Problem("invalid_store_pointer", "m", "f")));
    }

    // ---- Dedicated checkouts (2.4.0) ----------------------------------------------------------------------------

    @Test
    void aDedicatedCheckoutInsideTheProjectIsStillNamed() {
        Path checkout = project.resolve("openspec/.local/demo");
        RootResolution r = new RootResolution(checkout, RootResolution.Source.DECLARED, "demo", null, null, null,
                RootResolver.bindingFile(project), project);

        assertFalse(RootProvenance.isLocal(r, project), "a bound checkout is never the project's own root");
        assertEquals("OpenSpec · store demo (declared, dedicated checkout)", RootProvenance.treeLabel(r, project));
        assertEquals("Specs live in " + checkout.resolve("openspec") + ", this project's own checkout of store 'demo'"
                + " (bound in " + RootResolver.bindingFile(project) + "), not tracked by this project's version control."
                + " Commit changes from the store's own repository.", RootProvenance.treeTooltip(r, project));
        assertEquals("This file is in this project's own checkout of OpenSpec store 'demo'. "
                + "Commit changes from the store's own repository.", RootProvenance.bannerText(r));
    }

    @Test
    void aDedicatedCheckoutElsewhereReadsTheSame() {
        RootResolution r = new RootResolution(store, RootResolution.Source.DECLARED, "demo", null, null, null,
                RootResolver.bindingFile(project), project);

        assertEquals("OpenSpec · store demo (declared, dedicated checkout)", RootProvenance.treeLabel(r, project));
        assertEquals("Specs live in " + store.resolve("openspec") + ", this project's own checkout of store 'demo'"
                + " (bound in " + RootResolver.bindingFile(project) + "). Commit changes from the store's own repository.",
                RootProvenance.treeTooltip(r, project), "untracked only in .local, which bind makes Git ignore");
        assertTrue(RootProvenance.bannerText(r).startsWith("This file is in this project's own checkout"));
    }

    private static final String UNBOUND_FIX = "Create a new, separate checkout of the demo repository. If you cannot"
            + " create it, stop and tell the user.";

    @Test
    void anUnboundCheckoutAsksForAnAgentAndKeepsTheFixForTheTooltip() {
        RootResolution.Problem p = new RootResolution.Problem("store_checkout_unbound",
                "This project needs its own checkout of 'demo'.", UNBOUND_FIX, "demo", RootResolution.Problem.AGENT);

        assertEquals("OpenSpec store 'demo' needs its own checkout", RootProvenance.problemTitle(p));
        assertEquals("This project needs its own checkout of 'demo'. Ask your AI agent to create the checkout and run"
                + " openspec store bind <path>, or bind a separate checkout you already have (not the registered one)."
                + " Copy the agent's instructions below.", RootProvenance.problemText(p));
        assertEquals("OpenSpec store 'demo' needs its own checkout", RootProvenance.problemHint(p),
                "the title alone: the CLI's message says the same");
        assertEquals("This project needs its own checkout of 'demo'. " + UNBOUND_FIX, RootProvenance.problemHintTooltip(p));
    }

    @Test
    void aBrokenBindingSpeaksToTheUserNotTheAgent() {
        RootResolution.Problem p = new RootResolution.Problem("store_checkout_binding_invalid",
                "This project's store checkout is unavailable: x.", RootResolver.BINDING_INVALID_FIX, "demo",
                RootResolution.Problem.USER);
        String text = "This project's store checkout is unavailable: x. The old checkout may hold uncommitted planning"
                + " work, so nothing replaces it on its own. Once you've checked it, run openspec store unbind, then"
                + " openspec store bind <path>.";

        assertEquals("The OpenSpec store 'demo' can't be used", RootProvenance.problemTitle(p));
        assertEquals(text, RootProvenance.problemText(p));
        assertFalse(RootProvenance.problemText(p).contains("tell the user"));
        assertEquals("The OpenSpec store 'demo' can't be used: This project's store checkout is unavailable: x.",
                RootProvenance.problemHint(p), "one line; the next step is in the tooltip");
        assertEquals(text, RootProvenance.problemHintTooltip(p));
    }

    @Test
    void aNestedCheckoutKeepsTheCliFixAsWritten() {
        RootResolution.Problem p = new RootResolution.Problem("store_checkout_project_mismatch",
                "This directory is a separate checkout.", RootResolver.NESTED_FIX, "demo", RootResolution.Problem.USER);

        assertEquals("This directory is a separate checkout. " + RootResolver.NESTED_FIX, RootProvenance.problemText(p));
    }

    @Test
    void aProblemWithoutARecoveryIsUnchanged() {
        RootResolution.Problem p = new RootResolution.Problem("unknown_store", "Unknown store 'x'.", "Register it.", "x");

        assertEquals("The OpenSpec store 'x' can't be used: Unknown store 'x'. Register it.", RootProvenance.problemHint(p));
        assertEquals(RootProvenance.problemHint(p), RootProvenance.problemHintTooltip(p));
    }
}
