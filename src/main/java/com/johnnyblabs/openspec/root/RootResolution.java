package com.johnnyblabs.openspec.root;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * The outcome of resolving a project's OpenSpec root, in the CLI's terms ({@code openspec context --json}).
 *
 * @param root    the directory that holds {@code openspec/}, canonicalized; {@code null} when nothing resolved
 * @param source  how it resolved; {@code null} when nothing resolved
 * @param storeId the store id for a store-backed root
 * @param problem why a declared or default store could not be used; {@code null} when there is none to show
 * @param warning a non-fatal note, such as a {@code store:} pointer ignored next to a local planning tree
 * @param binding the binding file a dedicated checkout resolved through (the CLI's {@code root.binding}, from 2.4.0)
 * @param dedicatedProject the directory whose config declares a dedicated checkout, resolved or not: where the
 *                         binding lives, so its changes re-resolve
 * @param refusedPointer why the release refused a {@code store:} value it ignored beside the local planning tree
 *                       ({@code doctor}'s {@code root_pointer_invalid} reason); {@code null} when there was none
 */
public record RootResolution(@Nullable Path root, @Nullable Source source, @Nullable String storeId,
                             @Nullable Problem problem, @Nullable String warning, @Nullable String ignoredStoreId,
                             @Nullable Path binding, @Nullable Path dedicatedProject, @Nullable String refusedPointer) {

    /** A resolution with no refused store pointer. */
    public RootResolution(@Nullable Path root, @Nullable Source source, @Nullable String storeId,
                          @Nullable Problem problem, @Nullable String warning, @Nullable String ignoredStoreId,
                          @Nullable Path binding, @Nullable Path dedicatedProject) {
        this(root, source, storeId, problem, warning, ignoredStoreId, binding, dedicatedProject, null);
    }

    /** Whether a {@code store:} key was ignored beside the local planning tree, accepted or refused. */
    public boolean pointerIgnored() {
        return ignoredStoreId != null || refusedPointer != null;
    }

    /** A resolution that didn't come through a dedicated checkout. */
    public RootResolution(@Nullable Path root, @Nullable Source source, @Nullable String storeId,
                          @Nullable Problem problem, @Nullable String warning, @Nullable String ignoredStoreId) {
        this(root, source, storeId, problem, warning, ignoredStoreId, null, null);
    }

    /** A resolution with no ignored store pointer. */
    public RootResolution(@Nullable Path root, @Nullable Source source, @Nullable String storeId,
                          @Nullable Problem problem, @Nullable String warning) {
        this(root, source, storeId, problem, warning, null);
    }

    /** Where a root came from. {@link #cliName()} is the CLI's {@code root.source} value. */
    public enum Source {
        NEAREST("nearest"), DECLARED("declared"), GLOBAL_DEFAULT("global_default");

        private final String cliName;

        Source(String cliName) {
            this.cliName = cliName;
        }

        public String cliName() {
            return cliName;
        }
    }

    /**
     * A reason a store root can't be used, with the CLI's diagnostic code. {@code storeId} names the store the
     * pointer or the global default asked for, when one did; the plugin's titles use it, the CLI's text doesn't.
     * {@code recovery} is the CLI's (from 2.4.0): {@link #AGENT} when an agent may act on the fix, {@link #USER}
     * when it must stop for the user, {@code null} when the CLI gives none.
     */
    public record Problem(String code, String message, @Nullable String fix, @Nullable String storeId,
                          @Nullable String recovery) {
        public static final String AGENT = "agent";
        public static final String USER = "user";

        public Problem(String code, String message, @Nullable String fix, @Nullable String storeId) {
            this(code, message, fix, storeId, null);
        }

        public Problem(String code, String message, @Nullable String fix) {
            this(code, message, fix, null, null);
        }

        public boolean agentRecovery() {
            return AGENT.equals(recovery);
        }
    }

    public static RootResolution none() {
        return new RootResolution(null, null, null, null, null);
    }

    static RootResolution problem(Problem problem) {
        return new RootResolution(null, null, null, problem, null);
    }

    /** A dedicated checkout's problem: no root, and the declaring project whose binding to watch. */
    static RootResolution dedicatedProblem(Problem problem, Path dedicatedProject) {
        return new RootResolution(null, null, null, problem, null, null, null, dedicatedProject);
    }

    public boolean resolved() {
        return root != null;
    }

    public boolean storeBacked() {
        return storeId != null;
    }

    /** The {@code openspec/} directory under the root, or {@code null} when nothing resolved. */
    public @Nullable Path openspecDir() {
        return root == null ? null : root.resolve(RootResolver.OPENSPEC_DIR);
    }
}
