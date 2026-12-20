package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What CLI 2.4.1's {@code init --scope project} printed about the team's skills choice
 * ({@code rememberProjectSkillsAndReport} in {@code core/project-skills-scope.js}, and the store-pointer skip in
 * {@code core/init.js}): the line as printed, joined with its follow-up line for a failed save; {@code saved}, and the
 * config file it named, for a save. Captured as {@code init-records/<case>/init.stdout}.
 *
 * @param text  the CLI's words
 * @param saved whether it saved the choice
 * @param file  for a save, the file to commit, relative to the project
 */
public record InitScopeReport(String text, boolean saved, @Nullable String file) {

    private static final String SAVED = "Saved \"skillsScope: project\". Commit ";
    private static final String SAVED_END = " to share this choice with your team.";
    private static final String NOT_SAVED = "Could not save the skills location in ";
    private static final String NOT_SAVED_NEXT = "Update may ask again.";
    private static final String SKIPPED = "Skipped saving the skills choice because this config points to an external store.";

    /** The report in an init's stdout, or {@code null} when it printed none (below 2.4.1, or nothing to save). */
    public static @Nullable InitScopeReport from(@Nullable String stdout) {
        if (stdout == null) return null;
        List<String> lines = stdout.lines().map(String::strip).toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(SAVED) && line.endsWith(SAVED_END)) {
                return new InitScopeReport(line, true, line.substring(SAVED.length(), line.length() - SAVED_END.length()));
            }
            if (line.startsWith(NOT_SAVED)) {
                String next = i + 1 < lines.size() ? lines.get(i + 1) : "";
                return new InitScopeReport(next.startsWith(NOT_SAVED_NEXT) ? line + " " + next : line, false, null);
            }
            if (line.startsWith(SKIPPED)) return new InitScopeReport(line, false, null);
        }
        return null;
    }
}
