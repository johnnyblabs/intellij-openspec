package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliVersion;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The tools {@code .agents/skills/.openspec-target} names, read as the detected CLI release reads it
 * ({@code dist/core/shared-skill-target.js}; captured per release in {@code tool-list.json}):
 * <ul>
 *   <li>below 1.8.0 no release reads the file: it names nothing;</li>
 *   <li>1.8.0 to 1.17.x it is the shared {@code .agents} folder's ownership marker, the whole file trimmed as one id,
 *       and skill lookup asks {@code isSharedSkillTargetActive}, which reconciles every tool of that folder with
 *       inference ({@link AiToolDetector#sharedRootOwner});</li>
 *   <li>from 2.0.0 it is the tool list: one tool per line, its first token, ids the release's registry lacks skipped,
 *       an {@code own-files} token after the id; from 2.1.0 ids go through upstream's aliases; a list that names no
 *       tool falls back to upstream's inference ({@link Detector2x#withInference}), read under the release's skill names.</li>
 * </ul>
 * Whitespace is JavaScript's ({@code trim()} and {@code \s}): a byte-order mark and a non-breaking space count.
 * Pure nio, so it is safe in plain unit tests; callers run off the EDT.
 */
public final class SkillToolList {

    public static final String FILE = ".openspec-target";

    /** Upstream's {@code TOOL_ID_ALIASES}: ids an older release wrote, mapped to the current one. */
    static final Map<String, String> ALIASES = Map.of("windsurf", "devin");

    /** JavaScript's whitespace ({@code \s}, {@code trim()}): Java's {@code \s} plus the Unicode spaces and the BOM. */
    private static final String JS_WS = "[\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]";
    private static final java.util.regex.Pattern JS_WS_RUN = java.util.regex.Pattern.compile(JS_WS + "+");
    private static final java.util.regex.Pattern JS_TRIM = java.util.regex.Pattern.compile("^" + JS_WS + "+|" + JS_WS + "+$");

    /** One listed tool. */
    public record Entry(String id, boolean ownFiles) {
    }

    private SkillToolList() {
    }

    /** The list file's path in {@code project}. */
    public static Path path(Path project) {
        return project.resolve(".agents").resolve("skills").resolve(FILE);
    }

    /** JavaScript's {@code String.prototype.trim()}. */
    public static String jsTrim(String s) {
        return JS_TRIM.matcher(s).replaceAll("");
    }

    /**
     * The tools the file names for {@code project}, as the CLI release {@code version} reads it, ids kept only when that
     * release has the tool. With no CLI ({@code null}) it is read as before, the newest list reading without the
     * inference, with any id the plugin knows: a deliberate difference,
     * since nothing says which release wrote it (a one-line list naming a tool outside {@code .agents} can only be a
     * 2.x list).
     */
    public static List<String> listed(Path project, @Nullable String version) {
        // No CLI: exactly the earlier reading, aliases resolved and any id the plugin knows kept.
        if (version == null || version.isBlank()) return ids(entries(project, true, id -> true));
        DetectionRules rules = Objects.requireNonNull(DetectionRules.forVersion(version));
        if (rules.is2x()) {
            // The release's own registry decides which ids count, not its line's.
            List<Entry> listed = entries(project, rules.resolvesListAliases(),
                    id -> AiToolRegistry.acceptedBy(AiToolRegistry.byId(id), version));
            return Detector2x.withInference(project, rules, ids(listed), AiToolRegistry.skillNames(version));
        }
        if (!CliVersion.atLeast(version, "1.8.0")) return List.of();
        AiToolRegistry.AiTool agents = AiToolRegistry.byId(AiToolRegistry.UNIVERSAL_ID);
        AiToolRegistry.AiTool owner = agents == null ? null : AiToolDetector.sharedRootOwner(project, agents, version);
        return owner == null ? List.of() : List.of(owner.id());
    }

    /**
     * The 2.x list's entries in file order, without duplicates, read by {@code rules} (a 2.x line), or an empty list
     * when there is no readable file. No inference: {@link #listed} adds it.
     */
    static List<Entry> entries(Path project, DetectionRules rules) {
        return entries(project, rules.resolvesListAliases(), id -> rules.knows(AiToolRegistry.byId(id)));
    }

    private static List<Entry> entries(Path project, boolean resolveAliases, java.util.function.Predicate<String> known) {
        try {
            Path file = path(project);
            if (!Files.isRegularFile(file)) return List.of();
            return parse(Files.readString(file, StandardCharsets.UTF_8), resolveAliases, known);
        } catch (IOException | RuntimeException e) {
            // Unreadable or out of reach says nothing, as upstream's catch-all does.
            return List.of();
        }
    }

    static List<Entry> parse(String content, boolean resolveAliases, java.util.function.Predicate<String> known) {
        Map<String, Boolean> byId = new LinkedHashMap<>();
        for (String line : content.split("\\r?\\n", -1)) {
            String trimmed = jsTrim(line);
            if (trimmed.isEmpty()) continue;
            String[] tokens = JS_WS_RUN.split(trimmed);
            String id = resolveAliases ? ALIASES.getOrDefault(tokens[0], tokens[0]) : tokens[0];
            // Upstream marks own-files for any first token, listed or not; it only ever asks about a tool its registry
            // has, so dropping an unknown id's mark reads the same.
            if (AiToolRegistry.byId(id) == null || !known.test(id)) continue;
            boolean own = tokens.length > 1 && "own-files".equals(tokens[1]);
            byId.merge(id, own, Boolean::logicalOr);
        }
        List<Entry> out = new ArrayList<>();
        byId.forEach((id, own) -> out.add(new Entry(id, own)));
        return List.copyOf(out);
    }

    /** The listed ids. */
    public static List<String> ids(List<Entry> entries) {
        return entries.stream().map(Entry::id).toList();
    }

    /**
     * Whether the list says the project was set up by a 2.x release: more than one tool, or an {@code own-files} mark.
     * A layout guess for when no CLI is detected, so it reads the newest way.
     */
    public static boolean looks2x(String content) {
        List<Entry> entries = parse(content, true, id -> true);
        return entries.size() > 1 || entries.stream().anyMatch(Entry::ownFiles);
    }
}
