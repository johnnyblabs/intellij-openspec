package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.toolwindow.WorkflowActionPanel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import static org.junit.jupiter.api.Assertions.*;

class FfDialogTest {

    @Test
    void deriveKebabName_simpleDescription() {
        assertEquals("add-user-auth", WorkflowActionPanel.deriveKebabName("add user auth"));
    }

    @Test
    void deriveKebabName_withPunctuation() {
        assertEquals("fix-login-redirect", WorkflowActionPanel.deriveKebabName("Fix login redirect!"));
    }

    @Test
    void deriveKebabName_longDescription_truncates() {
        assertEquals("add-a-very-long-description",
                WorkflowActionPanel.deriveKebabName("add a very long description that should be truncated"));
    }

    @Test
    void deriveKebabName_emptyString() {
        assertEquals("unnamed-change", WorkflowActionPanel.deriveKebabName(""));
    }

    @Test
    void deriveKebabName_null() {
        assertEquals("unnamed-change", WorkflowActionPanel.deriveKebabName(null));
    }

    @Test
    void deriveKebabName_alreadyKebab() {
        assertEquals("my-change", WorkflowActionPanel.deriveKebabName("my-change"));
    }

    @Test
    void deriveKebabName_mixedCase() {
        assertEquals("add-user-authentication", WorkflowActionPanel.deriveKebabName("Add User Authentication"));
    }

    /** The derived name has no repeated, leading or trailing hyphen, which OpenSpec's new change refuses. */
    @Test
    void deriveKebabName_hyphensTheCliRefusesAreCollapsed() {
        assertEquals("add-oauth-login", WorkflowActionPanel.deriveKebabName("Add - OAuth  login!"));
        assertEquals("x", WorkflowActionPanel.deriveKebabName("-x-"));
        assertEquals("a-b", WorkflowActionPanel.deriveKebabName("a--b"));
        assertEquals("a-b", WorkflowActionPanel.deriveKebabName("a - - b"));
        for (String d : List.of("Add - OAuth  login!", "-x-", "a--b", " - fix -- it - ", "fix: the bug -> now")) {
            assertNull(com.johnnyblabs.openspec.util.ChangeNames.problem(WorkflowActionPanel.deriveKebabName(d), "2.4.1"), d);
        }
    }

    /** A leading digit is kept: from 1.7.0 the CLI accepts it, before it the check refuses it with its reason. */
    @Test
    void deriveKebabName_aLeadingDigitIsLeftToTheCheck() {
        String name = WorkflowActionPanel.deriveKebabName("2fa thing");
        assertEquals("2fa-thing", name);
        assertNull(com.johnnyblabs.openspec.util.ChangeNames.problem(name, "1.7.0"));
        assertEquals("Change name must start with a letter", com.johnnyblabs.openspec.util.ChangeNames.problem(name, "1.6.0"));
    }

    /** Lowercasing doesn't follow the default locale: in Turkish, "I" would become a dotless "ı" the CLI refuses. */
    @Test
    void deriveKebabName_ignoresTheDefaultLocale() {
        Locale saved = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("fix-it", WorkflowActionPanel.deriveKebabName("FIX IT"));
        } finally {
            Locale.setDefault(saved);
        }
    }

    @Test
    void deriveKebabName_extraWhitespace() {
        assertEquals("fix-the-bug", WorkflowActionPanel.deriveKebabName("  fix  the  bug  "));
    }
}
