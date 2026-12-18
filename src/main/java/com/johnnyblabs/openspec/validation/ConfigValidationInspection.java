package com.johnnyblabs.openspec.validation;

import com.intellij.codeInspection.*;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.CliYaml;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;

import java.util.ArrayList;
import java.util.List;

public class ConfigValidationInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @NotNull [] checkFile(@NotNull PsiFile file,
                                                     @NotNull InspectionManager manager,
                                                     boolean isOnTheFly) {
        if (file.getVirtualFile() == null
                || OpenSpecFileUtil.isLocalState(file.getVirtualFile(), file.getProject())) return ProblemDescriptor.EMPTY_ARRAY;

        String fileName = file.getVirtualFile().getName();
        boolean isConfig = "config.yaml".equals(fileName)
                && file.getVirtualFile().getParent() != null
                && "openspec".equals(file.getVirtualFile().getParent().getName());
        boolean isChangeMetadata = ".openspec.yaml".equals(fileName);

        if (!isConfig && !isChangeMetadata) return ProblemDescriptor.EMPTY_ARRAY;

        String text = file.getText();
        List<ProblemDescriptor> problems = new ArrayList<>();

        // YAML syntax validation — applies to both config.yaml and .openspec.yaml. From CLI 2.3.0 config.yaml is read
        // without its top-level lifecycle: block, so a problem only the block holds is not a syntax error there.
        boolean withoutLifecycle = isConfig && ValidationRelease.readsLifecycleApart(ValidationRelease.followed(file.getProject()));
        Object parsed;
        try {
            parsed = ConfigYaml.load(text, withoutLifecycle);
        } catch (CliYaml.ParseError e) {
            // The CLI's parser refuses the file: a syntax error, a duplicate key, too many aliases.
            String location = e.line() >= 0 ? " (line " + (e.line() + 1) + ", column " + (e.column() + 1) + ")" : "";
            int offset = e.index() >= 0 ? markOffset(text, e.index()) : 0;
            addSyntaxError(file, manager, isOnTheFly, problems, offset, e.problem() + location);
            // Return early — no point checking fields if YAML is unparseable
            return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
        }

        // Field-level validation — only for config.yaml
        if (isConfig) {
            String release = ValidationRelease.followed(file.getProject());
            java.util.Map<?, ?> root = parsed instanceof java.util.Map<?, ?> map ? map : null;
            // A schema: value the CLI can't use: it warns, word for word, wherever it reads the config (the workflow
            // commands where the root is local, doctor and, from 2.3.0, update where a pointer is followed), and
            // defaults the schema. So it's flagged wherever the config parses, in place of the advisory below.
            if (root != null && root.containsKey("schema")
                    && !(root.get("schema") instanceof String schema && !schema.isEmpty())) {
                PsiElement element = findNonEmptyElement(file, ConfigYaml.keyOffset(text, "schema"));
                if (element != null) {
                    problems.add(manager.createProblemDescriptor(element, INVALID_SCHEMA,
                            (LocalQuickFix) null, ProblemHighlightType.WARNING, isOnTheFly));
                }
            }
            // The advisory says the schema defaults to spec-driven, which holds wherever this config sets the run's
            // schema. It doesn't where the CLI follows a store: pointer: from 1.5.0, from an openspec/ folder with no
            // planning shape (root-selection.js), where the store's config sets the schema, or the run stops on a
            // pointer it can't follow. Beside specs/ or changes/ the pointer is read but not followed, valid or not.
            // From 2.4.0 linked presets stand in for the schema too: a new change takes the first one's schema, so
            // "defaults to spec-driven" would be wrong. Upstream has no such advisory (validate is silent on a config).
            boolean pointerFollowed = root != null && root.containsKey("store")
                    && ValidationRelease.has(release, com.johnnyblabs.openspec.root.RootResolver.STORE_POINTER)
                    && file.getVirtualFile().getParent() != null
                    && !OpenSpecFileUtil.hasPlanningShape(file.getVirtualFile().getParent(), () -> release);
            boolean schemaOrStore = root != null && (root.containsKey("schema") || pointerFollowed
                    || com.johnnyblabs.openspec.services.RetirementMarkers.presetRules(release)
                            && ConfigYaml.linksPresets(text));
            if (!schemaOrStore) {
                PsiElement element = findNonEmptyElement(file, 0);
                if (element != null) {
                    // INFORMATION, not WARNING: `openspec validate` is clean on a missing schema
                    // (upstream defaults to 'spec-driven'), so a warning squiggle would be stricter than
                    // the CLI. This is an advisory-only nudge, mirroring the built-in validator's
                    // config-schema-required INFO.
                    problems.add(manager.createProblemDescriptor(
                            element,
                            "OpenSpec config.yaml has no 'schema' field; it defaults to 'spec-driven' "
                                    + "— add one to be explicit",
                            (LocalQuickFix) null,
                            ProblemHighlightType.INFORMATION,
                            isOnTheFly));
                }
            }
            // A store: key beside a planning tree: from 1.5.0 the CLI reads it but doesn't follow it, and warns on
            // new change, status and doctor (an accepted value) or new change, doctor and update (a refused one). Its
            // own words, less the "Warning:" prefix the severity carries, with the file named as in the project. In a
            // config-only folder the CLI follows the pointer or stops on it, which the root's problem reports.
            com.johnnyblabs.openspec.root.RootResolver.StoreKey store =
                    ValidationRelease.has(release, com.johnnyblabs.openspec.root.RootResolver.STORE_POINTER)
                            ? com.johnnyblabs.openspec.root.RootResolver.storeKey(text, release) : null;
            if (store != null && file.getVirtualFile().getParent() != null
                    && OpenSpecFileUtil.hasPlanningShape(file.getVirtualFile().getParent(), () -> release)) {
                PsiElement element = findNonEmptyElement(file, ConfigYaml.keyOffset(text, "store"));
                if (element != null) {
                    String message = store.refused()
                            ? com.johnnyblabs.openspec.root.RootResolver.invalidStoreField(CONFIG_NAME, release)
                            : com.johnnyblabs.openspec.root.RootResolver.ignoredDeclaration(CONFIG_NAME, store.acceptedId());
                    problems.add(manager.createProblemDescriptor(element, message,
                            (LocalQuickFix) null, ProblemHighlightType.WARNING, isOnTheFly));
                }
            }
            // skillsScope (CLI 2.1+): any value but project or global, an empty one included, is what upstream's
            // config reader warns about. It ignores the value and still applies the rest of the config.
            if (parsed instanceof java.util.Map<?, ?> map && map.containsKey("skillsScope")
                    && !"project".equals(map.get("skillsScope")) && !"global".equals(map.get("skillsScope"))) {
                PsiElement element = findNonEmptyElement(file, ConfigYaml.keyOffset(text, "skillsScope"));
                if (element != null) {
                    problems.add(manager.createProblemDescriptor(element, INVALID_SKILLS_SCOPE,
                            (LocalQuickFix) null, ProblemHighlightType.WARNING, isOnTheFly));
                }
            }
            // No `profile:` nag: `profile` is the GLOBAL workflow profile (`openspec config profile`),
            // never a project config.yaml field, and it's absent from a clean `openspec init` config and
            // from upstream's Zod schema. Nagging for it warned on a CLI-clean file (and implied an
            // off-model concept). The "Profile field absent is accepted" validation scenario already
            // documents that absence is a non-issue.
        }

        return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
    }

    /** How the store warnings name the file: the CLI gives its absolute path, the editor the project's own. */
    static final String CONFIG_NAME = com.johnnyblabs.openspec.root.RootResolver.OPENSPEC_DIR + "/config.yaml";

    /** The CLI's own warning for a {@code schema:} that isn't a non-empty string, word for word (1.3.0 to 2.4.1). */
    static final String INVALID_SCHEMA = "Invalid 'schema' field in config (must be non-empty string)";

    /** CLI 2.1's own warning for an invalid {@code skillsScope}, word for word. */
    static final String INVALID_SKILLS_SCOPE = "Invalid 'skillsScope' field in config (must be \"project\" or \"global\")";

    private static PsiElement findNonEmptyElement(PsiFile file, int offset) {
        PsiElement element = file.findElementAt(offset);
        if (element == null) element = file.getFirstChild();
        while (element != null && element.getTextLength() == 0) {
            element = element.getParent();
        }
        return element;
    }

    private static void addSyntaxError(PsiFile file, InspectionManager manager, boolean isOnTheFly,
                                       List<ProblemDescriptor> problems, int offset, String problem) {
        PsiElement target = findNonEmptyElement(file, offset);
        if (target != null) {
            problems.add(manager.createProblemDescriptor(target, "YAML syntax error: " + problem,
                    (LocalQuickFix) null, ProblemHighlightType.ERROR, isOnTheFly));
        }
    }

    /**
     * The editor offset of a SnakeYAML mark. The mark counts code points, the editor UTF-16 units; a mark at the end
     * of the file (an unclosed bracket) is one past the last character, so it is kept on the last one.
     */
    static int markOffset(String text, int markIndex) {
        if (markIndex <= 0 || text.isEmpty()) return 0;
        int offset = text.offsetByCodePoints(0, Math.min(markIndex, text.codePointCount(0, text.length())));
        return Math.min(offset, text.length() - 1);
    }
}
