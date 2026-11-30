package com.johnnyblabs.openspec.validation;

import com.intellij.codeInspection.*;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DeltaSpecInspection extends LocalInspectionTool {

    private static final Pattern DELTA_SECTION_PATTERN = Pattern.compile(
            "^## (ADDED|MODIFIED|REMOVED|RENAMED) Requirements", Pattern.MULTILINE);
    private static final Pattern FULL_SPEC_PATTERN = Pattern.compile(
            "^## (Requirements|Purpose)", Pattern.MULTILINE);
    /** Delta blocks: the change's ADDED/MODIFIED/REMOVED/RENAMED sections also take {@code ###Requirement:}. */
    private static final Pattern REQUIREMENT_PATTERN =
            com.johnnyblabs.openspec.util.SpecPatterns.DELTA_REQUIREMENT_HEADER;
    /** The main spec a MODIFIED block is copied from: the canonical space is required there. */
    private static final Pattern MAIN_SPEC_REQUIREMENT_PATTERN =
            com.johnnyblabs.openspec.util.SpecPatterns.REQUIREMENT_HEADER;
    private static final Pattern SCENARIO_PATTERN = Pattern.compile(
            "^#{4} Scenario:.+", Pattern.MULTILINE);
    // REMOVED metadata markers, tolerant of both bold forms: **Reason:** (colon inside) and **Reason**: (colon outside).
    private static final Pattern REMOVED_REASON_PATTERN = Pattern.compile("\\*\\*\\s*Reason\\s*:?\\s*\\*\\*", Pattern.CASE_INSENSITIVE);
    private static final Pattern REMOVED_MIGRATION_PATTERN = Pattern.compile("\\*\\*\\s*Migration\\s*:?\\s*\\*\\*", Pattern.CASE_INSENSITIVE);

    @Override
    public ProblemDescriptor @NotNull [] checkFile(@NotNull PsiFile file,
                                                     @NotNull InspectionManager manager,
                                                     boolean isOnTheFly) {
        if (!OpenSpecFileUtil.isDeltaSpecFile(file.getVirtualFile())) {
            return ProblemDescriptor.EMPTY_ARRAY;
        }

        // Fence-masked (offset-preserving) so fenced code never satisfies or triggers rules — CLI 1.6 parity.
        String text = BuiltInValidator.maskFences(file.getText());
        List<ProblemDescriptor> problems = new ArrayList<>();

        // Skip full specs (## Requirements / ## Purpose) — only delta specs need ADDED/MODIFIED/REMOVED/RENAMED
        if (!DELTA_SECTION_PATTERN.matcher(text).find() && !FULL_SPEC_PATTERN.matcher(text).find()) {
            PsiElement element = findNonEmptyElement(file, 0);
            if (element != null) {
                problems.add(manager.createProblemDescriptor(
                        element,
                        "Delta spec should contain ADDED, MODIFIED, REMOVED, or RENAMED sections",
                        (LocalQuickFix) null,
                        ProblemHighlightType.WARNING,
                        isOnTheFly));
            }
        }

        // Structural validation of requirement blocks within delta sections
        Matcher sectionMatcher = DELTA_SECTION_PATTERN.matcher(text);
        // Unpaired renames, read exactly as OpenSpec's reader (and the merge, and the built-in validator) pair them.
        String raw = file.getText();
        String[] rawLines = raw.split("\n", -1);
        // Followed release, as the validator follows it: unpaired renames from 1.13.1, `*`/`+` bullets from 1.13.0.
        String release = ValidationRelease.followed(file.getProject());
        List<com.johnnyblabs.openspec.services.SpecMerge.Unpaired> unpaired =
                ValidationRelease.has(release, ValidationRelease.UNPAIRED_RENAMES)
                        ? com.johnnyblabs.openspec.services.SpecMerge.summarize(raw,
                                ValidationRelease.has(release, ValidationRelease.RENAME_BULLETS)).unpaired()
                        : List.of();
        for (com.johnnyblabs.openspec.services.SpecMerge.Unpaired u : unpaired) {
            int offset = 0;
            for (int i = 0; i < u.line() - 1 && i < rawLines.length; i++) offset += rawLines[i].length() + 1;
            PsiElement element = findNonEmptyElement(file, Math.min(offset, Math.max(0, raw.length() - 1)));
            if (element != null) {
                String missing = "FROM".equals(u.side()) ? "TO" : "FROM";
                problems.add(manager.createProblemDescriptor(element,
                        "RENAMED " + u.side() + ": \"" + u.name() + "\" has no matching " + missing + ": line. "
                                + "Write each rename as a FROM: line followed immediately by its TO: line.",
                        (LocalQuickFix) null, ProblemHighlightType.ERROR, isOnTheFly));
            }
        }

        while (sectionMatcher.find()) {
            String sectionType = sectionMatcher.group(1);
            int sectionHeaderOffset = sectionMatcher.start();
            int sectionStart = sectionMatcher.end();

            // Find end of section (next ## heading or end)
            Pattern nextH2 = Pattern.compile("^## ", Pattern.MULTILINE);
            Matcher nextH2Matcher = nextH2.matcher(text);
            int sectionEnd = text.length();
            if (nextH2Matcher.find(sectionStart)) {
                sectionEnd = nextH2Matcher.start();
            }
            String sectionContent = text.substring(sectionStart, sectionEnd);

            if ("RENAMED".equals(sectionType)) {
                // RENAMED holds FROM:/TO: pairs, not requirement blocks. Unpaired renames are marked from
                // SpecMerge's reading below; bare `FROM: Old` lines are ignored, as OpenSpec ignores them.
                continue;
            }

            Matcher reqMatcher = REQUIREMENT_PATTERN.matcher(sectionContent);
            while (reqMatcher.find()) {
                String reqHeader = reqMatcher.group(1).trim();
                int nextReq = findNext(REQUIREMENT_PATTERN, sectionContent, reqMatcher.end());
                String reqContent = sectionContent.substring(reqMatcher.end(), nextReq);

                PsiElement element = findNonEmptyElement(file, sectionStart + reqMatcher.start());
                if (element == null) continue;

                if ("REMOVED".equals(sectionType)) {
                    // Reason/Migration is an OpenSpec authoring convention, not an upstream rule — the
                    // @fission-ai/openspec client validates REMOVED blocks by name only. Advisory (WARNING),
                    // not ERROR, and the markers tolerate both **Reason:** and **Reason**: forms.
                    boolean hasReason = REMOVED_REASON_PATTERN.matcher(reqContent).find();
                    boolean hasMigration = REMOVED_MIGRATION_PATTERN.matcher(reqContent).find();
                    if (!hasReason || !hasMigration) {
                        String missing = !hasReason && !hasMigration ? "**Reason** and **Migration**"
                                : !hasReason ? "**Reason**" : "**Migration**";
                        problems.add(manager.createProblemDescriptor(
                                element,
                                "REMOVED requirement '" + reqHeader + "' should contain " + missing + " fields",
                                (LocalQuickFix) null,
                                ProblemHighlightType.WARNING,
                                isOnTheFly));
                    }
                } else {
                    if (!SCENARIO_PATTERN.matcher(reqContent).find()) {
                        String detail = "MODIFIED".equals(sectionType)
                                ? "MODIFIED requirement '" + reqHeader + "' must include full updated content with at least one scenario"
                                : "ADDED requirement '" + reqHeader + "' must have at least one scenario";

                        // Offer quick-fix for MODIFIED requirements if main spec has the requirement
                        LocalQuickFix fix = null;
                        if ("MODIFIED".equals(sectionType)) {
                            String capability = OpenSpecFileUtil.getDomainName(file.getVirtualFile());
                            String mainSpecBlock = findRequirementInMainSpec(
                                    file.getProject(), capability, reqHeader);
                            if (mainSpecBlock != null) {
                                fix = new CopyRequirementFromMainSpec(capability, reqHeader, mainSpecBlock);
                            }
                        }

                        problems.add(manager.createProblemDescriptor(
                                element,
                                detail,
                                fix,
                                ProblemHighlightType.ERROR,
                                isOnTheFly));
                    }
                }
            }
        }

        return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
    }

    private static PsiElement findNonEmptyElement(PsiFile file, int offset) {
        PsiElement element = file.findElementAt(offset);
        if (element == null) element = file.getFirstChild();
        while (element != null && element.getTextLength() == 0) {
            element = element.getParent();
        }
        return element;
    }

    private int findNext(Pattern pattern, String content, int from) {
        Matcher m = pattern.matcher(content);
        if (m.find(from)) {
            return m.start();
        }
        return content.length();
    }

    static String findRequirementInMainSpec(Project project, String capability, String reqName) {
        if (capability == null || reqName == null) return null;
        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(project);
        if (root == null) return null;
        VirtualFile specsDir = root.findChild("specs");
        if (specsDir == null) return null;
        VirtualFile capDir = specsDir.findChild(capability);
        if (capDir == null) return null;
        VirtualFile specFile = capDir.findChild("spec.md");
        if (specFile == null) return null;

        try {
            String content = new String(specFile.contentsToByteArray(), StandardCharsets.UTF_8);
            Matcher reqMatcher = MAIN_SPEC_REQUIREMENT_PATTERN.matcher(content);
            while (reqMatcher.find()) {
                String name = reqMatcher.group(1).trim();
                if (reqName.equals(name)) {
                    int blockEnd = findNextStatic(MAIN_SPEC_REQUIREMENT_PATTERN, content, reqMatcher.end());
                    // Also stop at next ## heading
                    Matcher h2 = Pattern.compile("^## ", Pattern.MULTILINE).matcher(content);
                    if (h2.find(reqMatcher.end())) {
                        blockEnd = Math.min(blockEnd, h2.start());
                    }
                    return content.substring(reqMatcher.start(), blockEnd).stripTrailing();
                }
            }
        } catch (IOException e) {
            // Can't read main spec — no fix available
        }
        return null;
    }

    private static int findNextStatic(Pattern pattern, String content, int from) {
        Matcher m = pattern.matcher(content);
        if (m.find(from)) {
            return m.start();
        }
        return content.length();
    }

    private static class CopyRequirementFromMainSpec implements LocalQuickFix {
        private final String capability;
        private final String reqName;
        private final String mainSpecBlock;

        CopyRequirementFromMainSpec(String capability, String reqName, String mainSpecBlock) {
            this.capability = capability;
            this.reqName = reqName;
            this.mainSpecBlock = mainSpecBlock;
        }

        @Override
        public @NotNull String getFamilyName() {
            return "Copy requirement from main spec";
        }

        @Override
        public @NotNull String getName() {
            return "Copy '" + reqName + "' from " + capability + "/spec.md";
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            PsiFile psiFile = descriptor.getPsiElement().getContainingFile();
            if (psiFile == null) return;

            String text = psiFile.getText();
            // Find the requirement line in the delta spec
            Matcher reqMatcher = REQUIREMENT_PATTERN.matcher(text);
            while (reqMatcher.find()) {
                String name = reqMatcher.group(1).trim();
                if (!reqName.equals(name)) continue;

                // Find the end of this requirement block
                int blockEnd = findNextStatic(REQUIREMENT_PATTERN, text, reqMatcher.end());
                // Also stop at next ## heading
                Matcher h2 = Pattern.compile("^## ", Pattern.MULTILINE).matcher(text);
                if (h2.find(reqMatcher.end())) {
                    blockEnd = Math.min(blockEnd, h2.start());
                }

                // Replace the requirement block with the main spec content
                String before = text.substring(0, reqMatcher.start());
                String after = text.substring(blockEnd);
                String newText = before + mainSpecBlock + "\n\n" + after;

                com.intellij.openapi.editor.Document document =
                        com.intellij.psi.PsiDocumentManager.getInstance(project).getDocument(psiFile);
                if (document != null) {
                    com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project, () ->
                            document.setText(newText));
                }
                return;
            }
        }
    }
}
