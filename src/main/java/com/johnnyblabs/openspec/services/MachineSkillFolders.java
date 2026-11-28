package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The folders the OpenSpec CLI (2.1+) reads machine-wide OpenSpec skills from: upstream's {@code globalDirectories()}
 * in {@code dist/core/global-skills.js}, the shared {@code ~/.agents/skills} and each agent's own machine folder
 * ({@code ~/.claude/skills}, {@code $XDG_CONFIG_HOME/goose/skills}). {@code readGlobalSkills} counts an OpenSpec skill
 * in any of them.
 * <p>
 * Shipped as {@code openspec/machine-skills-folders.txt}, written by {@code scripts/capture-scope-verdicts.py} from the
 * newest captured release (the list is the same on 2.1.0 to 2.2.0). The folders are at their defaults: a tool variable
 * that moves one ({@code CLAUDE_CONFIG_DIR}, {@code CODEX_HOME}) isn't followed.
 */
public final class MachineSkillFolders {

    static final String RESOURCE = "/openspec/machine-skills-folders.txt";

    /** One folder: a path under the home folder or under the config home. */
    public record Folder(MachineToolMarkers.Base base, String path) {
        /** The folder on disk, or {@code null} when its base is unknown. */
        public @Nullable Path resolve(@Nullable Path home, @Nullable Path configHome) {
            Path root = base == MachineToolMarkers.Base.HOME ? home : configHome;
            return root == null ? null : root.resolve(path);
        }
    }

    private MachineSkillFolders() {
    }

    private static final class Holder {
        static final List<Folder> ALL = load();
    }

    public static List<Folder> all() {
        return Holder.ALL;
    }

    static List<Folder> load() {
        try (InputStream in = MachineSkillFolders.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("missing resource " + RESOURCE);
            List<Folder> out = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t");
                if (f.length != 2) throw new IllegalStateException("bad folder line: " + line);
                MachineToolMarkers.Base base = switch (f[0]) {
                    case "home" -> MachineToolMarkers.Base.HOME;
                    case "configHome" -> MachineToolMarkers.Base.CONFIG_HOME;
                    default -> throw new IllegalStateException("bad folder base: " + line);
                };
                out.add(new Folder(base, f[1]));
            }
            return List.copyOf(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
