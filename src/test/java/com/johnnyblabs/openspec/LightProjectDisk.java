package com.johnnyblabs.openspec;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Files a light test writes on disk at its project's base path. The light project, and that folder, are shared by
 * every later light test in the JVM, so a test deletes what it wrote there through {@link #delete}.
 *
 * <p>Deleting on disk alone isn't enough: the virtual file system keeps the deleted folder until it is refreshed, and
 * the file watcher's refresh comes when it comes. Until then a later test's {@code OpenSpecFileUtil.getOpenSpecRoot}
 * finds a deleted {@code openspec/} at the base path and takes it over the fixture's.
 */
public final class LightProjectDisk {

    private LightProjectDisk() {
    }

    /** Deletes {@code relative} under the project's base path, if it's there, and refreshes the virtual file system. */
    public static void delete(Project project, String relative) throws IOException {
        Path base = Path.of(project.getBasePath());
        Path root = base.resolve(relative);
        if (Files.exists(root)) {
            try (Stream<Path> paths = Files.walk(root)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
        VirtualFile dir = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base);
        if (dir != null) VfsUtil.markDirtyAndRefresh(false, true, true, dir);
    }
}
