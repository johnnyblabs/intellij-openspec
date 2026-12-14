package com.johnnyblabs.openspec.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Stream;

/**
 * The captured CLI versions that hold a fixture family, for contract tests that run once per version.
 * <p>
 * A version-parameterized test must never pass by running nothing, so every lookup names the versions it requires
 * and fails when one is missing: deleting a capture can't silently shrink the matrix.
 */
public final class FixtureVersions {

    public static final Path CLI = Paths.get("src/test/resources/fixtures/cli");

    private FixtureVersions() {
    }

    /** Version-named folders under {@code fixtures/cli/} that contain {@code relative}, oldest first. */
    public static List<String> versionsWith(String relative) {
        return versionsUnder(CLI, "", relative);
    }

    /** {@link #versionsWith}, failing unless every version in {@code required} is among them. */
    public static List<String> versionsWith(String relative, Collection<String> required) {
        return requireAll(versionsWith(relative), required, relative);
    }

    /** {@link #versionsUnder(Path, String, Collection)}, keeping only the folders that contain {@code relative}. */
    public static List<String> versionsUnder(Path root, String prefix, String relative, Collection<String> required) {
        return requireAll(versionsUnder(root, prefix, relative), required, root.resolve(prefix + "<v>").resolve(relative).toString());
    }

    /**
     * The versions of the folders named {@code prefix + version} directly under {@code root}, oldest first, failing
     * unless every version in {@code required} is among them: for the families captured one folder per release in a
     * folder of their own ({@code archive-<v>/}, {@code bulk-archive-template/<v>/}).
     */
    public static List<String> versionsUnder(Path root, String prefix, Collection<String> required) {
        return requireAll(versionsUnder(root, prefix, ""), required, root.resolve(prefix + "<v>").toString());
    }

    static List<String> versionsUnder(Path root, String prefix, String relative) {
        List<String> out = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path d : dirs.toList()) {
                String name = d.getFileName().toString();
                if (!name.startsWith(prefix)) continue;
                String version = name.substring(prefix.length());
                if (version.matches("\\d+\\.\\d+\\.\\d+") && Files.isDirectory(d)
                        && (relative.isEmpty() || Files.exists(d.resolve(relative)))) {
                    out.add(version);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        out.sort(FixtureVersions::compare);
        return out;
    }

    private static List<String> requireAll(List<String> found, Collection<String> required, String what) {
        Set<String> missing = new TreeSet<>(required);
        missing.removeAll(found);
        if (!missing.isEmpty()) {
            throw new AssertionError("captures missing " + what + " for " + missing + " (found " + found + ")");
        }
        return found;
    }

    /**
     * {@code versions} from {@code floor} up. The floor is where a behaviour arrived, so it must not exceed the oldest
     * release of the {@code required} list it narrows: a raised floor drops captured releases as silently as a
     * hand-written list would.
     */
    public static List<String> atLeast(List<String> versions, String floor) {
        return versions.stream().filter(v -> compare(v, floor) >= 0).toList();
    }

    /** {@code versions} below {@code ceiling}: the releases before a behaviour changed. */
    public static List<String> below(List<String> versions, String ceiling) {
        return versions.stream().filter(v -> compare(v, ceiling) < 0).toList();
    }

    public static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int c = Integer.compare(Integer.parseInt(x[i]), Integer.parseInt(y[i]));
            if (c != 0) return c;
        }
        return 0;
    }
}
