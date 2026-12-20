package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.CliVersion;
import com.johnnyblabs.openspec.util.LinkedPresets;
import com.johnnyblabs.openspec.util.OperationLifecycle;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/**
 * The merge {@code openspec archive} performs, computed by the detected CLI itself: its own
 * {@code openspec archive <change> --yes} (with {@code --json} from 1.5) on a copy of the change, its main specs and the
 * project's OpenSpec config, in a temporary folder the project never sees. What it wrote, deleted or refused is the
 * result, exact on every release. Upstream's own sync is an agent skill that defers to this archive.
 * <ul>
 *   <li><b>The copy</b> is {@code <tmp>/openspec/}: the root's {@code config.yaml}, {@code schemas/}, {@code specs/}
 *       and {@code changes/<change>/}, byte for byte as on disk (what the archive itself reads), links not followed. Other
 *       changes and the archive folder stay out, so a dated target never collides. The CLI takes the first ancestor
 *       holding {@code openspec/} as the root, ahead of a store, so the run targets the copy.</li>
 *   <li><b>A validation refusal</b> of the change itself runs it again with {@code --no-validate}, and the result
 *       says so.</li>
 *   <li><b>Refusals:</b> from 1.5 the {@code --json} status message; before 1.5 the run exits 0 with the change left
 *       in place, and the reason is the text before {@code Aborted. No files were changed.}</li>
 * </ul>
 * Reads and writes the disk and runs a process: never on the EDT, never in a read action.
 */
public final class CliArchiveMerge {

    static final String JSON_FROM = "1.5.0";
    private static final String ABORTED = "Aborted. No files were changed.";
    private static final String VALIDATION_FAILED_1X = "Validation failed. Please fix the errors before archiving.";
    static final String VALIDATION_FAILED_CODE = "archive_validation_failed";

    /** Runs the CLI on the copy: the seam tests replace. */
    @FunctionalInterface
    public interface Launcher {
        com.johnnyblabs.openspec.util.CliRunner.CliResult run(Path workDir, com.johnnyblabs.openspec.util.CliArgs args)
                throws CliRunner.CliException;
    }

    /**
     * The CLI's merge of a change.
     *
     * @param specs             each capability's main spec after the merge; a {@code null} value is a spec the run
     *                          deleted (a retired capability). Empty when refused.
     * @param refusal           the CLI's reason, or {@code null} when it merged
     * @param validationSkipped whether the CLI refused the change in validation, so this is its {@code --no-validate} merge
     * @param validationReason  the validated run's refusal, when {@code validationSkipped}
     */
    public record Outcome(Map<String, @Nullable String> specs, @Nullable String refusal, List<String> warnings,
                          boolean validationSkipped, @Nullable String validationReason) {
        public Outcome(Map<String, @Nullable String> specs, @Nullable String refusal, List<String> warnings,
                       boolean validationSkipped) {
            this(specs, refusal, warnings, validationSkipped, null);
        }

        public boolean refused() {
            return refusal != null;
        }
    }

    /** The CLI's own refusal of a linked change folder, from 1.8 (2.2.0 {@code archive.js:1122}). */
    static final String SYMLINK_CHANGE_FROM = "1.8.0";

    private CliArchiveMerge() {
    }

    /**
     * The CLI {@code release}'s merge of {@code change} under {@code openspecDir}, for {@code capabilities}.
     *
     * @param unsaved   text to copy in place of a file's disk content (open editors), by absolute path
     * @param markYaml  {@code true} to add {@code retire_capabilities: true} to the copy's {@code .openspec.yaml}
     */
    public static Outcome merge(Path openspecDir, String change, Collection<String> capabilities, String release,
                                Map<Path, String> unsaved, boolean markYaml, Launcher launcher)
            throws IOException, CliRunner.CliException {
        if (Files.isSymbolicLink(openspecDir.resolve("changes").resolve(change)) && CliVersion.atLeast(release, SYMLINK_CHANGE_FROM)) {
            return new Outcome(Map.of(), "Change '" + change + "' is a symbolic link. Replace it with a real directory "
                    + "before archiving.", List.of(), false);
        }
        String[] reason = new String[1];
        Outcome validated = runOnCopy(openspecDir, change, capabilities, release, unsaved, markYaml, launcher, true, reason);
        if (validated != null) return validated;
        Outcome skipped = runOnCopy(openspecDir, change, capabilities, release, unsaved, markYaml, launcher, false, null);
        if (skipped == null) throw new CliRunner.CliException("openspec archive refused the change in validation, "
                + "even when asked to skip it", null);
        return new Outcome(skipped.specs(), skipped.refusal(), skipped.warnings(), true, reason[0]);
    }

    /** One run on a fresh copy; {@code null} when the CLI refused the change in validation. */
    private static @Nullable Outcome runOnCopy(Path openspecDir, String change, Collection<String> capabilities,
                                               String release, Map<Path, String> unsaved, boolean markYaml,
                                               Launcher launcher, boolean validate, String @Nullable [] reason)
            throws IOException, CliRunner.CliException {
        Path tmp = Files.createTempDirectory("openspec-merge-");
        try {
            Path copy = tmp.resolve("openspec");
            copyRoot(openspecDir, copy, change, release, unsaved);
            if (markYaml) {
                Path yaml = copy.resolve("changes").resolve(change).resolve(".openspec.yaml");
                String text = Files.isRegularFile(yaml) ? Files.readString(yaml, StandardCharsets.UTF_8) : "";
                Files.writeString(yaml, RetireMarkerFix.withMarker(text), StandardCharsets.UTF_8);
            }
            var result = launcher.run(tmp, CliCommands.archiveMerge(change, validate));
            String out = paths(result.stdout() + result.stderr(), tmp, openspecDir.getParent());
            boolean moved = !Files.exists(copy.resolve("changes").resolve(change), LinkOption.NOFOLLOW_LINKS);
            if (CliVersion.atLeast(release, JSON_FROM)) {
                // Parsed first, rewritten after: inside JSON a Windows path's backslashes are escaped, so the copy's
                // plain path only appears once the strings are decoded.
                Path project = openspecDir.getParent();
                try {
                    ArchiveJson.Outcome ok = ArchiveJson.parse(result.stdout(), result.stderr(), result.exitCode());
                    List<String> warnings = ok.warnings().stream().map(w -> paths(w, tmp, project)).toList();
                    return new Outcome(specsAfter(copy, capabilities), null, warnings, !validate);
                } catch (ArchiveRefusedException e) {
                    String message = paths(e.getMessage(), tmp, project);
                    if (validate && VALIDATION_FAILED_CODE.equals(e.code())) {
                        if (reason != null) reason[0] = validationReason(out, message);
                        return null;
                    }
                    return new Outcome(Map.of(), message, List.of(), !validate);
                }
            }
            // Before 1.5: the human run. A refusal exits 0 and leaves the change in place.
            if (validate && out.contains(VALIDATION_FAILED_1X)) {
                if (reason != null) reason[0] = validationReason(out, null);
                return null;
            }
            if (result.exitCode() == 0 && moved) return new Outcome(specsAfter(copy, capabilities), null, List.of(), !validate);
            return new Outcome(Map.of(), humanReason(out, result.exitCode()), List.of(), !validate);
        } finally {
            deleteTree(tmp);
        }
    }

    /**
     * The validation errors the run printed ({@code ✗ …} lines, as every release prints them), else {@code fallback},
     * else the run's own words.
     */
    static String validationReason(String out, @Nullable String fallback) {
        List<String> errors = new ArrayList<>();
        for (String l : out.lines().toList()) {
            String s = l.strip();
            if (s.startsWith("✗") || s.startsWith("✖")) errors.add(s.substring(1).strip());
        }
        if (!errors.isEmpty()) return String.join("; ", errors);
        return fallback != null ? fallback : "validation failed";
    }

    /** Deletes {@code root} and everything under it, links as links; best effort, never throwing. */
    static void deleteTree(Path root) {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            // A leftover in the system temp folder is harmless; the OS cleans it.
        }
    }

    /** Each capability's spec in the copy after the run; {@code null} for one the run deleted. */
    private static Map<String, @Nullable String> specsAfter(Path copy, Collection<String> capabilities) throws IOException {
        Map<String, @Nullable String> out = new LinkedHashMap<>();
        for (String cap : capabilities) {
            Path spec = copy.resolve("specs").resolve(cap).resolve("spec.md");
            out.put(cap, Files.isRegularFile(spec) ? Files.readString(spec, StandardCharsets.UTF_8) : null);
        }
        return out;
    }

    /**
     * The reason a pre-1.5 run gives before {@code Aborted. No files were changed.}: the lines after the
     * {@code Specs to update:} listing. A thrown error ({@code ✖ Error: …}) is itself the reason.
     */
    static String humanReason(String out, int exitCode) {
        List<String> lines = out.lines().toList();
        int aborted = -1;
        for (int i = lines.size() - 1; i >= 0; i--) if (lines.get(i).strip().equals(ABORTED)) { aborted = i; break; }
        if (aborted >= 0) {
            int start = aborted;
            while (start > 0) {
                String prev = lines.get(start - 1);
                if (prev.isBlank() || prev.startsWith("Specs to update:") || prev.matches("^  \\S+: (create|update)$")) break;
                start--;
            }
            String reason = String.join("\n", lines.subList(start, aborted)).strip();
            if (!reason.isEmpty()) return reason;
        }
        for (String l : lines) if (l.startsWith("✖ Error:")) return l.substring("✖ Error:".length()).strip();
        String all = out.strip();
        return all.isEmpty() ? "openspec archive exited with code " + exitCode : all;
    }

    /**
     * The copy's paths, as the CLI printed them, shown as the project's: the folder as given and as its real path
     * (macOS's /var and /private/var, a Windows short name and its long form), each also JSON-escaped (a Windows
     * path's backslashes doubled) for text that is still raw {@code --json}, such as the run's combined output.
     */
    static String paths(String text, Path tmp, @Nullable Path project) {
        if (text == null || project == null) return text;
        String to = project.toString();
        Set<String> forms = new LinkedHashSet<>();
        String s = tmp.toString();
        forms.add(s);
        try {
            forms.add(tmp.toRealPath().toString());
        } catch (IOException ignored) {
            // the folder is gone already: its plain form is enough
        }
        if (s.startsWith("/var/")) forms.add("/private" + s);
        if (s.startsWith("/private/var/")) forms.add(s.substring("/private".length()));
        Map<String, String> replacements = new LinkedHashMap<>();
        for (String f : forms) {
            replacements.put(f, to);
            if (f.indexOf('\\') >= 0) replacements.put(jsonEscaped(f), jsonEscaped(to));
        }
        List<String> longestFirst = new ArrayList<>(replacements.keySet());
        longestFirst.sort(Comparator.comparingInt(String::length).reversed());
        for (String f : longestFirst) text = text.replace(f, replacements.get(f));
        return text;
    }

    /** {@code path} as a JSON string spells it: each backslash doubled. */
    static String jsonEscaped(String path) {
        return path.replace("\\", "\\\\");
    }

    /**
     * The parts of the root the archive reads, copied byte for byte, links not followed, except the config: a linked
     * config file is copied as what it holds, and a {@code config.yaml} folder as a folder, since the CLI reads
     * {@code config.yaml} whenever it exists ({@code resolveConfigFilePath}). From 2.4.0 the copied config's relative
     * preset links are made absolute ({@link LinkedPresets#withAbsoluteLinkPaths}), so they name the folders they name
     * from the project.
     */
    static void copyRoot(Path from, Path to, String change, String release, Map<Path, String> unsaved) throws IOException {
        Files.createDirectories(to);
        for (String name : List.of("config.yaml", "config.yml")) {
            Path config = from.resolve(name);
            if (Files.isDirectory(config)) {
                Files.createDirectories(to.resolve(name));
            } else if (Files.isRegularFile(config)) {
                copyConfig(from, config, to.resolve(name), release, unsaved);
            }
        }
        copyTree(from.resolve("schemas"), to.resolve("schemas"), unsaved);
        copyTree(from.resolve("specs"), to.resolve("specs"), unsaved);
        copyTree(from.resolve("changes").resolve(change), to.resolve("changes").resolve(change), unsaved);
    }

    private static void copyTree(Path linked, Path to, Map<Path, String> unsaved) throws IOException {
        // A linked folder itself is followed (upstream lets specs/ and schemas/ be project-owned links); links inside
        // it are copied as links, for the CLI's own containment checks.
        if (!Files.isDirectory(linked)) return;
        Path from = Files.isSymbolicLink(linked) ? linked.toRealPath() : linked;
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path target = to.resolve(from.relativize(file).toString());
                if (attrs.isSymbolicLink()) {
                    // As the link, not what it points at: the CLI's own containment checks then see it.
                    Files.copy(file, target, LinkOption.NOFOLLOW_LINKS, StandardCopyOption.COPY_ATTRIBUTES);
                } else {
                    copyFile(file, target, unsaved);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** The config's text (unsaved or on disk, a link followed), its relative preset links made absolute from 2.4.0. */
    private static void copyConfig(Path openspecDir, Path file, Path target, String release, Map<Path, String> unsaved)
            throws IOException {
        String text = unsaved.get(file.toAbsolutePath().normalize());
        byte[] bytes = text != null ? text.getBytes(StandardCharsets.UTF_8) : Files.readAllBytes(file);
        if (CliVersion.atLeast(release, OperationLifecycle.PRESET_FLOOR)) {
            // Read as the CLI reads it (readFileSync 'utf-8'): a byte that isn't UTF-8 becomes U+FFFD, and the links
            // still resolve. The bytes are kept as they are unless a link is rewritten.
            String read = text != null ? text : new String(bytes, StandardCharsets.UTF_8);
            String rewritten = LinkedPresets.withAbsoluteLinkPaths(read, configDir(openspecDir));
            if (!rewritten.equals(read)) bytes = rewritten.getBytes(StandardCharsets.UTF_8);
        }
        Files.write(target, bytes);
    }

    /**
     * The folder the CLI resolves a relative preset link from: the root it finds is canonical ({@code realpathSync}),
     * and the config is {@code openspec/} under it, that folder itself not resolved.
     */
    static Path configDir(Path openspecDir) {
        Path project = openspecDir.toAbsolutePath().getParent();
        if (project == null) return openspecDir.toAbsolutePath();
        try {
            return project.toRealPath().resolve(openspecDir.getFileName().toString());
        } catch (IOException e) {
            return openspecDir.toAbsolutePath().normalize();
        }
    }

    private static void copyFile(Path file, Path target, Map<Path, String> unsaved) throws IOException {
        String text = unsaved.get(file.toAbsolutePath().normalize());
        if (text != null) {
            Files.writeString(target, text, StandardCharsets.UTF_8);
        } else {
            Files.copy(file, target, LinkOption.NOFOLLOW_LINKS);
        }
    }
}
