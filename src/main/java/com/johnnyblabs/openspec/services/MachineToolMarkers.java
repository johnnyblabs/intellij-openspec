package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The paths the OpenSpec CLI's skills installer checks to call a tool installed on this machine ({@code ~/.claude},
 * {@code ~/.cursor}, {@code $XDG_CONFIG_HOME/zed}, {@code /etc/codex}), with the tools each one marks. The CLI's own tool
 * picker ticks those tools when it moves a machine-wide project into the project, and so does the plugin's.
 * <p>
 * Shipped as {@code openspec/machine-tool-markers.txt}, written by {@code scripts/capture-machine-homes.py} from the
 * newest captured release. Each marker names what moves it, resolved by {@link CliMachineEnvironment}. The installer's
 * project-folder checks are left out: the plugin's own project detection covers them.
 */
public final class MachineToolMarkers {

    static final String RESOURCE = "/openspec/machine-tool-markers.txt";

    /** One marker: a path under a root form ({@link CliMachineEnvironment#knownBase}), and the tool ids it marks. */
    public record Marker(String base, String path, List<String> tools) {
        /** The marker on disk for the CLI's environment, or {@code null} when it names none there. */
        public @Nullable Path resolve(CliMachineEnvironment machine) {
            return machine.resolve(base, path);
        }
    }

    private MachineToolMarkers() {
    }

    private static final class Holder {
        static final List<Marker> ALL = load();
    }

    public static List<Marker> all() {
        return Holder.ALL;
    }

    static List<Marker> load() {
        try (InputStream in = MachineToolMarkers.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("missing resource " + RESOURCE);
            return load(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The markers in {@code reader}; a line with an unknown root form is refused. */
    static List<Marker> load(BufferedReader reader) throws IOException {
        List<Marker> out = new ArrayList<>();
        for (String line; (line = reader.readLine()) != null; ) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t");
            if (f.length != 3) throw new IllegalStateException("bad marker line: " + line);
            if (!CliMachineEnvironment.knownBase(f[0])) throw new IllegalStateException("bad marker base: " + line);
            out.add(new Marker(f[0], f[1], List.of(f[2].split(","))));
        }
        return List.copyOf(out);
    }

    /** The tool ids whose marker exists, in marker order, each once. Reads the disk: never on the EDT. */
    public static Set<String> installed(CliMachineEnvironment machine) {
        Set<String> tools = new LinkedHashSet<>();
        for (Marker m : all()) {
            Path p = m.resolve(machine);
            if (p != null && Files.exists(p)) tools.addAll(m.tools());
        }
        return tools;
    }
}
