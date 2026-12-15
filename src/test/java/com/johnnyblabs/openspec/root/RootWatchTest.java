package com.johnnyblabs.openspec.root;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Which file events re-resolve the root: here, a dedicated checkout's binding folder and file. */
class RootWatchTest {

    private static final OpenSpecRootResolver.Watched WATCHED = new OpenSpecRootResolver.Watched(
            "/p/app/openspec", null, "/x/registry.yaml", "/x/config.json", "/p/openspec/.local");

    @Test
    void theBindingFolderAndItsChildrenReResolve() {
        assertTrue(WATCHED.matches("/p/openspec/.local"), "the folder appearing or going");
        assertTrue(WATCHED.matches("/p/openspec/.local/store-checkout.yaml"), "binding or unbinding");
        assertTrue(WATCHED.matches("/p/openspec/.local/demo"), "a checkout cloned beside it");
    }

    @Test
    void filesInsideACheckoutThereDoNot() {
        assertFalse(WATCHED.matches("/p/openspec/.local/demo/openspec/specs/a/spec.md"));
        assertFalse(WATCHED.matches("/p/openspec/.localx"));
    }

    @Test
    void withoutADedicatedCheckoutNothingThereMatches() {
        OpenSpecRootResolver.Watched plain = new OpenSpecRootResolver.Watched("/p/app/openspec", null, null, null);
        assertFalse(plain.matches("/p/openspec/.local/store-checkout.yaml"));
    }
}
