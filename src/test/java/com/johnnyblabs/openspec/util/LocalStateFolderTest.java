package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The CLI's {@code openspec/.local/} is never planning: the folder and everything in it, nothing beside it. */
class LocalStateFolderTest {

    @Test
    void theFolderAndItsContentsAreLocalState() {
        assertTrue(OpenSpecFileUtil.inLocalState("/p/openspec", "/p/openspec/.local"));
        assertTrue(OpenSpecFileUtil.inLocalState("/p/openspec", "/p/openspec/.local/store-checkout.yaml"));
        assertTrue(OpenSpecFileUtil.inLocalState("/p/openspec", "/p/openspec/.local/demo/openspec/specs/a/spec.md"));
    }

    @Test
    void aNameThatOnlyStartsTheSameIsPlanning() {
        assertFalse(OpenSpecFileUtil.inLocalState("/p/openspec", "/p/openspec/.localx/spec.md"));
        assertFalse(OpenSpecFileUtil.inLocalState("/p/openspec", "/p/openspec/specs/.local/spec.md"));
        assertFalse(OpenSpecFileUtil.inLocalState("/p/openspec", "/p/openspec"));
    }
}
