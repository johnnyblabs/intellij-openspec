package com.johnnyblabs.openspec.util;

import com.google.gson.*;
import com.johnnyblabs.openspec.model.*;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CliOutputParser {

    // Matches stderr lines like "✗ spec/actions" or "✓ spec/actions"
    private static final Pattern CHECK_LINE = Pattern.compile("^[✗✓]\\s+(.+)$", Pattern.MULTILINE);

    // Matches totals line: "Totals: 0 passed, 7 failed (7 items)"
    private static final Pattern TOTALS_LINE = Pattern.compile(
            "Totals:\\s*(\\d+)\\s+passed,\\s*(\\d+)\\s+failed");

    // Matches detailed error: "✗ [ERROR] path: message"
    private static final Pattern DETAIL_ERROR = Pattern.compile(
            "✗\\s+\\[(ERROR|WARNING|INFO)]\\s*([^:]*?):\\s*(.+)", Pattern.DOTALL);

    private CliOutputParser() {
    }

    /**
     * Parses the output of `openspec validate --all --json`.
     *
     * <p>Structural JSON parsing, not regex: 1.6 issue paths like {@code requirements[0]}
     * carry a {@code ]} that breaks any bracket-delimited scan of the issues array.
     * Issues are extracted only from {@code valid: false} items; issues the CLI reports
     * on valid items (warnings, the 1.6 INFO level) are not surfaced as failures.
     *
     * <p>The verdict is derived from each item's own {@code valid} field — the CLI is
     * authoritative, and this mirrors the client's own rule
     * ({@code valid = strictMode ? errors===0 && warnings===0 : errors===0}). Deriving it
     * from the severities of the extracted issues instead would mis-read a warning-only-invalid
     * item (possible under {@code --strict}) as passing, since such an item carries no ERROR.
     */
    public static ValidationResult parseJsonOutput(String jsonOutput) {
        return parseJsonOutput(new CliRunner.CliResult(0, jsonOutput == null ? "" : jsonOutput, ""));
    }

    /**
     * Parses a {@code validate --json} run. Exit 1 with an {@code items} report is a normal answer (some item is
     * invalid), so the run is read with {@link CliJson#readReport}. Anything that is not a verdict is thrown as
     * {@link CliErrorResponseException}, so the caller falls back to the built-in validator rather than reporting a
     * pass: an error envelope (CLI 1.13.1+ {@code invalid_item}/{@code unknown_item}, 1.9+ {@code no_openspec_root}),
     * malformed or truncated JSON, and a JSON response without an {@code items} array. A 1.16+ configuration error
     * response is thrown as its subtype {@link CliConfigErrorException}: it is the CLI's verdict on the run, so callers
     * that know the subtype report it as a failure instead of falling back.
     */
    public static ValidationResult parseJsonOutput(CliRunner.CliResult result) {
        List<ValidationIssue> issues = new ArrayList<>();

        JsonObject root = switch (CliJson.readReport(result)) {
            // A report's items stay authoritative even beside an error status entry.
            case CliJson.Failed failed when hasItems(failed.payload()) -> failed.payload();
            case CliJson.Failed failed when failed.kind() == CliJson.Kind.ENVELOPE
                    && CliConfigErrorException.CODES.contains(failed.code()) ->
                    throw new CliConfigErrorException(failed.code(), failed.message(), failed.fix());
            case CliJson.Failed failed -> throw new CliErrorResponseException(failed.describe());
            case CliJson.Ok ok -> ok.object();
        };
        if (!hasItems(root)) {
            throw new CliErrorResponseException("The OpenSpec CLI's validate output has no verdict.");
        }

        boolean allValid = true;
        for (JsonElement element : root.getAsJsonArray("items")) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject item = element.getAsJsonObject();
            boolean valid = item.has("valid") && item.get("valid").getAsBoolean();
            if (!valid) {
                allValid = false;
            }
            if (valid || !item.has("issues") || !item.get("issues").isJsonArray()) {
                continue;
            }
            String id = item.has("id") ? item.get("id").getAsString() : "";
            String type = item.has("type") ? item.get("type").getAsString() : "";
            for (JsonElement issueElement : item.getAsJsonArray("issues")) {
                if (!issueElement.isJsonObject()) {
                    continue;
                }
                JsonObject issue = issueElement.getAsJsonObject();
                String level = issue.has("level") ? issue.get("level").getAsString() : null;
                String message = issue.has("message") ? issue.get("message").getAsString() : "";
                // Use just the first line of the message for display
                String shortMessage = message.contains("\n")
                        ? message.substring(0, message.indexOf("\n")) : message;
                issues.add(new ValidationIssue(parseSeverity(level), type + "/" + id, 0,
                        shortMessage, "cli"));
            }
        }

        return new ValidationResult(allValid, issues, "cli");
    }

    /**
     * The root a {@code validate --json} run reports ({@code root: {path, source, store_id?}}, CLI 2.x), read from the
     * same output {@link #parseJsonOutput} reads. {@code source} is the CLI's own word ({@code nearest},
     * {@code declared}, {@code global_default}, ...); {@code storeId} is present for a store.
     */
    public record ValidateRoot(String path, String source, @org.jetbrains.annotations.Nullable String storeId) {
    }

    /** The run's {@link ValidateRoot}, or {@code null} when the output isn't a verdict or carries no usable root. */
    public static @org.jetbrains.annotations.Nullable ValidateRoot readRoot(CliRunner.CliResult result) {
        JsonObject report = switch (CliJson.readReport(result)) {
            case CliJson.Failed failed when hasItems(failed.payload()) -> failed.payload();
            case CliJson.Failed failed -> null;
            case CliJson.Ok ok -> ok.object();
        };
        if (!hasItems(report) || !report.has("root") || !report.get("root").isJsonObject()) return null;
        JsonObject root = report.getAsJsonObject("root");
        String path = string(root, "path");
        String source = string(root, "source");
        if (path == null || source == null) return null;
        return new ValidateRoot(path, source, string(root, "store_id"));
    }

    private static @org.jetbrains.annotations.Nullable String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static boolean hasItems(JsonObject root) {
        return root != null && root.has("items") && root.get("items").isJsonArray();
    }

    /**
     * The CLI answered {@code validate --json} with an error response instead of a verdict. Callers fall back to
     * the built-in validator, exactly as for a run that failed to execute.
     */
    public static class CliErrorResponseException extends RuntimeException {
        public CliErrorResponseException(String message) {
            super(message);
        }
    }

    /**
     * CLI 1.16+ checks that {@code openspec/config.yaml} can be read and parsed before validating anything, and
     * answers a broken file with an item-less error response instead of a verdict. Unlike the other error responses
     * this is the CLI failing the run, not the CLI being unable to answer.
     */
    public static final class CliConfigErrorException extends CliErrorResponseException {
        static final java.util.Set<String> CODES = java.util.Set.of("unparseable_config", "unreadable_config");

        private final String code;
        private final String cliMessage;
        private final String fix;

        CliConfigErrorException(String code, String message, String fix) {
            super(fix == null || fix.isBlank() ? message : message + " " + fix);
            this.code = code;
            this.cliMessage = message;
            this.fix = fix;
        }

        public String code() {
            return code;
        }

        /** The CLI's reason, without the fix. */
        public String cliMessage() {
            return cliMessage;
        }

        public String fix() {
            return fix;
        }

        /**
         * The failed result Validate reports for this response: one ERROR at {@code configPath} carrying the CLI's
         * message and fix, at line 1 (the CLI names the parse position in prose, which is not parsed out here).
         */
        public ValidationResult toResult(String configPath) {
            return new ValidationResult(false,
                    List.of(new ValidationIssue(ValidationIssue.Severity.ERROR, configPath, 1, getMessage(), "cli")),
                    "cli");
        }
    }

    /**
     * Parses the stderr/stdout from plain `openspec validate --all`.
     * stderr contains: "- Validating...", "✗ spec/actions", "✓ spec/ok"
     * stdout contains: "Totals: N passed, N failed (N items)"
     */
    public static ValidationResult parseTextOutput(CliRunner.CliResult result) {
        List<ValidationIssue> issues = new ArrayList<>();
        String combined = (result.stderr() != null ? result.stderr() : "")
                + "\n" + (result.stdout() != null ? result.stdout() : "");

        // Check for detailed error format first: ✗ [ERROR] path: message
        Matcher detailMatcher = DETAIL_ERROR.matcher(combined);
        while (detailMatcher.find()) {
            ValidationIssue.Severity severity = parseSeverity(detailMatcher.group(1));
            String path = detailMatcher.group(2).trim();
            String message = detailMatcher.group(3).trim();
            // Take first line only
            if (message.contains("\n")) {
                message = message.substring(0, message.indexOf("\n")).trim();
            }
            issues.add(new ValidationIssue(severity, path, 0, message, "cli"));
        }

        // If no detailed errors found, parse the simple ✗ lines
        if (issues.isEmpty()) {
            Matcher checkMatcher = CHECK_LINE.matcher(combined);
            while (checkMatcher.find()) {
                String item = checkMatcher.group(1).trim();
                String line = combined.substring(checkMatcher.start(), checkMatcher.start() + 1);
                if ("✗".equals(line)) {
                    issues.add(new ValidationIssue(ValidationIssue.Severity.ERROR, "", 0,
                            "Validation failed: " + item, "cli"));
                }
            }
        }

        boolean passed = result.isSuccess() &&
                issues.stream().noneMatch(i -> i.severity() == ValidationIssue.Severity.ERROR);
        return new ValidationResult(passed, issues, "cli");
    }

    private static ValidationIssue.Severity parseSeverity(String text) {
        if (text == null) return ValidationIssue.Severity.ERROR;
        return switch (text.toUpperCase()) {
            case "WARNING", "WARN" -> ValidationIssue.Severity.WARNING;
            case "INFO" -> ValidationIssue.Severity.INFO;
            default -> ValidationIssue.Severity.ERROR;
        };
    }

    // --- Gson-based JSON parsing for artifact orchestration ---

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(ArtifactStatus.class, (JsonDeserializer<ArtifactStatus>)
                    (json, typeOfT, context) -> ArtifactStatus.fromString(json.getAsString()))
            .create();

    /**
     * Parses the output of {@code openspec status --change <name> --json}, tolerating text before the JSON.
     */
    public static ChangeArtifactDag parseChangeStatus(String json) {
        return GSON.fromJson(CliJson.extractJsonPayload(json), ChangeArtifactDag.class);
    }

    /** Parses an already-read {@code status --change <name> --json} payload ({@link CliJson#read}). */
    public static ChangeArtifactDag parseChangeStatus(JsonElement payload) {
        return GSON.fromJson(payload, ChangeArtifactDag.class);
    }

    /**
     * Parses the output of {@code openspec instructions <artifact> --change <name> --json}, tolerating text before
     * the JSON.
     */
    public static ArtifactInstruction parseArtifactInstruction(String json) {
        return GSON.fromJson(CliJson.extractJsonPayload(json), ArtifactInstruction.class);
    }

    /** Parses an already-read {@code instructions} payload ({@link CliJson#read}). */
    public static ArtifactInstruction parseArtifactInstruction(JsonElement payload) {
        return GSON.fromJson(payload, ArtifactInstruction.class);
    }

}
