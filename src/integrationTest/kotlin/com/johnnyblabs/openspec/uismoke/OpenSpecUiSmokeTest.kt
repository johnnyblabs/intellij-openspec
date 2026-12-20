package com.johnnyblabs.openspec.uismoke

import com.intellij.driver.client.Driver
import com.intellij.driver.client.Remote
import com.intellij.driver.model.OnDispatcher
import com.intellij.driver.sdk.Project
import com.intellij.driver.sdk.getToolWindow
import com.intellij.driver.sdk.isCodeAnalysisRunning
import com.intellij.driver.sdk.openFile
import com.intellij.driver.sdk.invokeAction
import com.intellij.driver.sdk.singleProject
import com.intellij.driver.sdk.ui.components.ideFrame
import com.intellij.driver.sdk.ui.components.searchEverywherePopup
import com.intellij.driver.sdk.ui.components.tree
import com.intellij.driver.sdk.ui.ui
import com.intellij.driver.sdk.waitForIndicators
import com.intellij.ide.starter.driver.engine.runIdeWithDriver
import com.intellij.ide.starter.driver.execute
import com.intellij.tools.ide.performanceTesting.commands.CommandChain
import com.intellij.tools.ide.performanceTesting.commands.takeScreenshot
import com.intellij.ide.starter.ide.IdeProductProvider
import com.intellij.ide.starter.junit5.hyphenateWithClass
import com.intellij.ide.starter.models.TestCase
import com.intellij.ide.starter.plugins.PluginConfigurator
import com.intellij.ide.starter.project.LocalProjectInfo
import com.intellij.ide.starter.runner.CurrentTestMethod
import com.intellij.ide.starter.runner.Starter
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * UI smoke journeys (spec: ui-smoke-journeys): a real sandbox IDE booted by the Starter
 * framework with the locally built plugin installed, driven via the Driver SDK (242 line,
 * matching the 2024.2 target). Journeys assert PRESENCE AND WIRING of rendered surfaces —
 * never textual prose or pixels — and are policy-bound to manual dispatch / release
 * gating, never a per-PR blocker.
 *
 * The demo project fixture is the captured output of scripts/seed-lifecycle-demo.sh (the
 * single seeding source shared with the manual lifecycle-testdrive skill). Each journey
 * copies it to a fresh temp dir: per-project IDE state (e.g. the cleanup-dismissal
 * memory) is keyed to the project path, and journeys must not share state.
 *
 * Failure artifacts (IDE logs, screenshots) are collected by Starter under out/perf-startup/.
 */

/** The update preview's title, as `UpdatePreviewDialog.TITLE`. */
private const val UPDATE_PREVIEW_TITLE = "OpenSpec Update Preview"

class OpenSpecUiSmokeTest {

    /** JMX stub for the platform's notification center (no SDK helper on the 242 line). */
    @Remote("com.intellij.notification.ActionCenter")
    interface ActionCenterRef {
        fun getNotifications(project: Project?): List<NotificationRef>
    }

    /** JMX stub to flip the register-store UI-smoke seam properties between journey stops. */
    @Remote("java.lang.System")
    interface SystemRef {
        fun setProperty(key: String, value: String): String?
        fun clearProperty(key: String): String?
    }

    // Programmatic tool-window content selection: robot clicks on ContentTabLabel are
    // unreliable in the Starter run (SmoothRobot "click unsuccessful"), so the store-health
    // journey selects the Coordination tab through the platform API instead. The SDK's own
    // ToolWindow ref exposes only show/hide — these richer stubs follow its getInstance pattern.
    @Remote("com.intellij.openapi.wm.ToolWindowManager")
    interface ToolWindowManagerRef {
        fun getInstance(project: Project): ToolWindowManagerRef
        fun getToolWindow(id: String): RichToolWindowRef?
    }

    @Remote("com.intellij.openapi.wm.ToolWindow")
    interface RichToolWindowRef {
        fun getContentManager(): ContentManagerRef
    }

    @Remote("com.intellij.ui.content.ContentManager")
    interface ContentManagerRef {
        fun findContent(displayName: String): ContentRef?
        fun setSelectedContent(content: ContentRef)
    }

    @Remote("com.intellij.ui.content.Content")
    interface ContentRef

    @Remote("com.intellij.openapi.vfs.LocalFileSystem")
    interface LocalFileSystemRef {
        fun getInstance(): LocalFileSystemRef
        fun refreshAndFindFileByPath(path: String): VirtualFileRef?
    }

    @Remote("com.intellij.openapi.vfs.VirtualFile")
    interface VirtualFileRef {
        fun getName(): String
    }

    @Remote("com.intellij.openapi.fileEditor.FileEditorManager")
    interface FileEditorManagerRef {
        fun getInstance(project: Project): FileEditorManagerRef
        fun openFile(file: VirtualFileRef, focusEditor: Boolean): Array<FileEditorRef>
        fun closeFile(file: VirtualFileRef)
        fun getSelectedFiles(): Array<VirtualFileRef>
    }

    @Remote("com.intellij.openapi.fileEditor.FileEditor")
    interface FileEditorRef

    /**
     * What the IDE does when the user switches back to it: apply the outside changes the file watcher flagged.
     * The Starter IDE's window is never activated, so a journey calls it where a user would return to the IDE.
     */
    @Remote("com.intellij.ide.SaveAndSyncHandler")
    interface SaveAndSyncHandlerRef {
        fun getInstance(): SaveAndSyncHandlerRef
        fun scheduleRefresh()
    }

    /** Programmatic action fire — physical robot clicks don't land in this environment. */
    @Remote("com.intellij.openapi.actionSystem.impl.ActionButton")
    interface ActionButtonRef {
        fun click()
    }

    /** Programmatic modal-dialog dismissal (ends the dialog's modality). */
    @Remote("java.awt.Window")
    interface WindowRef {
        fun dispose()
    }

    @Remote("com.intellij.notification.Notification")
    interface NotificationRef {
        fun getContent(): String
        fun getTitle(): String
    }

    private fun freshDemoProject(): Path {
        val fixture = Path.of(System.getProperty("demo.project.path"))
        check(Files.isDirectory(fixture)) {
            "demo fixture missing at $fixture — regenerate with scripts/seed-lifecycle-demo.sh"
        }
        val target = Files.createTempDirectory("openspec-ui-smoke-")
        Files.walk(fixture).use { paths ->
            paths.forEach { source ->
                val dest = target.resolve(fixture.relativize(source).toString())
                if (Files.isDirectory(source)) Files.createDirectories(dest)
                else Files.copy(source, dest, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        return target
    }

    private fun newContext(projectPath: Path) = Starter.newContext(
        CurrentTestMethod.hyphenateWithClass(),
        TestCase(IdeProductProvider.IC, LocalProjectInfo(projectPath)).withVersion("2024.2")
    ).apply {
        PluginConfigurator(this)
            .installPluginFromPath(Path.of(System.getProperty("path.to.build.plugin")))
    }

    /** Poll a presence predicate with a deadline — the smoke tests' one wait primitive. */
    private fun waitUntil(what: String, timeout: Duration = 90.seconds, probe: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeout.inWholeMilliseconds
        while (System.currentTimeMillis() < deadline) {
            runCatching { if (probe()) return }
            Thread.sleep(2_000)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    /** Journey 1 — open & render: tool window opens and shows the seeded tree. */
    @Test
    fun toolWindowRendersSeededProject() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            // ToolWindow.show() asserts EDT — route the JMX call through the dispatcher.
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }

            ideFrame {
                // Presence-level assertions via RENDERED TEXT (hasText), not component
                // queries — tree rows are cell-renderer paint, not Swing components, so
                // byVisibleText can't see them.
                waitUntil("Browse tree renders its Changes group") { hasText("Changes") }
                waitUntil("workflow panel shows the seeded change 'demo-add-farewell'") {
                    hasText("demo-add-farewell")
                }
                // The workflow label already shows the change name, so read the tree's rows: the change's
                // row is visible only if the first load expanded Changes without anyone clicking.
                val browseTree = tree("//div[@class='Tree']")
                waitUntil("the first load expands Changes, showing the change's row") {
                    browseTree.collectExpandedPaths().any { row ->
                        row.path.size == 3 && row.path[1] == "Changes" && row.path[2].contains("demo-add-farewell")
                    }
                }
            }
        }
    }

    /**
     * Lifecycle actions (CLI 2.3): on the target CLI from the capture cache, a project whose config attaches actions to
     * hooks shows a collapsed `Lifecycle actions` node; selecting an action renders its preview; a refused block (the
     * captured `bad-mode` config) opens the node on load, and double-clicking its row opens `config.yaml`; removing the
     * block removes the node (a positive transition, not a timed absence). Its own projects, so the shared demo isn't
     * touched. Tree rows are driven with the driver's path clicks, as the other tree journeys are.
     */
    @Test
    fun lifecycleActionsShowReadOnlyInTheTree() {
        val cli = cachedCli(targetCliVersion())
        val captures = Path.of("src/test/resources/fixtures/cli/2.3.0/lifecycle")
        fun projectWith(config: String?): Path {
            val project = projectUsing(cli, "openspec-ui-smoke-lifecycle-")
            Files.createDirectories(project.resolve("openspec/specs/cap-a"))
            Files.writeString(project.resolve("openspec/specs/cap-a/spec.md"),
                "# cap-a Specification\n\n## Purpose\nDemo.\n\n## Requirements\n### Requirement: Demo\n" +
                    "The system SHALL demo.\n\n#### Scenario: Demo\n- **WHEN** it runs\n- **THEN** it works\n")
            Files.writeString(project.resolve("openspec/config.yaml"),
                config?.let { Files.readString(captures.resolve("$it/config.yaml")) } ?: "schema: spec-driven\n")
            return project
        }

        val projectPath = projectWith("ok")
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame {
                waitUntil("the tree shows the lifecycle actions node", timeout = 2.minutes) { hasSubtext("Lifecycle actions \u00b7 ") } // hasText matches a whole fragment
                val browseTree = tree("//div[@class='Tree']")
                // collectExpandedPaths lists every visible row: collapsed means no row shows under the node.
                check(browseTree.collectExpandedPaths().none { it.path.size >= 3 && it.path[1].startsWith("Lifecycle actions") }) {
                    "the node starts collapsed"
                }
                browseTree.expandPath("OpenSpec", "Lifecycle actions", "change.apply.before", fullMatch = false)
                browseTree.clickPath("OpenSpec", "Lifecycle actions", "change.apply.before", "start-issue (auto)", fullMatch = false)
                waitUntil("selecting an action renders its preview") {
                    x { byAccessibleName("OpenSpec preview lifecycle action") }.present()
                }
            }
            // The block removed (and saved, as an outside write the IDE syncs on return): the node goes.
            Files.writeString(projectPath.resolve("openspec/config.yaml"), "schema: spec-driven\n")
            ideFrame {
                waitUntil("with no block left the node disappears", timeout = 2.minutes) {
                    utility(SaveAndSyncHandlerRef::class).getInstance().scheduleRefresh()
                    !hasSubtext("Lifecycle actions")
                }
            }
        }

        newContext(projectWith("bad-mode")).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame {
                waitUntil("the invalid row shows, the node opened on load", timeout = 2.minutes) {
                    hasSubtext("Lifecycle configuration is invalid. Double-click to open config.yaml")
                }
                tree("//div[@class='Tree']").doubleClickPath("OpenSpec", "Lifecycle actions", "Lifecycle configuration is invalid",
                    fullMatch = false)
            }
            waitUntil("double-click opens config.yaml") {
                withContext(OnDispatcher.EDT) {
                    utility(FileEditorManagerRef::class).getInstance(singleProject()).getSelectedFiles().any { it.getName() == "config.yaml" }
                }
            }
        }

    }

    /** Journey 2 — Update cleanup: the legacy-seeded project raises the review notice. */
    @Test
    fun updateActionRaisesCleanupNotice() {
        // The plugin's legacy-file cleanup notice mirrors `openspec update`'s "Files to remove" block. The
        // seeded demo carries legacy `.cursor/commands/openspec-*.md` files, which current CLIs (verified on
        // 1.13.2 and 1.14.3) still list there; the demo's Junie command files are regenerated in place instead,
        // which is why an earlier version of this journey wrongly concluded the block was gone from 1.8 on.
        // CLI 1.14.0 reworded the block's guidance line; the plugin recognizes both wordings.
        // From CLI 1.15 the action first shows the update preview: Cancel must leave the legacy files alone, Apply
        // runs the update, and the cleanup list then comes from the CLI's own forced dry-run plan.
        val previews = cliAtLeast(hostCliVersion(), 1, 15)
        val projectPath = freshDemoProject()
        val legacyFile = projectPath.resolve(".cursor/commands/openspec-apply.md")
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            invokeAction("OpenSpec.Update", now = false)
            if (previews) {
                waitUntil("update preview shown", timeout = 3.minutes) {
                    ui.x { byTitle(UPDATE_PREVIEW_TITLE) }.present()
                }
                ui.x { byTitle(UPDATE_PREVIEW_TITLE) }.x { byAccessibleName("Cancel") }.click(null)
                waitUntil("update preview closed on cancel") { ui.x { byTitle(UPDATE_PREVIEW_TITLE) }.notPresent() }
                check(Files.exists(legacyFile)) { "cancelling the preview changed the project" }

                invokeAction("OpenSpec.Update", now = false)
                waitUntil("update preview shown again", timeout = 3.minutes) {
                    ui.x { byTitle(UPDATE_PREVIEW_TITLE) }.present()
                }
                ui.x { byTitle(UPDATE_PREVIEW_TITLE) }.x { byAccessibleName("Apply") }.click(null)
            }

            // The review notice arrives after the background `openspec update` finishes.
            waitUntil("cleanup review notice raised", timeout = 3.minutes) {
                notificationContents(this).any { it.contains("legacy file(s)") }
            }
        }
    }

    /** Journey 3 — Settings: the plugin's Schemas section renders. */
    @Test
    fun settingsSchemasSectionRenders() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            invokeAction("ShowSettings", now = false)

            ideFrame {
                // The Settings dialog focuses its search field on open; typing filters
                // the tree and Enter opens the best match — the plugin's page.
                waitUntil("settings dialog open") {
                    x { byType("com.intellij.openapi.ui.impl.DialogPanelWrapper") }.present() ||
                            x { byAccessibleName("Settings") }.present()
                }
                keyboard {
                    enterText("OpenSpec", 50)
                    enter()
                }
                waitUntil("Schemas section renders (Open Templates action present)") {
                    x { byAccessibleName("Open Templates") }.present()
                }
            }
        }
    }

    @Remote("com.intellij.ui.HyperlinkLabel")
    interface HyperlinkLabelRef {
        fun doClick()
    }

    @Remote("javax.swing.AbstractButton")
    interface AbstractButtonRef {
        fun isSelected(): Boolean
        fun setSelected(selected: Boolean)
        fun isEnabled(): Boolean
    }

    /** CLI 2.1.1 from the cliMatrix cache (scripts/install-cli-matrix.py): a 2.1+ release with machine-scoped installs, pinned so the journey doesn't move with the host CLI. */
    private fun cli211(): Path {
        val cache = System.getenv("OSP_CAPTURE_CACHE")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
            ?: Path.of(System.getProperty("java.io.tmpdir"), "osp-capture-pkgs")
        val bin = cache.resolve("2.1.1/node_modules/.bin/openspec")
        check(Files.isExecutable(bin)) {
            "the install-list journey needs CLI 2.1.1 at $bin: run scripts/install-cli-matrix.py (OSP_CAPTURE_CACHE=$cache)"
        }
        return bin
    }

    /** Every file under [root] (links not followed) with its bytes, to compare before and after. */
    private fun tree(root: Path): Map<String, List<Byte>> =
        if (!Files.exists(root)) emptyMap()
        else Files.walk(root).use { s ->
            s.filter { Files.isRegularFile(it, java.nio.file.LinkOption.NOFOLLOW_LINKS) }
                .toList().associate { root.relativize(it).toString() to Files.readAllBytes(it).toList() }
        }

    /**
     * Journey: a project whose skills are only on the machine shows that in Manage AI Tools and offers "Install into
     * this project" on CLI 2.1. The link opens the tool list over the dialog. As in init's picker, the project has an
     * openspec/ folder and no tool set up, so nothing is ticked: Claude is listed "(detected)" from the machine's
     * ~/.claude. Install is disabled until a tool is ticked; Cancel changes nothing in the project or the home folder.
     * The home folder is a throwaway one (HOME and XDG), so the run never touches the real one.
     */
    @Test
    fun installToolListOpensFromAMachineScopedProject() {
        val cli = cli211()
        val project = Files.createTempDirectory("openspec-ui-smoke-machine-")
        Files.createDirectories(project.resolve("openspec/specs"))
        Files.writeString(project.resolve("openspec/config.yaml"), "schema: spec-driven\n")
        Files.createDirectories(project.resolve(".idea"))
        Files.writeString(project.resolve(".idea/openspec.xml"), """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="OpenSpecSettings">
                <option name="cliPath" value="$cli" />
              </component>
            </project>
        """.trimIndent() + "\n")
        val home = Files.createTempDirectory("openspec-ui-smoke-home-")
        Files.createDirectories(home.resolve(".agents/skills/openspec-explore"))
        Files.writeString(home.resolve(".agents/skills/openspec-explore/SKILL.md"), "---\nname: openspec-explore\n---\n")
        Files.createDirectories(home.resolve(".claude"))
        val projectBefore = tree(project.resolve("openspec"))
        val homeBefore = tree(home.resolve(".agents")) + tree(home.resolve(".claude"))

        val context = newContext(project).apply {
            applyVMOptionsPatch {
                withEnv("HOME", home.toString())
                withEnv("XDG_CONFIG_HOME", home.resolve(".config").toString())
                withEnv("XDG_DATA_HOME", home.resolve(".local/share").toString())
                withEnv("XDG_STATE_HOME", home.resolve(".local/state").toString())
                withEnv("OPENSPEC_TELEMETRY", "0")
            }
        }
        context.runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.ManageTools", now = false)
            val dialog = ui.x { byTitle("Manage AI Tools") }
            waitUntil("Manage AI Tools open", timeout = 2.minutes) { dialog.present() }
            waitUntil("scope line filled", timeout = 2.minutes) {
                dialog.hasSubtext("Skills: on this machine")
            }
            val link = dialog.x { byAccessibleName("Install into this project") }
            waitUntil("install link shown on CLI 2.1") { link.present() }
            withContext(OnDispatcher.EDT) { cast(link.component, HyperlinkLabelRef::class).doClick() }

            val list = ui.x { byTitle("Install Skills into This Project") }
            waitUntil("install list open over the dialog", timeout = 2.minutes) { list.present() }
            check(list.x { byAccessibleName("Saves skillsScope: project") }.notPresent()) {
                "CLI 2.1.1's init records no skillsScope, yet the list says it will"
            }
            val claude = cast(list.x { byAccessibleName("Claude Code (detected)") }.component, AbstractButtonRef::class)
            val install = cast(list.x { byAccessibleName("Install") }.component, AbstractButtonRef::class)
            withContext(OnDispatcher.EDT) {
                check(!claude.isSelected()) { "Claude Code ticked in a project that has openspec/ and no tool set up" }
                check(!install.isEnabled()) { "Install enabled with nothing ticked" }
                claude.setSelected(true)
            }
            waitUntil("Install enabled once a tool is ticked") {
                withContext(OnDispatcher.EDT) { install.isEnabled() }
            }
            withContext(OnDispatcher.EDT) { claude.setSelected(false) }
            waitUntil("Install disabled with nothing ticked") {
                withContext(OnDispatcher.EDT) { !install.isEnabled() }
            }
            list.x { byAccessibleName("Cancel") }.click(null)
            waitUntil("install list closed on cancel") { list.notPresent() }
            withContext(OnDispatcher.EDT) { cast(dialog.component, WindowRef::class).dispose() }
        }
        check(tree(project.resolve("openspec")) == projectBefore) { "cancelling changed the project's openspec/" }
        check(!Files.exists(project.resolve(".agents")) && !Files.exists(project.resolve(".claude"))) {
            "cancelling installed skills into the project"
        }
        check(tree(home.resolve(".agents")) + tree(home.resolve(".claude")) == homeBefore) {
            "cancelling changed the machine's skills"
        }
    }

    /**
     * Journey: on CLI 2.4.1, whose `init --scope project` records `skillsScope: project` in the project's config, the
     * Install list says so and names the file before anything runs. Cancelling leaves the config as it was. The home
     * folder is a throwaway one (HOME and XDG).
     */
    @Test
    fun installToolListSaysItRecordsTheChoiceOn241() {
        val cli = cachedCli("2.4.1")
        val project = Files.createTempDirectory("openspec-ui-smoke-records-")
        Files.createDirectories(project.resolve("openspec/specs"))
        val config = project.resolve("openspec/config.yaml")
        Files.writeString(config, "schema: spec-driven  # team\n")
        Files.createDirectories(project.resolve(".idea"))
        Files.writeString(project.resolve(".idea/openspec.xml"), """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="OpenSpecSettings">
                <option name="cliPath" value="$cli" />
              </component>
            </project>
        """.trimIndent() + "\n")
        val home = Files.createTempDirectory("openspec-ui-smoke-home-")
        Files.createDirectories(home.resolve(".agents/skills/openspec-explore"))
        Files.writeString(home.resolve(".agents/skills/openspec-explore/SKILL.md"), "---\nname: openspec-explore\n---\n")
        Files.createDirectories(home.resolve(".claude"))
        val configBefore = Files.readAllBytes(config).toList()

        val context = newContext(project).apply {
            applyVMOptionsPatch {
                withEnv("HOME", home.toString())
                withEnv("XDG_CONFIG_HOME", home.resolve(".config").toString())
                withEnv("XDG_DATA_HOME", home.resolve(".local/share").toString())
                withEnv("XDG_STATE_HOME", home.resolve(".local/state").toString())
                withEnv("OPENSPEC_TELEMETRY", "0")
            }
        }
        context.runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.ManageTools", now = false)
            val dialog = ui.x { byTitle("Manage AI Tools") }
            waitUntil("Manage AI Tools open", timeout = 2.minutes) { dialog.present() }
            val link = dialog.x { byAccessibleName("Install into this project") }
            waitUntil("install link shown", timeout = 2.minutes) { link.present() }
            withContext(OnDispatcher.EDT) { cast(link.component, HyperlinkLabelRef::class).doClick() }

            val list = ui.x { byTitle("Install Skills into This Project") }
            waitUntil("install list open over the dialog", timeout = 2.minutes) { list.present() }
            val notice = list.x { byAccessibleName("Saves skillsScope: project") }
            waitUntil("the list says the install records the choice") { notice.present() }
            check(notice.hasSubtext("openspec/config.yaml")) { "the notice doesn't name the config it edits" }
            list.x { byAccessibleName("Cancel") }.click(null)
            waitUntil("install list closed on cancel") { list.notPresent() }
            withContext(OnDispatcher.EDT) { cast(dialog.component, WindowRef::class).dispose() }
        }
        check(Files.readAllBytes(config).toList() == configBefore) { "cancelling changed openspec/config.yaml" }
    }

    /** A CLI release from the capture cache (scripts/install-cli-matrix.py), or a failure saying how to get it. */
    private fun cachedCli(version: String): Path {
        val cache = System.getenv("OSP_CAPTURE_CACHE")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
            ?: Path.of(System.getProperty("java.io.tmpdir"), "osp-capture-pkgs")
        val bin = cache.resolve("$version/node_modules/.bin/openspec")
        check(Files.isExecutable(bin)) { "this journey needs CLI $version at $bin: run scripts/install-cli-matrix.py" }
        return bin
    }

    /** The plugin's target CLI release, `openspecTargetVersion` in gradle.properties, so the journey follows each bump. */
    private fun targetCliVersion(): String {
        val props = Files.readString(Path.of("gradle.properties"))
        return Regex("(?m)^openspecTargetVersion=(\\S+)$").find(props)?.groupValues?.get(1)
            ?: error("gradle.properties has no openspecTargetVersion")
    }

    /** Runs {@code cli} in {@code dir} with the throwaway {@code home}; fails with its output on a non-zero exit. */
    private fun runCli(cli: Path, dir: Path, home: Path, vararg args: String) {
        val p = ProcessBuilder(listOf(cli.toString()) + args).directory(dir.toFile()).redirectErrorStream(true)
            .apply {
                environment()["HOME"] = home.toString()
                environment()["XDG_CONFIG_HOME"] = home.resolve(".config").toString()
                environment()["XDG_DATA_HOME"] = home.resolve(".local/share").toString()
                environment()["OPENSPEC_TELEMETRY"] = "0"
            }.start()
        p.outputStream.close()
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "openspec ${args.joinToString(" ")} failed: $out" }
    }

    /** A project whose plugin settings point at {@code cli}. */
    private fun projectUsing(cli: Path, prefix: String): Path {
        val project = Files.createTempDirectory(prefix)
        Files.createDirectories(project.resolve(".idea"))
        Files.writeString(project.resolve(".idea/openspec.xml"), """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="OpenSpecSettings">
                <option name="cliPath" value="$cli" />
              </component>
            </project>
        """.trimIndent() + "\n")
        return project
    }

    private fun isolatedHome(context: com.intellij.ide.starter.ide.IDETestContext, home: Path) = context.apply {
        applyVMOptionsPatch {
            withEnv("HOME", home.toString())
            withEnv("XDG_CONFIG_HOME", home.resolve(".config").toString())
            withEnv("XDG_DATA_HOME", home.resolve(".local/share").toString())
            withEnv("XDG_STATE_HOME", home.resolve(".local/state").toString())
            withEnv("OPENSPEC_TELEMETRY", "0")
        }
    }

    /**
     * The CLI 2.x layout, on the target CLI release from the capture cache: a project set up with project-scoped skills shows them
     * in the project, and GitHub Copilot (which has no folder of its own) as set up through the shared `.agents`
     * skills; a project set up by CLI 1.17.0 gets the OpenSpec 2 migration banner in the update preview, which is
     * cancelled. Throwaway home and XDG folders, so the machine's own skills are never touched.
     */
    @Test
    fun cli2xLayoutShowsSharedSkillsAndTheMigration() {
        val cli = cachedCli(targetCliVersion())
        val home = Files.createTempDirectory("openspec-ui-smoke-2x-home-")

        val shared = projectUsing(cli, "openspec-ui-smoke-2x-")
        runCli(cli, shared, home, "init", "--tools", "claude,github-copilot", "--scope", "project")
        isolatedHome(newContext(shared), home).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.ManageTools", now = false)
            val dialog = ui.x { byTitle("Manage AI Tools") }
            waitUntil("Manage AI Tools open", timeout = 2.minutes) { dialog.present() }
            waitUntil("the skills are in the project", timeout = 2.minutes) {
                dialog.hasSubtext("Skills: in this project")
            }
            waitUntil("Copilot is set up through the shared skills", timeout = 2.minutes) {
                dialog.hasSubtext("via shared .agents skills")
            }
            withContext(OnDispatcher.EDT) { cast(dialog.component, WindowRef::class).dispose() }
        }

        val legacy = projectUsing(cli, "openspec-ui-smoke-1x-")
        runCli(cachedCli("1.17.0"), legacy, home, "init", "--tools", "claude")
        val before = tree(legacy.resolve(".claude"))
        isolatedHome(newContext(legacy), home).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.Update", now = false)
            val preview = ui.x { byTitle(UPDATE_PREVIEW_TITLE) }
            waitUntil("the update preview opens", timeout = 3.minutes) { preview.present() }
            waitUntil("the OpenSpec 2 migration banner shows", timeout = 1.minutes) {
                preview.x { byAccessibleName("OpenSpec 2 migration") }.present()
            }
            withContext(OnDispatcher.EDT) { cast(preview.component, WindowRef::class).dispose() }
        }
        check(tree(legacy.resolve(".claude")) == before) { "cancelling the preview changed the 1.x project" }
    }

    private fun notificationContents(driver: Driver): List<String> {
        val project = driver.singleProject()
        return driver.utility(ActionCenterRef::class)
            .getNotifications(project)
            .map { it.getContent() }
    }

    private fun notificationTitles(driver: Driver): List<String> {
        val project = driver.singleProject()
        return driver.utility(ActionCenterRef::class)
            .getNotifications(project)
            .map { it.getTitle() }
    }

    /**
     * Journey 4 — editor validator parity: the lowercase-header spec draws no
     * requirement-recognition complaint; the keyword-in-header spec draws the
     * targeted diagnostic; a keyword hidden inside a fenced code block draws the
     * missing-keyword diagnostic (CLI 1.6 fence masking). Asserted through the
     * Problems view's rendered text.
     */
    @Test
    fun editorShowsValidatorParityDiagnostics() {
        val projectPath = freshDemoProject()
        // 1.6 fence-masking seed: the only SHALL sits inside a fence, so the
        // inspection must flag the requirement as missing its keyword.
        Files.createDirectories(projectPath.resolve("openspec/specs/fenced-keyword"))
        Files.writeString(
            projectPath.resolve("openspec/specs/fenced-keyword/spec.md"),
            "# Fenced Keyword\n\n## Purpose\nShows that fenced code cannot satisfy the keyword rule.\n\n" +
                "## Requirements\n\n### Requirement: Fenced\nBody without the word.\n\n" +
                "```\nThe system SHALL work.\n```\n\n#### Scenario: T\n- **WHEN** x\n- **THEN** y\n",
        )
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val project = singleProject()

            openFile("openspec/specs/fenced-keyword/spec.md", project)
            withContext(OnDispatcher.EDT) { getToolWindow("Problems View").show() }
            ideFrame {
                waitUntil("fence-masked missing-keyword diagnostic in Problems view", timeout = 2.minutes) {
                    hasText("Requirement must contain SHALL or MUST")
                }
            }

            openFile("openspec/specs/keyword-in-header/spec.md", project)
            withContext(OnDispatcher.EDT) { getToolWindow("Problems View").show() }
            ideFrame {
                waitUntil("targeted keyword-placement diagnostic in Problems view", timeout = 2.minutes) {
                    hasText("Requirement 'The system SHALL demonstrate the header hint' has its RFC 2119 keyword only in the header — move the keyword onto the requirement body line")
                }
            }

            openFile("openspec/specs/greeting/spec.md", project)
            waitUntil("code analysis settles on the greeting spec", timeout = 2.minutes) {
                !isCodeAnalysisRunning(project)
            }
            ideFrame {
                // Parity: the lowercase '### requirement:' header counts as a requirement
                // heading, so the missing-requirement inspection must NOT fire.
                check(!hasText("Spec file should contain at least one '### Requirement:' heading")) {
                    "lowercase header was flagged — CLI 1.4 parity regression"
                }
            }
        }
    }

    /**
     * Journey 5 — archive guard: Archive on the incomplete change surfaces the Verify pre-flight
     * (upstream's word — the plugin no longer says "Compliance"), cancel leaves the change directory
     * unmoved. The seeded demo is proposal-only (no deltas) so it renders the hard BLOCKED tier; the
     * neutral IN_PROGRESS-tier logic is proven by the pure ArchiveReadinessResultTest/VerifyDialogTest.
     */
    @Test
    fun archiveGuardsIncompleteChange() {
        val projectPath = freshDemoProject()
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            invokeAction("OpenSpec.Archive", now = false)

            // Dialogs are separate windows, NOT descendants of the IDE frame — search
            // from the driver-level UI root (learned from the hierarchy dump).
            waitUntil("verify pre-flight dialog for the incomplete change", timeout = 3.minutes) {
                ui.x { byTitle("Verify — demo-add-farewell") }.present()
            }
            // Robot Escape depends on focus — click the dialog's Cancel button instead.
            ui.x { byTitle("Verify — demo-add-farewell") }
                .x { byAccessibleName("Cancel") }
                .click(null)
            waitUntil("pre-flight dialog closed on cancel") {
                ui.x { byTitle("Verify — demo-add-farewell") }.notPresent()
            }
        }
        check(Files.isDirectory(projectPath.resolve("openspec/changes/demo-add-farewell"))) {
            "change directory was moved despite cancelling the archive"
        }
    }

    // ---- Journey — a project whose specs live in a store ------------------------------

    /**
     * A project whose `openspec/config.yaml` holds only `store: demo` shows the store's changes, picks up a change
     * made in the store outside the IDE (the store's tree is watched though it lies outside the project), explains
     * a pointer to a store that isn't registered instead of offering init, and returns to the store when the
     * pointer is fixed. The IDE and every CLI it runs use ISOLATED OpenSpec machine folders (XDG data and config),
     * so the user's real store registry and default store are never touched. Needs a host CLI with stores (1.5+).
     */
    @Test
    fun aProjectPointingAtAStoreShowsTheStore() {
        val cliVersion = hostCliVersion()
        org.junit.jupiter.api.Assumptions.assumeTrue(cliAtLeast(cliVersion, 1, 5)) {
            "the store-root journey needs OpenSpec CLI 1.5+ on the host (found: $cliVersion)"
        }
        val seeded = seedStoreProject()
        val store = seeded.store
        val xdgData = seeded.xdgData
        val xdgConfig = seeded.xdgConfig
        val app = seeded.app
        val pointer = app.resolve("openspec/config.yaml")
        val change = store.resolve("openspec/changes/store-add-farewell")
        Files.createDirectories(change.resolve("specs/greeting"))
        Files.writeString(change.resolve("proposal.md"), "## Why\n\nThe demo app never says goodbye.\n")
        Files.writeString(change.resolve("specs/greeting/spec.md"),
            "## ADDED Requirements\n\n### Requirement: Say goodbye\nThe app SHALL say goodbye.\n\n" +
                "#### Scenario: Farewell\n- **WHEN** the user leaves\n- **THEN** the app says goodbye\n")

        val context = newContext(app).apply {
            applyVMOptionsPatch {
                withEnv("XDG_DATA_HOME", xdgData.toString())
                withEnv("XDG_CONFIG_HOME", xdgConfig.toString())
            }
        }
        context.runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            val returnToIde = { utility(SaveAndSyncHandlerRef::class).getInstance().scheduleRefresh() }

            ideFrame {
                // Stop 1: the store's change, not Getting Started (the app has no specs or changes of its own).
                waitUntil("the Browse tree lists the store's change", timeout = 2.minutes) {
                    hasText("store-add-farewell")
                }
                // The tree's root says where the specs live.
                waitUntil("the tree's root names the declared store", timeout = 1.minutes) {
                    hasText("OpenSpec \u00b7 store demo (declared)")
                }
            }

            // A store file opens with a banner naming the store, in place of the not-in-project prompt.
            val storeFile = withContext(OnDispatcher.EDT) {
                utility(LocalFileSystemRef::class).getInstance()
                    .refreshAndFindFileByPath(change.resolve("proposal.md").toString())
                    ?: error("the store's proposal isn't visible to the IDE")
            }
            withContext(OnDispatcher.EDT) {
                utility(FileEditorManagerRef::class).getInstance(singleProject()).openFile(storeFile, true)
            }
            // The banner's label carries its full sentence as its accessible name (its painted text is cut to width).
            val banner = ui.x {
                byAccessibleName("This file is in OpenSpec store 'demo', outside this project. " +
                    "Commit changes from the store's own repository.")
            }
            waitUntil("the store banner shows on the store's file", timeout = 1.minutes) { banner.present() }
            // Closed again, so the editor's tab and breadcrumbs don't show the change's name to later checks.
            withContext(OnDispatcher.EDT) {
                utility(FileEditorManagerRef::class).getInstance(singleProject()).closeFile(storeFile)
            }
            ideFrame {

                // Stop 2: a change made in the store outside the IDE appears without a manual refresh.
                val outside = store.resolve("openspec/changes/store-made-outside")
                Files.createDirectories(outside)
                Files.writeString(outside.resolve("proposal.md"), "## Why\n\nMade outside the IDE.\n")
                // The store lies outside the project, so only the resolver's watch gets its change flagged for this sync.
                waitUntil("a change made in the store outside the IDE appears when the user returns", timeout = 2.minutes) {
                    returnToIde()
                    hasText("store-made-outside")
                }

                // Stop 3: a pointer to an unregistered store is explained, not offered init.
                Files.writeString(pointer, "store: ghost\n")
                waitUntil("the tree explains the unusable store", timeout = 2.minutes) {
                    returnToIde()
                    hasSubtext("store 'ghost' can't be used")
                }
                check(!hasText("store-add-farewell")) { "the store's change is still listed under a broken pointer" }

                // Stop 4: fixing the pointer brings the store back.
                Files.writeString(pointer, "store: demo\n")
                waitUntil("the store's changes return once the pointer is fixed", timeout = 2.minutes) {
                    returnToIde()
                    hasText("store-add-farewell")
                }
            }
        }
        // The user's real OpenSpec data stayed out of it: the store was registered only in the isolated registry.
        assertTrue(Files.readString(xdgData.resolve("openspec/stores/registry.yaml")).contains("demo"))
    }

    /** A store `demo` set up by the host CLI under isolated XDG folders, and a project that only points at it. */
    private class StoreProject(val base: Path, val app: Path, val store: Path, val xdgData: Path, val xdgConfig: Path)

    private fun seedStoreProject(): StoreProject {
        val base = Files.createTempDirectory("openspec-ui-smoke-store-root-").toRealPath()
        val xdgData = Files.createDirectories(base.resolve("machine/data"))
        val xdgConfig = Files.createDirectories(base.resolve("machine/config"))
        val store = base.resolve("stores/demo")
        val setup = ProcessBuilder("openspec", "store", "setup", "demo", "--path", store.toString(), "--no-init-git", "--json")
            .apply {
                environment()["XDG_DATA_HOME"] = xdgData.toString()
                environment()["XDG_CONFIG_HOME"] = xdgConfig.toString()
            }
            .redirectErrorStream(true).start()
        check(setup.waitFor() == 0) { "store setup failed: ${setup.inputStream.bufferedReader().readText()}" }
        val app = Files.createDirectories(base.resolve("app"))
        Files.writeString(Files.createDirectories(app.resolve("openspec")).resolve("config.yaml"), "store: demo\n")
        return StoreProject(base, app, store, xdgData, xdgConfig)
    }

    /**
     * The plugin's inspections run on a spec that lives in the store, outside the project (and so outside its
     * content roots). The IDE's highlighting rules skip library files, and a bundled highlighting filter could skip
     * non-project ones; this proves neither silences a store spec in IntelliJ IDEA.
     */
    @Test
    fun inspectionsRunOnAStoreSpec() {
        val cliVersion = hostCliVersion()
        org.junit.jupiter.api.Assumptions.assumeTrue(cliAtLeast(cliVersion, 1, 5)) {
            "the store-spec inspection journey needs OpenSpec CLI 1.5+ on the host (found: $cliVersion)"
        }
        val seeded = seedStoreProject()
        val spec = seeded.store.resolve("openspec/specs/keywordless/spec.md")
        Files.createDirectories(spec.parent)
        Files.writeString(spec,
            "# Keywordless\n\n## Purpose\nA store spec whose requirement has no RFC 2119 keyword.\n\n" +
                "## Requirements\n\n### Requirement: Keywordless\nThe body has no keyword.\n\n" +
                "#### Scenario: T\n- **WHEN** x\n- **THEN** y\n")

        val context = newContext(seeded.app).apply {
            applyVMOptionsPatch {
                withEnv("XDG_DATA_HOME", seeded.xdgData.toString())
                withEnv("XDG_CONFIG_HOME", seeded.xdgConfig.toString())
            }
        }
        context.runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val project = singleProject()
            withContext(OnDispatcher.EDT) {
                val file = utility(LocalFileSystemRef::class).getInstance().refreshAndFindFileByPath(spec.toString())
                    ?: error("the store spec isn't visible to the IDE: $spec")
                utility(FileEditorManagerRef::class).getInstance(project).openFile(file, true)
            }
            withContext(OnDispatcher.EDT) { getToolWindow("Problems View").show() }
            ideFrame {
                waitUntil("the keyword inspection fires on the store's spec", timeout = 2.minutes) {
                    hasText("Requirement must contain SHALL or MUST")
                }
            }
        }
    }

    // ---- Journey 6 — store health follows CLI 1.6 semantics ----------------------

    private fun hostCliVersion(): String? = runCatching {
        ProcessBuilder("openspec", "--version").redirectErrorStream(true).start()
            .inputStream.bufferedReader().readText().trim().lines().lastOrNull()
    }.getOrNull()

    private fun cliAtLeast(version: String?, major: Int, minor: Int): Boolean =
        version != null && Regex("""^(\d+)\.(\d+)""").find(version)?.destructured
            ?.let { (maj, min) -> maj.toInt() > major || (maj.toInt() == major && min.toInt() >= minor) } == true

    private fun seedStoreRoot(base: Path, name: String, configYaml: String, withIdentity: Boolean): Path {
        val root = base.resolve(name)
        Files.createDirectories(root.resolve("openspec"))
        Files.writeString(root.resolve("openspec/config.yaml"), configYaml)
        if (withIdentity) {
            Files.createDirectories(root.resolve(".openspec-store"))
            Files.writeString(root.resolve(".openspec-store/store.yaml"), "version: 1\nid: $name\n")
        }
        return root
    }

    /**
     * Journey 6 — store health follows CLI 1.6 semantics, and Register Existing Store is actionable
     * on the CLI's identity-confirmation gate (change fix-store-register-identity-confirmation).
     * The IDE (and every CLI child process it spawns) runs against an ISOLATED registry via
     * XDG_DATA_HOME, so the journey never touches the user's real OpenSpec data dir — that's
     * what keeps this register-exercising journey inside the no-durable-state-mutation rule.
     *
     * Two UI-smoke seams are flipped per stop via remote System.setProperty/clearProperty (the remote
     * Driver can drive neither the platform file chooser nor a modal Yes/No dialog by clicking):
     *  - `openspec.uismoke.register.store.root` bypasses the file chooser (preselects the folder);
     *  - `openspec.uismoke.register.confirm` (`yes`/`no`) auto-answers the identity confirmation in
     *    place of the modal dialog — the Driver can only *dispose* a dialog, which cancels = NO.
     *
     * Stop C is the intentional break vs. the prior journey: registering a healthy not-yet-a-store
     * root used to dead-end at the confirmation *failure dialog*; now it confirms (seam = `yes`) and
     * the `--yes` retry creates the store identity, so the row registers healthy.
     * Requires a 1.6+ host CLI (skipped otherwise).
     */
    @Test
    fun storeHealthFollowsCli16Semantics() {
        val cliVersion = hostCliVersion()
        org.junit.jupiter.api.Assumptions.assumeTrue(
            cliVersion != null && Regex("""^(\d+)\.(\d+)""").find(cliVersion)?.destructured
                ?.let { (maj, min) -> maj.toInt() > 1 || (maj.toInt() == 1 && min.toInt() >= 6) } == true
        ) { "store-health journey needs OpenSpec CLI 1.6+ on the host (found: $cliVersion)" }

        val base = Files.createTempDirectory("openspec-ui-smoke-stores-")
        val xdg = Files.createDirectories(base.resolve("xdg-data"))
        // Pre-seed ONE registered fresh/config-only store via the real host CLI so the
        // Coordination tab has state to show (an empty registry hides the tab) — and its row
        // is itself the healthy-empty rendering under test.
        val seedRoot = seedStoreRoot(base, "seed-empty-store", "schema: spec-driven\n", withIdentity = true)
        val register = ProcessBuilder("openspec", "store", "register", seedRoot.toString(), "--yes", "--json")
            .apply { environment()["XDG_DATA_HOME"] = xdg.toString() }
            .redirectErrorStream(true).start()
        check(register.waitFor() == 0) { "seeding register failed: ${register.inputStream.bufferedReader().readText()}" }

        val healthyRoot = seedStoreRoot(base, "healthy-empty-store", "schema: spec-driven\n", withIdentity = true)
        val pointerRoot = seedStoreRoot(base, "pointer-store", "store: some-external-store\n", withIdentity = false)
        val brandNewRoot = seedStoreRoot(base, "brand-new-store", "schema: spec-driven\n", withIdentity = false)
        // A second never-a-store root for the silent-abort (confirm=NO) micro-stop.
        val declinedRoot = seedStoreRoot(base, "declined-store", "schema: spec-driven\n", withIdentity = false)

        val context = newContext(freshDemoProject()).apply {
            applyVMOptionsPatch { withEnv("XDG_DATA_HOME", xdg.toString()) }
        }
        context.runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val project = singleProject()
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }

            // The Coordination content is added asynchronously once the (isolated) registry
            // shows state — poll for it, then select it programmatically.
            waitUntil("Coordination tab appears and is selected", timeout = 3.minutes) {
                withContext(OnDispatcher.EDT) {
                    val manager = utility(ToolWindowManagerRef::class).getInstance(project)
                    val contentManager = manager.getToolWindow("OpenSpec")?.getContentManager()
                    val coordination = contentManager?.findContent("Coordination")
                    if (coordination != null) {
                        contentManager.setSelectedContent(coordination)
                        true
                    } else false
                }
            }

            ideFrame {
                // Stop A (rendering): the seeded fresh store — planning dirs absent, doctor
                // healthy:true with present:false — must list with NO error marker.
                waitUntil("seeded healthy-empty store row renders", timeout = 2.minutes) {
                    hasText("seed-empty-store")
                }
                check(!hasSubtext("unhealthy openspec-root")) {
                    "healthy-empty store rendered the unhealthy marker — 1.6 semantics regression"
                }
                check(!hasSubtext("metadata issue")) {
                    "healthy-empty store rendered a metadata error marker"
                }
            }

            val sys = utility(SystemRef::class)

            // Physical robot clicks don't land in this environment (SmoothRobot "click
            // unsuccessful") — fire the register action programmatically via ActionButton.click()
            // and end each failure dialog's modality via Window.dispose(), both on the EDT.
            val fireRegisterAction = {
                val button = ui.x { byAccessibleName("Register Existing Store") }
                waitUntil("register toolbar button present") { button.present() }
                withContext(OnDispatcher.EDT) {
                    cast(button.component, ActionButtonRef::class).click()
                }
            }
            val expectFailureDialog = { what: String, expectedText: String, complaint: String ->
                val dialog = ui.x { byTitle("Coordination Action Failed") }
                waitUntil(what, timeout = 2.minutes) { dialog.present() }
                check(dialog.hasSubtext(expectedText)) { complaint }
                withContext(OnDispatcher.EDT) {
                    cast(dialog.component, WindowRef::class).dispose()
                }
                waitUntil("$what dismissed") { dialog.notPresent() }
            }

            // Stop B (refusal wiring): a store:-pointer root is refused with the CLI's
            // message + fix — surfaced in the write-failure dialog, never raw stderr. The confirm
            // seam is cleared so this refusal is proven NOT to route through the identity confirmation
            // (a pointer-declared refusal is a different code, not the confirmation gate).
            sys.clearProperty("openspec.uismoke.register.confirm")
            sys.setProperty("openspec.uismoke.register.store.root", pointerRoot.toString())
            fireRegisterAction()
            expectFailureDialog(
                "pointer-declared refusal dialog", "externalized",
                "refusal dialog does not carry the CLI's pointer-declared message"
            )

            // Stop C (INTENTIONAL BREAK — confirm then succeed): a healthy never-a-store root raises
            // the identity-confirmation gate on the no-`--yes` probe; with the confirm seam = `yes` the
            // plugin retries `store register <root> --yes --json`, which creates the store identity, so
            // the new row registers healthy (no unhealthy marker). This replaces the old dead-end that
            // asserted the confirmation *failure dialog*.
            sys.setProperty("openspec.uismoke.register.confirm", "yes")
            sys.setProperty("openspec.uismoke.register.store.root", brandNewRoot.toString())
            fireRegisterAction()
            ideFrame {
                waitUntil("confirmed brand-new store row renders", timeout = 2.minutes) {
                    hasText("brand-new-store")
                }
                check(!hasSubtext("unhealthy openspec-root")) {
                    "confirmed register did not create the store identity via --yes"
                }
            }

            // Stop A (no-confirmation branch): a root that ALREADY carries store identity metadata
            // registers straight through the probe — no gate, no dialog — and lists healthy.
            sys.clearProperty("openspec.uismoke.register.confirm")
            sys.setProperty("openspec.uismoke.register.store.root", healthyRoot.toString())
            fireRegisterAction()
            ideFrame {
                waitUntil("already-identity healthy-empty store row renders", timeout = 2.minutes) {
                    hasText("healthy-empty-store")
                }
                check(!hasSubtext("unhealthy openspec-root")) {
                    "already-identity store rendered the unhealthy marker"
                }
            }
            // No confirmation dialog nor failure dialog should have appeared on the no-gate branch.
            check(ui.x { byTitle("Register Existing Store") }.notPresent()) {
                "an already-identity register raised the confirmation dialog — the probe should not gate"
            }
            check(ui.x { byTitle("Coordination Action Failed") }.notPresent()) {
                "an already-identity register surfaced a failure dialog"
            }

            // Stop NO-path (silent abort end-to-end): a second never-a-store root with confirm = `no`
            // hits the gate, the plugin declines, and NOTHING happens — no --yes retry, no new row, no
            // failure dialog.
            sys.setProperty("openspec.uismoke.register.confirm", "no")
            sys.setProperty("openspec.uismoke.register.store.root", declinedRoot.toString())
            fireRegisterAction()
            check(ui.x { byTitle("Coordination Action Failed") }.notPresent()) {
                "declining the identity confirmation surfaced a failure dialog — abort must be silent"
            }
            ideFrame {
                check(!hasText("declined-store")) {
                    "declining the identity confirmation still registered the store"
                }
            }
        }
    }

    // ---- Journey 7 — Validate results render CLI-reported errors -------------------

    /**
     * Journey 7 — Validate-results: a CLI-reported validate error survives the
     * action → CLI run → JSON parse → merge path and reaches the rendered validation
     * notification. The assertion targets the CLI-PARSED line specifically — the
     * `type/id` path form (`spec/missing-shall`) only the CLI parser produces — so the
     * built-in validator's duplicate diagnostic cannot satisfy it. This is the exact
     * surface where the 1.6 bracket-path parsing bug silently dropped errors.
     * Requires a 1.6+ host CLI (skipped otherwise).
     */
    @Test
    fun validateResultsRenderCliReportedErrors() {
        val cliVersion = hostCliVersion()
        org.junit.jupiter.api.Assumptions.assumeTrue(
            cliVersion != null && Regex("""^(\d+)\.(\d+)""").find(cliVersion)?.destructured
                ?.let { (maj, min) -> maj.toInt() > 1 || (maj.toInt() == 1 && min.toInt() >= 6) } == true
        ) { "validate-results journey needs OpenSpec CLI 1.6+ on the host (found: $cliVersion)" }

        val projectPath = freshDemoProject()
        // Seed a spec whose requirement is missing SHALL/MUST *and has no body prose*: OpenSpec 1.8
        // demoted a body-CARRYING missing-keyword requirement to a non-failing WARNING (valid in
        // default), but a body-LESS one still ERRORs ("must contain SHALL or MUST", at the bracketed
        // path requirements[0]) — the error the CLI-present path renders in the console. (A
        // body-carrying seed would validate clean under 1.8 and this journey would find no error line.)
        Files.createDirectories(projectPath.resolve("openspec/specs/missing-shall"))
        Files.writeString(
            projectPath.resolve("openspec/specs/missing-shall/spec.md"),
            "# Missing Shall\n\n## Purpose\nExercises the CLI-reported missing-keyword error end to end.\n\n" +
                "## Requirements\n\n### Requirement: Records are kept\n\n" +
                "#### Scenario: Persist\n- **WHEN** a record is created\n- **THEN** it can be read back later\n",
        )
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            // The full report renders in the OpenSpec Console tab, whose panel registers
            // when the tool window contents are built — show the tool window first so the
            // report has its real surface (otherwise the action falls into a summary-only
            // notification fallback).
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame { waitUntil("OpenSpec tool window renders") { hasText("Changes") } }

            invokeAction("OpenSpec.Validate", now = true)

            // Stop 1: the summary notification reports the failure (arrives after the
            // background CLI run + merge completes). The balloon body reads
            // "<scope> failed (N errors, M warnings)" (title "Validate", scoped body) —
            // for whole-project validation "whole project failed (…)"; it no longer
            // contains the literal "Validation".
            waitUntil("validation summary notification raised", timeout = 3.minutes) {
                notificationContents(this).any { it.contains("failed (") }
            }

            // Stop 2: the Console tab renders the CLI-PARSED error line — the type/id
            // path form (spec/missing-shall) only the CLI parser produces, so the
            // built-in validator's duplicate cannot satisfy this. getAndActivate has
            // already selected the Console tab.
            ideFrame {
                waitUntil("console renders the CLI-parsed missing-SHALL line", timeout = 2.minutes) {
                    hasSubtext("spec/missing-shall")
                }
            }
        }
    }

    // ---- Journey 8 — Search Everywhere surfaces spec CONTENT (re-homed from the retired tree) ----

    /**
     * Journey 8 — the re-homed spec content-search. The in-panel Specs tree + its always-on content
     * filter were retired (specs are browsed in the Project View and opened in the editor); content
     * search now lives in a Search Everywhere contributor. This journey opens Search Everywhere and
     * types a token that appears ONLY in a requirement's BODY prose ("greet the user by name" — in no
     * tree label, filename, or requirement NAME), then asserts the contributor surfaces the matching
     * requirement by NAME ("Friendly greeting", which its list cell renders). SE is driven by KEYBOARD
     * only (clicks don't land in this env) and its results list renders cell text (unlike the opaque
     * JEditorPane the old journey needed an accessible-name marker for), so this is a robust gate.
     * Editor-open on selection is covered by the RequirementLineFinder unit tests and deliberately NOT
     * gated here (selecting a specific row would need a click).
     */
    @Test
    fun searchEverywhereFindsSpecContent() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            // Wait for indicators BEFORE opening SE so no late balloon/indicator steals focus and
            // auto-closes the popup. The contributor is DumbAware + index-free, so no indexing is
            // needed for correctness — the wait only quiets focus theft.
            waitForIndicators(5.minutes)

            invokeAction("SearchEverywhere", now = false)

            // The popup is a HeavyWeightWindow off the driver root (like a dialog), not under ideFrame.
            val se = ui.searchEverywherePopup()
            waitUntil("Search Everywhere popup open") { se.present() }
            se.keyboard { enterText("greet the user by name") }

            // The contributor's cell renders presentableText() = the requirement NAME, so a body-token
            // search surfaces the "Friendly greeting" row (only THIS contributor emits the requirement
            // NAME — the platform Text search emits the matched line, not the name — so matching the
            // name is the discriminating signal). Our contributor's sortWeight ranks it the top hit, so
            // SE auto-selects it — read the SELECTED cell, not the whole list.
            //
            // Why selectedItems and NOT items: the body token also matches the platform Text-in-Files
            // contributor, whose result co-resides in the "All" tab and paints via FileAndLineTextRenderer.
            // That renderer peeks at the neighbouring row (list.getModel().getElementAt(index-1)) for
            // file grouping, which throws IndexOutOfBoundsException("No Data Model") when the driver's
            // collectItems() bulk-renders every cell during results streaming — starving EVERY poll so
            // items never returns our row even though it is present and selected (screenshot-proven).
            // collectSelectedItems() renders ONLY the selected cell — our own SimpleListCellRenderer —
            // so it never touches FileAndLineTextRenderer and the race cannot occur.
            //
            // Generous timeout: this contributor is DumbAware + index-free (a ReadAction VFS walk), so
            // it populates the "All" tab a beat LATER than the indexed contributors.
            waitUntil("SE surfaces the body-matched requirement by name", timeout = 90.seconds) {
                se.resultsList.selectedItems.any { it.contains("Friendly greeting") }
            }
        }
    }

    // ---- Journey 9 — Browse preview renders a change's consolidated deltas ----------

    /**
     * Journey 9 — consolidated change-deltas view: selecting a CHANGE node (whose path is the change
     * directory, not a .md file) renders the CLI-sourced deltas grouped by capability with operation
     * badges. Requires a 1.6+ host CLI (the plugin spawns `openspec show <change> --type change
     * --json`), so it is skipped otherwise — like the store-health journey.
     *
     * The demo change carries no spec deltas out of the box, so this journey seeds one ADDED delta
     * into its fresh temp copy before boot. The pane's accessible name flips to
     * "OpenSpec preview change deltas badged" ONLY after a successful CLI→parse→render whose fragment
     * contains an `openspec-op-badge` span — so waiting on that single marker proves BOTH that the
     * deltas render fired AND that a badge is present, which is the assertion the JEditorPane's
     * unreadable HTML body otherwise can't give us.
     */
    @Test
    fun previewPaneRendersChangeDeltas() {
        val cliVersion = hostCliVersion()
        org.junit.jupiter.api.Assumptions.assumeTrue(
            cliVersion != null && Regex("""^(\d+)\.(\d+)""").find(cliVersion)?.destructured
                ?.let { (maj, min) -> maj.toInt() > 1 || (maj.toInt() == 1 && min.toInt() >= 6) } == true
        ) { "change-deltas journey needs OpenSpec CLI 1.6+ on the host (found: $cliVersion)" }

        val projectPath = freshDemoProject()
        // Seed a spec-level delta so the change has deltas the consolidated view can badge; the
        // `greeting` main spec already exists in the demo project.
        val delta = projectPath.resolve("openspec/changes/demo-add-farewell/specs/greeting/spec.md")
        Files.createDirectories(delta.parent)
        Files.writeString(delta,
            """
            ## ADDED Requirements

            ### Requirement: Farewell message
            The system SHALL bid the user farewell when the session ends.

            #### Scenario: Session ends
            - **WHEN** the user ends the session
            - **THEN** a farewell message is shown
            """.trimIndent() + "\n")

        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }

            ideFrame {
                waitUntil("Browse tree renders its Changes group") { hasText("Changes") }

                val browseTree = tree("//div[@class='Tree']")
                browseTree.expandPath("OpenSpec", "Changes", fullMatch = false)
                browseTree.clickPath("OpenSpec", "Changes", "demo-add-farewell", fullMatch = false)

                waitUntil("preview pane renders the change's badged deltas", timeout = 2.minutes) {
                    x { byAccessibleName("OpenSpec preview change deltas badged") }.present()
                }

                // An artifact previews its change too. Leave the deltas first (Changes itself has no
                // preview), so the badged name can only come back from the artifact's own render.
                browseTree.clickPath("OpenSpec", "Changes", fullMatch = false)
                waitUntil("selecting Changes shows the empty state") {
                    x { byAccessibleName("OpenSpec preview empty") }.present()
                }
                browseTree.clickPath("OpenSpec", "Changes", "demo-add-farewell", "proposal", fullMatch = false)
                waitUntil("selecting the proposal shows its change's badged deltas", timeout = 2.minutes) {
                    x { byAccessibleName("OpenSpec preview change deltas badged") }.present()
                }
            }
        }
    }

    // ---- Journey 10 — Validate results render the grouped, formatted report --------

    /**
     * Journey 10 — grouped validation console: a project with a deliberate spec ERROR is
     * validated, and the OpenSpec Console renders the structured report — the FAILED verdict
     * line naming the target, the error/warning/info count line, and at least one grouped,
     * severity-tagged issue row. The assertion targets rendered CONTENT (verdict, count,
     * issue row), NOT click-navigation: opening the file at the caret line is a headless-
     * untestable editor behavior, so the wiring is covered by unit tests instead.
     *
     * Robust to the CLI-authoritative merge: the missing-SHALL spec fails the verdict in BOTH modes
     * (the host CLI reports it when present, the built-in validator when absent), and a schemaless
     * config.yaml yields a non-failing built-in config-schema-required WARNING at config.yaml:1 — a
     * resolvable, clickable row that renders whether or not the CLI is present (the built-in always
     * owns config). So the assertions key off group / severity / hyperlink features that survive
     * either mode, not off the built-in's spec-error path form, which the CLI supersedes when present.
     */
    @Test
    fun validateResultsRenderGroupedFormattedReport() {
        val projectPath = freshDemoProject()
        // A spec whose requirement is missing SHALL/MUST *and has no body prose* — a body-LESS
        // requirement still ERRORs (by the CLI when present, else the built-in), so the whole-project
        // result fails and the console renders a grouped, per-severity report. (Under 1.8 a
        // body-carrying missing-keyword requirement is only a non-failing WARNING, which would not fail
        // the verdict; body-less keeps this journey's failing-report premise valid.)
        Files.createDirectories(projectPath.resolve("openspec/specs/formatting-demo"))
        Files.writeString(
            projectPath.resolve("openspec/specs/formatting-demo/spec.md"),
            "# Formatting Demo\n\n## Purpose\nExercises the grouped validation console report.\n\n" +
                "## Requirements\n\n### Requirement: Records are kept\n\n" +
                "#### Scenario: Persist\n- **WHEN** a record is created\n- **THEN** it can be read back later\n",
        )
        // A schemaless config.yaml — the built-in validator (which owns config in both CLI modes)
        // emits a non-failing config-schema-required WARNING at line 1: a resolvable, clickable row
        // that exercises the hyperlink (L<line>) format regardless of whether the host CLI is present.
        Files.writeString(
            projectPath.resolve("openspec/config.yaml"),
            "context: \"grouped-report journey — intentionally no schema field\"\n",
        )
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            // Show the tool window so the Console panel is registered — otherwise Validate falls
            // back to a summary-only notification with no console surface for the report.
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame { waitUntil("OpenSpec tool window renders") { hasText("Changes") } }

            invokeAction("OpenSpec.Validate", now = true)

            // getAndActivate selects the Console tab; assert the rendered report's STRUCTURE
            // (content, never click-navigation): verdict, count line, the file-group header, the
            // severity label on a row, and the clickable L<line> token — so the grouped /
            // per-severity / hyperlinked format is exercised end to end, not just the verdict.
            ideFrame {
                waitUntil("console renders the FAILED verdict line", timeout = 3.minutes) {
                    hasSubtext("Validation FAILED")
                }
                // The count line is always present and carries the (possibly zero) warning tally.
                waitUntil("console renders the error/warning/info count line") {
                    hasSubtext("warning")
                }
                // The seeded spec's error groups under a header naming the capability — the built-in's
                // file path or the CLI's spec/<id> pseudo-path, both containing "formatting-demo".
                waitUntil("console renders the group header for the seeded spec") {
                    hasSubtext("formatting-demo")
                }
                // The spec error renders with its ERROR severity label (per-severity format).
                waitUntil("console renders the ERROR severity label on a grouped row") {
                    hasSubtext("ERROR")
                }
                // The schemaless config.yaml groups under its own resolvable header...
                waitUntil("console renders the resolvable config.yaml group header") {
                    hasSubtext("config.yaml")
                }
                // ...whose non-failing config-schema-required WARNING at line 1 renders as a clickable
                // L<line> token — exercising the hyperlink format in both CLI-present and CLI-absent
                // modes (the built-in always owns config), so the coverage doesn't depend on the host CLI.
                waitUntil("console renders the clickable L<line> token for the config warning") {
                    hasSubtext("L1")
                }
            }
        }
    }

    // ---- Journey 11 — Validate (Strict) discloses the strict run -------------------

    /**
     * Journey 11 — the per-run Validate (Strict) action (change remove-strict-validation-setting).
     * Invoking OpenSpec.ValidateStrict runs a strict validation that DISCLOSES itself in two
     * rendered surfaces a plain Validate never produces: the summary balloon's title is
     * "Validate (strict)" (strict is never a silent mode), and the Console echoes the
     * `openspec validate --strict` command line. Both disclosures are verdict-independent — the
     * seeded demo project fails validation either way — so the assertions target the
     * strict-SPECIFIC wiring, not the verdict: a default Validate run (title "Validate", a command
     * line without `--strict`) cannot satisfy them. The strict SEMANTICS (warnings-count-as-
     * failures verdict flip) are unit-tested in OpenSpecValidateStrictTest / the summaryText and
     * applyStrictFallbackVerdict tests; this journey covers the action→run→disclosure UI wiring.
     */
    @Test
    fun validateStrictActionDisclosesStrictRun() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            // Show the tool window so the Console panel is registered — otherwise Validate falls
            // back to a summary-only notification and the `--strict` command echo has no surface.
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame { waitUntil("OpenSpec tool window renders") { hasText("Changes") } }

            invokeAction("OpenSpec.ValidateStrict", now = true)

            // Stop 1: the strict run discloses itself in the summary balloon — its title is
            // "Validate (strict)" (a default Validate titles it "Validate"), so strict is never a
            // silent mode. Verdict-independent; read from the notification title, not its body.
            waitUntil("strict validation balloon titled 'Validate (strict)'", timeout = 3.minutes) {
                notificationTitles(this).any { it.contains("Validate (strict)") }
            }

            // Stop 2: the Console echoes the `openspec validate --strict` command line — the
            // strict-specific `--strict` flag a default Validate never emits, proving the strict
            // path (not the default) ran end to end.
            ideFrame {
                waitUntil("console echoes the --strict flag", timeout = 2.minutes) {
                    hasSubtext("--strict")
                }
            }
        }
    }

    // ---- Journeys 12 & 13 — operation-time model selector --------------------------
    // Stubs to drive the plugin's own settings + credential gate from the test. markHasApiKey
    // flips isConfigured()'s cache without a PasswordSafe write (no macOS Keychain touch); no key
    // is stored, so the model selector's off-EDT listModels fetch short-circuits on the null key
    // (no network) and the static provider list fills the combo. Mirrors the ToolWindowManagerRef
    // static-getInstance pattern above.

    @Remote("com.johnnyblabs.openspec.settings.OpenSpecSettings", plugin = "com.johnnyblabs.openspec")
    interface OpenSpecSettingsRef {
        fun getInstance(project: Project): OpenSpecSettingsRef
        fun setAiProvider(provider: String)
        fun setAiModel(model: String)
        fun setPreferredDeliveryMethod(method: String)
        fun setPreferredTool(tool: String)
    }

    @Remote("com.johnnyblabs.openspec.ai.AiProvider", plugin = "com.johnnyblabs.openspec")
    interface AiProviderRef {
        fun fromString(name: String): AiProviderRef
    }

    @Remote("com.johnnyblabs.openspec.ai.AiCredentialStore", plugin = "com.johnnyblabs.openspec")
    interface AiCredentialStoreRef {
        fun markHasApiKey(provider: AiProviderRef, present: Boolean)
    }

    @Remote("javax.swing.JComboBox")
    interface JComboBoxRef {
        fun getItemCount(): Int
    }

    /**
     * Configure a Direct API provider through the plugin's own settings + has-key gate (no network, no
     * keychain). Order matters: markHasApiKey — the call that flips isConfigured() true — runs LAST, after
     * the delivery method + provider are committed. isConfigured() gates the tool-selector rebuild, so if
     * the has-key flip landed first, a background refresh could fire the one-shot transition guard before
     * preferredDeliveryMethod committed, leaving restoreToolSelection to default to the detected CLI tool
     * and latch. Committing the settings first makes any transition-fire read DIRECT_API deterministically.
     */
    private fun com.intellij.driver.client.Driver.configureDirectApiGemini() {
        val project = singleProject()
        val settings = utility(OpenSpecSettingsRef::class).getInstance(project)
        settings.setPreferredDeliveryMethod("DIRECT_API")
        settings.setPreferredTool("")
        settings.setAiProvider("Gemini")
        settings.setAiModel("gemini-3.5-flash")
        val providerRef = utility(AiProviderRef::class).fromString("Gemini")
        utility(AiCredentialStoreRef::class).markHasApiKey(providerRef, true)
    }

    /**
     * Journey 12 — model selector (happy path): a Direct API provider configured BEFORE the tool
     * window is first shown surfaces the "Direct API" delivery option, restores it as the selection,
     * and shows the model selector populated from the static provider list; the status strip renders
     * the model + mode. Green on current code — gates the shipped happy path headfully (the EDT combo
     * wiring is not unit-coverable).
     */
    @Test
    fun modelSelectorVisibleWhenDirectApiConfiguredAtConstruction() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            // Configure BEFORE first show, so the panel constructs already-configured.
            configureDirectApiGemini()

            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }

            ideFrame {
                waitUntil("workflow panel renders the seeded change") { hasText("demo-add-farewell") }
                // Selection wired into the status strip proves getSelectedModel() reads the model combo
                // AND that Direct API is the active delivery (deliveryModeStatusText renders both).
                waitUntil("status strip shows the model + Direct API", timeout = 2.minutes) {
                    hasText("gemini-3.5-flash") && hasSubtext("Direct API")
                }
            }
            // The model selector combo is present + populated (static Gemini list = 3).
            val modelCombo = ui.x { byAccessibleName("OpenSpec model selector") }
            waitUntil("model selector visible for Direct API") { modelCombo.present() }
            val itemCount = withContext(OnDispatcher.EDT) {
                cast(modelCombo.component, JComboBoxRef::class).getItemCount()
            }
            check(itemCount > 0) { "model selector present but empty — populateModelSelector did not fill the static list" }

            runCatching { execute(CommandChain().takeScreenshot("model-selector/A-configured-at-construction")) }
        }
    }

    /**
     * Journey 13 — model selector refreshes on MID-SESSION Direct API config (regression test for the
     * mid-session-refresh fix). With nothing configured at show, the delivery selector offers no Direct
     * API option and the model selector is absent. After configuring Direct API mid-session and firing
     * OpenSpec.Refresh, the fix re-runs populateToolSelector so Direct API is offered + restored and the
     * model selector appears. RED before the fix (refresh never rebuilt the delivery selector, so Direct
     * API could never be selected). In-product this also fires instantly via the AiConfigListener topic
     * on Settings Apply; the driver can't apply the Settings dialog, so the refresh action exercises the
     * same populateToolSelector re-run sink.
     */
    @Test
    fun modelSelectorAppearsAfterMidSessionDirectApiConfig() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)

            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame {
                waitUntil("workflow panel renders the seeded change") { hasText("demo-add-farewell") }
                // Precondition (renderer-based, reliable): unconfigured → the status strip shows a
                // non-Direct-API delivery, never Direct API.
                check(!hasSubtext("Direct API")) { "Direct API shown before any config — precondition violated" }
            }

            // Configure Direct API AFTER the panel was built — the bug scenario.
            configureDirectApiGemini()

            // Fire a refresh: the exact sink the transition-guard fix hooks.
            invokeAction("OpenSpec.Refresh", now = false)

            ideFrame {
                waitUntil("model + Direct API surface after mid-session config + refresh", timeout = 2.minutes) {
                    hasText("gemini-3.5-flash") && hasSubtext("Direct API")
                }
            }
            check(ui.x { byAccessibleName("OpenSpec model selector") }.present()) {
                "status strip shows Direct API but the model selector combo is not visible"
            }

            runCatching { execute(CommandChain().takeScreenshot("model-selector/B-after-mid-session-refresh")) }
        }
    }

    // ---- Journey 14 — the terminal launcher opens a real terminal tab ---------------

    @Remote("com.johnnyblabs.openspec.util.OpenSpecTerminalLauncher", plugin = "com.johnnyblabs.openspec")
    interface TerminalLauncherRef {
        fun launchCommand(project: Project, command: String, tabName: String): Boolean
    }

    /**
     * Journey 14 — the plugin's terminal launcher (Settings' "Customize workflows…" and Update's cleanup
     * "Run in terminal") opens a terminal tab and runs its command. Only this layer runs the plugin under the
     * real plugin classloader: unit tests put the terminal plugin straight on the classpath, so a missing
     * plugin.xml dependency on it is invisible there and shows up only as launchCommand returning false here.
     * The launcher is called through a remote ref because the buttons that reach it need clicks, which don't
     * land in this environment.
     */
    @Test
    fun terminalLauncherOpensATerminalTab() {
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val project = singleProject()
            val tabName = "OpenSpec smoke"

            val launched = withContext(OnDispatcher.EDT) {
                utility(TerminalLauncherRef::class).launchCommand(project, "echo openspec-smoke", tabName)
            }

            check(launched) {
                "OpenSpecTerminalLauncher.launchCommand returned false: the terminal didn't open (see idea.log for " +
                    "'Terminal launch failed'), so callers fell back to the clipboard"
            }
            waitUntil("a Terminal tab named '$tabName' exists", timeout = 1.minutes) {
                withContext(OnDispatcher.EDT) {
                    utility(ToolWindowManagerRef::class).getInstance(project).getToolWindow("Terminal")
                        ?.getContentManager()?.findContent(tabName) != null
                }
            }
        }
    }

    @Remote("com.johnnyblabs.openspec.services.CliDetectionService", plugin = "com.johnnyblabs.openspec")
    interface CliDetectionServiceRef {
        fun detect()
        fun getDetectedPath(): String?
    }

    @Remote("com.johnnyblabs.openspec.services.UpdateLegacyCleanupService", plugin = "com.johnnyblabs.openspec")
    interface UpdateLegacyCleanupServiceRef {
        fun handOffToTerminal()
    }

    @Remote("com.johnnyblabs.openspec.settings.OpenSpecSettings", plugin = "com.johnnyblabs.openspec")
    interface CliPathSettingsRef {
        fun getInstance(project: Project): CliPathSettingsRef
        fun setCliPath(path: String)
    }

    /**
     * Journey 14b — a terminal hand-off runs the CLI set in Settings, not whatever `openspec` the shell's PATH finds.
     * The configured CLI is a stand-in script in a folder whose name has a space, so no shell finds it on its PATH and
     * the line must quote it for the IDE's real terminal shell. The script writes its arguments to a marker file; the
     * journey waits for `update` there. Unix only: the stand-in is a shell script.
     */
    @Test
    fun terminalHandOffRunsTheConfiguredCli() {
        if (System.getProperty("os.name").lowercase().contains("win")) return
        val dir = Files.createTempDirectory("openspec-handoff").resolve("open spec smoke")
        Files.createDirectories(dir)
        val marker = dir.resolveSibling("marker.txt")
        val cli = dir.resolve("openspec")
        Files.writeString(cli, "#!/bin/sh\nif [ \"\$1\" = --version ]; then echo 2.4.1; exit 0; fi\n" +
            "printf '%s\\n' \"\$*\" > '$marker'\n")
        check(cli.toFile().setExecutable(true))
        newContext(freshDemoProject()).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val project = singleProject()
            utility(CliPathSettingsRef::class).getInstance(project).setCliPath(cli.toString())
            val detection = service(CliDetectionServiceRef::class, project)
            detection.detect()
            check(detection.getDetectedPath() == cli.toString()) {
                "the stand-in CLI wasn't detected from Settings: ${detection.getDetectedPath()}"
            }

            withContext(OnDispatcher.EDT) { service(UpdateLegacyCleanupServiceRef::class, project).handOffToTerminal() }

            waitUntil("the terminal ran the configured CLI", timeout = 1.minutes) {
                Files.exists(marker) && Files.readString(marker).trim() == "update"
            }
        }
    }

    // ---- Journey 15 — with no active changes, Explore is offered beside Propose -------

    /**
     * Journey 15 — Explore is the first step: on a project with no active changes, the tool window offers "Explore an
     * idea first" beside "Propose a change" (the workflow panel's no-changes card). The demo project ships with one
     * change, so this journey removes it from its fresh temp copy before boot. The menu and toolbar order are checked
     * against the real registered action groups by ExploreEntryPointsTest; clicking the link is checked by
     * PreviewLinksPanelTest (clicks don't land in this environment).
     */
    @Test
    fun noChangesOffersExploreBesidePropose() {
        val projectPath = freshDemoProject()
        projectPath.resolve("openspec/changes/demo-add-farewell").toFile().deleteRecursively()
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }

            ideFrame {
                waitUntil("the no-changes card offers Propose", timeout = 2.minutes) { hasText("Propose a change") }
                waitUntil("and Explore beside it", timeout = 1.minutes) { hasText("Explore an idea first") }
            }
        }
    }

    // ---- Journeys 16 and 17 — Propose says which way it will go ------------------------

    /** The change folders in the project, to check a cancelled dialog created nothing. */
    private fun changeNames(projectPath: Path): Set<String> =
        Files.list(projectPath.resolve("openspec/changes")).use { s -> s.map { it.fileName.toString() }.toList().toSet() }

    /** Cancels the dialog titled [title] with its Cancel button, which robot Escape can't be relied on to reach. */
    private fun com.intellij.driver.client.Driver.cancelDialog(title: String) {
        ui.x { byTitle(title) }.x { byAccessibleName("Cancel") }.click(null)
        waitUntil("the dialog closed on cancel") { ui.x { byTitle(title) }.notPresent() }
    }

    /**
     * Journey 16 — Propose with Direct API: the dialog names the provider, says it creates the change and generates
     * its artifacts, and offers a change name. Cancelling creates nothing. (The schema selector needs several schemas,
     * which the host CLI decides; SchemaComboVisibilityTest checks it.)
     */
    @Test
    fun proposeWithDirectApiSaysItCreatesAndGenerates() {
        val projectPath = freshDemoProject()
        val before = changeNames(projectPath)
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            configureDirectApiGemini()

            invokeAction("OpenSpec.Propose", now = false)

            val title = "Propose a Change with Gemini"
            waitUntil("the Direct API Propose dialog", timeout = 2.minutes) { ui.x { byTitle(title) }.present() }
            val dialog = ui.x { byTitle(title) }
            waitUntil("it says what it will do") {
                dialog.x { byAccessibleName("Mode") }.present()
            }
            check(dialog.x { byAccessibleName("Description") }.present()) { "no description field" }
            check(dialog.x { byAccessibleName("Change name") }.present()) { "no change name field with Direct API" }
            runCatching { execute(CommandChain().takeScreenshot("propose/A-direct-api")) }
            cancelDialog(title)
        }
        check(changeNames(projectPath) == before) { "cancelling Propose created a change" }
    }

    /**
     * Journey 17 — Propose in a clipboard handoff: the demo project has Junie's propose command, so the dialog names
     * Junie, asks only for the description (no name field: the agent picks the name) and says what it copies.
     * Cancelling copies and creates nothing.
     */
    @Test
    fun proposeWithClipboardHandsOffToTheTool() {
        val projectPath = freshDemoProject()
        val before = changeNames(projectPath)
        newContext(projectPath).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val settings = utility(OpenSpecSettingsRef::class).getInstance(singleProject())
            settings.setPreferredTool("")
            settings.setPreferredDeliveryMethod("CLIPBOARD")

            invokeAction("OpenSpec.Propose", now = false)

            val title = "Propose a Change with Junie"
            waitUntil("the handoff Propose dialog", timeout = 2.minutes) { ui.x { byTitle(title) }.present() }
            val dialog = ui.x { byTitle(title) }
            waitUntil("it says what it will do") { dialog.x { byAccessibleName("Mode") }.present() }
            check(dialog.x { byAccessibleName("Description") }.present()) { "no description field" }
            check(dialog.x { byAccessibleName("Change name") }.notPresent()) {
                "a handoff must not ask for a name: the agent's propose workflow picks it"
            }
            runCatching { execute(CommandChain().takeScreenshot("propose/B-clipboard-handoff")) }
            cancelDialog(title)
        }
        check(changeNames(projectPath) == before) { "cancelling Propose created a change" }
    }

    // ---- Journeys 18 and 19 — flows that run OpenSpec directly say which lifecycle actions they skip ----------

    @Remote("javax.swing.text.JTextComponent")
    interface TextComponentRef {
        fun setText(text: String)
    }

    @Remote("javax.swing.JComboBox")
    interface ComboRef {
        fun getSelectedIndex(): Int
        fun getItemCount(): Int
    }

    /** Actions on the create, apply and archive hooks, as a project might set them (CLI 2.3). */
    private val lifecycleBlock = """
        lifecycle:
          actions:
            validate:
              title: Validate strictly
              instructions: Run openspec validate --all --strict.
            notes:
              title: Draft release notes
              instructions: Offer to draft release notes for the archived change.
            overlap:
              title: Check overlapping changes
              instructions: List active changes that touch the same capability.
            review:
              title: Run the PR review
              instructions: Run the review before opening a pull request.
          triggers:
            - on: change.archive.before
              action: validate
              mode: auto
            - on: change.archive.completed
              action: notes
              mode: suggest
            - on: change.create.before
              action: overlap
              mode: auto
            - on: change.apply.completed
              action: review
              mode: suggest
    """.trimIndent() + "\n"

    /**
     * A project on the target CLI whose throwaway home has a custom profile with every workflow, set up for Claude
     * (so the handoffs have a tool), with one complete change `demo` and [lifecycle] appended to its config.
     */
    private fun lifecycleProject(cli: Path, home: Path, lifecycle: String): Path {
        val project = projectUsing(cli, "openspec-ui-smoke-lifecycle-notice-")
        runCli(cli, project, home, "config", "set", "profile", "custom")
        runCli(cli, project, home, "config", "set", "workflows",
            """["propose","explore","new","continue","apply","ff","sync","archive","bulk-archive","verify","update"]""")
        runCli(cli, project, home, "init", "--tools", "claude", "--scope", "project")
        val config = project.resolve("openspec/config.yaml")
        Files.writeString(config, Files.readString(config).trimEnd() + "\n" + lifecycle)
        fun write(rel: String, text: String) {
            val f = project.resolve(rel)
            Files.createDirectories(f.parent)
            Files.writeString(f, text)
        }
        write("openspec/specs/cap-a/spec.md", "# cap-a Specification\n\n## Purpose\nDemo capability for the lifecycle notices.\n\n" +
            "## Requirements\n### Requirement: Demo\nThe system SHALL demo.\n\n#### Scenario: Demo\n- **WHEN** it runs\n- **THEN** it works\n")
        write("openspec/changes/demo/.openspec.yaml", "schema: spec-driven\ncreated: 2026-12-09\n")
        write("openspec/changes/demo/proposal.md", "## Why\nThe demo needs a second behaviour for the lifecycle notices.\n\n" +
            "## What Changes\n- Add a second behaviour.\n\n## Capabilities\n### Modified Capabilities\n- `cap-a`: a second behaviour.\n\n## Impact\nDemo.\n")
        write("openspec/changes/demo/specs/cap-a/spec.md", "## ADDED Requirements\n### Requirement: Second\n" +
            "The system SHALL do the second thing.\n\n#### Scenario: Second\n- **WHEN** it runs\n- **THEN** it works\n")
        write("openspec/changes/demo/design.md", "## Context\nDemo.\n\n## Decisions\nNone.\n")
        write("openspec/changes/demo/tasks.md", "## 1. Work\n\n- [x] 1.1 Do the second thing\n")
        return project
    }

    /** The lifecycle notice is a message dialog: find it by its default button, which names what going ahead does. */
    private fun com.intellij.driver.client.Driver.awaitNotice(hereLabel: String, what: String) {
        waitUntil("the lifecycle notice $what", timeout = 2.minutes) { ui.x { byAccessibleName(hereLabel) }.present() }
    }

    private fun com.intellij.driver.client.Driver.cancelNotice(hereLabel: String) {
        // The notice's own Cancel: the button beside its default, so another dialog's Cancel underneath isn't hit.
        val cancel = ui.x("//div[@accessiblename='$hereLabel']/ancestor::div[.//div[@accessiblename='Cancel']][1]" +
            "//div[@accessiblename='Cancel']")
        cancel.click(null)
        waitUntil("the notice closed") { ui.x { byAccessibleName(hereLabel) }.notPresent() }
    }

    /** Whether some rendered text on screen contains [text]. The message wraps, and a query sees one line: keep [text] short. */
    private fun com.intellij.driver.client.Driver.showsText(text: String): Boolean =
        ui.x { contains(byVisibleText(text)) }.present()

    private fun com.intellij.driver.client.Driver.shot(name: String) {
        runCatching { execute(CommandChain().takeScreenshot("lifecycle-notice/$name")) }
    }

    /**
     * Journey 18 — with archive, create and apply actions configured (CLI 2.3), each flow that runs OpenSpec directly
     * names the actions it skips before it runs, and Cancel leaves everything as it was: the Archive action (after its
     * pre-flight), Bulk Archive (before its own question; the dialog stays open), New Change (over its dialog, which
     * stays open) and Propose with Direct API (likewise). Apply at all-done hands off to the apply workflow, which runs
     * the `change.apply.completed` action. Screenshots of each notice land under the journey's log.
     */
    @Test
    fun flowsThatRunOpenSpecDirectlyNameTheLifecycleActionsTheySkip() {
        val cli = cachedCli(targetCliVersion())
        val home = Files.createTempDirectory("openspec-ui-smoke-lifecycle-notice-home-")
        val projectPath = lifecycleProject(cli, home, lifecycleBlock)
        val before = changeNames(projectPath)
        isolatedHome(newContext(projectPath), home).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            val settings = utility(OpenSpecSettingsRef::class).getInstance(singleProject())
            settings.setPreferredTool("")
            settings.setPreferredDeliveryMethod("CLIPBOARD")

            // Archive: the pre-flight first, then the notice before anything moves.
            invokeAction("OpenSpec.Archive", now = false)
            val preflight = ui.x { byTitle("Verify — demo") }
            waitUntil("the archive pre-flight", timeout = 3.minutes) { preflight.present() }
            preflight.x { byAccessibleName("Archive") }.click(null)
            awaitNotice("Archive Here", "before archiving")
            check(showsText("Validate strictly") && showsText("Draft release notes")) { "the notice names the archive actions" }
            check(ui.x { byAccessibleName("Archive with Claude Code…") }.present()) { "the archive workflow is offered" }
            shot("A-archive")
            cancelNotice("Archive Here")
            check(Files.isDirectory(projectPath.resolve("openspec/changes/demo"))) { "Cancel archived the change" }

            // Bulk Archive: one notice for the batch, before its own question; Cancel keeps the dialog.
            invokeAction("OpenSpec.BulkArchive", now = false)
            val bulk = ui.x { byTitle("Bulk Archive") }
            waitUntil("Bulk Archive opens", timeout = 2.minutes) { bulk.present() }
            bulk.x { byAccessibleName("Select all changes") }.click(null)
            waitUntil("Archive Selected enabled") { bulk.x { byAccessibleName("Archive Selected") }.present() }
            bulk.x { byAccessibleName("Archive Selected") }.click(null)
            awaitNotice("Archive Here", "before the batch")
            check(showsText("which changes to archive")) { "the bulk notice says the agent asks" }
            shot("B-bulk-archive")
            cancelNotice("Archive Here")
            check(bulk.present()) { "Cancel closed Bulk Archive" }
            cancelDialog("Bulk Archive")
            check(Files.isDirectory(projectPath.resolve("openspec/changes/demo"))) { "Bulk Archive's Cancel archived the change" }

            // New Change: the notice over the still-open dialog.
            invokeAction("OpenSpec.New", now = false)
            val newChange = ui.x { byTitle("New Change") }
            waitUntil("New Change opens", timeout = 2.minutes) { newChange.present() }
            withContext(OnDispatcher.EDT) {
                cast(newChange.x { byAccessibleName("Change name") }.component, TextComponentRef::class).setText("add-export")
            }
            newChange.x { byAccessibleName("OK") }.click(null)
            awaitNotice("Create Here", "before creating")
            check(showsText("Check overlapping changes")) { "the notice names the create action" }
            shot("C-new-change")
            cancelNotice("Create Here")
            check(newChange.present()) { "Cancel closed New Change" }
            cancelDialog("New Change")

            // Apply at all-done: the change.apply.completed action, so the apply workflow gets the change.
            invokeAction("OpenSpec.Apply", now = false)
            waitUntil("Apply hands the finished change to the apply workflow", timeout = 2.minutes) {
                notificationContents(this).any { it.contains("openspec-apply-change") }
            }

            // Propose with Direct API: the notice over its dialog, which stays open on Cancel.
            configureDirectApiGemini()
            invokeAction("OpenSpec.Propose", now = false)
            val title = "Propose a Change with Gemini"
            waitUntil("the Direct API Propose dialog", timeout = 2.minutes) { ui.x { byTitle(title) }.present() }
            val propose = ui.x { byTitle(title) }
            withContext(OnDispatcher.EDT) {
                cast(propose.x { byAccessibleName("Description") }.component, TextComponentRef::class).setText("Add CSV export.")
            }
            propose.x { byAccessibleName("OK") }.click(null)
            awaitNotice("Create Here", "before Propose creates the change")
            check(ui.x { byAccessibleName("Propose with Claude Code…") }.present()) { "the propose workflow is offered" }
            shot("D-propose-direct-api")
            cancelNotice("Create Here")
            check(propose.present()) { "Cancel closed Propose" }
            cancelDialog(title)
        }
        check(changeNames(projectPath) == before) { "a cancelled notice created a change" }
    }

    /**
     * Journey 19 — an invalid lifecycle config (the captured `bad-mode` block): Archive's notice lists the CLI's
     * problem and offers no handoff, since the agent's workflows stop until it's fixed; Cancel archives nothing.
     */
    @Test
    fun anInvalidLifecycleConfigIsNamedBeforeArchiving() {
        val cli = cachedCli(targetCliVersion())
        val home = Files.createTempDirectory("openspec-ui-smoke-lifecycle-invalid-home-")
        val badMode = Files.readString(Path.of("src/test/resources/fixtures/cli/2.3.0/lifecycle/bad-mode/config.yaml"))
            .substringAfter("lifecycle:").let { "lifecycle:$it" }
        val projectPath = lifecycleProject(cli, home, badMode)
        isolatedHome(newContext(projectPath), home).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.Archive", now = false)
            val preflight = ui.x { byTitle("Verify — demo") }
            waitUntil("the archive pre-flight", timeout = 3.minutes) { preflight.present() }
            preflight.x { byAccessibleName("Archive") }.click(null)
            awaitNotice("Archive Here", "for the invalid config")
            check(showsText("invalid lifecycle config")) { "the notice says the config is invalid" }
            check(showsText("until it's fixed")) { "the notice says what the invalid config stops" }
            check(ui.x { byAccessibleName("Archive with Claude Code…") }.notPresent()) { "no handoff to a workflow that stops" }
            shot("E-invalid-config")
            cancelNotice("Archive Here")
        }
        check(Files.isDirectory(projectPath.resolve("openspec/changes/demo"))) { "Cancel archived the change" }
    }

    // ---- Journey 20 — a linked preset's lifecycle actions (CLI 2.4) ---------------------------------------------

    /**
     * The newest release that captured `lifecycle-presets/` (2.4.0 or later), from the capture cache: the preset
     * journeys need presets whatever the target is, and follow each re-capture.
     */
    private fun presetCliVersion(): String {
        val cli = Path.of("src/test/resources/fixtures/cli")
        fun key(v: String) = v.split(".").map { it.toInt() }.let { it[0] * 1_000_000 + it[1] * 1_000 + it[2] }
        return Files.list(cli).use { dirs ->
            dirs.filter { Files.isDirectory(it.resolve("lifecycle-presets")) }.map { it.fileName.toString() }
                .filter { Regex("\\d+\\.\\d+\\.\\d+").matches(it) && key(it) >= key("2.4.0") }
                .toList().maxByOrNull(::key)
        } ?: error("no lifecycle-presets capture from 2.4.0: run scripts/capture-lifecycle.py --presets-only")
    }

    /** A preset whose archive actions a change that uses it gets ahead of the project's (as the captures' `team`). */
    private val teamPreset = """
        schema: spec-driven
        lifecycle:
          actions:
            team-notes:
              title: Post the team notes
              instructions: Post the team's archive notes.
          triggers:
            - on: change.archive.before
              action: team-notes
              mode: auto
    """.trimIndent() + "\n"

    /**
     * [lifecycleProject] on [cli] with a preset collection in [home] whose preset `team` is [preset], linked from the
     * config, and the change `demo` using that preset instead of a schema.
     */
    private fun presetProject(cli: Path, home: Path, preset: String): Path {
        val project = lifecycleProject(cli, home, lifecycleBlock)
        val collection = home.resolve("collection")
        Files.createDirectories(collection.resolve("presets"))
        Files.writeString(collection.resolve("presets/team.yaml"), preset)
        val config = project.resolve("openspec/config.yaml")
        Files.writeString(config, Files.readString(config).trimEnd() + "\npresets:\n  - path: $collection\n    use: [team]\n")
        Files.writeString(project.resolve("openspec/changes/demo/.openspec.yaml"), "preset: team\ncreated: 2026-12-14\n")
        return project
    }

    /**
     * Journey 20 — a linked preset (CLI 2.4): the tree shows `Preset: team` with its action, and Archive's notice names
     * the preset's action marked with its preset, ahead of the project's; Cancel archives nothing. With the preset's
     * block invalid (the captured `bad-mode` block), the notice says the preset's actions can't be used.
     */
    @Test
    fun aLinkedPresetsActionsAreNamedInTheTreeAndBeforeArchiving() {
        val cli = cachedCli(presetCliVersion())
        val home = Files.createTempDirectory("openspec-ui-smoke-lifecycle-preset-home-")
        val projectPath = presetProject(cli, home, teamPreset)
        isolatedHome(newContext(projectPath), home).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            withContext(OnDispatcher.EDT) { getToolWindow("OpenSpec").show() }
            ideFrame {
                waitUntil("the tree shows the lifecycle actions node", timeout = 2.minutes) { hasSubtext("Lifecycle actions \u00b7 ") }
                val browseTree = tree("//div[@class='Tree']")
                browseTree.expandPath("OpenSpec", "Lifecycle actions", "Preset: team", "change.archive.before", fullMatch = false)
                browseTree.clickPath("OpenSpec", "Lifecycle actions", "Preset: team", "change.archive.before",
                    "team-notes (auto)", fullMatch = false)
                waitUntil("the preset action's preview") {
                    x { byAccessibleName("OpenSpec preview lifecycle action") }.present()
                }
            }
            runCatching { execute(CommandChain().takeScreenshot("lifecycle-notice/F-preset-tree")) }

            invokeAction("OpenSpec.Archive", now = false)
            val preflight = ui.x { byTitle("Verify — demo") }
            waitUntil("the archive pre-flight", timeout = 3.minutes) { preflight.present() }
            preflight.x { byAccessibleName("Archive") }.click(null)
            awaitNotice("Archive Here", "with the preset's action")
            check(showsText("(preset team)")) { "the notice marks the preset's action" }
            check(showsText("Validate strictly")) { "the notice names the project's own action too" }
            shot("G-preset-archive")
            cancelNotice("Archive Here")
        }
        check(Files.isDirectory(projectPath.resolve("openspec/changes/demo"))) { "Cancel archived the change" }

        val badHome = Files.createTempDirectory("openspec-ui-smoke-lifecycle-preset-invalid-home-")
        val badMode = Files.readString(Path.of("src/test/resources/fixtures/cli/2.3.0/lifecycle/bad-mode/config.yaml"))
            .substringAfter("lifecycle:").let { "schema: spec-driven\nlifecycle:$it" }
        val badProject = presetProject(cli, badHome, badMode)
        isolatedHome(newContext(badProject), badHome).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.Archive", now = false)
            val preflight = ui.x { byTitle("Verify — demo") }
            waitUntil("the archive pre-flight", timeout = 3.minutes) { preflight.present() }
            preflight.x { byAccessibleName("Archive") }.click(null)
            awaitNotice("Archive Here", "for the preset's invalid block")
            // Short phrases: the message wraps, and "the preset team" can break across lines.
            check(showsText("can't be used")) { "the notice says the preset's actions can't be used" }
            check(showsText("team")) { "the notice names the preset" }
            check(!showsText("invalid lifecycle config")) { "the notice uses the preset's wording, not the project's" }
            check(ui.x { byAccessibleName("Archive with Claude Code…") }.notPresent()) { "no handoff to a workflow that stops" }
            shot("H-preset-invalid")
            cancelNotice("Archive Here")
        }
        check(Files.isDirectory(badProject.resolve("openspec/changes/demo"))) { "Cancel archived the change" }
    }

    /**
     * Journey 21 — creating a change in a project that links presets (CLI 2.4): New Change's selector reads "Preset or
     * schema", lists `team` as the default ahead of `other`, and creating with it unchanged records `preset: team` in
     * the change's `.openspec.yaml`, as `openspec new change` with no flag does.
     */
    @Test
    fun newChangeKeepsTheProjectsLinkedPreset() {
        val cli = cachedCli(presetCliVersion())
        val home = Files.createTempDirectory("openspec-ui-smoke-new-change-preset-home-")
        val projectPath = presetProject(cli, home, teamPreset)
        Files.writeString(home.resolve("collection/presets/other.yaml"), "schema: spec-driven\n")
        val config = projectPath.resolve("openspec/config.yaml")
        Files.writeString(config, Files.readString(config).replace("use: [team]", "use: [team, other]"))
        check(Files.readString(config).contains("use: [team, other]")) { "the project links team, then other" }
        isolatedHome(newContext(projectPath), home).runIdeWithDriver().useDriverAndCloseIde {
            waitForIndicators(5.minutes)
            invokeAction("OpenSpec.New", now = false)
            val newChange = ui.x { byTitle("New Change") }
            waitUntil("New Change opens", timeout = 2.minutes) { newChange.present() }
            check(newChange.x { byAccessibleName("Schema") }.present()) { "the selector is shown with presets linked" }
            check(showsText("Preset or schema:")) { "the selector says it picks a preset or a schema" }
            // A closed combo's value is painted by its renderer, which visible-text queries don't see: ask the combo.
            val combo = withContext(OnDispatcher.EDT) {
                cast(newChange.x { byAccessibleName("Schema") }.component, ComboRef::class)
            }
            val (selected, items) = withContext(OnDispatcher.EDT) { combo.getSelectedIndex() to combo.getItemCount() }
            check(selected == 0) { "the first linked preset, the default, is selected: index $selected" }
            check(items == 3) { "team, other, then the project's one schema: $items items" }
            withContext(OnDispatcher.EDT) {
                cast(newChange.x { byAccessibleName("Change name") }.component, TextComponentRef::class).setText("add-export")
            }
            shot("I-new-change-preset")
            newChange.x { byAccessibleName("OK") }.click(null)
            // The project's create action still asks first; creating here runs `openspec new change add-export`.
            awaitNotice("Create Here", "before creating with the preset")
            ui.x { byAccessibleName("Create Here") }.click(null)
            val metadata = projectPath.resolve("openspec/changes/add-export/.openspec.yaml")
            waitUntil("the change is created", timeout = 2.minutes) { Files.isRegularFile(metadata) }
            val written = Files.readString(metadata)
            check(written.contains("preset: team") && !written.contains("schema:")) { "the change keeps the preset: $written" }
        }
    }
}
