package com.johnnyblabs.openspec.integration;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.ui.HyperlinkLabel;
import com.intellij.util.ui.UIUtil;
import com.johnnyblabs.openspec.actions.OpenSpecAskAgentAction;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.toolwindow.GettingStartedPanel;

import java.util.ArrayList;
import java.util.List;

/**
 * "Create your first change" links to Ask the Agent below Explore, on a CLI with the router (2.2.0+) or with no CLI
 * detected, and not on an older one; the link runs Ask the Agent.
 */
public class GettingStartedAskAgentLinkTest extends OpenSpecIntegrationTestBase {

    private static final String EXPLORE = "Explore an idea first";
    private static final String ASK = "Not sure what comes next? Ask the Agent";

    private String savedDelivery;
    private CliDetectionService cli;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        VirtualFile changes = myFixture.findFileInTempDir("openspec/changes");
        if (changes != null) WriteAction.runAndWait(() -> changes.delete(this));
        OpenSpecSettings settings = OpenSpecSettings.getInstance(getProject());
        savedDelivery = settings.getPreferredDeliveryMethod();
        settings.setPreferredDeliveryMethod("CLIPBOARD");
        cli = getProject().getService(CliDetectionService.class);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecAskAgentAction.setRequestForTest(null);
            CliDetectionTestSupport.fakeUnavailable(cli);
            OpenSpecSettings.getInstance(getProject()).setPreferredDeliveryMethod(savedDelivery);
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    private List<HyperlinkLabel> links(GettingStartedPanel panel) {
        assertEquals(GettingStartedPanel.State.NO_CHANGES, GettingStartedPanel.detectState(getProject()));
        return UIUtil.findComponentsOfType(panel, HyperlinkLabel.class);
    }

    private GettingStartedPanel panel() {
        GettingStartedPanel panel = new GettingStartedPanel(getProject());
        Disposer.register(getTestRootDisposable(), panel);
        return panel;
    }

    private static List<String> texts(List<HyperlinkLabel> links) {
        List<String> texts = new ArrayList<>();
        for (HyperlinkLabel link : links) texts.add(link.getText());
        return texts;
    }

    public void testTheLinkFollowsExploreOnACliWithTheRouter() {
        CliDetectionTestSupport.fakeAvailable(cli, "2.2.0");
        assertEquals(List.of(EXPLORE, ASK), texts(links(panel())));
    }

    public void testTheLinkIsShownWithNoCli() {
        CliDetectionTestSupport.fakeUnavailable(cli);
        assertEquals(List.of(EXPLORE, ASK), texts(links(panel())));
    }

    public void testNoLinkOnACliWithoutTheRouter() {
        CliDetectionTestSupport.fakeAvailable(cli, "2.1.1");
        assertEquals(List.of(EXPLORE), texts(links(panel())));
    }

    /** A detection that ends after the panel is drawn redraws the link: no CLI yet, then 2.1.1. */
    public void testALaterDetectionRedrawsTheLink() {
        CliDetectionTestSupport.fakeUnavailable(cli);
        GettingStartedPanel panel = panel();
        assertEquals(List.of(EXPLORE, ASK), texts(links(panel)));
        CliDetectionTestSupport.fakeAvailable(cli, "2.1.1");
        getProject().getMessageBus().syncPublisher(CliDetectionService.TOPIC).detectionCompleted(true, "2.1.1");
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        assertEquals(List.of(EXPLORE), texts(links(panel)));
    }

    public void testTheLinkRunsAskTheAgent() {
        CliDetectionTestSupport.fakeAvailable(cli, "2.4.1");
        List<String> asked = new ArrayList<>();
        OpenSpecAskAgentAction.setRequestForTest(project -> {
            asked.add("ask");
            return null;
        });
        HyperlinkLabel link = links(panel()).stream().filter(l -> ASK.equals(l.getText())).findFirst().orElseThrow();
        link.doClick();
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        assertEquals(List.of("ask"), asked);
    }
}
