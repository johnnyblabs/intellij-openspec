package com.johnnyblabs.openspec.util;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.intellij.util.messages.MessageBusConnection;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.util.List;

/**
 * Watches for an artifact file to be created or modified,
 * then fires a callback. Includes periodic VFS refresh as
 * fallback for external changes (e.g., Claude Code CLI).
 */
public class ArtifactFileWatcher implements Disposable {

    private static final int REFRESH_INTERVAL_MS = 5_000;
    private static final int TIMEOUT_MS = 10 * 60 * 1000; // 10 minutes

    private final String changeDir;
    private final String outputPath;
    /** {@code outputPath} resolved against the change, normalized, with {@code /}: it may lie outside the change. */
    private final String trackedPath;
    private final Runnable onFileDetected;
    private final Runnable onTimeout;

    private volatile boolean disposed = false;
    private volatile MessageBusConnection connection;
    private Timer refreshTimer;
    private Timer timeoutTimer;

    public ArtifactFileWatcher(String changeDir, String outputPath,
                               Runnable onFileDetected, Runnable onTimeout) {
        this.changeDir = changeDir;
        this.outputPath = outputPath;
        this.trackedPath = java.nio.file.Path.of(changeDir).resolve(outputPath).normalize().toString().replace('\\', '/');
        this.onFileDetected = onFileDetected;
        this.onTimeout = onTimeout;
    }

    public void start() {
        // Listen for VFS events
        connection = ApplicationManager.getApplication().getMessageBus().connect(this);
        connection.subscribe(VirtualFileManager.VFS_CHANGES, new BulkFileListener() {
                    @Override
                    public void after(@NotNull List<? extends VFileEvent> events) {
                        if (disposed) return;
                        for (VFileEvent event : events) {
                            if (event instanceof VFileCreateEvent || event instanceof VFileContentChangeEvent) {
                                String path = event.getPath();
                                if (watches(path)) {
                                    fireDetected();
                                    return;
                                }
                            }
                        }
                    }
                });

        // Periodic VFS refresh as fallback for external changes
        refreshTimer = new Timer(REFRESH_INTERVAL_MS, e -> {
            if (disposed) return;
            ApplicationManager.getApplication().executeOnPooledThread(() -> {
                VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByPath(trackedPath);
                if (file != null && file.exists() && file.getLength() > 0) {
                    fireDetected();
                }
            });
        });
        refreshTimer.setRepeats(true);
        refreshTimer.start();

        // Timeout
        timeoutTimer = new Timer(TIMEOUT_MS, e -> {
            if (disposed) return;
            dispose();
            ApplicationManager.getApplication().invokeLater(onTimeout);
        });
        timeoutTimer.setRepeats(false);
        timeoutTimer.start();
    }

    /**
     * Whether a created or changed file at {@code path} counts: anything in the change, or the tracked file itself,
     * which before OpenSpec 1.8.0 can sit outside it ({@code apply.tracks: ../todo.md}).
     */
    boolean watches(@org.jetbrains.annotations.Nullable String path) {
        return path != null && (path.startsWith(changeDir) || path.equals(trackedPath));
    }

    private void fireDetected() {
        if (disposed) return;
        dispose();
        ApplicationManager.getApplication().invokeLater(onFileDetected);
    }

    /** True between {@link #start()} and {@link #dispose()}: its timers are live. */
    /** The file it watches, relative to the change, for tests. */
    @org.jetbrains.annotations.TestOnly
    public String outputPathForTest() {
        return outputPath;
    }

    /** The change folder it watches, for tests. */
    @org.jetbrains.annotations.TestOnly
    public String changeDirForTest() {
        return changeDir;
    }

    public boolean isRunning() {
        return !disposed && (refreshTimer != null || timeoutTimer != null);
    }

    @Override
    public void dispose() {
        disposed = true;
        // Explicitly disconnect: this watcher is disposed directly (WorkflowActionPanel.disposeWatcher),
        // not through the Disposer, so the connect(this) parent never fires — the subscription would
        // otherwise leak on the app-wide VFS_CHANGES bus (one per generation).
        if (connection != null) {
            connection.disconnect();
            connection = null;
        }
        if (refreshTimer != null) {
            refreshTimer.stop();
            refreshTimer = null;
        }
        if (timeoutTimer != null) {
            timeoutTimer.stop();
            timeoutTimer = null;
        }
    }
}
