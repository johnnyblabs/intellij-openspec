package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.toolwindow.OpenSpecConsolePanel;
import com.johnnyblabs.openspec.toolwindow.OpenSpecConsoleService;
import com.johnnyblabs.openspec.util.CliOutputParser;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.util.OpenSpecNotifier;
import com.johnnyblabs.openspec.validation.BuiltInValidator;
import com.johnnyblabs.openspec.validation.ValidationRelease;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Validates the OpenSpec project structure, specs, and changes.
 *
 * <p><b>Strategy: Built-in always + CLI enhancement.</b> Validate is a read
 * operation. The built-in validator always runs first, checking config, spec
 * format (titles, RFC 2119 keywords, scenarios), and change completeness.
 * If the CLI is available, its validation output is merged with the built-in
 * results — the CLI may catch additional issues (custom rules, schema
 * extensions) that the built-in validator doesn't cover.</p>
 *
 * <p><b>Value-add when CLI is present:</b> CLI validation can enforce custom
 * rules defined in {@code config.yaml}, validate against newer schema versions
 * before the plugin is updated, and check cross-references between specs and
 * changes that require full-graph analysis.</p>
 *
 * <p><b>Scoping.</b> The main-menu invocation always validates the whole project.
 * {@link OpenSpecValidateFromProjectViewAction} reuses {@link #runValidation} with a
 * {@link ValidateTarget} resolved from the Project-View selection, so the same
 * built-in+CLI merge pipeline runs scoped to a single change or spec.</p>
 */
public class OpenSpecValidateAction extends OpenSpecBaseAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        runValidation(project, ValidateTarget.wholeProject());
    }

    /**
     * Runs Validate for one change, reporting where Validate always reports. The Change Deltas pane's
     * "Show issues" link uses this, so the link and the pane's line come from the same run.
     */
    public static void validateChange(Project project, String changeName) {
        new OpenSpecValidateAction().runValidation(project, ValidateTarget.change(changeName));
    }

    /** The CLI arguments Validate uses for one change, which the Change Deltas pane runs for its line. */
    public static com.johnnyblabs.openspec.util.CliArgs changeCliArgs(String changeName) {
        return cliArgs(ValidateTarget.change(changeName));
    }

    /**
     * Runs the built-in-plus-CLI validate pipeline in a background task, scoped to
     * {@code target}. {@link ValidateTarget.Kind#WHOLE_PROJECT} reproduces the classic
     * whole-project behavior ({@code validateAll()} + {@code validate --all --json});
     * {@code SPEC}/{@code CHANGE} run the built-in single-target validation always, plus
     * the CLI's {@code validate <id> --type spec|change --json} when available, merged.
     */
    protected void runValidation(Project project, ValidateTarget target) {
        new Task.Backgroundable(project, "Validating OpenSpec " + describeTarget(target), true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                BuiltInValidator validator = project.getService(BuiltInValidator.class);
                CliDetectionService detection = project.getService(CliDetectionService.class);
                ValidationResult finalResult;
                if (detection != null && detection.isAvailable()) {
                    finalResult = cliOrFallback(project, validator, target,
                            () -> CliRunner.run(project, cliArgs(target)));
                } else {
                    // No CLI available — the built-in validator is the full fallback verdict.
                    finalResult = followedFallback(project, validator, target);
                }

                ValidationResult result = finalResult;
                // Dropped if the project closed while validation ran: the results have nowhere to go.
                ApplicationManager.getApplication().invokeLater(() -> showValidationResults(project, result, target),
                        com.intellij.openapi.application.ModalityState.defaultModalityState(), project.getDisposed());
            }
        }.queue();
    }

    /**
     * Runs the CLI validation and merges it with the built-in result, or falls back to the full built-in
     * validator (with the per-run strict flip) when the CLI run throws, or answers with anything but a verdict (an
     * error response, unreadable JSON, a response without items) ({@link CliOutputParser.CliErrorResponseException}) — never a blind pass.
     * The exception is a 1.16+ configuration error response ({@link CliOutputParser.CliConfigErrorException}): the
     * CLI failed the run on a broken {@code config.yaml}, so that failure is the result ({@link #configErrorResult}).
     * Package-private so tests can drive the routing with a captured CLI result.
     */
    static ValidationResult cliOrFallback(Project project, BuiltInValidator validator, ValidateTarget target,
                                          java.util.concurrent.Callable<CliRunner.CliResult> cli) {
        try {
            // Every run passes --json, so the output is read as JSON whatever comes before it; output that is not a
            // verdict (an error envelope, malformed or truncated JSON, no items) throws and falls back below.
            CliRunner.CliResult run = cli.call();
            ValidationResult cliValidation = CliOutputParser.parseJsonOutput(run);
            // The CLI verdict is already strict-aware (cliArgs passed --strict when the
            // run is strict); config stays non-failing, so no fallback flip is needed here.
            String base = project.getBasePath();
            return combineWithCli(validator, target, cliValidation, CliOutputParser.readRoot(run),
                    base == null ? null : java.nio.file.Path.of(base),
                    ApplicationManager.getApplication().runReadAction((com.intellij.openapi.util.Computable<String>)
                            () -> com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project)));
        } catch (CliOutputParser.CliConfigErrorException configError) {
            // The CLI checked config.yaml before anything else and stopped, for every target and in strict mode
            // alike. It validated nothing else, so no built-in result is merged in.
            return configErrorResult(project, configError);
        } catch (Exception ex) {
            // CLI failed to run or rejected the run — fall back to the full built-in validator, never a
            // blind pass. Apply the per-run strict verdict flip to the fallback.
            return followedFallback(project, validator, target);
        }
    }

    /**
     * The built-in fallback verdict, with the release it follows read once: the same release decides which rules the run
     * applies and which of their warnings fail it under strict.
     */
    private static ValidationResult followedFallback(Project project, BuiltInValidator validator, ValidateTarget target) {
        String release = validator.release();
        ValidationResult result = validator.following(release, () -> builtInValidate(project, validator, target));
        return applyStrictFallbackVerdict(result, target.strict(), release);
    }

    /**
     * The failed result for a CLI configuration error response: one ERROR at the project's {@code config.yaml}
     * carrying the CLI's message and fix. The Change Deltas pane counts the same result
     * ({@link CliOutputParser.CliConfigErrorException#toResult}), so the pane and Validate agree.
     */
    public static ValidationResult configErrorResult(Project project, CliOutputParser.CliConfigErrorException error) {
        // Built from the base path rather than a VFS lookup: this runs in a background task, and the path only
        // feeds the issue (and its console link), which the console resolves on its own.
        String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
        return error.toResult((openspec != null ? openspec : "openspec") + "/config.yaml");
    }

    /**
     * Rules whose WARNING mirrors a warning the real OpenSpec CLI itself emits and fails on under
     * {@code --strict} — the ONLY WARNINGs that may flip the built-in strict fallback verdict.
     *
     * <p>Contains the missing-keyword rules ({@code spec-rfc-keywords}, {@code spec-rfc-keyword-in-header}):
     * OpenSpec 1.8 demoted the "requirement must contain SHALL/MUST" rule to a WARNING in default mode
     * for a body-carrying requirement, and reports that requirement {@code valid} in default but
     * {@code valid:false} under {@code --strict} — so the built-in strict fallback must flip on it too
     * (source-verified against the real 1.8.0 CLI parity corpus). Every OTHER built-in non-config
     * WARNING stays out: it is either a plugin-invented lint the CLI never emits
     * ({@code spec-title-required}, {@code change-artifact-missing}, {@code change-schema-incompatible},
     * {@code delta-removed-fields}) or a condition the CLI reports as an ERROR rather than a warning
     * ({@code delta-spec-sections}); flipping strict on any of those would make the plugin more
     * restrictive than the client it wraps. Add a rule here ONLY when it is source-verified that
     * {@code openspec validate --strict} emits an equivalent WARNING. An allow-list is deliberate: a
     * new rule then defaults to non-flipping (laxer — the safe direction for a never-more-restrictive
     * invariant) rather than flipping (stricter).
     */
    public static final Set<String> CLI_MIRRORING_STRICT_WARNINGS =
            Set.of("spec-rfc-keywords", "spec-rfc-keyword-in-header",
                    // OpenSpec's own warnings, failing --strict as captured (fixtures/cli/<v>/validator-rules/ resultStrict).
                    "spec-purpose-too-brief", "spec-purpose-placeholder", "delta-requirement-orphan");

    /**
     * Apply the per-run strict verdict flip to a built-in fallback result (used when the CLI is
     * absent or its run failed). Under strict, a WARNING fails the verdict only when its rule is in
     * {@link #CLI_MIRRORING_STRICT_WARNINGS} — a warning the real CLI itself emits and fails on under
     * {@code --strict} (currently the missing-keyword rules, per 1.8's demotion). The plugin's own lint
     * WARNINGs (which the CLI never emits) stay out, so the fallback is never more restrictive than the
     * client it wraps. {@code config.yaml} guidance likewise never fails (config rows are
     * display-only; those rules were never in the set). Issues are NOT re-severity-ed — a warning
     * stays a WARNING; only the top-level verdict flips. {@code public} so a parity test can drive the
     * real verdict logic without shelling out (mirrors {@link #combineWithCli}).
     */
    public static ValidationResult applyStrictFallbackVerdict(ValidationResult result, boolean strict) {
        return applyStrictFallbackVerdict(result, strict, CLI_MIRRORING_STRICT_WARNINGS);
    }

    /**
     * The strict flip for a fallback that followed CLI {@code release}: the warnings that release itself emits and
     * fails on under {@code --strict} ({@link #strictWarnings}).
     */
    public static ValidationResult applyStrictFallbackVerdict(ValidationResult result, boolean strict,
                                                              @org.jetbrains.annotations.Nullable String release) {
        return applyStrictFallbackVerdict(result, strict, strictWarnings(release));
    }

    /**
     * The built-in warnings that CLI {@code release} fails on under {@code --strict}: the missing-keyword rules on
     * every release ({@link #CLI_MIRRORING_STRICT_WARNINGS}), long requirements from 1.14.1, scenario steps from 1.16.0
     * and MODIFIED growth from 2.1.1. A {@code null} or unreadable release adds none of the gated ones.
     */
    public static Set<String> strictWarnings(@org.jetbrains.annotations.Nullable String release) {
        java.util.Set<String> rules = new java.util.LinkedHashSet<>(CLI_MIRRORING_STRICT_WARNINGS);
        if (ValidationRelease.has(release, ValidationRelease.TOO_LONG)) rules.add("spec-requirement-too-long");
        if (ValidationRelease.has(release, ValidationRelease.SCENARIO_STEPS)) rules.add("spec-scenario-steps");
        if (ValidationRelease.has(release, ValidationRelease.MODIFIED_GROWTH)) rules.add("delta-modified-too-long");
        return java.util.Set.copyOf(rules);
    }

    /**
     * Overload taking the flip-rule set explicitly. Production always calls the two-arg form
     * ({@link #CLI_MIRRORING_STRICT_WARNINGS}); this seam lets a test drive the flip logic against an
     * arbitrary rule set — verdict flip, issues preserved, source preserved, no re-severity —
     * independent of the production set's current membership. Package-private for tests.
     */
    static ValidationResult applyStrictFallbackVerdict(ValidationResult result, boolean strict,
                                                       Set<String> flipRules) {
        if (!strict || !result.passed()) {
            return result; // not strict, or already failing on an ERROR — nothing to flip
        }
        boolean strictPassed = result.issues().stream().noneMatch(i ->
                i.severity() == ValidationIssue.Severity.WARNING
                        && i.rule() != null && flipRules.contains(i.rule()));
        return strictPassed ? result
                : new ValidationResult(false, result.issues(), result.source());
    }

    /**
     * Combine a successful CLI verdict with the built-in validator, CLI-authoritative.
     *
     * <p>The CLI is authoritative for the artifacts it validates (specs, change deltas) — the built-in
     * validator must not red a clean CLI. For a whole-project run the built-in validator still owns
     * {@code config.yaml} content (the CLI's {@code validate} only checks, from 1.16, that the file can be read and
     * parsed, and from 2.3 checks its {@code lifecycle:} block, whose issues are moved to the config file by
     * {@link com.johnnyblabs.openspec.root.LifecycleConfigLocator}), so the verdict combines the CLI result with the
     * built-in config-only result. For a single spec/change target there is no config
     * component, so the CLI verdict stands alone.
     *
     * <p>Exposed (static, no side effects beyond reading config) so a test can inject a
     * fixture-derived or synthetic {@code cliValidation} and assert the combine without shelling out
     * to the real CLI.
     */
    public static ValidationResult combineWithCli(BuiltInValidator validator, ValidateTarget target,
                                                  ValidationResult cliValidation,
                                                  CliOutputParser.@Nullable ValidateRoot root,
                                                  java.nio.file.@Nullable Path basePath, @Nullable String openspecPath) {
        if (target.isWholeProject()) {
            // Only validate --all carries the lifecycle config item (CLI 2.3+): point its issues at the config file
            // the CLI read, so they group with the built-in config check's when it is the same file.
            ValidationResult located = com.johnnyblabs.openspec.root.LifecycleConfigLocator.locate(cliValidation, root,
                    basePath, openspecPath);
            ValidationResult configResult = validator.validateConfig();
            return ValidationResult.mergeCliAuthoritative(located, configResult);
        }
        return cliValidation;
    }

    /** Built-in validation scoped to the target. Package-private for routing tests. */
    static ValidationResult builtInValidate(Project project, BuiltInValidator validator,
                                            ValidateTarget target) {
        switch (target.kind()) {
            case CHANGE:
                return validator.validateChange(target.id());
            case SPEC: {
                List<ValidationIssue> issues = new ArrayList<>();
                VirtualFile specsDir = OpenSpecFileUtil.getSpecsDir(project);
                if (specsDir != null) {
                    VirtualFile capDir = specsDir.findChild(target.id());
                    if (capDir != null) {
                        VirtualFile specFile = capDir.findChild("spec.md");
                        if (specFile != null) {
                            validator.validateSpecFilePublic(specFile, issues);
                        }
                    }
                }
                boolean passed = issues.stream()
                        .noneMatch(i -> i.severity() == ValidationIssue.Severity.ERROR);
                return new ValidationResult(passed, issues, "built-in");
            }
            case WHOLE_PROJECT:
            default:
                return validator.validateAll();
        }
    }

    /** CLI argument vector for the target's validate invocation. Package-private for tests. */
    static com.johnnyblabs.openspec.util.CliArgs cliArgs(ValidateTarget target) {
        // Per-run strict maps to the CLI's own --strict (warnings count as failures). The verdict is
        // then read from each item's `valid` field, which the CLI computes under --strict.
        return target.isWholeProject()
                ? com.johnnyblabs.openspec.util.CliCommands.validateAll(target.strict())
                : com.johnnyblabs.openspec.util.CliCommands.validateItem(target.id(), target.cliType(), target.strict());
    }

    /** The command string echoed to the console: exactly what {@link #cliArgs} runs. Package-private for tests. */
    static String commandLine(ValidateTarget target) {
        return cliArgs(target).display();
    }

    /** Human label for the scoped target, used in the task title and console/notification text. */
    private static String describeTarget(ValidateTarget target) {
        return switch (target.kind()) {
            case SPEC -> "Spec `" + target.id() + "`";
            case CHANGE -> "Change `" + target.id() + "`";
            case WHOLE_PROJECT -> "whole project";
        };
    }

    /**
     * The at-a-glance balloon summary body. Pure and package-private so the strict disclosure is
     * headlessly unit-testable. Preserves the `passed (` / `failed (` tokens the uiSmoke journeys and
     * screenshot tour assert on; a strict, warnings-only failure appends the explanation AFTER the
     * paren group (never inside it), so those tokens stay intact.
     */
    static String summaryText(String scope, ValidationResult result, boolean strict) {
        if (result.passed()) {
            return scope + " passed (" + ValidationConsoleFormatter.count(result.warningCount(), "warning") + ")";
        }
        String body = scope + " failed (" + ValidationConsoleFormatter.count(result.errorCount(), "error") + ", "
                + ValidationConsoleFormatter.count(result.warningCount(), "warning") + ")";
        if (strict && result.errorCount() == 0) {
            body += " — strict: warnings count as failures";
        }
        return body;
    }

    private void showValidationResults(Project project, ValidationResult result, ValidateTarget target) {
        String scope = describeTarget(target);

        // The at-a-glance balloon stays the summary surface — it never enumerates issues. A strict run
        // discloses itself: the title carries "(strict)", so the mode is never silent. The summary body
        // (built by the pure summaryText helper) preserves the `passed (`/`failed (` tokens the uiSmoke
        // journeys + screenshot tour assert on.
        String title = target.strict() ? "Validate (strict)" : "Validate";
        OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_VALIDATION, title,
                summaryText(scope, result, target.strict()),
                result.passed() ? com.intellij.notification.NotificationType.INFORMATION
                        : com.intellij.notification.NotificationType.ERROR);

        // The console is the detailed, navigable surface: grouped by file, per-severity
        // colored, with clickable file:line links for resolvable paths.
        renderToConsole(project, ValidationConsoleFormatter.forProject(project, result, scope), target);
    }

    /**
     * Walks the pure {@link ValidationConsoleFormatter.RenderPlan} onto the console, printing
     * each segment through the panel's typed helpers. Runs on the EDT (the caller's
     * {@code invokeLater} continuation); file resolution inside {@code printFileHyperlink} is a
     * VFS cache lookup, so no off-EDT pre-resolve is needed.
     */
    private void renderToConsole(Project project, ValidationConsoleFormatter.RenderPlan plan,
                                 ValidateTarget target) {
        OpenSpecConsoleService consoleService = project.getService(OpenSpecConsoleService.class);
        OpenSpecConsolePanel console = consoleService != null ? consoleService.getAndActivate() : null;

        if (console == null) {
            OpenSpecNotifier.notify(project, OpenSpecNotifier.GROUP_VALIDATION, "Validate",
                    "Validation " + (plan.passed() ? "passed" : "failed"),
                    plan.passed() ? com.intellij.notification.NotificationType.INFORMATION
                            : com.intellij.notification.NotificationType.ERROR);
            return;
        }

        console.clear();
        console.printCommand(commandLine(target));

        // Thin executor: the link-vs-plain and severity-color decisions live in the pure,
        // headless-testable ValidationConsoleFormatter.toRenderOps; here we only emit each op.
        for (ValidationConsoleFormatter.RenderOp op : ValidationConsoleFormatter.toRenderOps(plan)) {
            if (op.hyperlink()) {
                if (op.severity() != null) {
                    console.printFileHyperlink(project, op.path(), op.oneBasedLine(),
                            op.text(), op.severity());
                } else {
                    console.printFileHyperlink(project, op.path(), op.oneBasedLine(),
                            op.text(), com.intellij.execution.ui.ConsoleViewContentType.NORMAL_OUTPUT);
                }
            } else if (op.severity() != null) {
                console.printSeverity(op.severity(), op.text());
            } else {
                console.printOutput(op.text());
            }
        }
    }
}
