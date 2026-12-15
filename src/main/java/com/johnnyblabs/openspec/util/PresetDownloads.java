package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The linked git presets a CLI run will download before its own work (CLI 2.4.0+), and where each lands.
 * <p>
 * From 2.4.0 the commands {@link CliFlags#preparesPresets} names get the root's linked presets ready first
 * ({@code dist/core/presets/project.js} {@code prepareLinkedPresets}): each git link whose commit isn't in the CLI's
 * data folder yet is downloaded into {@code <data>/presets/<name>-<hash>/<sha>} ({@code dist/core/presets/download.js}
 * {@code presetCollectionDir}). The CLI renames a finished download into place, so that path exists only once the
 * download is complete. Held to the capture by {@code PresetDownloadContractTest}.
 */
public final class PresetDownloads {

    /**
     * How long the CLI lets one Git command run ({@code dist/core/presets/git.js} {@code GIT_TIME_LIMIT_MS}, 2.4.0 and
     * 2.4.1).
     */
    static final long GIT_TIME_LIMIT_MS = 120_000;
    /** Git commands in a download from an HTTPS repo: {@code init}, two {@code fetch}es, {@code cat-file}, {@code checkout}. */
    static final int HTTPS_GIT_COMMANDS = 5;
    /** For any other repo, a {@code config --get core.sshCommand} first ({@code git.js} {@code configuredGit}). */
    static final int SSH_GIT_COMMANDS = 6;

    private static final String PRESETS = "presets";
    /** A full commit hash, as {@code links.js} accepts one ({@code FULL_SHA}). */
    private static final Pattern FULL_SHA = Pattern.compile("^(?:[0-9a-f]{40}|[0-9a-f]{64})$", Pattern.CASE_INSENSITIVE);
    /** {@code store/git.js} {@code repoNameFromGitUrl}: a URL with a scheme, then the scp-like short form. */
    private static final Pattern URL_LIKE = Pattern.compile("^[a-z][a-z0-9+.-]*://[^/]+(?:/(.*))?$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern SCP_LIKE = Pattern.compile("^(?:[\\w.-]+@)?[\\w.-]+:(.+)$", Pattern.DOTALL);
    private static final Pattern GIT_SUFFIX = Pattern.compile("\\.git/?\\z", Pattern.CASE_INSENSITIVE);

    private PresetDownloads() {
    }

    /**
     * A download a run will make: the repo as the CLI names it (trimmed), the folder the commit lands in, and the most
     * time the CLI's own Git limits let it take.
     */
    public record Pending(String repo, Path folder, long limitMs) {
    }

    /**
     * The git links in {@code configText} whose commit isn't under {@code dataDir} yet, in the config's order: each
     * entry with a string {@code repo} and a full {@code sha}. Text that can't be read gives none. A list the CLI
     * refuses for another reason (a URL it doesn't accept, an unknown key, {@code repo} with {@code path}) may still
     * give some: the CLI then stops at once with its own error, and its exit ends the wait, so the plugin doesn't
     * judge the links itself.
     *
     * @param dataDir the CLI's data folder ({@code <XDG_DATA_HOME>/openspec} and its fallbacks)
     */
    public static List<Pending> pending(String configText, Path dataDir) {
        Object root;
        try {
            root = ConfigYaml.load(configText, true);
        } catch (RuntimeException | StackOverflowError e) {
            return List.of();
        }
        if (!(root instanceof Map<?, ?> map) || !(map.get(PRESETS) instanceof List<?> links)) return List.of();
        List<Pending> pending = new ArrayList<>();
        for (Object link : links) {
            if (!(link instanceof Map<?, ?> entry)
                    || !(entry.get("repo") instanceof String rawRepo) || jsTrim(rawRepo).isEmpty()
                    || !(entry.get("sha") instanceof String sha) || !FULL_SHA.matcher(sha).matches()) {
                continue;
            }
            String repo = jsTrim(rawRepo);
            Path folder = collectionDir(dataDir, repo, sha);
            // The CLI skips a download when anything is at the path (download.js: fs.existsSync).
            if (!Files.exists(folder)) {
                pending.add(new Pending(repo, folder, GIT_TIME_LIMIT_MS
                        * (repo.startsWith("https://") ? HTTPS_GIT_COMMANDS : SSH_GIT_COMMANDS)));
            }
        }
        return pending;
    }

    /** {@link #pending(String, Path)} for the config file of the OpenSpec root at {@code root}; empty without one. */
    public static List<Pending> pending(@Nullable Path root, Path dataDir) {
        if (root == null) return List.of();
        Path config = com.johnnyblabs.openspec.root.RootResolver.configFileOf(root);
        if (config == null) return List.of();
        try {
            return pending(Files.readString(config), dataDir);
        } catch (java.io.IOException | RuntimeException e) {
            return List.of();
        }
    }

    /**
     * Where the CLI puts commit {@code sha} of {@code repo} ({@code presetCollectionDir}): the repo's name, each UTF-16
     * unit outside {@code [A-Za-z0-9_.-]} replaced by {@code -} and cut to 40 units, a dash, the first 12 hex digits of
     * the SHA-256 of the repo in UTF-8, then the lowercased sha. Java strings are UTF-16 as JavaScript's are, so this
     * works by {@code char}, as upstream's regular expression without the {@code u} flag does.
     *
     * @param repo the repo as the config gives it, trimmed
     */
    public static Path collectionDir(Path dataDir, String repo, String sha) {
        String name = repoName(repo);
        StringBuilder safe = new StringBuilder();
        for (char c : (name == null ? PRESETS : name).toCharArray()) {
            boolean kept = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == '-';
            safe.append(kept ? c : '-');
        }
        String shortName = safe.length() > 40 ? safe.substring(0, 40) : safe.toString();
        return dataDir.resolve(PRESETS).resolve(shortName + "-" + sha256(repo).substring(0, 12))
                .resolve(sha.toLowerCase(java.util.Locale.ROOT));
    }

    /** The line the CLI prints before a download ({@code root-selection.js} {@code preparePresetsForRoot}). */
    public static String downloadLine(String repo) {
        return "Downloading the preset collection " + repo + "...";
    }

    /** {@code repoNameFromGitUrl}: the last path segment, without {@code .git}; null when there is none. */
    static @Nullable String repoName(String url) {
        String cleaned = GIT_SUFFIX.matcher(jsTrim(url)).replaceFirst("");
        String path;
        Matcher urlLike = URL_LIKE.matcher(cleaned);
        if (urlLike.matches()) {
            path = urlLike.group(1);
        } else {
            Matcher scpLike = SCP_LIKE.matcher(cleaned);
            path = scpLike.matches() ? scpLike.group(1) : null;
        }
        if (path == null) return null;
        String last = null;
        for (String segment : path.split("/")) {
            if (!segment.isEmpty()) last = segment;
        }
        return last != null && !last.equals(".") && !last.equals("..") ? last : null;
    }

    private static String jsTrim(String s) {
        return com.johnnyblabs.openspec.services.SkillToolList.jsTrim(s);
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
