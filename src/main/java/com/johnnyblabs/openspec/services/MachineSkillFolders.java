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
 * Shipped as {@code openspec/machine-skills-folders.txt}, written by {@code scripts/capture-machine-homes.py} from the
 * newest captured release (the rules are the same on 2.1.0 to 2.2.0). Each folder names what moves it (a tool variable
 * such as {@code CLAUDE_CONFIG_DIR}, the platform, an existing folder), resolved by {@link CliMachineEnvironment}.
 */
public final class MachineSkillFolders {

    static final String RESOURCE = "/openspec/machine-skills-folders.txt";

    /**
     * One folder: a path under a root form ({@link CliMachineEnvironment#knownBase}), and the tools whose machine skills
     * upstream installs there ({@code installGlobalSkills}: the folder of {@code installerAgent(tool)}, else the shared
     * one).
     */
    public record Folder(String base, String path, List<String> tools) {
        /** The folder on disk for the CLI's environment, or {@code null} when it names none there. */
        public @Nullable Path resolve(CliMachineEnvironment machine) {
            return machine.resolve(base, path);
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

    /** The folder upstream installs {@code toolId}'s machine skills to, or {@code null} for a tool it has none for. */
    public static @Nullable Folder of(String toolId) {
        for (Folder f : all()) if (f.tools().contains(toolId)) return f;
        return null;
    }

    static List<Folder> load() {
        try (InputStream in = MachineSkillFolders.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("missing resource " + RESOURCE);
            return load(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The folders in {@code reader}; a line with an unknown root form is refused. */
    static List<Folder> load(BufferedReader reader) throws IOException {
        List<Folder> out = new ArrayList<>();
        for (String line; (line = reader.readLine()) != null; ) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t");
            if (f.length != 2 && f.length != 3) throw new IllegalStateException("bad folder line: " + line);
            if (!CliMachineEnvironment.knownBase(f[0])) throw new IllegalStateException("bad folder base: " + line);
            out.add(new Folder(f[0], f[1], f.length == 3 && !f[2].isEmpty() ? List.of(f[2].split(",")) : List.of()));
        }
        return List.copyOf(out);
    }
}
