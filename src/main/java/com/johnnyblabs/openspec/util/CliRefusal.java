package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** How a CLI run that gave no answer stopped: the CLI's own refusal, or an error line from a crash. */
public final class CliRefusal {

    private CliRefusal() {
    }

    /**
     * The CLI's own refusal: its JSON error envelope's message and fix (from 1.5.0), or before that its {@code ✖ Error:}
     * line with a non-zero exit. Null when the run neither refused nor answered in those forms (a crash).
     */
    public static @Nullable String of(CliRunner.CliResult run) {
        if (CliJson.read(run) instanceof CliJson.Failed f && f.kind() == CliJson.Kind.ENVELOPE) return f.describe();
        return run.exitCode() != 0 ? ownError(run.stderr()) : null;
    }

    /**
     * The CLI's own error before 1.5.0: its message from the {@code ✖ Error:} line on (ora's symbol; {@code × Error:}
     * where the terminal has no Unicode, as on Windows), every line after it included, without colour codes. Null
     * when stderr has no such line.
     */
    public static @Nullable String ownError(@Nullable String stderr) {
        if (stderr == null) return null;
        List<String> lines = CliText.stripAnsi(stderr).lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            for (String symbol : List.of("✖ Error:", "× Error:")) {
                if (!line.startsWith(symbol)) continue;
                List<String> message = new ArrayList<>(lines.subList(i, lines.size()));
                message.set(0, line.substring(symbol.length()).strip());
                String text = String.join("\n", message).strip();
                return text.isEmpty() ? null : text;
            }
        }
        return null;
    }

    /**
     * An error line on stderr when the run gave no answer (a crash): the first line that carries {@code Error:},
     * without colour codes. Null when no line does (an update notice isn't one).
     */
    public static @Nullable String errorLine(@Nullable String stderr) {
        if (stderr == null) return null;
        return CliText.stripAnsi(stderr).lines().map(String::strip)
                .filter(l -> l.contains("Error:"))
                .findFirst().orElse(null);
    }
}
