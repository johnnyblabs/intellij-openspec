package com.johnnyblabs.openspec.util;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.root.OpenSpecRootResolver;
import com.johnnyblabs.openspec.root.RootResolver;

public final class OpenSpecFileUtil {

    public static final String OPENSPEC_DIR = RootResolver.OPENSPEC_DIR;

    private OpenSpecFileUtil() {
    }

    private static VirtualFile getBaseDir(Project project) {
        String basePath = project.getBasePath();
        if (basePath == null) return null;
        return LocalFileSystem.getInstance().findFileByPath(basePath);
    }

    public static boolean isOpenSpecProject(Project project) {
        return getOpenSpecRoot(project) != null;
    }

    /**
     * The config of the root the CLI resolves ({@link #getOpenSpecRoot}: a store's, for a project
     * that points to one), {@code config.yaml} else {@code config.yml}, from the in-memory file system: empty when the
     * root has neither (so it links no presets), null when the root isn't resolved yet or the file can't be read.
     */
    public static @org.jetbrains.annotations.Nullable String rootConfigText(Project project) {
        VirtualFile root = OpenSpecFileUtil.getOpenSpecRoot(project);
        if (root == null) return null;
        VirtualFile file = root.findChild("config.yaml");
        if (file == null) file = root.findChild("config.yml");
        if (file == null) return "";
        if (file.isDirectory()) return null;
        try {
            return com.intellij.openapi.vfs.VfsUtilCore.loadText(file);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /**
     * The resolved {@code openspec/} directory: the project's own, an ancestor's, or a store's ({@link
     * OpenSpecRootResolver}). Reads only the in-memory file system and the resolver's cache: no refresh, no disk read,
     * no CLI, so it is safe in action updates, inspections and file-event handlers. {@code null} while the first
     * resolution is pending or when the project has no root.
     */
    public static VirtualFile getOpenSpecRoot(Project project) {
        // No IDE running (plain unit tests): there is no file system to ask. Path callers then use <project>/openspec.
        if (com.intellij.openapi.application.ApplicationManager.getApplication() == null) return null;
        VirtualFile local = findLocalPlanningRoot(project);
        if (local != null) return local;
        if (project.isDisposed()) return null;
        OpenSpecRootResolver resolver = OpenSpecRootResolver.getInstance(project);
        return resolver == null ? null : resolver.snapshot().openspecDir();
    }

    /**
     * The fast check, from the in-memory file system: {@code <project>/openspec} with a planning shape, then a module
     * content root's {@code openspec/} (for multi-module projects and test fixtures). A content root that is the
     * project directory needs a planning shape too, so a pointer-only config there goes to the resolver. A hit is
     * what the CLI resolves from the project directory, so it needs no cache.
     */
    static VirtualFile findLocalPlanningRoot(Project project) {
        VirtualFile baseDir = getBaseDir(project);
        if (baseDir != null) {
            VirtualFile root = baseDir.findChild(OPENSPEC_DIR);
            if (root != null && root.isDirectory()
                    && hasPlanningShape(root, () -> project.isDisposed() ? null
                            : com.johnnyblabs.openspec.validation.ValidationRelease.followed(project))) return root;
        }
        if (project.isDisposed()) return null;
        ProjectRootManager roots = ProjectRootManager.getInstance(project);
        if (roots == null) return null;
        for (VirtualFile contentRoot : roots.getContentRoots()) {
            if (contentRoot.equals(baseDir)) continue;
            VirtualFile root = contentRoot.findChild(OPENSPEC_DIR);
            if (root != null && root.isDirectory()) return root;
        }
        return null;
    }

    /**
     * {@code specs/} or {@code changes/} is a directory and, from 1.13.1, not a store kept at that path: the resolver's
     * rule ({@link com.johnnyblabs.openspec.root.RootResolver#excludesStoreFolders}), on the in-memory file system.
     * The release is asked for only when a folder holds store metadata.
     */
    public static boolean hasPlanningShape(VirtualFile openspecDir,
                                    java.util.function.Supplier<@org.jetbrains.annotations.Nullable String> release) {
        return isPlanningDir(openspecDir.findChild("specs"), release) || isPlanningDir(openspecDir.findChild("changes"), release);
    }

    private static boolean isPlanningDir(VirtualFile dir,
                                         java.util.function.Supplier<@org.jetbrains.annotations.Nullable String> release) {
        return dir != null && dir.isDirectory() && !(dir.findFileByRelativePath(com.johnnyblabs.openspec.root.RootResolver.STORE_METADATA) != null
                && com.johnnyblabs.openspec.root.RootResolver.excludesStoreFolders(release.get()));
    }

    /**
     * The resolved {@code openspec/} directory as a path, for code that builds paths to files that may not exist yet
     * or reads the disk directly. When nothing resolved (or the root is not on the local disk, as in test fixtures),
     * it is {@code <project>/openspec}, the path init creates. {@code null} only without a project base path.
     */
    public static @org.jetbrains.annotations.Nullable String openspecPath(Project project) {
        VirtualFile root = getOpenSpecRoot(project);
        if (root != null && root.isInLocalFileSystem()) return root.getPath();
        String base = project.getBasePath();
        return base == null ? null : base + "/" + OPENSPEC_DIR;
    }

    /** {@link #openspecPath} as a {@link java.nio.file.Path}; {@code null} only without a project base path. */
    public static java.nio.file.@org.jetbrains.annotations.Nullable Path openspecNioPath(Project project) {
        String path = openspecPath(project);
        return path == null ? null : java.nio.file.Path.of(path);
    }

    public static VirtualFile getConfigFile(Project project) {
        VirtualFile root = getOpenSpecRoot(project);
        if (root == null) return null;
        return root.findChild("config.yaml");
    }

    public static VirtualFile getSpecsDir(Project project) {
        VirtualFile root = getOpenSpecRoot(project);
        if (root == null) return null;
        return root.findChild("specs");
    }

    public static VirtualFile getChangesDir(Project project) {
        VirtualFile root = getOpenSpecRoot(project);
        if (root == null) return null;
        return root.findChild("changes");
    }

    public static VirtualFile getArchiveDir(Project project) {
        VirtualFile changesDir = getChangesDir(project);
        if (changesDir != null) {
            VirtualFile archive = changesDir.findChild("archive");
            if (archive != null && archive.isDirectory()) return archive;
        }
        // Fallback: legacy location at openspec/archive
        VirtualFile root = getOpenSpecRoot(project);
        if (root == null) return null;
        return root.findChild("archive");
    }

    public static boolean isSpecFile(VirtualFile file) {
        return file != null && "spec.md".equals(file.getName());
    }

    public static boolean isDeltaSpecFile(VirtualFile file) {
        if (file == null || !"spec.md".equals(file.getName())) return false;
        // Must be inside a specs/<domain>/spec.md structure within a change
        VirtualFile domainDir = file.getParent();
        if (domainDir == null) return false;
        VirtualFile specsDir = domainDir.getParent();
        return specsDir != null && "specs".equals(specsDir.getName());
    }

    /**
     * Whether {@code file} is under the resolved {@code openspec/} and not in the CLI's own state folder
     * ({@code openspec/.local/}, which holds a dedicated store checkout's binding and often the checkout itself). No
     * CLI release reads that folder as planning, so neither do the plugin's inspections, annotators and line markers.
     */
    public static boolean isUnderOpenSpec(VirtualFile file, Project project) {
        if (file == null) return false;
        VirtualFile root = getOpenSpecRoot(project);
        return root != null && VfsUtilCore.isAncestor(root, file, true) && !inLocalState(root.getPath(), file.getPath());
    }

    /**
     * Whether {@code file} is in the resolved root's {@code openspec/.local/}, which no CLI release reads as planning: the
     * gate inspections, annotators and line markers share. Reads only the resolver's cache.
     */
    public static boolean isLocalState(VirtualFile file, Project project) {
        if (file == null || project == null) return false;
        VirtualFile root = getOpenSpecRoot(project);
        return root != null && inLocalState(root.getPath(), file.getPath());
    }

    /** Whether {@code path} is the CLI's {@code .local/} folder under {@code openspecPath}, or inside it. Paths use '/'. */
    public static boolean inLocalState(String openspecPath, String path) {
        String local = openspecPath + "/" + com.johnnyblabs.openspec.root.RootResolver.LOCAL_STATE_DIR;
        return path.equals(local) || path.startsWith(local + "/");
    }

    public static String getDomainName(VirtualFile specFile) {
        if (specFile == null || specFile.getParent() == null) return null;
        return specFile.getParent().getName();
    }
}
