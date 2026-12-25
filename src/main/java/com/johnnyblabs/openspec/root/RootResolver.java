package com.johnnyblabs.openspec.root;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.coordination.CoordinationService;
import com.johnnyblabs.openspec.coordination.StoreEntry;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.validation.ValidationRelease;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Resolves a project's OpenSpec root from files on disk, the way the CLI's {@code resolveOpenSpecRoot} does
 * ({@code dist/core/root-selection.js}, unchanged from 1.16.0 through 2.2.0; the order is the same since 1.7.0):
 * <ol>
 *   <li>Walk up from the start directory to the nearest {@code openspec/} that qualifies: one with a planning shape
 *       ({@code specs/} or {@code changes/} as a directory that isn't itself a store) or a config file.</li>
 *   <li>A planning shape is the root ({@code nearest}); a {@code store:} pointer beside it is ignored with a
 *       warning. Otherwise a malformed pointer is a problem, a valid one resolves the store ({@code declared}), and
 *       no pointer leaves the config-only directory as the root ({@code nearest}).</li>
 *   <li>With nothing qualifying, the global {@code defaultStore} resolves ({@code global_default}).</li>
 *   <li>Otherwise there is no root. The CLI's "stores registered but no root" error is not a problem here: the
 *       plugin offers to set the project up instead.</li>
 * </ol>
 * A store resolves only when it is registered, its {@code .openspec-store/store.yaml} names the same id, and its
 * {@code openspec/} directory is healthy. Pointers apply from CLI 1.5.0 and the default store from 1.7.0, judged
 * against the release the plugin follows. From 2.4.0 a pointer may be a map, {@code {id, checkout}}, and
 * {@code checkout: dedicated} resolves through the project's binding file instead of the registry
 * ({@code root-selection.js} {@code resolveDedicatedStoreRoot}, {@code store/binding.js}).
 *
 * <p>Pure apart from {@link Inputs#host}, which reads the CLI's environment for its global config ({@code GlobalConfigPaths}); no CLI. Contract-tested against captured {@code context --json} runs.
 */
public final class RootResolver {

    public static final String OPENSPEC_DIR = "openspec";
    /** A {@code store:} pointer in a project config applies from here. */
    public static final String STORE_POINTER = "1.5.0";
    /** The global {@code defaultStore} applies from here. */
    public static final String DEFAULT_STORE = "1.7.0";

    public static final String STORE_METADATA = ".openspec-store/store.yaml";
    /**
     * From here a store's {@code openspec/} needs only a config: {@code specs/}, {@code changes/} and, when
     * {@code changes/} is a folder, {@code changes/archive/} are refused only when they aren't folders (1.6.0
     * {@code dist/core/openspec-root.js} {@code inspectOptionalPlanningDirectory}). Before it all three must be folders.
     */
    public static final String PLANNING_FOLDERS_OPTIONAL = "1.6.0";
    /** The store map form and dedicated checkouts apply from here. */
    public static final String STORE_CHECKOUTS = "2.4.0";
    /** The CLI's local state under {@code openspec/} (upstream's {@code getLocalStateDir}); never planning. */
    public static final String LOCAL_STATE_DIR = ".local";
    static final String BINDING_FILE = "store-checkout.yaml";

    /** Where the machine-wide inputs live, and the release whose rules apply. */
    public record Inputs(Path globalConfigFile, CoordinationPaths dataPaths, @Nullable String followedRelease) {
        public static Inputs host(@Nullable String followedRelease) {
            return host(followedRelease, null);
        }

        /** {@link #host(String)} for a CLI run in {@code cwd} (the project), where a relative config folder resolves. */
        public static Inputs host(@Nullable String followedRelease, @Nullable Path cwd) {
            // One environment for both: the CLI run in cwd reads its config and its data dir from the same one.
            com.johnnyblabs.openspec.services.CliMachineEnvironment machine =
                    com.johnnyblabs.openspec.services.CliMachineEnvironment.current(cwd);
            return new Inputs(GlobalConfigPaths.configFile(machine), CoordinationPaths.of(machine), followedRelease);
        }
    }

    private RootResolver() {
    }

    public static RootResolution resolve(Path start, Inputs inputs) {
        boolean pointers = has(inputs.followedRelease(), STORE_POINTER);
        Path from = canonical(start);
        Path nearest = findQualifying(from, inputs.followedRelease());
        if (nearest != null) {
            return resolveNearest(nearest, from, inputs, pointers);
        }
        if (has(inputs.followedRelease(), DEFAULT_STORE)) {
            String defaultStore = readDefaultStore(inputs.globalConfigFile());
            if (defaultStore != null) {
                return resolveDefault(defaultStore, inputs);
            }
        }
        return RootResolution.none();
    }

    // ---- The walk -------------------------------------------------------------------------------------------------

    /** {@link #findQualifying}, for callers outside the package. */
    public static @Nullable Path qualifyingRoot(Path start, @Nullable String release) {
        return findQualifying(start, release);
    }

    /** The nearest directory, from {@code start} upward, whose {@code openspec/} qualifies. */
    static @Nullable Path findQualifying(Path start, @Nullable String release) {
        for (Path dir = start; dir != null; dir = dir.getParent()) {
            Path openspec = dir.resolve(OPENSPEC_DIR);
            if (Files.isDirectory(openspec) && (hasPlanningShape(openspec, release) || configFile(dir) != null)) {
                return dir;
            }
        }
        return null;
    }

    /** {@link #hasPlanningShape}, for callers outside the package. */
    public static boolean planningShape(Path openspecDir, @Nullable String release) {
        return hasPlanningShape(openspecDir, release);
    }

    /**
     * {@code specs/} or {@code changes/} is a directory, and, from 1.13.1, not a store kept at that path
     * ({@code project-config.js} {@code isPlanningDirectorySync}; {@code isDirectorySync} before).
     */
    static boolean hasPlanningShape(Path openspecDir, @Nullable String release) {
        return isPlanningDir(openspecDir.resolve("specs"), release) || isPlanningDir(openspecDir.resolve("changes"), release);
    }

    private static boolean isPlanningDir(Path dir, @Nullable String release) {
        return Files.isDirectory(dir) && !(excludesStoreFolders(release) && Files.exists(dir.resolve(STORE_METADATA)));
    }

    /** From this release a {@code specs/} or {@code changes/} folder holding store metadata isn't planning. */
    public static final String STORE_FOLDERS_EXCLUDED = "1.13.1";

    /**
     * Whether {@code release} excludes store folders from planning. With no release (a CLI whose version can't be
     * read), no: like the store sources, nothing store-related applies and the root stays local.
     */
    public static boolean excludesStoreFolders(@Nullable String release) {
        return has(release, STORE_FOLDERS_EXCLUDED);
    }

    /** {@code projectRoot}'s {@code openspec/config.yaml}, else {@code config.yml}, or null: {@link #configFile}, for callers outside the package. */
    public static @Nullable Path configFileOf(Path projectRoot) {
        return configFile(projectRoot);
    }

    static @Nullable Path configFile(Path projectRoot) {
        Path yaml = projectRoot.resolve(OPENSPEC_DIR).resolve("config.yaml");
        if (Files.exists(yaml)) return yaml;
        Path yml = projectRoot.resolve(OPENSPEC_DIR).resolve("config.yml");
        return Files.exists(yml) ? yml : null;
    }

    private static RootResolution resolveNearest(Path nearest, Path start, Inputs inputs, boolean pointers) {
        Pointer pointer = pointers ? readPointer(configFile(nearest), inputs.followedRelease()) : Pointer.NONE;
        if (hasPlanningShape(nearest.resolve(OPENSPEC_DIR), inputs.followedRelease())) {
            // Read but not followed. A value the release refuses is dropped with readProjectConfig's warning; a config
            // it can't parse at all is reported as unreadable instead, so it isn't a refused pointer.
            if (pointer.value() != null) {
                return new RootResolution(nearest, RootResolution.Source.NEAREST, null, null,
                        "Warning: " + ignoredDeclaration(pointer.file().toString(), pointer.value()), pointer.value());
            }
            if (pointer.malformed() != null && !UNPARSEABLE.equals(pointer.malformed())) {
                return new RootResolution(nearest, RootResolution.Source.NEAREST, null, null,
                        "Warning: " + invalidStoreField(pointer.file().toString(), inputs.followedRelease()), null,
                        null, null, pointerProblem(pointer.malformed(), inputs.followedRelease()));
            }
            return new RootResolution(nearest, RootResolution.Source.NEAREST, null, null, null);
        }
        if (pointer.malformed() != null) {
            return RootResolution.problem(new RootResolution.Problem("invalid_store_pointer",
                    "Invalid store declaration in " + pointer.file() + ": "
                            + pointerProblem(pointer.malformed(), inputs.followedRelease()) + ".",
                    pointerFix(pointer.malformed(), pointer.file())));
        }
        if (pointer.value() == null) {
            return new RootResolution(nearest, RootResolution.Source.NEAREST, null, null, null);
        }
        if (DEDICATED.equals(pointer.checkout())) {
            return resolveDedicated(nearest, pointer.value(), start, inputs, pointer.file());
        }
        return resolveStore(pointer.value(), RootResolution.Source.DECLARED, inputs, pointer.file());
    }

    /** {@code root-selection.js}'s warning for a pointer read beside a planning tree, without its prefix. */
    public static String ignoredDeclaration(String file, String storeId) {
        return file + " declares store '" + storeId + "', but this directory is a real OpenSpec root; the declaration"
                + " is ignored.";
    }

    /**
     * {@code project-config.js} {@code readProjectConfig}'s warning for a {@code store:} value the release refuses,
     * without its prefix. From 2.4.0 one wording covers every refused value, a bad map included.
     */
    public static String invalidStoreField(String file, @Nullable String release) {
        return "ignoring invalid store: field in " + file + (has(release, STORE_CHECKOUTS)
                ? " (must be a store id, or a map with id and checkout)." : " (must be a single store id string).");
    }

    /** A config's {@code store:} key as a release reads it: the id it accepts, or else that it refuses the value. */
    public record StoreKey(@Nullable String acceptedId, boolean refused) {
    }

    /**
     * {@code text}'s {@code store:} key as {@code release} reads it, or {@code null} when it has none or the release
     * can't parse the config (reported as unreadable, not as a refused pointer). For callers holding the text.
     */
    public static @Nullable StoreKey storeKey(String text, @Nullable String release) {
        Pointer p = parsePointer(text, null, release);
        if (p.value() != null) return new StoreKey(p.value(), false);
        if (p.malformed() != null && !UNPARSEABLE.equals(p.malformed())) return new StoreKey(null, true);
        return null;
    }

    /** {@code project-config.js} {@code storePointerProblem}: 2.4.0 rewords {@code non_string} for the map form. */
    static String pointerProblem(String reason, @Nullable String release) {
        return switch (reason) {
            case UNPARSEABLE -> "the config file could not be read as YAML";
            case INVALID_MAP -> "a store map needs an id, and may only add checkout set to 'shared' or 'dedicated'";
            default -> has(release, STORE_CHECKOUTS) ? "the store key must be a store id, or a map with id and checkout"
                    : "the store key must be a single store id string";
        };
    }

    /** {@code project-config.js} {@code storePointerFix} (2.4.0; the same words for the older reasons before). */
    static String pointerFix(String reason, Path file) {
        return switch (reason) {
            case UNPARSEABLE -> "Fix the YAML syntax in " + file + ".";
            case INVALID_MAP -> "Edit " + file
                    + " so store is an id, or a map with id and an optional checkout ('shared' or 'dedicated').";
            default -> "Edit " + file + " so the store key is a registered store id, or remove it.";
        };
    }

    // ---- Dedicated checkouts (2.4.0) ------------------------------------------------------------------------------

    static final String DEDICATED = "dedicated";
    static final String SHARED = "shared";
    static final String BINDING_INVALID_FIX = "Stop and tell the user. Do not create a replacement checkout: the old one"
            + " may hold uncommitted planning work. Once they confirm, run openspec store unbind, then openspec store"
            + " bind <path>.";
    static final String NESTED_FIX = "Bring openspec/config.yaml into this checkout (for example by updating its branch),"
            + " then rerun.";

    /** The binding file of a project directory ({@code getStoreCheckoutBindingPath}). */
    public static Path bindingFile(Path projectRoot) {
        return projectRoot.resolve(OPENSPEC_DIR).resolve(LOCAL_STATE_DIR).resolve(BINDING_FILE);
    }

    /**
     * {@code resolveDedicatedStoreRoot}: the store id, then a nested Git checkout, then the binding, then the bound
     * checkout. Only the id's problem names the declaring file: the others carry a recovery and pass through.
     */
    private static RootResolution resolveDedicated(Path projectRoot, String id, Path start, Inputs inputs,
                                                   Path declaredIn) {
        RootResolution.Problem idProblem = storeIdProblem(id);
        if (idProblem != null) {
            return RootResolution.dedicatedProblem(origin(idProblem, id, declaredIn), projectRoot);
        }
        Path nested = nestedGitCheckout(start, projectRoot);
        if (nested != null) {
            return RootResolution.dedicatedProblem(new RootResolution.Problem("store_checkout_project_mismatch",
                    String.format("%s is a separate Git checkout inside %s and has no openspec/config.yaml of its own."
                            + " The store checkout bound to %s belongs to that directory, not this one.",
                            nested, projectRoot, projectRoot), NESTED_FIX, id, RootResolution.Problem.USER), projectRoot);
        }
        Path file = bindingFile(projectRoot);
        Binding binding = readBinding(file);
        if (binding.none()) {
            return RootResolution.dedicatedProblem(unbound(projectRoot, id, inputs), projectRoot);
        }
        String problem;
        if (binding.unreadable() != null) {
            problem = "the binding file " + file + " cannot be read (" + binding.unreadable() + ").";
        } else if (!id.equals(binding.store())) {
            problem = "the binding is for store '" + binding.store() + "', but this project declares '" + id + "'.";
        } else if (!projectRoot.toString().equals(binding.project())) {
            // A string comparison, as upstream's: a path that differs only in case or a separator is another project.
            problem = "the binding was made for " + binding.project() + ". This directory looks copied or moved.";
        } else {
            Checkout checkout = checkStoreCheckout(id, binding.path(), start);
            if (checkout.root() != null) {
                return new RootResolution(checkout.root(), RootResolution.Source.DECLARED, id, null, null, null,
                        file, projectRoot);
            }
            problem = checkout.problem();
        }
        return RootResolution.dedicatedProblem(new RootResolution.Problem("store_checkout_binding_invalid",
                "This project's store checkout is unavailable: " + problem, BINDING_INVALID_FIX, id,
                RootResolution.Problem.USER), projectRoot);
    }

    /** No binding: the agent may create a checkout. The registered checkout is only a hint for where to start. */
    private static RootResolution.Problem unbound(Path projectRoot, String id, Inputs inputs) {
        Registered registered = readRegisteredCheckout(id, inputs.dataPaths());
        String base = registered == null ? ""
                : " You can base it on the registered checkout at " + registered.path()
                + (registered.remote() != null ? " (remote: " + registered.remote() + ")" : "")
                + ", but that checkout itself cannot be bound.";
        Path clone = projectRoot.resolve(OPENSPEC_DIR).resolve(LOCAL_STATE_DIR).resolve(id);
        String fix = String.format("Create a new, separate checkout of the %s repository for this directory.%s Do not"
                + " reuse a checkout that already exists unless the user named it. If the user or project has not said"
                + " where to put it, or you cannot write outside this project, clone it into %s (Git ignores that folder"
                + " once bound). Then run: openspec store bind <new-path>. If you cannot create it, stop and tell the"
                + " user.", id, base, clone);
        return new RootResolution.Problem("store_checkout_unbound", "This project needs its own checkout of '" + id + "'.",
                fix, id, RootResolution.Problem.AGENT);
    }

    /** {@code findNestedGitCheckoutSync}: a {@code .git} entry (file or folder) from {@code start} up to, not at, the root. */
    static @Nullable Path nestedGitCheckout(Path start, Path projectRoot) {
        for (Path dir = start; dir != null && !dir.equals(projectRoot); dir = dir.getParent()) {
            if (Files.exists(dir.resolve(".git"))) return dir;
        }
        return null;
    }

    /** A binding as {@code readStoreCheckoutBindingSync} reads it: none, unreadable (with why), or its three fields. */
    record Binding(boolean none, @Nullable String unreadable, @Nullable String store, @Nullable String path,
                   @Nullable String project) {
        static final Binding NONE = new Binding(true, null, null, null, null);

        static Binding unreadable(String why) {
            return new Binding(false, why, null, null, null);
        }
    }

    static Binding readBinding(Path file) {
        // ENOENT and ENOTDIR (openspec/.local is a file) are "no binding"; anything else, such as a .local the user
        // can't read, is unreadable, as the CLI's read fails with EACCES. notExists is false when access is denied.
        Path local = file.getParent();
        if (Files.isRegularFile(local)) return Binding.NONE;
        if (Files.notExists(file)) return Binding.NONE;
        if (Files.isDirectory(file)) return Binding.unreadable("EISDIR: illegal operation on a directory, read");
        String text;
        try {
            text = Files.readString(file);
        } catch (java.nio.file.NoSuchFileException e) {
            return Binding.NONE;
        } catch (java.nio.file.AccessDeniedException e) {
            return Binding.unreadable("EACCES: permission denied, open '" + file + "'");
        } catch (IOException | RuntimeException e) {
            return Binding.unreadable(String.valueOf(e.getMessage()));
        }
        Object raw;
        try {
            raw = com.johnnyblabs.openspec.util.CliYaml.load(text);
        } catch (RuntimeException e) {
            // CliYaml gives the parser's first line, as the CLI's message carries one.
            return Binding.unreadable(String.valueOf(e.getMessage()));
        }
        if (!(raw instanceof Map<?, ?> map) || nonEmpty(map.get("store")) == null || nonEmpty(map.get("path")) == null
                || nonEmpty(map.get("project")) == null) {
            return Binding.unreadable("it needs store, path, and project");
        }
        return new Binding(false, null, nonEmpty(map.get("store")), nonEmpty(map.get("path")),
                nonEmpty(map.get("project")));
    }

    private static String normalizedJoin(String written) {
        try {
            return Path.of(written).resolve(".openspec-store").resolve("store.yaml").normalize().toString();
        } catch (InvalidPathException e) {
            return written + java.io.File.separator + ".openspec-store" + java.io.File.separator + "store.yaml";
        }
    }

    private static @Nullable String nonEmpty(@Nullable Object value) {
        return value instanceof String s && !s.isEmpty() ? s : null;
    }

    /** A checked checkout: its canonical root, or why it can't be used. */
    record Checkout(@Nullable Path root, @Nullable String problem) {
    }

    /**
     * {@code checkStoreCheckout}: the checkout exists, has this store's metadata and a healthy root. The path is
     * reported as written; a relative one resolves from {@code start}, where the plugin's CLI runs begin.
     */
    static Checkout checkStoreCheckout(String id, String written, Path start) {
        Path checkout;
        try {
            checkout = start.resolve(written);
        } catch (InvalidPathException e) {
            return new Checkout(null, written + " does not exist.");
        }
        if (!Files.exists(checkout)) return new Checkout(null, written + " does not exist.");
        // path.join: normalized, so "x/" and "./x" read as the CLI writes them.
        String metadataPath = normalizedJoin(written);
        if (!Files.isDirectory(checkout)) {
            return new Checkout(null, written + " has unreadable store metadata: ENOTDIR: not a directory, open '"
                    + metadataPath + "'");
        }
        Inspection inspection = inspect(id, checkout);
        return switch (inspection.kind()) {
            case OK -> new Checkout(canonical(checkout), null);
            case METADATA_MISSING -> new Checkout(null, written + " is not a store checkout (no " + metadataPath + ").");
            case ID_MISMATCH -> new Checkout(null, written + " is a checkout of store '" + inspection.detail() + "'.");
            case UNHEALTHY -> new Checkout(null, written + " is not a healthy OpenSpec root: " + inspection.detail());
            case METADATA_ERROR -> new Checkout(null, written + " has unreadable store metadata: " + inspection.detail());
        };
    }

    /** A registered checkout's canonical path and remote ({@code readRegisteredCheckout}). */
    record Registered(Path path, @Nullable String remote) {
    }

    /**
     * The registered checkout of {@code id}, or null when it isn't registered or the registry can't be read (upstream
     * drops the hint then). The remote is the registry entry's, else the store metadata's.
     */
    static @Nullable Registered readRegisteredCheckout(String id, CoordinationPaths paths) {
        Object raw;
        try {
            Path registry = paths.storeRegistryFile();
            if (!Files.isRegularFile(registry)) return null;
            raw = com.johnnyblabs.openspec.util.CliYaml.load(Files.readString(registry));
        } catch (Exception e) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> map) || !(map.get("stores") instanceof Map<?, ?> stores)) return null;
        if (!(stores.get(id) instanceof Map<?, ?> entry) || !(entry.get("backend") instanceof Map<?, ?> backend)) {
            return null;
        }
        Object local = backend.get("local_path");
        if (!(local instanceof String localPath)) return null;
        Path path;
        try {
            path = canonical(Path.of(localPath));
        } catch (InvalidPathException e) {
            return null;
        }
        String remote = backend.get("remote") instanceof String r ? r : metadataRemote(path);
        return new Registered(path, remote);
    }

    private static @Nullable String metadataRemote(Path storeRoot) {
        try {
            Object raw = com.johnnyblabs.openspec.util.CliYaml.load(Files.readString(storeRoot.resolve(STORE_METADATA)));
            if (metadataSchemaProblem(raw) != null) return null;
            return ((Map<?, ?>) raw).get("remote") instanceof String r ? r : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static RootResolution resolveDefault(String id, Inputs inputs) {
        return resolveStore(id, RootResolution.Source.GLOBAL_DEFAULT, inputs, null);
    }

    // ---- Stores ---------------------------------------------------------------------------------------------------

    private static RootResolution resolveStore(String id, RootResolution.Source source, Inputs inputs,
                                               @Nullable Path declaredIn) {
        RootResolution.Problem idProblem = storeIdProblem(id);
        if (idProblem != null) return RootResolution.problem(origin(idProblem, id, declaredIn));
        List<StoreEntry> entries = CoordinationService.readStoresFromDisk(inputs.dataPaths());
        StoreEntry entry = entries.stream().filter(e -> id.equals(e.id())).findFirst().orElse(null);
        if (entry == null || entry.root() == null) {
            boolean none = entries.isEmpty();
            String message = none ? "Unknown store '" + id + "'. No stores are registered."
                    : "Unknown store '" + id + "'. Registered stores: "
                    + entries.stream().map(StoreEntry::id).collect(Collectors.joining(", ")) + ".";
            // Formatted, so the CLI's own wording is a message, not an argument being built. Upstream reshapes the fix
            // for a declared pointer only for an unknown store, and for the global default for both codes.
            String register = String.format("Register the store (openspec store register <path> --id %s)", id);
            String fix;
            if (declaredIn == null) {
                fix = register + " or clear the stale global default (openspec config unset defaultStore).";
            } else if (none) {
                fix = String.format("Run openspec store setup %s or openspec store register <path> first.", id);
            } else {
                fix = register + " or edit " + declaredIn + " to name a registered store.";
            }
            return RootResolution.problem(origin(new RootResolution.Problem(
                    none ? "no_registered_stores" : "unknown_store", message, fix), id, declaredIn));
        }
        Path storeRoot;
        try {
            storeRoot = Path.of(entry.root());
        } catch (InvalidPathException e) {
            return RootResolution.problem(origin(unhealthy(id, entry.root(), "Store root is not a valid path."),
                    id, declaredIn));
        }
        if (Files.exists(storeRoot) && !Files.isDirectory(storeRoot)) {
            // Upstream fails reading the metadata through a file and reports the raw error, with no origin prefix.
            return RootResolution.problem(new RootResolution.Problem(CONTEXT_FAILED,
                    "ENOTDIR: not a directory, open '" + storeRoot.resolve(STORE_METADATA) + "'", null, id));
        }
        RootResolution.Problem problem = inspectStore(id, storeRoot, inputs.followedRelease());
        if (problem != null) {
            // A run that fails outright reports the raw error, with no origin prefix.
            return RootResolution.problem(CONTEXT_FAILED.equals(problem.code())
                    ? new RootResolution.Problem(problem.code(), problem.message(), null, id) : origin(problem, id, declaredIn));
        }
        return new RootResolution(canonical(storeRoot), source, id, null, null);
    }

    /** The CLI prefixes a store problem with where the store was named. */
    private static RootResolution.Problem origin(RootResolution.Problem p, String id, @Nullable Path declaredIn) {
        String prefix = declaredIn != null ? "Declared in " + declaredIn + ": " : "Global defaultStore '" + id + "': ";
        return new RootResolution.Problem(p.code(), prefix + p.message(), p.fix(), id);
    }

    static final String KEBAB_ID_FIX = "Use kebab-case with lowercase letters, numbers, and single hyphen separators.";
    private static final java.util.regex.Pattern KEBAB_ID = java.util.regex.Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    /** Upstream's {@code validateStoreId}: a folder-style name first, then kebab-case. */
    static @Nullable RootResolution.Problem storeIdProblem(String id) {
        String problem;
        if (id.isEmpty()) problem = "Store id must not be empty";
        else if (id.equals(".") || id.equals("..")) problem = "Store id must not be '" + id + "'";
        else if (id.contains("/") || id.contains("\\")) problem = "Store id must not contain path separators";
        else if (!KEBAB_ID.matcher(id).matches()) {
            problem = "Store id must be kebab-case with lowercase letters, numbers, and single hyphen separators";
        } else {
            return null;
        }
        return new RootResolution.Problem("invalid_store_id", problem, KEBAB_ID_FIX);
    }

    /**
     * Identity first, then root health, as upstream's {@code inspectRegisteredStore} orders them. The metadata must
     * match upstream's strict schema ({@code version: 1}, a string {@code id}, an optional non-empty {@code remote},
     * nothing else) and carry a valid id.
     */
    static @Nullable RootResolution.Problem inspectStore(String id, Path storeRoot) {
        return inspectStore(id, storeRoot, null);
    }

    /** {@link #inspectStore(String, Path)} as {@code release} judges the store's health. */
    static @Nullable RootResolution.Problem inspectStore(String id, Path storeRoot, @Nullable String release) {
        Inspection inspection = inspect(id, storeRoot, release);
        return switch (inspection.kind()) {
            case OK -> null;
            case METADATA_MISSING -> new RootResolution.Problem("store_identity_mismatch",
                    "Store '" + id + "' is missing identity metadata at " + storeRoot.resolve(STORE_METADATA) + ". "
                            + doctorFix(id), doctorFix(id));
            case METADATA_ERROR -> inspection.error();
            case ID_MISMATCH -> new RootResolution.Problem("store_identity_mismatch",
                    "Store '" + id + "' metadata id '" + inspection.detail() + "' does not match its registered id. "
                            + doctorFix(id), doctorFix(id));
            case UNHEALTHY -> unhealthy(id, storeRoot.toString(), inspection.detail());
        };
    }

    enum InspectionKind {OK, METADATA_MISSING, METADATA_ERROR, ID_MISMATCH, UNHEALTHY}

    /**
     * Upstream's {@code inspectRegisteredStore}, shared by registered stores and dedicated checkouts as upstream shares
     * it. {@code detail} is the actual id, the health problem, or the error's message; {@code error} the problem a
     * registered store reports for a metadata error.
     */
    record Inspection(InspectionKind kind, @Nullable String detail, RootResolution.@Nullable Problem error) {
        static Inspection of(InspectionKind kind, @Nullable String detail) {
            return new Inspection(kind, detail, null);
        }

        static Inspection error(RootResolution.Problem problem) {
            return new Inspection(InspectionKind.METADATA_ERROR, problem.message(), problem);
        }
    }

    /** {@link #inspect(String, Path, String)} by the newest health rule: a dedicated checkout exists only from 2.4.0. */
    static Inspection inspect(String id, Path storeRoot) {
        return inspect(id, storeRoot, null);
    }

    static Inspection inspect(String id, Path storeRoot, @Nullable String release) {
        Path metadata = storeRoot.resolve(STORE_METADATA);
        if (!Files.isRegularFile(metadata)) return Inspection.of(InspectionKind.METADATA_MISSING, null);
        Object raw;
        try {
            raw = com.johnnyblabs.openspec.util.CliYaml.load(Files.readString(metadata));
        } catch (Exception e) {
            return Inspection.error(invalidMetadata(String.valueOf(e.getMessage())));
        }
        String schema = metadataSchemaProblem(raw);
        if (schema != null) return Inspection.error(invalidMetadata(schema));
        String actual = String.valueOf(((Map<?, ?>) raw).get("id"));
        RootResolution.Problem idProblem = storeIdProblem(actual);
        if (idProblem != null) return Inspection.error(idProblem);
        if (!id.equals(actual)) return Inspection.of(InspectionKind.ID_MISMATCH, actual);
        RootResolution.Problem failure = healthFailure(storeRoot, release);
        if (failure != null) return Inspection.error(failure);
        String health = healthProblem(storeRoot, release);
        return health == null ? Inspection.of(InspectionKind.OK, null) : Inspection.of(InspectionKind.UNHEALTHY, health);
    }

    private static RootResolution.Problem invalidMetadata(String detail) {
        return new RootResolution.Problem("invalid_store_metadata", "Invalid store metadata state: " + detail,
                "Repair .openspec-store/store.yaml.");
    }

    /** The first way {@code raw} breaks upstream's metadata schema, in its wording; {@code null} when it fits. */
    static @Nullable String metadataSchemaProblem(@Nullable Object raw) {
        if (!(raw instanceof Map<?, ?> map)) return "root: Invalid input: expected object";
        for (Object key : map.keySet()) {
            if (!"version".equals(key) && !"id".equals(key) && !"remote".equals(key)) {
                return "root: Unrecognized key: \"" + key + "\"";
            }
        }
        if (!Integer.valueOf(1).equals(map.get("version"))) return "version: Invalid input: expected 1";
        if (!(map.get("id") instanceof String)) return "id: Invalid input: expected string";
        Object remote = map.get("remote");
        if (remote != null && (!(remote instanceof String r) || r.isEmpty())) {
            return "remote: Invalid input: expected a non-empty string";
        }
        return null;
    }

    private static RootResolution.Problem unhealthy(String id, String root, String detail) {
        return new RootResolution.Problem("unhealthy_store_root",
                "Store '" + id + "' does not have a healthy OpenSpec root at " + root + ": " + detail + " "
                        + doctorFix(id), doctorFix(id));
    }

    static final String CONTEXT_FAILED = "context_failed";

    /** Whether {@code release} requires {@code specs/}, {@code changes/} and {@code changes/archive/}; an unknown one doesn't. */
    static boolean requiresPlanningFolders(@Nullable String release) {
        return release != null && !CliVersion.atLeast(release, PLANNING_FOLDERS_OPTIONAL);
    }

    /**
     * Upstream's {@code inspectOpenSpecRoot}: the root and {@code openspec/} are directories and a config file is
     * present; {@code specs/}, {@code changes/} and {@code changes/archive/} are folders before 1.6.0, and from it are
     * refused only when they exist as something else (the archive only when {@code changes/} is a folder). Every problem
     * found, in upstream's order and words, joined by a space as {@code inspectRegisteredStore} joins them.
     */
    static @Nullable String healthProblem(Path storeRoot, @Nullable String release) {
        if (!Files.exists(storeRoot)) return "Store root does not exist.";
        if (!Files.isDirectory(storeRoot)) return "Store root is not a directory.";
        Path openspec = storeRoot.resolve(OPENSPEC_DIR);
        if (!Files.exists(openspec)) return "Missing openspec/ directory.";
        if (!Files.isDirectory(openspec)) return "openspec/ exists but is not a directory.";
        List<String> problems = new java.util.ArrayList<>();
        Path yaml = openspec.resolve("config.yaml");
        Path yml = openspec.resolve("config.yml");
        if (!Files.isRegularFile(yaml) && !Files.isRegularFile(yml)) {
            problems.add(Files.exists(yaml) || Files.exists(yml) ? "OpenSpec config path exists but is not a file."
                    : "Missing openspec/config.yaml or openspec/config.yml.");
        }
        boolean required = requiresPlanningFolders(release);
        planningFolder(storeRoot, "openspec/specs", required, problems);
        planningFolder(storeRoot, "openspec/changes", required, problems);
        if (required || Files.isDirectory(openspec.resolve("changes"))) {
            planningFolder(storeRoot, "openspec/changes/archive", required, problems);
        }
        return problems.isEmpty() ? null : String.join(" ", problems);
    }

    private static void planningFolder(Path storeRoot, String relative, boolean required, List<String> problems) {
        Path path = storeRoot.resolve(relative);
        if (Files.isDirectory(path)) return;
        if (Files.exists(path)) {
            problems.add(relative + "/ exists but is not a directory.");
        } else if (required) {
            problems.add("Missing " + relative + "/.");
        }
    }

    /**
     * Before 1.6.0 the archive is looked at even under a {@code changes} that isn't a folder, and that {@code stat}
     * fails the run (1.5.0 {@code openspec-root.js:93-103}, {@code pathKind} rethrowing ENOTDIR): the raw error, no code
     * of its own.
     */
    static RootResolution.@Nullable Problem healthFailure(Path storeRoot, @Nullable String release) {
        if (!requiresPlanningFolders(release)) return null;
        Path openspec = storeRoot.resolve(OPENSPEC_DIR);
        Path changes = openspec.resolve("changes");
        if (!Files.isDirectory(openspec) || !Files.exists(changes) || Files.isDirectory(changes)) return null;
        return new RootResolution.Problem(CONTEXT_FAILED,
                "ENOTDIR: not a directory, stat '" + changes.resolve("archive") + "'", null);
    }

    private static String doctorFix(String id) {
        return "Run openspec store doctor " + id + " to inspect it.";
    }

    // ---- Pointer and global config --------------------------------------------------------------------------------

    /**
     * A project config's {@code store:} key, read as upstream's {@code readStorePointer} does: from 2.3.0 without the
     * config's top-level {@code lifecycle:} block, so a YAML problem only the block holds leaves the pointer readable.
     */
    record Pointer(@Nullable Path file, @Nullable String value, @Nullable String malformed, @Nullable String checkout) {
        static final Pointer NONE = new Pointer(null, null, null, null);

        Pointer(@Nullable Path file, @Nullable String value, @Nullable String malformed) {
            this(file, value, malformed, null);
        }
    }

    static final String UNPARSEABLE = "unparseable";
    static final String NON_STRING = "non_string";
    static final String INVALID_MAP = "invalid_map";

    /**
     * From 2.4.0 the value is read as {@code parseStoreDeclaration} reads it: an id, or a strict map of a string
     * {@code id} and an optional {@code checkout} of {@code shared} or {@code dedicated}. Before, only an id.
     */
    static Pointer readPointer(@Nullable Path config, @Nullable String release) {
        if (config == null) return Pointer.NONE;
        String text;
        try {
            text = Files.readString(config);
        } catch (Exception e) {
            return new Pointer(config, null, UNPARSEABLE);
        }
        return parsePointer(text, config, release);
    }

    private static Pointer parsePointer(String text, @Nullable Path config, @Nullable String release) {
        Object raw;
        try {
            raw = ConfigYaml.load(text, ValidationRelease.readsLifecycleApart(release));
        } catch (Exception e) {
            return new Pointer(config, null, UNPARSEABLE);
        }
        if (!(raw instanceof Map<?, ?> map)) return new Pointer(config, null, null);
        Object value = map.get("store");
        if (value == null && !map.containsKey("store")) return new Pointer(config, null, null);
        if (value instanceof String s) return new Pointer(config, s, null);
        if (!has(release, STORE_CHECKOUTS) || !(value instanceof Map<?, ?> declaration)) {
            return new Pointer(config, null, NON_STRING);
        }
        Object checkout = declaration.get("checkout");
        boolean onlyKnownKeys = declaration.keySet().stream().allMatch(k -> "id".equals(k) || "checkout".equals(k));
        if (!(declaration.get("id") instanceof String id) || !onlyKnownKeys
                || (declaration.containsKey("checkout") && !SHARED.equals(checkout) && !DEDICATED.equals(checkout))) {
            return new Pointer(config, null, INVALID_MAP);
        }
        return new Pointer(config, id, null, (String) checkout);
    }

    /** The global config's {@code defaultStore}, or {@code null} when unset, empty or unreadable. */
    static @Nullable String readDefaultStore(Path globalConfig) {
        if (!Files.isRegularFile(globalConfig)) return null;
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(globalConfig));
            if (!parsed.isJsonObject()) return null;
            JsonObject obj = parsed.getAsJsonObject();
            JsonElement value = obj.get("defaultStore");
            if (value == null || !value.isJsonPrimitive()) return null;
            String id = value.getAsString();
            return id.isEmpty() ? null : id;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // ---- Helpers --------------------------------------------------------------------------------------------------

    /** The real path, as the CLI canonicalizes; the normalized absolute path when it doesn't exist. */
    public static Path canonical(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException | SecurityException e) {
            return path.toAbsolutePath().normalize();
        }
    }

    private static boolean has(@Nullable String release, String since) {
        return release != null && CliVersion.atLeast(release, since);
    }
}
