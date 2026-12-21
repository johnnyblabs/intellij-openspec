package com.johnnyblabs.openspec.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The {@code update-guard} captures ({@code scripts/capture-update-guard.py}): per case, the dry run's plan and what the
 * real non-interactive command then did, in the same project and HOME. Missing files fail rather than read as empty.
 */
public final class UpdateGuardCases {

    /** Every captured case, as the script names them. */
    public static final List<String> NAMES = List.of("definite-clean", "possible-clean", "edited", "unverified",
            "edited-force", "added-file", "switch-edited", "init-machine", "init-project", "init-machine-eve", "init-terminal-eve",
            "init-terminal-global", "init-terminal-global-eve");

    private UpdateGuardCases() {
    }

    /** The dry run's output ({@code update --dry-run [--force] --json}) as a run that exited 0. */
    public static CliRunner.CliResult plan(String version, String name) {
        return new CliRunner.CliResult(0, required(version, name + ".plan.json"), "");
    }

    /** A captured {@code update-dry-run} case of {@code version}, for tests outside this package. */
    public static CliRunner.CliResult dryRun(String version, String name) {
        return UpdatePlanContractTest.captured(version + "/update-dry-run", name);
    }

    /** The real run: its exit code, stdout and stderr. */
    public static CliRunner.CliResult run(String version, String name) {
        String exit = required(version, name + ".exit").strip();
        return new CliRunner.CliResult(Integer.parseInt(exit), required(version, name + ".stdout"),
                optional(version, name + ".stderr"));
    }

    /** The real run's arguments, as the capture ran them ({@code <case>.args}, one per line). */
    public static List<String> args(String version, String name) {
        return required(version, name + ".args").lines().toList();
    }

    /** The first screen of the same command under a pseudo-terminal ({@code <case>.tty}, init-terminal-* cases only). */
    public static String terminalScreen(String version, String name) {
        return required(version, name + ".tty");
    }

    /** Whether the real run changed the machine's skill folders. */
    public static boolean globalChanged(String version, String name) {
        String v = required(version, name + ".global").strip();
        assertFalse(v.isEmpty(), "empty .global for " + version + "/" + name);
        return v.equals("changed");
    }

    /** Whether the real run is an {@code init} rather than an {@code update}. */
    public static boolean isInit(String name) {
        return name.startsWith("init-");
    }

    /** Whether the case's plan is the forced one ({@code --dry-run --force}). */
    public static boolean isForced(String name) {
        return name.endsWith("-force");
    }

    private static String required(String version, String file) {
        String text = read(version, file);
        assertNotNull(text, "fixture missing: " + version + "/update-guard/" + file);
        return text;
    }

    private static String optional(String version, String file) {
        String text = read(version, file);
        return text == null ? "" : text;
    }

    private static String read(String version, String file) {
        String path = "/fixtures/cli/" + version + "/update-guard/" + file;
        try (InputStream is = UpdateGuardCases.class.getResourceAsStream(path)) {
            return is == null ? null : new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
