package com.johnnyblabs.openspec.validation;

import com.intellij.codeInspection.*;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import com.johnnyblabs.openspec.util.ConfigYaml;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.ArrayList;
import java.util.List;

public class ConfigValidationInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @NotNull [] checkFile(@NotNull PsiFile file,
                                                     @NotNull InspectionManager manager,
                                                     boolean isOnTheFly) {
        if (file.getVirtualFile() == null) return ProblemDescriptor.EMPTY_ARRAY;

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
        } catch (MarkedYAMLException e) {
            String problem = e.getProblem() != null ? e.getProblem() : "invalid YAML syntax";
            String location = "";
            if (e.getProblemMark() != null) {
                location = " (line " + (e.getProblemMark().getLine() + 1)
                        + ", column " + (e.getProblemMark().getColumn() + 1) + ")";
            }

            int offset = e.getProblemMark() != null ? markOffset(text, e.getProblemMark().getIndex()) : 0;
            addSyntaxError(file, manager, isOnTheFly, problems, offset, problem + location);
            // Return early — no point checking fields if YAML is unparseable
            return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
        } catch (YAMLException e) {
            // A YAML error with no position, such as SnakeYAML's alias limit: still a file the parse refuses.
            String message = e.getMessage() == null ? "invalid YAML" : e.getMessage().strip().lines().findFirst().orElse("");
            addSyntaxError(file, manager, isOnTheFly, problems, 0, message);
            return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
        } catch (RuntimeException e) {
            // `!!int` on a non-number: SnakeYAML's construction throws a NumberFormatException, with no position. The
            // CLI's parser only warns about it and reads on, so it is no syntax error here either.
            return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
        }

        // Field-level validation — only for config.yaml
        if (isConfig) {
            // A pointer-only config hands planning to a store, whose own config sets the schema. Both keys are read
            // from the parsed root, so a `schema:` inside the lifecycle: block or a value doesn't count.
            boolean schemaOrStore = parsed instanceof java.util.Map<?, ?> root
                    && (root.containsKey("schema") || root.containsKey("store"));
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
            // skillsScope (CLI 2.1+): any value but project or global, an empty one included, is what upstream's
            // config reader warns about. It ignores the value and still applies the rest of the config.
            if (parsed instanceof java.util.Map<?, ?> map && map.containsKey("skillsScope")
                    && !"project".equals(map.get("skillsScope")) && !"global".equals(map.get("skillsScope"))) {
                PsiElement element = findNonEmptyElement(file, keyOffset(text, "skillsScope"));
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

    /** CLI 2.1's own warning for an invalid {@code skillsScope}, word for word. */
    static final String INVALID_SKILLS_SCOPE = "Invalid 'skillsScope' field in config (must be \"project\" or \"global\")";

    /** Where a top-level {@code key:} starts, or 0 when it can't be found on a line of its own. */
    private static int keyOffset(String text, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^" + key + "\\s*:").matcher(text);
        return m.find() ? m.start() : 0;
    }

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
