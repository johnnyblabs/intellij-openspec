package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads {@code openspec update --dry-run --json} (CLI 1.15.0+): {@code {changes:[{path,action,tool}],
 * notes:[{code,message}], failures:[{tool,error}]}}, with {@code asks} (2.4.0+) and
 * {@code globalSkills:{write, toolSelectionPending?, changes:[{path,action,edit}]}} (2.4.1+), the machine-wide skills the
 * update plans beside the project.
 *
 * <p>The result is a {@link Plan} or {@link Failed}, never an empty plan standing in for a failure: a non-zero exit, an
 * error {@code status} entry, output that isn't JSON, or a plan missing one of its three arrays or holding an entry it
 * can't read all fail. A plan the plugin can't read in full is a failure, so the preview never shows less than the CLI
 * will do. Unknown {@code action} values and note codes are kept as they are.
 */
public final class UpdatePlanParser {

    /** Moves out of a renamed tool directory (e.g. {@code .windsurf} to {@code .devin}), done without asking. */
    public static final String LEGACY_TOOL_DIRECTORIES = "legacy-tool-directories";
    /** Legacy artifacts the plan leaves alone; {@code --dry-run --force} lists their removal. */
    public static final String LEGACY_ARTIFACTS = "legacy-artifacts";

    private static final Pattern WINDOWS_ABSOLUTE = Pattern.compile("^(?:[A-Za-z]:[\\\\/]|\\\\\\\\).*");

    private UpdatePlanParser() {
    }

    /** {@link Plan} or {@link Failed}. */
    public sealed interface Result permits Plan, Failed {
    }

    /**
     * What {@code openspec update} would do. Held only for one preview; never persisted. {@code asks} is whether a
     * terminal run would have prompted (false before 2.4.0); {@code globalSkills} is null when the plan has none.
     */
    public record Plan(List<Change> changes, List<Note> notes, List<Failure> failures, boolean asks,
                       @Nullable GlobalSkills globalSkills) implements Result {
        /** A plan without the 2.4 fields, as releases before 2.4.0 give. */
        public Plan(List<Change> changes, List<Note> notes, List<Failure> failures) {
            this(changes, notes, failures, false, null);
        }

        /**
         * No changes, notes or failures: there is nothing to update. {@code globalSkills} doesn't count: the CLI notes
         * every refresh it makes ({@code global-skills}), and without that note the list only describes what switching
         * to, or setting up, the machine-wide skills would change, which the update doesn't do.
         */
        public boolean isEmpty() {
            return changes.isEmpty() && notes.isEmpty() && failures.isEmpty();
        }

        public boolean hasNote(String code) {
            return notes.stream().anyMatch(n -> code.equals(n.code()));
        }
    }

    /** One planned file change. {@code action} is {@code add}, {@code update}, {@code delete}, or a value kept as-is. */
    public record Change(String path, String action, String tool) {
        /** Under the user's home ({@code ~/…}) or otherwise absolute, on POSIX or Windows. */
        public boolean outsideProject() {
            return path.equals("~") || path.startsWith("~/") || path.startsWith("/")
                    || WINDOWS_ABSOLUTE.matcher(path).matches();
        }
    }

    /** {@code write} as the CLI gave it: {@code definite} (the update writes these) or {@code possible} (only with approval). */
    public record GlobalSkills(String write, boolean toolSelectionPending, List<GlobalChange> changes) {
        /** The changes whose files the CLI can't confirm are untouched: edited, unverifiable, or any later value. */
        public List<GlobalChange> unclean() {
            return changes.stream().filter(c -> !c.clean()).toList();
        }
    }

    /** One planned machine-wide file change. {@code edit} is {@code clean}, {@code edited}, {@code unknown}, or kept as-is. */
    public record GlobalChange(String path, String action, String edit) {
        public static final String CLEAN = "clean";

        public boolean clean() {
            return CLEAN.equals(edit);
        }
    }

    public record Note(String code, String message) {
    }

    public record Failure(String tool, String error) {
    }

    /** The dry run failed or its output couldn't be read; {@code message} is the CLI's reason where it gave one. */
    public record Failed(String message) implements Result {
    }

    public static @NotNull Result parse(CliRunner.CliResult result) {
        CliJson.Response response = CliJson.read(result);
        if (response instanceof CliJson.Failed failed) {
            return new Failed(failed.describe());
        }
        JsonObject root = ((CliJson.Ok) response).object();
        if (root == null) {
            return unreadable("the output is not a plan object");
        }
        try {
            List<Change> changes = new ArrayList<>();
            for (JsonObject o : objects(root, "changes")) {
                changes.add(new Change(required(o, "path"), required(o, "action"), required(o, "tool")));
            }
            List<Note> notes = new ArrayList<>();
            for (JsonObject o : objects(root, "notes")) {
                notes.add(new Note(required(o, "code"), required(o, "message")));
            }
            List<Failure> failures = new ArrayList<>();
            for (JsonObject o : objects(root, "failures")) {
                failures.add(new Failure(required(o, "tool"), required(o, "error")));
            }
            return new Plan(List.copyOf(changes), List.copyOf(notes), List.copyOf(failures), asks(root),
                    globalSkills(root));
        } catch (IllegalArgumentException e) {
            return unreadable(e.getMessage());
        }
    }

    private static boolean asks(JsonObject root) {
        JsonElement e = root.get("asks");
        if (e == null) return false;
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("its \"asks\" is not true or false");
        }
        return e.getAsBoolean();
    }

    private static @Nullable GlobalSkills globalSkills(JsonObject root) {
        JsonElement e = root.get("globalSkills");
        if (e == null) return null;
        if (!e.isJsonObject()) {
            throw new IllegalArgumentException("its \"globalSkills\" is not an object");
        }
        JsonObject g = e.getAsJsonObject();
        List<GlobalChange> changes = new ArrayList<>();
        for (JsonObject o : objects(g, "changes")) {
            changes.add(new GlobalChange(required(o, "path"), required(o, "action"), required(o, "edit")));
        }
        JsonElement pending = g.get("toolSelectionPending");
        if (pending != null && !(pending.isJsonPrimitive() && pending.getAsJsonPrimitive().isBoolean())) {
            throw new IllegalArgumentException("its \"toolSelectionPending\" is not true or false");
        }
        JsonElement write = g.get("write");
        if (write == null || !write.isJsonPrimitive()) {
            throw new IllegalArgumentException("its \"globalSkills\" has no \"write\"");
        }
        return new GlobalSkills(write.getAsString(), pending != null && pending.getAsBoolean(), List.copyOf(changes));
    }

    private static Failed unreadable(String why) {
        return new Failed("The update plan couldn't be read: " + why + ".");
    }

    private static List<JsonObject> objects(JsonObject root, String key) {
        JsonElement element = root.get(key);
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("it has no \"" + key + "\" list");
        }
        JsonArray array = element.getAsJsonArray();
        List<JsonObject> out = new ArrayList<>(array.size());
        for (JsonElement e : array) {
            if (!e.isJsonObject()) {
                throw new IllegalArgumentException("an entry in \"" + key + "\" is not an object");
            }
            out.add(e.getAsJsonObject());
        }
        return out;
    }

    private static String required(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) {
            throw new IllegalArgumentException("an entry has no \"" + key + "\"");
        }
        return e.getAsString();
    }
}
