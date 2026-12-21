package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.coordination.CoordinationService;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.ExploreContextService;
import com.johnnyblabs.openspec.services.UpdatePreviewService;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Every OpenSpec CLI invocation the plugin makes, one builder each. The runner accepts only a {@link CliArgs}, and only
 * this class can build one, so every command line the plugin can send is listed here.
 * <p>
 * The version matrix test calls each builder with sampled parameters and resolves the result against every captured
 * release, so builders follow three rules, which a hygiene test enforces: parameters are {@code String} (possibly
 * {@code @Nullable}), {@code boolean} or {@code List<String>}; command words are literals; and a builder reads nothing
 * but its parameters. {@link OfferedOn} records the releases the calling service offers it on.
 */
public final class CliCommands {

    /** The plugin's supported CLI floor. */
    public static final String FLOOR = "1.3.0";

    /** The environment variable that stops the CLI prompting; the plugin runs it without a terminal. */
    static final String NON_INTERACTIVE = "OPEN_SPEC_INTERACTIVE";

    private CliCommands() {
    }

    // ---- project setup and update -------------------------------------------------------------------------------

    /** The environment variable CLI 2.1+ reads for an init's skills scope; earlier releases ignore it. */
    static final String SKILLS_SCOPE = "OPENSPEC_SKILLS_SCOPE";

    /**
     * {@code init --tools <ids>} with the project scope given through {@code OPENSPEC_SKILLS_SCOPE} alone:
     * {@code ids} is a comma list, {@code all} or {@code none}. The skills go into the project on every release from
     * 2.1.0, as every release before 2.1 put them (2.0 ignores the variable). Without {@code --scope}, CLI 2.4.1 doesn't
     * record {@code skillsScope: project} in the project's config: only the flag counts as choosing it for the team.
     */
    @OfferedOn
    public static CliArgs initInProject(String tools) {
        return CliArgs.command("init").flag("--tools", tools).env(SKILLS_SCOPE, "project");
    }

    /**
     * {@code init --tools <ids> --scope project}: the user chose to keep the skills in this project. From CLI 2.4.1 a
     * run that sets up a tool records {@code skillsScope: project} in the project's config and says so. {@code --scope}
     * is dropped below 2.1.0 (2.0 rejects it), where the environment value, which 2.1+ also reads, is all that's left.
     */
    @OfferedOn
    public static CliArgs initChoosingProjectScope(String tools) {
        return CliArgs.command("init").flag("--tools", tools).optional("--scope", "project").env(SKILLS_SCOPE, "project");
    }

    /**
     * {@code init --tools <ids>} with no scope, so CLI 2.1+ keeps the project where its skills already are: a project
     * that uses the machine's skills stays on the machine.
     */
    @OfferedOn
    public static CliArgs initKeepingScope(String tools) {
        return CliArgs.command("init").flag("--tools", tools);
    }

    @OfferedOn
    public static CliArgs update() {
        return CliArgs.command("update");
    }

    /** {@code update} with prompts turned off, for a run started from the update preview. */
    @OfferedOn
    public static CliArgs updateWithoutPrompts() {
        return CliArgs.command("update").env(NON_INTERACTIVE, "0");
    }


    /**
     * {@code update --force} with prompts turned off: discards edits to the machine-wide skills (CLI 2.4.1) and removes
     * legacy files without asking. Run only from the update preview's forced plan, after the user confirms.
     */
    @OfferedOn
    public static CliArgs updateDiscardingEdits() {
        return CliArgs.command("update").flag("--force").env(NON_INTERACTIVE, "0");
    }

    /** Whether {@code args} only plans ({@code --dry-run}), writing nothing. */
    public static boolean isDryRun(CliArgs args) {
        return args.requested().contains("--dry-run");
    }

    /** The read-only update plan, {@code update --dry-run [--force] --json}, with prompts turned off. */
    @OfferedOn(since = UpdatePreviewService.DRY_RUN_FLOOR)
    public static CliArgs updatePlan(boolean force) {
        CliArgs args = CliArgs.command("update").flag("--dry-run");
        if (force) args.flag("--force");
        return args.flag("--json").env(NON_INTERACTIVE, "0");
    }

    @OfferedOn
    public static CliArgs configList() {
        return CliArgs.command("config", "list").flag("--json");
    }

    @OfferedOn
    public static CliArgs configProfile(String profile) {
        return CliArgs.command("config", "profile").arg(profile);
    }

    // ---- changes and specs --------------------------------------------------------------------------------------

    @OfferedOn
    public static CliArgs validateAll(boolean strict) {
        CliArgs args = CliArgs.command("validate").flag("--all").flag("--json");
        if (strict) args.flag("--strict");
        return args;
    }

    /** {@code validate <id> --type <type> --json [--strict]}; {@code type} is {@code change} or {@code spec}. */
    @OfferedOn
    public static CliArgs validateItem(String id, String type, boolean strict) {
        CliArgs args = CliArgs.command("validate").arg(id).flag("--type", type).flag("--json");
        if (strict) args.flag("--strict");
        return args;
    }

    @OfferedOn
    public static CliArgs showChange(String name) {
        return CliArgs.command("show").arg(name).flag("--type", "change").flag("--json");
    }

    @OfferedOn(since = ChangeService.CLI_ARCHIVE_FLOOR)
    public static CliArgs archive(String change, boolean syncSpecs) {
        CliArgs args = CliArgs.command("archive").arg(change).flag("--yes").flag("--json");
        if (!syncSpecs) args.flag("--skip-specs");
        return args;
    }

    /**
     * The archive the plugin runs on a copy to learn the CLI's own merge ({@code CliArchiveMerge}): on every release,
     * with {@code --json} where the release has it (1.5+; before that the human output is read), and
     * {@code --no-validate} only when the release refused the change in validation.
     */
    @OfferedOn
    public static CliArgs archiveMerge(String change, boolean validate) {
        CliArgs args = CliArgs.command("archive").arg(change).flag("--yes").optional("--json");
        if (!validate) args.flag("--no-validate");
        return args;
    }

    /**
     * {@code new change <name> [--preset <preset> | --schema <schema>]}: with neither, the CLI's default (from 2.4.0 the
     * first linked preset, else the project's schema). {@code --preset} is from 2.4.0.
     */
    @OfferedOn
    public static CliArgs newChange(String name, ChangeCreation creation) {
        return withCreation(CliArgs.command("new", "change").arg(name), creation);
    }

    @OfferedOn
    public static CliArgs list() {
        return CliArgs.command("list");
    }

    /** {@code list --json}: every active change with its task counts ({@link ChangeListCounts}). */
    @OfferedOn
    public static CliArgs listChanges() {
        return CliArgs.command("list").flag("--json");
    }

    @OfferedOn(since = ExploreContextService.LIST_SPECS_FLOOR)
    public static CliArgs listSpecs() {
        return CliArgs.command("list").flag("--specs").flag("--json");
    }

    @OfferedOn
    public static CliArgs status(String change) {
        return CliArgs.command("status").flag("--change", change).flag("--json");
    }

    @OfferedOn
    public static CliArgs instructions(String artifact, String change) {
        return CliArgs.command("instructions").arg(artifact).flag("--change", change).flag("--json");
    }

    /**
     * {@code instructions create [--preset <preset> | --schema <schema>] --json}: the inputs, lifecycle actions included,
     * for creating a change as {@code new change} with the same {@code creation} would. From 2.4.0 only: 2.3.0 reads
     * {@code create} with {@code --schema} as an artifact.
     */
    @OfferedOn(since = OperationLifecycle.PRESET_FLOOR)
    public static CliArgs createInstructions(ChangeCreation creation) {
        return withCreation(CliArgs.command("instructions").arg("create"), creation).flag("--json");
    }

    /** {@code --preset <name>} or {@code --schema <name>} as {@code creation} says, or neither for the default. */
    private static CliArgs withCreation(CliArgs args, ChangeCreation creation) {
        return switch (creation) {
            case ChangeCreation.Default d -> args;
            case ChangeCreation.Preset p -> args.flag("--preset", p.name());
            case ChangeCreation.Schema s -> args.flag("--schema", s.name());
        };
    }

    // ---- schemas ------------------------------------------------------------------------------------------------

    @OfferedOn
    public static CliArgs schemas() {
        return CliArgs.command("schemas").flag("--json");
    }

    @OfferedOn
    public static CliArgs templates(String schema) {
        return CliArgs.command("templates").flag("--schema", schema).flag("--json");
    }

    @OfferedOn
    public static CliArgs schemaFork(String source, String name) {
        return CliArgs.command("schema", "fork").arg(source).arg(name).flag("--json");
    }

    /**
     * {@code schema init <name> --json --no-default [--description <text>] [--artifacts <ids>]}. {@code --no-default}
     * is always passed: there is no terminal to answer the CLI's "set as default?" question. A blank description and
     * an empty selection are left out.
     */
    @OfferedOn
    public static CliArgs schemaInit(String name, @Nullable String description, List<String> artifacts) {
        CliArgs args = CliArgs.command("schema", "init").arg(name).flag("--json").flag("--no-default");
        if (description != null && !description.isBlank()) args.flag("--description", description.trim());
        if (artifacts != null && !artifacts.isEmpty()) args.flag("--artifacts", String.join(",", artifacts));
        return args;
    }

    @OfferedOn
    public static CliArgs schemaValidate(String name) {
        return CliArgs.command("schema", "validate").arg(name).flag("--json");
    }

    @OfferedOn
    public static CliArgs schemaWhich(String name) {
        return CliArgs.command("schema", "which").arg(name).flag("--json");
    }

    // ---- 1.4 coordination: workspace, context-store, initiative ---------------------------------------------------

    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs workspaceList() {
        return CliArgs.command("workspace", "list").flag("--json");
    }

    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs workspaceSetup(String name) {
        return CliArgs.command("workspace", "setup").flag("--name", name).flag("--no-interactive");
    }

    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs contextStoreList() {
        return CliArgs.command("context-store", "list").flag("--json");
    }

    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs contextStoreDoctor(String id) {
        return CliArgs.command("context-store", "doctor").arg(id).flag("--json");
    }

    /** {@code context-store setup [id]}; a blank id lets the CLI choose. */
    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs contextStoreSetup(@Nullable String id) {
        CliArgs args = CliArgs.command("context-store", "setup");
        if (id != null && !id.isBlank()) args.arg(id);
        return args;
    }

    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs initiativeList() {
        return CliArgs.command("initiative", "list").flag("--json");
    }

    @OfferedOn(since = CoordinationService.COORDINATION_CLI_FLOOR, until = CoordinationService.COORDINATION_CLI_CEILING)
    public static CliArgs initiativeCreate(String id, String title) {
        return CliArgs.command("initiative", "create").arg(id).flag("--title", title);
    }

    // ---- 1.5+ stores and worksets -------------------------------------------------------------------------------

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs storeList() {
        return CliArgs.command("store", "list").flag("--json");
    }

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs storeDoctor(String id) {
        return CliArgs.command("store", "doctor").arg(id).flag("--json");
    }

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs storeSetup(String id, String path) {
        return CliArgs.command("store", "setup").arg(id).flag("--path", path).flag("--json");
    }

    /** {@code store register <path> [--yes] --json}: {@code --yes} lets the CLI create the store's identity file. */
    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs storeRegister(String path, boolean confirmIdentity) {
        CliArgs args = CliArgs.command("store", "register").arg(path);
        if (confirmIdentity) args.flag("--yes");
        return args.flag("--json");
    }

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs storeUnregister(String id) {
        return CliArgs.command("store", "unregister").arg(id).flag("--json");
    }

    /** {@code store remove <id> --yes --json}: deletes the store's local folder. */
    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs storeRemove(String id) {
        return CliArgs.command("store", "remove").arg(id).flag("--yes").flag("--json");
    }

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs worksetList() {
        return CliArgs.command("workset", "list").flag("--json");
    }

    /** {@code workset create <name> [--member <name=path>]... --json}. */
    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs worksetCreate(String name, List<String> members) {
        CliArgs args = CliArgs.command("workset", "create").arg(name);
        for (String member : members) args.flag("--member", member);
        return args.flag("--json");
    }

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs worksetRemove(String name) {
        return CliArgs.command("workset", "remove").arg(name).flag("--yes").flag("--json");
    }

    @OfferedOn(since = CoordinationService.STORE_CLI_FLOOR)
    public static CliArgs doctorStore(String id) {
        return CliArgs.command("doctor").flag("--store", id).flag("--json");
    }

    /** The configured lifecycle actions by hook (read-only; runs nothing), for the tool window's view. */
    @OfferedOn(since = LifecycleActions.CLI_FLOOR)
    public static CliArgs lifecycleActions() {
        return CliArgs.command("lifecycle", "actions").flag("--json");
    }

    /** The interactive {@code update} a terminal hand-off types, where the CLI can ask (see {@code OpenSpecTerminalLauncher.handOff}). */
    public static String[] updateInTerminal() {
        return new String[]{"update"};
    }

    /**
     * The interactive {@code init} a terminal hand-off types after the global-skill guard: {@code init --scope global},
     * with no {@code --tools}, so the CLI can ask about the edited skills as its guard message advises, and no
     * {@code --force}. The guard stops only a run that resolved the machine-wide skills; without {@code --scope}, a
     * terminal run with no tools named lets the detected tools choose, and one with no machine-wide skills (Eve) moves
     * it to the project, past the guard (2.4.1 {@code resolveSkillScope}; {@code update-guard/init-terminal-*}).
     */
    public static String[] initInTerminal() {
        return new String[]{"init", "--scope", "global"};
    }

    /** The interactive workflow picker a terminal hand-off types: {@code config profile} with no preset. */
    public static String[] pickWorkflowsInTerminal() {
        return new String[]{"config", "profile"};
    }
}
