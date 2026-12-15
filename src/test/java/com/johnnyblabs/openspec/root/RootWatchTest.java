package com.johnnyblabs.openspec.root;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Which file events re-resolve the root: here, a dedicated checkout's binding folder and file. */
class RootWatchTest {

    private static final OpenSpecRootResolver.Watched WATCHED = new OpenSpecRootResolver.Watched(
            "/p/app/openspec", null, "/x/registry.yaml", "/x/config.json", "/p/openspec/.local");

    @Test
    void theBindingFolderAndItsChildrenReResolve() {
        assertTrue(WATCHED.matches("/p/openspec/.local"), "the folder appearing or going");
        assertTrue(WATCHED.matches("/p/openspec/.local/store-checkout.yaml"), "binding or unbinding");
        assertTrue(WATCHED.matches("/p/openspec/.local/demo"), "a checkout cloned beside it");
    }

    @Test
    void filesInsideACheckoutThereDoNot() {
        assertFalse(WATCHED.matches("/p/openspec/.local/demo/openspec/specs/a/spec.md"));
        assertFalse(WATCHED.matches("/p/openspec/.localx"));
    }

    @Test
    void withoutADedicatedCheckoutNothingThereMatches() {
        OpenSpecRootResolver.Watched plain = new OpenSpecRootResolver.Watched("/p/app/openspec", null, null, null);
        assertFalse(plain.matches("/p/openspec/.local/store-checkout.yaml"));
    }

    @Test
    void aCheckoutDeclaredAboveTheProjectWatchesThatFoldersOpenspecAndLocalState(@org.junit.jupiter.api.io.TempDir Path tmp)
            throws java.io.IOException {
        Path w = tmp.toRealPath();
        Path registry = w.resolve("data/openspec/stores/registry.yaml");
        Path config = w.resolve("config/openspec/config.json");
        Path above = w.resolve("mono/openspec/.local");
        Path inside = w.resolve("mono/app/openspec/.local");

        List<String> parent = OpenSpecRootResolver.flatWatchRoots(w.resolve("mono/app").toString(), registry, config, above);
        List<String> own = OpenSpecRootResolver.flatWatchRoots(w.resolve("mono/app").toString(), registry, config, inside);
        List<String> none = OpenSpecRootResolver.flatWatchRoots(w.resolve("mono/app").toString(), registry, config, null);

        String data = sys(registry.getParent());
        String conf = sys(config.getParent());
        assertEquals(List.of(data, conf, sys(above.getParent()), sys(above)), parent);
        assertEquals(List.of(data, conf), own, "the project's own tree is watched already");
        assertEquals(List.of(data, conf), none);
    }

    @Test
    void theProjectsOwnLocalStateKeepsTheIdesSpellingOfTheProject(@org.junit.jupiter.api.io.TempDir Path tmp)
            throws java.io.IOException {
        Path real = java.nio.file.Files.createDirectories(tmp.toRealPath().resolve("app"));
        Path link;
        try {
            link = java.nio.file.Files.createSymbolicLink(tmp.toRealPath().resolve("link"), real);
        } catch (UnsupportedOperationException | java.io.IOException e) {
            org.junit.jupiter.api.Assumptions.abort("no directory links here");
            return;
        }

        // Opened through the link: events arrive under the link, while the resolver names the real folder.
        assertEquals(link.resolve("openspec/.local"), OpenSpecRootResolver.localStateFolder(link.toString(), real));
        // Declared above the project: the canonical folder, which the flat watch reports as such.
        assertEquals(tmp.toRealPath().resolve("openspec/.local"),
                OpenSpecRootResolver.localStateFolder(link.toString(), tmp.toRealPath()));
        assertNull(OpenSpecRootResolver.localStateFolder(link.toString(), null));
    }

    private static String sys(Path p) {
        return p.toString().replace('\\', '/');
    }
}
