package com.johnnyblabs.openspec.services;

import java.util.Collection;

/**
 * Where a project's OpenSpec skills are, as the scope line says it: in the project, only on this machine, or nowhere.
 * <p>
 * Upstream's two verdicts (2.1+ {@code dist/core/global-skills.js}), read as the CLI reads them: "in the project" is
 * {@code projectHasOwnSkills} (never the home folder; otherwise any tool set up in the project, commands included:
 * {@link AiToolDetectionService#projectHasOwnSkills()}), and "on this machine" is {@code readGlobalSkills} finding a
 * skill in any of the CLI's machine folders ({@link HomeSkills#holdsAnyOnMachine}). Contract-tested against upstream's
 * verdict for every captured layout ({@code scope-verdict.json}).
 */
public enum ProjectSkillsScope {
    /** The project has OpenSpec skills of its own. */
    IN_PROJECT,
    /** The project has none, and the machine has some. */
    ON_MACHINE,
    /** Neither has any. */
    NONE;

    /**
     * The verdict from upstream's two: the project's own skills ({@code projectHasOwnSkills}), else the machine's.
     *
     * @param skillNames the detected release's OpenSpec skill names
     */
    public static ProjectSkillsScope of(boolean projectHasOwnSkills, HomeSkills home, Collection<String> skillNames) {
        if (projectHasOwnSkills) return IN_PROJECT;
        return home.holdsAnyOnMachine(skillNames) ? ON_MACHINE : NONE;
    }
}
