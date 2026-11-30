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
 * newest captured release. Each marker names what moves it, resolved by {@link CliMachineEnvironment}. The installer
 * also checks folders in the project ({@code .jazz}, {@code .replit}, {@code agent/} with an {@code eve} dependency):
 * those are the {@code project} markers, which the init picker counts as detected like the machine ones.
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

    /**
     * The tool ids the installer's agent detection finds for the CLI's environment and working directory (upstream's
     * {@code detectAgents({cwd})}), in marker order, each once. Reads the disk: never on the EDT.
     */
    public static Set<String> installed(CliMachineEnvironment machine) {
        Set<String> tools = new LinkedHashSet<>();
        for (Marker m : all()) {
            Path p = m.resolve(machine);
            if (p == null || !Files.exists(p)) continue;
            // The installer reads <cwd>/package.json, whatever the marker's path.
            if (m.base().startsWith(DEPENDENCY) && (machine.cwd() == null || !hasDependency(
                    machine.cwd().resolve("package.json"), m.base().substring(DEPENDENCY.length())))) {
                continue;
            }
            tools.addAll(m.tools());
        }
        return tools;
    }

    private static final String DEPENDENCY = "projectDependency:";

    /**
     * The installer's {@code packageJsonHasDependency}: a truthy entry in {@code dependencies} or {@code devDependencies}
     * of a package.json that {@code JSON.parse} reads; anything else, an unreadable or non-strict file included, is false.
     */
    static boolean hasDependency(Path packageJson, String name) {
        try {
            // Node's readFileSync(utf-8): bad bytes become U+FFFD, and a byte-order mark stays, which JSON.parse refuses.
            String text = new String(Files.readAllBytes(packageJson), StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) return false;
            com.google.gson.JsonElement root = strictJson(text);
            if (!root.isJsonObject()) return false;
            for (String field : List.of("dependencies", "devDependencies")) {
                if (root.getAsJsonObject().get(field) instanceof com.google.gson.JsonObject deps && truthy(deps.get(name))) {
                    return true;
                }
            }
            return false;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** {@code text} as {@code JSON.parse} reads it: one strict JSON value (no comments, single quotes or bare keys). */
    static com.google.gson.JsonElement strictJson(String text) throws IOException {
        // Gson's default reading is "legacy strict": it still takes raw control characters and \\' in strings.
        if (!stringsAreJson(text)) throw new IOException("not JSON.parse's strings");
        // A JsonReader is strict unless set lenient (JsonParser.parseString sets it lenient, so it isn't used here).
        com.google.gson.stream.JsonReader reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(text));
        com.google.gson.JsonElement value = new com.google.gson.Gson().getAdapter(com.google.gson.JsonElement.class).read(reader);
        if (reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) throw new IOException("more than one value");
        return value;
    }

    /** Whether every string in {@code text} is one JSON.parse takes: no raw control character, only JSON's escapes. */
    static boolean stringsAreJson(String text) {
        boolean inString = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!inString) {
                if (c == '"') inString = true;
                continue;
            }
            if (c == '"') inString = false;
            else if (c < 0x20) return false;
            else if (c == '\\') {
                if (++i >= text.length() || "\"\\/bfnrtu".indexOf(text.charAt(i)) < 0) return false;
            }
        }
        return true;
    }

    /** JavaScript truthiness for a JSON value: not null, false, 0 or "". */
    private static boolean truthy(@Nullable com.google.gson.JsonElement v) {
        if (v == null || v.isJsonNull()) return false;
        if (!v.isJsonPrimitive()) return true;
        com.google.gson.JsonPrimitive p = v.getAsJsonPrimitive();
        if (p.isBoolean()) return p.getAsBoolean();
        if (p.isNumber()) return p.getAsDouble() != 0 && !Double.isNaN(p.getAsDouble());
        return !p.getAsString().isEmpty();
    }
}
