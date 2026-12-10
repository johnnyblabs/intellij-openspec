package com.johnnyblabs.openspec.services;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.model.OpenSpecConfig;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.validation.ValidationRelease;
import org.snakeyaml.engine.v2.api.YamlUnicodeReader;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

@Service(Service.Level.PROJECT)
public final class ConfigService {
    private static final Logger LOG = Logger.getInstance(ConfigService.class);

    private final Project project;
    /**
     * The last load and whether it read the file without its {@code lifecycle:} block, published in one write so its
     * config and problem always belong together; null when absent.
     */
    private volatile Loaded state;

    /** A load and the reading it used ({@link ValidationRelease#readsLifecycleApart}). */
    private record Loaded(LoadResult result, boolean withoutLifecycle) {
    }

    /**
     * Why {@code config.yaml} could not be loaded. The plugin still runs on defaults, but CLI 1.16+ fails
     * {@code validate} on both kinds, so the built-in check reports them rather than hiding them.
     */
    public enum ProblemKind { UNREADABLE, UNPARSEABLE }

    /**
     * A load failure: its kind and the first line of the underlying message. {@code newIn23} marks a file only 2.3.0
     * and later refuse: it parses whole, and fails only once its {@code lifecycle:} block is left out, because something
     * outside the block refers to an anchor inside it.
     */
    public record LoadProblem(@NotNull ProblemKind kind, @NotNull String detail, boolean newIn23) {
        public LoadProblem(@NotNull ProblemKind kind, @NotNull String detail) {
            this(kind, detail, false);
        }
    }

    /** The outcome of one load: the config to use (defaults on failure) and the problem, if any. */
    public record LoadResult(@NotNull OpenSpecConfig config, @Nullable LoadProblem problem) {
    }

    /** Opens the file's content; may throw {@link IOException} when the file can't be read. */
    @FunctionalInterface
    public interface Source {
        InputStream open() throws IOException;
    }

    public ConfigService(Project project) {
        this.project = project;
    }

    public OpenSpecConfig getConfig() {
        LoadResult s = current();
        return s == null ? null : s.config();
    }

    /**
     * The last load's config and problem as one snapshot, loading first when nothing is loaded; null when
     * {@code config.yaml} is absent. Read the config and its problem from one snapshot: a concurrent reload could
     * otherwise pair one load's config with another load's problem. A load read for another release than the one the
     * project now follows (detection finished, the CLI changed, or a validation run followed another release) is
     * read again when the two read the file differently.
     */
    public @Nullable LoadResult current() {
        boolean withoutLifecycle = ValidationRelease.readsLifecycleApart(ValidationRelease.followed(project));
        Loaded s = state;
        if (s == null || s.withoutLifecycle() != withoutLifecycle) {
            synchronized (this) {
                s = state;
                if (s == null || s.withoutLifecycle() != withoutLifecycle) {
                    reload();
                    s = state;
                }
            }
        }
        return s == null ? null : s.result();
    }

    /** Reloads the config as the release the project follows reads it ({@link ValidationRelease#followed}). */
    public void reload() {
        reload(ValidationRelease.followed(project));
    }

    /**
     * Reloads the config as {@code release} reads it, {@code null} reading as the newest release, and returns that
     * load; null when {@code config.yaml} is absent. A caller following a release of its own reads the result from
     * here, not from {@link #current}, which reads as the release the project follows.
     */
    public @Nullable LoadResult reload(@Nullable String release) {
        VirtualFile configFile = OpenSpecFileUtil.getConfigFile(project);

        // If VFS hasn't indexed yet, try direct filesystem access
        String openspec = com.johnnyblabs.openspec.util.OpenSpecFileUtil.openspecPath(project);
        if (configFile == null && openspec != null) {
            String configPath = openspec + "/config.yaml";
            configFile = LocalFileSystem.getInstance().refreshAndFindFileByPath(configPath);
        }

        if (configFile == null || !configFile.exists()) {
            LOG.warn("OpenSpec config.yaml not found");
            state = null;
            return null;
        }
        VirtualFile cfgFile = configFile;
        Source source = cfgFile::getInputStream;
        LoadResult result;
        if (ApplicationManager.getApplication() == null
                || ApplicationManager.getApplication().isDispatchThread()) {
            result = load(source, release);
        } else {
            result = ApplicationManager.getApplication().runReadAction(
                    (com.intellij.openapi.util.Computable<LoadResult>) () -> load(source, release));
        }
        if (result.problem() != null) {
            LOG.debug("Failed to load config.yaml: " + cfgFile.getPath() + ": " + result.problem().detail());
        }
        state = new Loaded(result, ValidationRelease.readsLifecycleApart(release));
        return result;
    }

    /**
     * Loads a config, falling back to defaults on any failure. Only the failures upstream reports are recorded,
     * matching its {@code readConfigParseError}: the file can't be read, or the YAML parser throws. YAML that parses
     * to a non-mapping (a scalar or a list) is not a parse failure upstream, so it records nothing here either.
     * Reads as the newest release does; {@link #load(Source, String)} reads as a given release.
     */
    public static LoadResult load(Source source) {
        return load(source, null);
    }

    /**
     * {@link #load(Source)} as {@code release} reads the file: from 2.3.0 without its top-level {@code lifecycle:}
     * block ({@link ValidationRelease#readsLifecycleApart}); a {@code null} release reads as the newest.
     */
    @SuppressWarnings("unchecked")
    public static LoadResult load(Source source, @Nullable String release) {
        Map<String, Object> raw;
        boolean withoutLifecycle = ValidationRelease.readsLifecycleApart(release);
        try (InputStream is = source.open()) {
            raw = (Map<String, Object>) ConfigYaml.load(new YamlUnicodeReader(is), withoutLifecycle);
        } catch (com.johnnyblabs.openspec.util.CliYaml.ParseError e) {
            return new LoadResult(new OpenSpecConfig(), new LoadProblem(ProblemKind.UNPARSEABLE, firstLine(e),
                    withoutLifecycle && parsesWhole(source)));
        } catch (IOException e) {
            return new LoadResult(new OpenSpecConfig(), new LoadProblem(ProblemKind.UNREADABLE, firstLine(e)));
        } catch (ClassCastException e) {
            // Valid YAML whose top level is not a mapping.
            LOG.debug("config.yaml is not a mapping; using defaults", e);
            return new LoadResult(new OpenSpecConfig(), null);
        } catch (RuntimeException e) {
            // Anything else keeps the old lenient behaviour: defaults, nothing reported.
            LOG.debug("Failed to read config.yaml; using defaults", e);
            return new LoadResult(new OpenSpecConfig(), null);
        }
        try {
            return new LoadResult(OpenSpecConfig.fromMap(raw), null);
        } catch (RuntimeException e) {
            LOG.debug("Failed to map config.yaml; using defaults", e);
            return new LoadResult(new OpenSpecConfig(), null);
        }
    }

    /** Whether the file parses when read whole, as releases before 2.3.0 read it. */
    private static boolean parsesWhole(Source source) {
        try (InputStream is = source.open()) {
            ConfigYaml.load(new YamlUnicodeReader(is), false);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String firstLine(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isBlank()) return e.getClass().getSimpleName();
        String line = m.strip().lines().findFirst().orElse("").strip();
        return line.isEmpty() ? e.getClass().getSimpleName() : line;
    }

    public boolean isConfigLoaded() {
        return state != null;
    }
}
