package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliRunner;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.ai.AiApiException;
import com.johnnyblabs.openspec.ai.DirectApiErrorsContractTest;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.model.ArtifactInfo;
import com.johnnyblabs.openspec.model.ArtifactStatus;
import com.johnnyblabs.openspec.model.ChangeArtifactDag;
import com.johnnyblabs.openspec.model.VerificationFinding;
import com.johnnyblabs.openspec.model.VerificationFinding.Dimension;
import com.johnnyblabs.openspec.model.VerificationFinding.Severity;
import com.johnnyblabs.openspec.model.VerificationReport;
import com.johnnyblabs.openspec.model.WorkflowSchemaContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@CliFixtureSuite
@ExtendWith(MockitoExtension.class)
class VerificationServiceTest {

    /** The newest release that captured task-progress/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("task-progress", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    @Mock Project project;
    @Mock DirectApiService aiService;
    @Mock WorkflowSchemaContextService schemaContextService;
    @Mock ArtifactOrchestrationService orchestrationService;
    @TempDir Path tempDir;

    private VerificationService service;

    @BeforeEach
    void setUp() {
        service = new VerificationService(project);
        lenient().when(project.getBasePath()).thenReturn(tempDir.toString());
    }

    private Path createChangeDir(String name) throws IOException {
        Path changeDir = tempDir.resolve("openspec/changes/" + name);
        Files.createDirectories(changeDir);
        return changeDir;
    }

    // --- Report model tests ---

    @Nested
    class ReportModel {

        @Test
        void clean_report() {
            VerificationReport report = new VerificationReport("test");
            assertTrue(report.isClean());
            assertFalse(report.hasCritical());
            assertEquals("All clear — ready to archive", report.getSummary());
        }

        @Test
        void critical_blocks_archive() {
            VerificationReport report = new VerificationReport("test");
            report.addFinding(new VerificationFinding(Severity.CRITICAL, Dimension.COMPLETENESS, "fail"));
            assertTrue(report.hasCritical());
            assertTrue(report.getSummary().contains("NOT ready to archive"));
        }

        @Test
        void filter_by_dimension() {
            VerificationReport report = new VerificationReport("test");
            report.addFinding(new VerificationFinding(Severity.CRITICAL, Dimension.COMPLETENESS, "a"));
            report.addFinding(new VerificationFinding(Severity.WARNING, Dimension.CORRECTNESS, "b"));
            report.addFinding(new VerificationFinding(Severity.SUGGESTION, Dimension.COHERENCE, "c"));

            assertEquals(1, report.getFindings(Dimension.COMPLETENESS).size());
            assertEquals(1, report.getFindings(Dimension.CORRECTNESS).size());
            assertEquals(1, report.getFindings(Dimension.COHERENCE).size());
        }

        @Test
        void summary_counts_all_severities() {
            VerificationReport report = new VerificationReport("test");
            report.addFinding(new VerificationFinding(Severity.CRITICAL, Dimension.COMPLETENESS, "a"));
            report.addFinding(new VerificationFinding(Severity.WARNING, Dimension.CORRECTNESS, "b"));
            report.addFinding(new VerificationFinding(Severity.WARNING, Dimension.CORRECTNESS, "c"));
            report.addFinding(new VerificationFinding(Severity.SUGGESTION, Dimension.COHERENCE, "d"));

            assertEquals(1, report.countBySeverity(Severity.CRITICAL));
            assertEquals(2, report.countBySeverity(Severity.WARNING));
            assertEquals(1, report.countBySeverity(Severity.SUGGESTION));
            String summary = report.getSummary();
            assertTrue(summary.contains("1 critical"));
            assertTrue(summary.contains("2 warnings"));
            assertTrue(summary.contains("1 suggestion"));
        }

        @Test
        void finding_with_file_path() {
            VerificationFinding f = new VerificationFinding(Severity.WARNING, Dimension.COHERENCE,
                    "issue", "/path/to/file.md", 42);
            assertEquals("/path/to/file.md", f.filePath());
            assertEquals(42, f.lineNumber());
        }
    }

    // --- Completeness check tests ---

    @Nested
    class CompletenessChecks {

        private CliRunner.CliResult capturedApply(String path) throws IOException {
            String base = "/fixtures/cli/" + path;
            try (var json = getClass().getResourceAsStream(base + ".json"); var exit = getClass().getResourceAsStream(base + ".exit")) {
                assertNotNull(json, base);
                assertNotNull(exit, base);
                return new CliRunner.CliResult(Integer.parseInt(new String(exit.readAllBytes()).strip()),
                        new String(json.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), "");
            }
        }

        @org.junit.jupiter.api.AfterEach
        void restoreTaskProgress() {
            TaskProgress.setForTest(null, null);
        }

        /** With a CLI, the task check is apply's progress, as upstream's verify workflow reads it, not tasks.md. */
        @Test
        void with_a_cli_the_task_check_is_applys_progress() throws IOException {
            Path changeDir = createChangeDir("t-nested-glob");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] only one, all done\n");
            CliRunner.CliResult apply = capturedApply(NEWEST + "/task-progress/tracks/apply/t-nested-glob");
            TaskProgress.setForTest((p, args) -> apply, true);

            VerificationReport report = service.verify("t-nested-glob");
            assertTrue(report.getFindings(Dimension.COMPLETENESS).stream()
                    .anyMatch(f -> f.description().equals("2 incomplete task(s) out of 4")), report.getFindings(Dimension.COMPLETENESS).toString());
        }

        /** A tracked file the CLI couldn't read (1.13.2+): not verified, with its path and reason. */
        @Test
        void an_unreadable_tracked_file_is_not_verified_with_its_reason() throws IOException {
            createChangeDir("t-unreadable");
            CliRunner.CliResult apply = capturedApply(NEWEST + "/task-progress/tracks/apply/t-unreadable");
            TaskProgress.setForTest((p, args) -> apply, true);
            List<VerificationFinding> tasks = taskFindings(service.verify("t-unreadable"));
            assertEquals(1, tasks.size(), tasks.toString());
            assertEquals(Severity.WARNING, tasks.getFirst().severity());
            assertTrue(tasks.getFirst().description().contains("todo.md: EACCES"), tasks.getFirst().description());
        }

        /** Open tasks in the files that could be read still count, beside the unread ones. */
        @Test
        void readable_open_tasks_still_count_beside_unreadable_files() throws IOException {
            createChangeDir("c");
            TaskProgress.setForTest((p, args) -> new CliRunner.CliResult(0, """
                    {"changeName":"c","state":"ready","progress":{"total":3,"complete":0,"remaining":3},
                     "taskTrackingConfigured":true,
                     "unavailableTrackingFiles":[{"path":"/p/b.md","reason":"EACCES"}],"tasks":[]}""", ""), true);
            List<VerificationFinding> tasks = taskFindings(service.verify("c"));
            assertEquals(List.of(Severity.WARNING, Severity.CRITICAL), tasks.stream().map(VerificationFinding::severity).toList());
            assertEquals("3 incomplete task(s) out of 3", tasks.get(1).description());
        }

        /** A detected CLI whose answer can't be read: not verified, never a silent pass. */
        @Test
        void an_unreadable_answer_is_not_verified() throws IOException {
            Path changeDir = createChangeDir("c");
            Files.writeString(changeDir.resolve("tasks.md"), "- [ ] open\n");
            TaskProgress.setForTest((p, args) -> new CliRunner.CliResult(1, "", "boom"), true);
            List<VerificationFinding> tasks = taskFindings(service.verify("c"));
            assertEquals(1, tasks.size(), tasks.toString());
            assertEquals("Tasks not verified: OpenSpec's task count couldn't be read", tasks.getFirst().description());
        }

        private List<VerificationFinding> taskFindings(VerificationReport report) {
            return report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(f -> f.description().startsWith("Task") || f.description().contains("incomplete task")).toList();
        }

        /** From 1.13.2 the CLI says when the schema tracks no tasks: the task check doesn't apply. */
        @Test
        void with_no_task_tracking_the_task_check_is_not_applicable() throws IOException {
            Path changeDir = createChangeDir("t-no-apply-block");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            CliRunner.CliResult apply = capturedApply(NEWEST + "/task-progress/tracks/apply/t-no-apply-block");
            TaskProgress.setForTest((p, args) -> apply, true);

            VerificationReport report = service.verify("t-no-apply-block");
            List<VerificationFinding> tasks = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(f -> f.description().startsWith("Task") || f.description().contains("incomplete task")).toList();
            assertEquals(1, tasks.size(), tasks.toString());
            assertEquals(Severity.SUGGESTION, tasks.getFirst().severity());
            assertTrue(tasks.getFirst().description().startsWith("Task completion not applicable"));
        }

        @Test
        void missing_change_dir_is_critical() {
            VerificationReport report = service.verify("nonexistent-change");
            assertTrue(report.hasCritical());
            assertTrue(report.getFindings().getFirst().description().contains("not found"));
        }

        @Test
        void missing_artifacts_reported_as_warnings() throws IOException {
            createChangeDir("my-change");
            // No artifacts created — all 3 should be warned about

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> completeness = report.getFindings(Dimension.COMPLETENESS);
            // proposal.md, design.md, tasks.md, and the task check that couldn't run (upstream's "not verified")
            assertEquals(4, completeness.size(), completeness.toString());
            assertTrue(completeness.stream().allMatch(f -> f.severity() == Severity.WARNING));
            assertEquals(1, completeness.stream().filter(f -> f.description().startsWith("Tasks not verified: no task found")).count());
        }

        @Test
        void present_artifacts_not_warned() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "## Why\nSome reason");
            Files.writeString(changeDir.resolve("design.md"), "## Context\nSome context");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done task");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> missing = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(f -> f.description().startsWith("Missing artifact"))
                    .toList();
            assertEquals(0, missing.size());
        }

        @Test
        void incomplete_tasks_reported_as_critical() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"),
                    "- [x] 1.1 Done\n- [ ] 1.2 Not done\n- [ ] 1.3 Also not done\n");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> taskFindings = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(f -> f.description().contains("incomplete task"))
                    .toList();
            assertEquals(1, taskFindings.size());
            assertEquals(Severity.CRITICAL, taskFindings.getFirst().severity());
            assertTrue(taskFindings.getFirst().description().contains("2 incomplete"));
        }

        @Test
        void all_tasks_complete_no_findings() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"),
                    "- [x] 1.1 Done\n- [x] 1.2 Also done\n");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> taskFindings = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(f -> f.description().contains("incomplete"))
                    .toList();
            assertEquals(0, taskFindings.size());
        }

        @Test
        void in_progress_tasks_counted_as_not_done() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            // One done, one `[~]`: it counts toward the total as an incomplete task (1.13.1+), with no meaning of its own.
            Files.writeString(changeDir.resolve("tasks.md"),
                    "- [x] 1.1 Done\n- [~] 1.2 In progress\n");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> taskFindings = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(f -> f.description().contains("incomplete"))
                    .toList();
            assertEquals(1, taskFindings.size());
            assertEquals(Severity.CRITICAL, taskFindings.getFirst().severity());
            assertEquals("1 incomplete task(s) out of 2", taskFindings.getFirst().description());
        }

        @Test
        void star_and_numbered_not_done_tasks_block_archive() throws IOException {
            // Client 1.13.1 task grammar: any bullet or ordered marker. The legacy `-`-only regex saw these as clean.
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done\n* [ ] 1.2 Star\n1. [ ] 1.3 Numbered\n");

            VerificationReport report = service.verify("my-change");

            assertTrue(report.hasCritical(), "not-done * and 1. tasks must block archive");
            assertTrue(report.getFindings(Dimension.COMPLETENESS).stream()
                    .anyMatch(f -> f.description().contains("out of 3")), report.getFindings(Dimension.COMPLETENESS).toString());
        }

        @Test
        void captured_task_markers_match_the_clients_counts() throws IOException {
            // Contract: fixtures/cli/1.13.2/task-markers — the client's list --json reports these totals.
            String base = "/fixtures/cli/1.13.2/task-markers/";
            String tasks;
            com.google.gson.JsonObject change;
            try (var in = getClass().getResourceAsStream(base + "openspec/changes/c/tasks.md");
                 var json = getClass().getResourceAsStream(base + "list.json")) {
                assertNotNull(in);
                assertNotNull(json);
                tasks = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                change = com.google.gson.JsonParser.parseString(new String(json.readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject()
                        .getAsJsonArray("changes").get(0).getAsJsonObject();
            }
            int total = change.get("totalTasks").getAsInt();
            int notDone = total - change.get("completedTasks").getAsInt();
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), tasks);

            VerificationReport report = service.verify("my-change");
            VerificationFinding f = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(x -> x.description().contains("out of " + total)).findFirst()
                    .orElseThrow(() -> new AssertionError(report.getFindings(Dimension.COMPLETENESS).toString()));
            assertEquals(notDone + " incomplete task(s) out of " + total, f.description());
        }

        @Test
        void mixed_checkbox_states_counted_correctly() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            // 2 done, 1 unstarted, 2 `[~]` => 3 incomplete out of 5, with no in-progress count of its own
            Files.writeString(changeDir.resolve("tasks.md"),
                    "- [x] 1.1\n- [x] 1.2\n- [ ] 1.3\n- [~] 1.4\n- [~] 1.5\n");

            VerificationReport report = service.verify("my-change");
            VerificationFinding f = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(x -> x.description().contains("incomplete"))
                    .findFirst().orElseThrow();
            assertEquals(Severity.CRITICAL, f.severity());
            assertEquals("3 incomplete task(s) out of 5", f.description());
        }

        @Test
        void in_progress_alone_blocks_archive() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            // Previously [~] was dropped, so this would have reported clean. It must now block.
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1\n- [~] 1.2\n");

            VerificationReport report = service.verify("my-change");
            assertTrue(report.hasCritical(), "an in-progress [~] task must block archive");
        }
    }

    // --- Status-driven completeness tests (artifact level from the CLI status DAG) ---

    @Nested
    class StatusDrivenCompleteness {

        private ChangeArtifactDag dag(boolean complete, List<String> applyRequires, ArtifactInfo... artifacts) {
            ChangeArtifactDag dag = new ChangeArtifactDag();
            dag.setComplete(complete);
            dag.setApplyRequires(applyRequires);
            dag.setArtifacts(List.of(artifacts));
            return dag;
        }

        private void mockDag(String changeName, ChangeArtifactDag dag) {
            when(project.getService(ArtifactOrchestrationService.class)).thenReturn(orchestrationService);
            when(orchestrationService.getCachedArtifactStatus(changeName)).thenReturn(dag);
        }

        @Test
        void non_done_artifact_from_status_reported_schema_aware() throws IOException {
            // All three legacy files exist on disk — the old filesystem check would stay silent.
            // The DAG knows the schema also wants a specs artifact that isn't done.
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done");

            mockDag("my-change", dag(false, List.of("tasks"),
                    new ArtifactInfo("proposal", "proposal.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("design", "design.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("specs", "specs/**/*.md", ArtifactStatus.READY, List.of()),
                    new ArtifactInfo("tasks", "tasks.md", ArtifactStatus.DONE, List.of())));

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> completeness = report.getFindings(Dimension.COMPLETENESS);
            assertEquals(1, completeness.size());
            VerificationFinding f = completeness.getFirst();
            assertEquals(Severity.WARNING, f.severity());
            assertTrue(f.description().contains("Artifact not done: specs (ready)"), f.description());
            assertNull(f.filePath(), "glob output paths must not produce a file link");
        }

        @Test
        void apply_required_artifact_called_out() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");

            mockDag("my-change", dag(false, List.of("tasks"),
                    new ArtifactInfo("proposal", "proposal.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("tasks", "tasks.md", ArtifactStatus.BLOCKED, List.of("design"))));

            VerificationReport report = service.verify("my-change");
            VerificationFinding f = report.getFindings(Dimension.COMPLETENESS).stream()
                    .filter(x -> x.description().contains("tasks"))
                    .findFirst().orElseThrow();
            assertTrue(f.description().contains("blocked"), f.description());
            assertTrue(f.description().contains("required before apply"), f.description());
            assertEquals(changeDir.resolve("tasks.md").toString(), f.filePath());
        }

        @Test
        void done_dag_with_not_done_checkboxes_still_blocks() throws IOException {
            // The DAG says every artifact is done — but task-checkbox granularity comes from
            // tasks.md, and a not-done checkbox must still block archive.
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done\n- [ ] 1.2 Not done\n");

            mockDag("my-change", dag(true, List.of("tasks"),
                    new ArtifactInfo("proposal", "proposal.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("design", "design.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("tasks", "tasks.md", ArtifactStatus.DONE, List.of())));

            VerificationReport report = service.verify("my-change");
            assertTrue(report.hasCritical(), "a not-done checkbox must block even when the DAG is all done");
            assertTrue(report.getFindings(Dimension.COMPLETENESS).stream()
                    .noneMatch(f -> f.description().startsWith("Artifact not done")));
        }

        @Test
        void null_dag_falls_back_to_filesystem_checks() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done");
            // No design.md — the fallback must report it the pre-status way.

            mockDag("my-change", null);

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> completeness = report.getFindings(Dimension.COMPLETENESS);
            assertEquals(1, completeness.size());
            assertTrue(completeness.getFirst().description().contains("Missing artifact: design.md"));
        }

        @Test
        void empty_dag_falls_back_to_filesystem_checks() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done");

            mockDag("my-change", dag(false, List.of()));

            VerificationReport report = service.verify("my-change");
            assertEquals(0, report.getFindings(Dimension.COMPLETENESS).size());
        }
    }

    // --- Mode gate tests ---

    @Nested
    class ModeGate {

        @Test
        void non_default_mode_explains_and_stops() throws IOException {
            Path changeDir = createChangeDir("ws-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            // An incomplete task would normally be a CRITICAL completeness finding — but the
            // mode gate must stop before any spec-driven check runs.
            Files.writeString(changeDir.resolve("tasks.md"), "- [ ] 1.1 not done");

            WorkflowSchemaContext ctx = new WorkflowSchemaContext(
                    "workspace-planning", "workspace-planning", "workspace",
                    List.of(), "1.4.0", "1.2.0", true);
            when(project.getService(WorkflowSchemaContextService.class)).thenReturn(schemaContextService);
            when(schemaContextService.getContext("ws-change")).thenReturn(ctx);

            VerificationReport report = service.verify("ws-change");

            assertFalse(report.hasCritical(), "mode gate must not run the incomplete-task check");
            assertEquals(1, report.getFindings().size());
            VerificationFinding only = report.getFindings().getFirst();
            assertEquals(Severity.SUGGESTION, only.severity());
            assertTrue(only.description().contains("workspace-planning"));
        }
    }

    // --- Correctness check tests (semantic, language-agnostic, AI-delegated) ---

    @Nested
    class CorrectnessChecks {

        private void changeWithRequirement(String name, String domain, String reqName) throws IOException {
            Path changeDir = createChangeDir(name);
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "## Context\nx");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] done");
            Path specDir = changeDir.resolve("specs/" + domain);
            Files.createDirectories(specDir);
            Files.writeString(specDir.resolve("spec.md"),
                    "## ADDED Requirements\n\n### Requirement: " + reqName
                            + "\nThe plugin SHALL do it.\n\n#### Scenario: S\n- **WHEN** x\n- **THEN** y\n");
        }

        @Test
        void no_ai_provider_degrades_to_not_assessed() throws IOException {
            changeWithRequirement("my-change", "auth", "Authentication service");
            lenient().when(project.getService(DirectApiService.class)).thenReturn(aiService);
            when(aiService.isConfigured()).thenReturn(false);

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> correctness = report.getFindings(Dimension.CORRECTNESS);
            assertEquals(1, correctness.size());
            assertEquals(Severity.SUGGESTION, correctness.getFirst().severity());
            assertTrue(correctness.getFirst().description().contains("not assessed"));
        }

        @Test
        void ai_ok_response_no_findings() throws Exception {
            changeWithRequirement("my-change", "auth", "Authentication service");
            lenient().when(project.getService(DirectApiService.class)).thenReturn(aiService);
            when(aiService.isConfigured()).thenReturn(true);
            when(aiService.generateRaw(anyString())).thenReturn("OK");

            VerificationReport report = service.verify("my-change");
            assertEquals(0, report.getFindings(Dimension.CORRECTNESS).size());
        }

        @Test
        void ai_gap_lines_become_warnings() throws Exception {
            changeWithRequirement("my-change", "auth", "Authentication service");
            lenient().when(project.getService(DirectApiService.class)).thenReturn(aiService);
            when(aiService.isConfigured()).thenReturn(true);
            when(aiService.generateRaw(anyString())).thenReturn(
                    "GAP: Authentication service — no token validation described\nnoise line");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> correctness = report.getFindings(Dimension.CORRECTNESS);
            assertEquals(1, correctness.size());
            assertEquals(Severity.WARNING, correctness.getFirst().severity());
            assertTrue(correctness.getFirst().description().contains("Authentication service"));
        }

        @Test
        void ai_failure_degrades_to_suggestion() throws Exception {
            changeWithRequirement("my-change", "auth", "Authentication service");
            lenient().when(project.getService(DirectApiService.class)).thenReturn(aiService);
            when(aiService.isConfigured()).thenReturn(true);
            when(aiService.generateRaw(anyString())).thenThrow(new AiApiException("rate limited"));

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> correctness = report.getFindings(Dimension.CORRECTNESS);
            assertEquals(1, correctness.size());
            assertEquals(Severity.SUGGESTION, correctness.getFirst().severity());
            assertTrue(correctness.getFirst().description().contains("unavailable"));
        }

        @Test
        void ai_failure_finding_includes_the_suggestion() throws Exception {
            changeWithRequirement("my-change", "auth", "Authentication service");
            lenient().when(project.getService(DirectApiService.class)).thenReturn(aiService);
            when(aiService.isConfigured()).thenReturn(true);
            AiApiException spend = DirectApiErrorsContractTest.build("openai/errors/429-project-spend-limit-exceeded");
            when(aiService.generateRaw(anyString())).thenThrow(spend);

            VerificationReport report = service.verify("my-change");
            String description = report.getFindings(Dimension.CORRECTNESS).getFirst().description();
            assertTrue(description.contains(spend.getMessage()), description);
            assertTrue(description.endsWith(spend.getSuggestion()), description);
        }

        @Test
        void language_agnostic_not_skewed_by_non_java_source() throws Exception {
            // A Kotlin-only project: the old .java grep would have falsely reported "no evidence";
            // the AI-delegated path is language-agnostic and never scans by extension.
            changeWithRequirement("kt-change", "auth", "Authentication service");
            Path srcDir = tempDir.resolve("src/main/kotlin");
            Files.createDirectories(srcDir);
            Files.writeString(srcDir.resolve("AuthService.kt"), "class AuthService { /* auth */ }");
            lenient().when(project.getService(DirectApiService.class)).thenReturn(aiService);
            when(aiService.isConfigured()).thenReturn(true);
            when(aiService.generateRaw(anyString())).thenReturn("OK");

            VerificationReport report = service.verify("kt-change");
            assertEquals(0, report.getFindings(Dimension.CORRECTNESS).size());
        }

        @Test
        void no_delta_specs_no_correctness_findings() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("design.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] done");
            // No specs/ directory — correctness check returns before any AI lookup.

            VerificationReport report = service.verify("my-change");
            assertEquals(0, report.getFindings(Dimension.CORRECTNESS).size());
        }
    }

    // --- Coherence check tests ---

    @Nested
    class CoherenceChecks {

        @Test
        void design_with_open_questions_warns() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] done");
            Files.writeString(changeDir.resolve("design.md"),
                    "## Context\nSome context\n\n## Open Questions\n- Should we use REST or GraphQL?\n");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> coherence = report.getFindings(Dimension.COHERENCE);
            assertTrue(coherence.stream().anyMatch(f ->
                    f.description().contains("open questions")));
        }

        @Test
        void design_with_tbd_suggests() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] done");
            Files.writeString(changeDir.resolve("design.md"),
                    "## Context\nSome context\n\n## Decisions\n- Use TBD approach\n");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> coherence = report.getFindings(Dimension.COHERENCE);
            assertTrue(coherence.stream().anyMatch(f ->
                    f.severity() == Severity.SUGGESTION && f.description().contains("TBD")));
        }

        @Test
        void clean_design_no_findings() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] done");
            Files.writeString(changeDir.resolve("design.md"),
                    "## Context\nClean design\n\n## Decisions\nUse REST API\n");

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> coherence = report.getFindings(Dimension.COHERENCE);
            assertEquals(0, coherence.size());
        }

        @Test
        void no_design_no_coherence_findings() throws IOException {
            Path changeDir = createChangeDir("my-change");
            Files.writeString(changeDir.resolve("proposal.md"), "x");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] done");
            // No design.md

            VerificationReport report = service.verify("my-change");
            List<VerificationFinding> coherence = report.getFindings(Dimension.COHERENCE);
            assertEquals(0, coherence.size());
        }
    }

    // --- End-to-end tests ---

    @Nested
    class EndToEnd {

        @Test
        void fully_complete_change_is_clean() throws IOException {
            Path changeDir = createChangeDir("clean-change");
            Files.writeString(changeDir.resolve("proposal.md"), "## Why\nGood reason");
            Files.writeString(changeDir.resolve("design.md"), "## Context\nClean design\n## Decisions\nDone");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Task one\n- [x] 1.2 Task two");

            Path srcDir = tempDir.resolve("src/main/java");
            Files.createDirectories(srcDir);
            Files.writeString(srcDir.resolve("Impl.java"), "class Impl {}");

            VerificationReport report = service.verify("clean-change");
            assertTrue(report.isClean());
            assertEquals("All clear — ready to archive", report.getSummary());
        }

        @Test
        void incomplete_change_has_multiple_findings() throws IOException {
            Path changeDir = createChangeDir("incomplete-change");
            // Missing proposal.md
            Files.writeString(changeDir.resolve("design.md"), "## Open Questions\n- What API?\n");
            Files.writeString(changeDir.resolve("tasks.md"), "- [x] 1.1 Done\n- [ ] 1.2 Not done");

            VerificationReport report = service.verify("incomplete-change");
            assertFalse(report.isClean());
            assertTrue(report.hasCritical()); // incomplete task
            assertTrue(report.getFindings(Dimension.COMPLETENESS).size() >= 2); // missing proposal + incomplete task
            assertTrue(report.getFindings(Dimension.COHERENCE).size() >= 1); // open questions
        }
    }
}
