package com.johnnyblabs.openspec.root;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Every user-facing sentence about where the OpenSpec root lives: the Browse tree's root label and tooltip, the
 * ignored-pointer hint and notification, the editor banner on store files, and the title of a store problem. One
 * place, so the surfaces can't drift. Pure: no IntelliJ APIs.
 *
 * <p>Words follow the CLI's own user-facing text: a store named by the project's config is {@code declared}, and
 * one from the global {@code defaultStore} is the {@code global default} (upstream's fix text says "clear the stale
 * global default"). A root found in a parent folder reads {@code parent folder}. A project's own root gets no label.
 * A dedicated checkout (CLI 2.4.0, a root with a binding) is this project's own checkout of the store: never the
 * project's root, even inside it, since the CLI's {@code .local/} folder ignores itself.
 */
public final class RootProvenance {

    public static final String PLAIN_ROOT = "OpenSpec";
    private static final String SEP = " · ";

    private RootProvenance() {
    }

    /** Whether the resolved root is the project or lies inside it: nothing to tell the user. */
    public static boolean isLocal(RootResolution r, @Nullable Path projectBase) {
        if (!r.resolved()) return true;
        if (r.binding() != null) return false;
        if (projectBase == null) return false;
        return r.root().startsWith(RootResolver.canonical(projectBase));
    }

    /** The Browse tree's root label. */
    public static String treeLabel(RootResolution r, @Nullable Path projectBase) {
        if (isLocal(r, projectBase)) return PLAIN_ROOT;
        return PLAIN_ROOT + SEP + where(r);
    }

    /** The tree root's tooltip; {@code null} for a project's own root. */
    public static @Nullable String treeTooltip(RootResolution r, @Nullable Path projectBase) {
        if (isLocal(r, projectBase)) return null;
        if (r.binding() != null) {
            // Only a checkout in openspec/.local is certainly untracked: bind writes that folder's .gitignore. A
            // checkout bound elsewhere may be anything, a submodule included.
            boolean inLocalState = r.root().startsWith(r.binding().getParent());
            return "Specs live in " + r.openspecDir() + ", this project's own checkout of store '" + r.storeId()
                    + "' (bound in " + r.binding() + ")" + (inLocalState ? ", not tracked by this project's version control"
                    : "") + ". " + commitAdvice(r);
        }
        return "Specs live in " + r.openspecDir() + ", outside this project. " + commitAdvice(r);
    }

    /** The editor banner on a file under a root that isn't the project's own. */
    public static String bannerText(RootResolution r) {
        if (r.binding() != null) {
            return "This file is in this project's own checkout of OpenSpec store '" + r.storeId() + "'. "
                    + commitAdvice(r);
        }
        String where = r.storeId() != null
                ? "OpenSpec store '" + r.storeId() + "'"
                : "the OpenSpec folder " + r.openspecDir();
        return "This file is in " + where + ", outside this project. " + commitAdvice(r);
    }

    /**
     * The hint and notification when the project's own planning tree overrides a {@code store:} pointer: one the
     * release accepts, or one it refuses, with {@code doctor}'s reason.
     */
    public static @Nullable String ignoredPointerText(RootResolution r) {
        if (r.refusedPointer() != null) {
            return "config.yaml declares a store: pointer that can't be used (" + r.refusedPointer()
                    + "), so it's ignored and this project's own openspec/ tree is used.";
        }
        if (r.ignoredStoreId() == null) return null;
        return "config.yaml names store '" + r.ignoredStoreId()
                + "', but this project has its own openspec/ tree, so the store is ignored.";
    }

    /** The title of a store problem, naming the store when the problem knows it. */
    public static String problemTitle(RootResolution.Problem p) {
        // The CLI's own words: "This project needs its own checkout of '<id>'." Nothing is broken; it isn't set up.
        if (UNBOUND.equals(p.code()) && p.storeId() != null) {
            return "OpenSpec store '" + p.storeId() + "' needs its own checkout";
        }
        return p.storeId() != null
                ? "The OpenSpec store '" + p.storeId() + "' can't be used"
                : "The OpenSpec store can't be used";
    }

    /** The CLI's code for a dedicated checkout with no binding yet. */
    public static final String UNBOUND = "store_checkout_unbound";

    /**
     * The CLI's message, then its fix unless the message already ends with it (upstream does that for the doctor hint).
     * A fix the CLI addresses to an agent ({@code recovery: agent}, CLI 2.4.0) isn't shown as the user's next step:
     * the card says to ask an AI agent, and the card's Copy Fix button copies the CLI's words.
     */
    public static String problemText(RootResolution.Problem problem) {
        if (problem.agentRecovery()) return problem.message() + " " + AGENT_ADVICE;
        // The CLI words this fix for an agent ("Stop and tell the user"); the card speaks to the user.
        if (RootResolver.BINDING_INVALID_FIX.equals(problem.fix())) return problem.message() + " " + USER_BINDING_ADVICE;
        String fix = problem.fix();
        return fix == null || fix.isBlank() || problem.message().contains(fix)
                ? problem.message() : problem.message() + " " + fix;
    }

    /** What the card says for an agent's fix, in the CLI's terms: it names {@code openspec store bind}, nothing more. */
    public static final String AGENT_ADVICE = "Ask your AI agent to create the checkout and run openspec store bind"
            + " <path>, or bind a separate checkout you already have (not the registered one). Copy the agent's"
            + " instructions below.";

    /** The binding fix, for the user it asks the agent to stop for. */
    public static final String USER_BINDING_ADVICE = "The old checkout may hold uncommitted planning work, so nothing"
            + " replaces it on its own. Once you've checked it, run openspec store unbind, then openspec store bind <path>.";

    /**
     * The tree's one-line hint. An agent's problem is its title alone (the CLI's message says the same); another with a
     * recovery is the title and the CLI's message, its next step kept for the tooltip; any other is the title and text.
     */
    public static String problemHint(RootResolution.Problem problem) {
        String title = problemTitle(problem);
        if (problem.agentRecovery()) return title;
        return problem.recovery() != null ? title + ": " + problem.message() : title + ": " + problemText(problem);
    }

    /** The hint's tooltip: an agent's problem gives the CLI's message and fix word for word; another, the card's text. */
    public static String problemHintTooltip(RootResolution.Problem problem) {
        String fix = problem.fix();
        if (problem.agentRecovery() && fix != null && !fix.isBlank()) return problem.message() + " " + fix;
        return problem.recovery() == null ? problemHint(problem) : problemText(problem);
    }

    private static String where(RootResolution r) {
        if (r.binding() != null) return "store " + r.storeId() + " (declared, dedicated checkout)";
        if (r.storeId() != null) {
            String source = r.source() == RootResolution.Source.GLOBAL_DEFAULT ? "global default" : "declared";
            return "store " + r.storeId() + " (" + source + ")";
        }
        return "parent folder";
    }

    private static String commitAdvice(RootResolution r) {
        return r.storeId() != null
                ? "Commit changes from the store's own repository."
                : "Commit changes from that folder's own repository.";
    }
}
