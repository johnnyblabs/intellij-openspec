package com.johnnyblabs.openspec.coordination;

import com.johnnyblabs.openspec.services.CliMachineEnvironment;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Resolves the OpenSpec global data dir and the locations of the coordination collections
 * underneath it, by the CLI's {@code getGlobalDataDir} over the environment the CLI is given
 * ({@link CliMachineEnvironment#globalDataDirString}):
 *
 * <ul>
 *   <li>{@code $XDG_DATA_HOME/openspec} when {@code XDG_DATA_HOME} is not empty (all platforms);</li>
 *   <li>otherwise on Windows {@code %LOCALAPPDATA%\openspec} when not empty, else {@code <home>\AppData\Local\openspec};</li>
 *   <li>otherwise {@code <home>/.local/share/openspec} on Unix/macOS.</li>
 * </ul>
 *
 * <p>Workspaces live under {@code workspaces/} and context stores under
 * {@code context-stores/}, each with a {@code registry.yaml}; initiatives are nested within
 * a context store at {@code <store>/<id>/}. This is the on-disk source the built-in fallback
 * reads when the CLI is unavailable.
 *
 * <p>The resolver is parameterized over an env lookup and platform/home so it can be
 * exercised in tests with a fixture data dir (via {@code XDG_DATA_HOME}).
 */
public final class CoordinationPaths {

    public static final String GLOBAL_DATA_DIR_NAME = "openspec";
    public static final String MANAGED_WORKSPACES_DIR_NAME = "workspaces";
    public static final String CONTEXT_STORES_DIR_NAME = "context-stores";
    public static final String REGISTRY_FILE_NAME = "registry.yaml";

    // OpenSpec 1.5 store/workset layout, resolved under the same global data dir. The store
    // registry file is byte-identical in shape to the context-store registry — only the
    // directory name differs (see the shared backend-local-path parser in CoordinationService).
    public static final String STORES_DIR_NAME = "stores";
    public static final String WORKSETS_DIR_NAME = "worksets";
    public static final String WORKSETS_FILE_NAME = "worksets.yaml";

    private final Path globalDataDir;

    private CoordinationPaths(Path globalDataDir) {
        this.globalDataDir = globalDataDir;
    }

    /** The folder name used when the CLI's data dir can't be a path here: one no tool creates, so nothing is read. */
    static final String UNREADABLE = ".openspec-data-path-unreadable";

    /** The data dir of the CLI the plugin runs, with no project: a relative one against the IDE's folder. Off the EDT. */
    public static CoordinationPaths resolve() {
        return resolve((Path) null);
    }

    /** The data dir of the CLI the plugin runs in {@code cwd} (the project), where a relative one resolves. Off the EDT. */
    public static CoordinationPaths resolve(@Nullable Path cwd) {
        return of(CliMachineEnvironment.current(cwd));
    }

    /** The folder a CLI the plugin runs for {@code project} runs in: the project's, or {@code null} when it has none. */
    public static @Nullable Path projectDir(com.intellij.openapi.project.Project project) {
        String base = project.getBasePath();
        return base != null ? Path.of(base) : null;
    }

    /** The data dir of the CLI the plugin runs for {@code project}, a relative one resolved in the project. Off the EDT. */
    public static CoordinationPaths forProject(com.intellij.openapi.project.Project project) {
        return resolve(projectDir(project));
    }

    /** The data dir the CLI given {@code machine} uses. */
    public static CoordinationPaths of(CliMachineEnvironment machine) {
        Path dir = machine.globalDataDir();
        if (dir != null) return new CoordinationPaths(dir);
        // A value this platform can't hold as a path: the CLI's folder can't be read here, so read where none is.
        Path base = machine.cwd() != null ? machine.cwd() : Path.of("").toAbsolutePath();
        return new CoordinationPaths(base.resolve(UNREADABLE).resolve(GLOBAL_DATA_DIR_NAME));
    }

    /** Test-friendly resolver: explicit env lookup, platform flag, and home dir ({@code null}: an empty one). */
    public static CoordinationPaths resolve(Function<String, String> env, boolean windows, @Nullable String home) {
        Map<String, String> vars = new HashMap<>();
        for (String name : new String[]{"XDG_DATA_HOME", "LOCALAPPDATA"}) {
            String value = env.apply(name);
            if (value != null) vars.put(name, value);
        }
        return of(new CliMachineEnvironment(vars, windows, home != null ? home : "", null));
    }

    public Path globalDataDir() {
        return globalDataDir;
    }

    public Path managedWorkspacesDir() {
        return globalDataDir.resolve(MANAGED_WORKSPACES_DIR_NAME);
    }

    public Path workspaceRegistryFile() {
        return managedWorkspacesDir().resolve(REGISTRY_FILE_NAME);
    }

    public Path contextStoresDir() {
        return globalDataDir.resolve(CONTEXT_STORES_DIR_NAME);
    }

    public Path contextStoreRegistryFile() {
        return contextStoresDir().resolve(REGISTRY_FILE_NAME);
    }

    // ---- OpenSpec 1.5 stores & worksets --------------------------------------

    public Path storesDir() {
        return globalDataDir.resolve(STORES_DIR_NAME);
    }

    public Path storeRegistryFile() {
        return storesDir().resolve(REGISTRY_FILE_NAME);
    }

    public Path worksetsDir() {
        return globalDataDir.resolve(WORKSETS_DIR_NAME);
    }

    public Path worksetsFile() {
        return worksetsDir().resolve(WORKSETS_FILE_NAME);
    }
}
