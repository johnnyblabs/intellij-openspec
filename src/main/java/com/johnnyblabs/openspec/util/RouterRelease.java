package com.johnnyblabs.openspec.util;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

/** What OpenSpec's router skill ({@code /openspec}) does on a release: whether it exists, and how it saves project rules. */
public final class RouterRelease {

    /** The router skill exists from here (2.2.0 {@code dist/core/templates/workflows/router.js}). */
    public static final String ROUTER_SINCE = "2.2.0";
    /**
     * From here the router saves a lasting project rule to {@code openspec/config.yaml} without further approval
     * ({@code project-config.js}: "A clear request needs no further approval"); 2.2.0 to 2.4.0 edit the file only after
     * the user approves the wording ({@code router.js}).
     */
    public static final String SAVES_RULES_SINCE = "2.4.1";
    /** The reference 2.4.1 added beside the router's {@code SKILL.md}, which holds that rule. */
    public static final String PROJECT_CONFIG_REFERENCE = "references/project-config.md";

    private RouterRelease() {
    }

    /** Whether the router is offered: on CLI 2.2.0+, or with no CLI detected (the lookup on use decides). */
    public static boolean offered(@Nullable String cliVersion) {
        return cliVersion == null || cliVersion.isBlank() || CliVersion.atLeast(cliVersion, ROUTER_SINCE);
    }

    /**
     * Whether the router saves a lasting project rule without asking again. The installed router's text is what the
     * agent follows, so a router that is found decides: yes when it has the project-config reference 2.4.1 added beside
     * its {@code SKILL.md}. With no router found, the detected CLI decides: 2.4.1 or later, or no CLI detected (it may
     * install a 2.4.1 router).
     */
    public static boolean savesRulesUnasked(@Nullable String cliVersion, Supplier<@Nullable Path> routerSkill) {
        Path skill = routerSkill.get();
        if (skill != null) return Files.isRegularFile(skill.resolveSibling(PROJECT_CONFIG_REFERENCE));
        return cliVersion == null || cliVersion.isBlank() || CliVersion.atLeast(cliVersion, SAVES_RULES_SINCE);
    }
}
