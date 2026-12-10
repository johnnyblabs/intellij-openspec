package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.project.DumbAware;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.util.ArrayList;
import java.util.List;

/**
 * Explore is the step before Propose: it comes first in the OpenSpec menu and the tool window toolbar, has an icon,
 * and runs while the IDE indexes, so in-panel "Explore an idea first" links aren't skipped.
 */
public class ExploreEntryPointsTest extends BasePlatformTestCase {

    /** The registered ids of a group's children, in order. */
    private static List<String> childIds(String groupId) {
        AnAction group = ActionManager.getInstance().getAction(groupId);
        assertTrue(groupId + " is a DefaultActionGroup", group instanceof DefaultActionGroup);
        List<String> ids = new ArrayList<>();
        for (AnAction child : ((DefaultActionGroup) group).getChildActionsOrStubs()) {
            String id = ActionManager.getInstance().getId(child);
            if (id != null) ids.add(id);
        }
        return ids;
    }

    public void testExploreComesBeforeProposeNewChangeAndFastForwardInTheMenu() {
        List<String> menu = childIds("OpenSpec.MainMenu");
        int explore = menu.indexOf("OpenSpec.Explore");
        int propose = menu.indexOf("OpenSpec.Propose");
        int newChange = menu.indexOf("OpenSpec.New");
        int ff = menu.indexOf("OpenSpec.Ff");
        int cont = menu.indexOf("OpenSpec.Continue");

        assertTrue(menu.toString(), explore >= 0 && propose >= 0 && newChange >= 0 && ff >= 0 && cont >= 0);
        assertTrue("Explore, Propose, New Change, Fast-Forward, Continue: " + menu,
                explore < propose && propose < newChange && newChange < ff && ff < cont);
    }

    public void testNewChangeIsNotInTheToolbar() {
        assertFalse(childIds("OpenSpec.ToolWindowToolbar").contains("OpenSpec.New"));
    }

    public void testTheToolbarShowsExploreImmediatelyBeforePropose() {
        List<String> toolbar = childIds("OpenSpec.ToolWindowToolbar");
        int propose = toolbar.indexOf("OpenSpec.Propose");

        assertTrue(toolbar.toString(), propose > 0);
        assertEquals(toolbar.toString(), "OpenSpec.Explore", toolbar.get(propose - 1));
    }

    /** Ask the Agent sits right after Explore in the menu, and in the toolbar after Fast-Forward, with an icon. */
    public void testAskTheAgentIsOfferedBesideExplore() {
        List<String> menu = childIds("OpenSpec.MainMenu");
        assertEquals("OpenSpec.AskAgent", menu.get(menu.indexOf("OpenSpec.Explore") + 1));
        List<String> toolbar = childIds("OpenSpec.ToolWindowToolbar");
        assertEquals("OpenSpec.AskAgent", toolbar.get(toolbar.indexOf("OpenSpec.Ff") + 1));
        AnAction ask = ActionManager.getInstance().getAction("OpenSpec.AskAgent");
        assertNotNull(ask.getTemplatePresentation().getIcon());
        assertTrue("it reads no index", ask instanceof com.intellij.openapi.project.DumbAware);
    }

    /** The explore workflow writes change artifacts when the user asks or agrees, on every release, so neither says otherwise. */
    public void testExploreHasAnIconAndSaysWhatItWrites() {
        AnAction explore = ActionManager.getInstance().getAction("OpenSpec.Explore");
        AnAction exploreChange = ActionManager.getInstance().getAction("OpenSpec.ExploreChange");

        assertNotNull("a toolbar button needs an icon", explore.getTemplatePresentation().getIcon());
        assertEquals("Think through an idea before proposing; writes no code, and creates or updates change artifacts "
                + "only if you ask or agree", explore.getTemplatePresentation().getDescription());
        assertEquals("Think through this change before going further; writes no code, and updates its artifacts only "
                + "if you ask or agree", exploreChange.getTemplatePresentation().getDescription());
        for (AnAction a : List.of(explore, exploreChange)) {
            assertFalse(a.getTemplatePresentation().getDescription().contains("nothing is created"));
        }
    }

    public void testExploreRunsWhileIndexingLikePropose() {
        assertTrue(ActionManager.getInstance().getAction("OpenSpec.Explore") instanceof DumbAware);
        assertTrue(ActionManager.getInstance().getAction("OpenSpec.Propose") instanceof DumbAware);
    }
}
