package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;

import java.util.ArrayList;
import java.util.List;

/**
 * A {@link LifecycleGate.Runner} that answers each command with its capture in one case folder
 * ({@code <version>/lifecycle/<case>/} or {@code <version>/lifecycle-presets/<case>/}), found from the command's argv,
 * so a test proves which command a flow runs as well as what it shows. A command the case has no capture for fails.
 */
public final class CapturedLifecycleCli implements LifecycleGate.Runner {

    private final String folder;
    private final List<String> commands = new ArrayList<>();
    private final java.util.Map<String, String> changes = new java.util.HashMap<>();

    /** {@code folder} is relative to the CLI fixtures, such as {@code 2.4.1/lifecycle-presets/preset-with-actions}. */
    public CapturedLifecycleCli(String folder) {
        this.folder = folder;
    }

    /** Answers for the test's change {@code name} with the capture's change {@code captured} ({@code demo}, {@code demo-preset}). */
    public CapturedLifecycleCli withChange(String name, String captured) {
        changes.put(name, captured);
        return this;
    }

    /** Each command run so far, as a user would type it. */
    public List<String> commands() {
        return commands;
    }

    @Override
    public CliRunner.CliResult run(com.intellij.openapi.project.Project project, CliArgs args) {
        commands.add(args.display());
        List<String> argv = new ArrayList<>(args.requested());
        int change = argv.indexOf("--change");
        if (change >= 0 && changes.containsKey(argv.get(change + 1))) argv.set(change + 1, changes.get(argv.get(change + 1)));
        String base = folder + "/" + stem(argv);
        String stderrFile = base + ".stderr";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), CliFixtures.exists(stderrFile) ? CliFixtures.text(stderrFile) : "");
    }

    /** The capture's file stem for {@code argv}, named as {@code scripts/capture-lifecycle.py} names it. */
    static String stem(List<String> argv) {
        if (argv.equals(List.of("lifecycle", "actions", "--json"))) return "lifecycle-actions";
        if (argv.size() >= 2 && argv.get(0).equals("instructions")) {
            String stem = "instructions-" + argv.get(1);
            int schema = argv.indexOf("--schema");
            if (schema >= 0) {
                if (!argv.get(schema + 1).equals("spec-driven")) throw new AssertionError("no capture for " + argv);
                stem += "-schema";
            }
            int change = argv.indexOf("--change");
            if (change >= 0) {
                String name = argv.get(change + 1);
                if (name.equals("demo-preset")) stem += "-preset";
                else if (!name.equals("demo")) throw new AssertionError("no capture for " + argv);
            }
            return stem;
        }
        throw new AssertionError("no capture for " + argv);
    }

    public static com.google.gson.JsonObject json(String folder, String stem) {
        return com.google.gson.JsonParser.parseString(CliFixtures.text(folder + "/" + stem + ".json")).getAsJsonObject();
    }

    /**
     * What a flow's notice should name, from the capture of the command it runs: the read's {@code before} then
     * {@code completed} titles, once each, an action marked with the preset the read names when that preset's own list
     * in the captured {@code lifecycle actions} holds it on the same hook.
     */
    public static List<String> expectedTitles(String folder, String stem, String prefix) {
        com.google.gson.JsonObject read = json(folder, stem);
        String preset = read.has("preset") ? read.get("preset").getAsString() : null;
        java.util.Set<String> fromPreset = new java.util.HashSet<>();
        com.google.gson.JsonObject actions = json(folder, "lifecycle-actions");
        if (preset != null && actions.has("presets")) {
            for (com.google.gson.JsonElement p : actions.getAsJsonArray("presets")) {
                if (!p.getAsJsonObject().get("name").getAsString().equals(preset) || !p.getAsJsonObject().has("hooks")) continue;
                for (com.google.gson.JsonElement h : p.getAsJsonObject().getAsJsonArray("hooks")) {
                    for (com.google.gson.JsonElement a : h.getAsJsonObject().getAsJsonArray("actions")) {
                        fromPreset.add(h.getAsJsonObject().get("hook").getAsString() + "/" + a.getAsJsonObject().get("id").getAsString());
                    }
                }
            }
        }
        java.util.LinkedHashSet<String> titles = new java.util.LinkedHashSet<>();
        com.google.gson.JsonObject lifecycle = read.has("lifecycle") ? read.getAsJsonObject("lifecycle") : new com.google.gson.JsonObject();
        for (String checkpoint : List.of("before", "completed")) {
            if (!lifecycle.has(checkpoint)) continue;
            for (com.google.gson.JsonElement a : lifecycle.getAsJsonArray(checkpoint)) {
                String title = a.getAsJsonObject().get("title").getAsString();
                String id = a.getAsJsonObject().get("id").getAsString();
                titles.add(fromPreset.contains(prefix + checkpoint + "/" + id) ? title + " (preset " + preset + ")" : title);
            }
        }
        return List.copyOf(titles);
    }
}
