package com.johnnyblabs.openspec.root;

import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The resolver cases the CLI captures don't reach (a symlinked registry path, a store kept at {@code specs/}, a store
 * whose {@code specs} is a file, releases before stores, default-store values the CLI won't write), on real temp
 * directories. The captured cases live in
 * {@link StoreRootContractTest}.
 */
class RootResolverTest {

    @TempDir
    Path tmp;
    Path w;

    @BeforeEach
    void setUp() throws IOException {
        w = tmp.toRealPath();
    }

    @Test
    void aStoreWhoseSpecsPathIsAFileIsUnhealthy() throws IOException {
        Path store = store("demo");
        Files.delete(store.resolve("openspec/specs"));
        Files.writeString(store.resolve("openspec/specs"), "x");
        register("demo", store);
        pointer("app", "demo");

        assertEquals("unhealthy_store_root", resolve("app", "2.1.1").problem().code());
    }

    /** An unreadable release is never stricter than the CLI: a store with only a config is healthy, as from 1.6.0. */
    @Test
    void anUnknownReleaseJudgesStoreHealthByTheNewestRule() throws IOException {
        Path store = Files.createDirectories(w.resolve("bare/openspec"));
        Files.writeString(store.resolve("config.yaml"), "schema: spec-driven\n");
        assertNull(RootResolver.healthProblem(w.resolve("bare"), null));
        assertNull(RootResolver.healthFailure(w.resolve("bare"), null));
        assertEquals("Missing openspec/specs/. Missing openspec/changes/. Missing openspec/changes/archive/.",
                RootResolver.healthProblem(w.resolve("bare"), "1.5.0"));
        Files.writeString(store.resolve("changes"), "x");
        assertNull(RootResolver.healthFailure(w.resolve("bare"), null), "no ENOTDIR from 1.6.0");
        assertNotNull(RootResolver.healthFailure(w.resolve("bare"), "1.5.0"));
    }

    @Test
    void aStoreReachedThroughASymlinkResolvesToItsRealPath() throws IOException {
        Path store = store("demo");
        Path link = w.resolve("link-to-demo");
        try {
            Files.createSymbolicLink(link, store);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "symlinks unavailable here: " + e);
        }
        register("demo", link);
        pointer("app", "demo");

        RootResolution r = resolve("app", "2.1.1");

        assertEquals(store, r.root(), "canonicalized as the CLI does");
        assertEquals(RootResolution.Source.DECLARED, r.source());
    }

    @Test
    void aStoreKeptAtSpecsIsNotAPlanningShape() throws IOException {
        // The recommended ~/openspec/<id> layout with a store whose id is "specs" must not make ~ a root.
        Files.createDirectories(w.resolve("home/openspec/specs/.openspec-store"));
        Files.writeString(w.resolve("home/openspec/specs/.openspec-store/store.yaml"), "version: 1\nid: specs\n");
        Files.createDirectories(w.resolve("home/project"));

        assertFalse(resolve("home/project", "2.1.1").resolved());
    }

    @Test
    void aStoreKeptAtSpecsWasPlanningBefore1131AndAnUnreadableReleaseStaysLocal() throws IOException {
        Files.createDirectories(w.resolve("home/openspec/specs/.openspec-store"));
        Files.writeString(w.resolve("home/openspec/specs/.openspec-store/store.yaml"), "version: 1\nid: specs\n");
        Files.createDirectories(w.resolve("home/project"));

        assertEquals(RootResolver.canonical(w.resolve("home")), resolve("home/project", "1.13.0").root(), "1.13.0 counts it");
        assertFalse(resolve("home/project", "1.13.1").resolved(), "1.13.1 doesn't");
        assertEquals(RootResolver.canonical(w.resolve("home")), resolve("home/project", null).root(),
                "no release: nothing store-related applies, as anUnreadableReleaseHonorsNoStoreSource");
    }

    @Test
    void beforeStoresAPointerConfigIsAPlainLocalRoot() throws IOException {
        Path store = store("demo");
        register("demo", store);
        pointer("app", "demo");

        RootResolution r = resolve("app", "1.4.1");

        assertEquals(w.resolve("app"), r.root());
        assertEquals(RootResolution.Source.NEAREST, r.source());
        assertNull(r.warning());
    }

    @Test
    void anUnreadableReleaseHonorsNoStoreSource() throws IOException {
        Path store = store("demo");
        register("demo", store);
        pointer("app", "demo");

        assertEquals(w.resolve("app"), resolve("app", null).root());
    }

    @Test
    void anEmptyOrNonStringDefaultStoreIsUnset() throws IOException {
        register("demo", store("demo"));
        Files.createDirectories(w.resolve("noroot"));
        // An empty default is captured; null and non-string values the CLI can't be made to write are covered here.
        for (String value : new String[]{"null", "{}"}) {
            writeGlobalConfig("{\"defaultStore\": " + value + "}");
            assertFalse(resolve("noroot", "2.1.1").resolved(), value);
            assertNull(resolve("noroot", "2.1.1").problem(), value);
        }
        writeGlobalConfig("not json");
        assertNull(resolve("noroot", "2.1.1").problem());
    }

    @Test
    void theGlobalConfigFollowsUpstreamsDirectoryRules() {
        assertEquals(Path.of("/x/openspec/config.json"),
                GlobalConfigPaths.configFile(Map.of("XDG_CONFIG_HOME", "/x")::get, true, "/h"));
        assertEquals(Path.of("C:/Users/u/AppData/Roaming/openspec/config.json"),
                GlobalConfigPaths.configFile(Map.of("APPDATA", "C:/Users/u/AppData/Roaming")::get, true, "/h"));
        assertEquals(Path.of("/h/AppData/Roaming/openspec/config.json"),
                GlobalConfigPaths.configFile(k -> null, true, "/h"));
        assertEquals(Path.of("/h/.config/openspec/config.json"),
                GlobalConfigPaths.configFile(k -> null, false, "/h"));
    }

    // ---- Helpers ----------------------------------------------------------------------------------------------------

    // ---- Dedicated checkouts (2.4.0): the rules no capture reaches --------------------------------------------------

    private void dedicated(String dir, String id) throws IOException {
        Files.createDirectories(w.resolve(dir).resolve("openspec"));
        Files.writeString(w.resolve(dir).resolve("openspec/config.yaml"),
                "store:\n  id: " + id + "\n  checkout: dedicated\n");
    }

    private void binding(String dir, String body) throws IOException {
        Path file = RootResolver.bindingFile(w.resolve(dir));
        Files.createDirectories(file.getParent());
        Files.writeString(file, body);
    }

    private String bindingFor(String dir, String store, Path checkout, String project) {
        return "version: 1\nstore: " + store + "\npath: " + checkout.toString().replace('\\', '/') + "\nproject: "
                + project + "\n";
    }

    @Test
    void aBindingMadeForThePathWithATrailingSeparatorIsAnotherProject() throws IOException {
        Path checkout = store("demo");
        dedicated("app", "demo");
        // Upstream compares the strings: a path that differs only by a separator is not this project.
        binding("app", bindingFor("app", "demo", checkout, w.resolve("app") + "/"));

        RootResolution r = resolve("app", "2.4.0");

        assertEquals("store_checkout_binding_invalid", r.problem().code());
        assertTrue(r.problem().message().contains("This directory looks copied or moved."), r.problem().message());
        assertEquals(RootResolution.Problem.USER, r.problem().recovery());
        assertEquals(w.resolve("app"), r.dedicatedProject());
    }

    @Test
    void aBindingMadeForThePathInAnotherCaseIsAnotherProject() throws IOException {
        Path checkout = store("demo");
        dedicated("app", "demo");
        binding("app", bindingFor("app", "demo", checkout, w.resolve("APP").toString()));

        assertEquals("store_checkout_binding_invalid", resolve("app", "2.4.0").problem().code());
    }

    @Test
    void aMatchingBindingResolvesWithItsFile() throws IOException {
        Path checkout = store("demo");
        dedicated("app", "demo");
        binding("app", bindingFor("app", "demo", checkout, w.resolve("app").toString()));

        RootResolution r = resolve("app", "2.4.0");

        assertEquals(checkout, r.root());
        assertEquals(RootResolver.bindingFile(w.resolve("app")), r.binding());
        assertEquals("demo", r.storeId());
    }

    @Test
    void aRelativeCheckoutPathResolvesFromWhereResolutionStarts() throws IOException {
        Path checkout = store("demo");
        dedicated("app", "demo");
        Files.createDirectories(w.resolve("app/sub"));
        binding("app", "version: 1\nstore: demo\npath: ../stores/demo\nproject: " + w.resolve("app") + "\n");

        assertEquals(checkout, resolve("app", "2.4.0").root(), "from the project directory");
        // From a subfolder the same path names another folder, as it does for a CLI run there.
        RootResolution sub = resolve("app/sub", "2.4.0");
        assertEquals("store_checkout_binding_invalid", sub.problem().code());
        assertTrue(sub.problem().message().endsWith("../stores/demo does not exist."), sub.problem().message());
    }

    @Test
    void aGitFileBelowTheProjectIsANestedCheckoutButOneAtTheProjectIsNot() throws IOException {
        store("demo");
        dedicated("app", "demo");
        Files.createDirectories(w.resolve("app/sub"));
        Files.writeString(w.resolve("app/sub/.git"), "gitdir: elsewhere\n");
        Files.writeString(w.resolve("app/.git"), "gitdir: elsewhere\n");

        RootResolution nested = resolve("app/sub", "2.4.0");
        assertEquals("store_checkout_project_mismatch", nested.problem().code());
        assertEquals(RootResolution.Problem.USER, nested.problem().recovery());
        assertEquals("store_checkout_unbound", resolve("app", "2.4.0").problem().code(), "the project's own .git is not nested");
    }

    @Test
    void aLocalStateFolderThatIsAFileMeansNoBinding() throws IOException {
        dedicated("app", "demo");
        Files.writeString(w.resolve("app/openspec/.local"), "x");

        RootResolution r = resolve("app", "2.4.0");

        assertEquals("store_checkout_unbound", r.problem().code());
        assertEquals(RootResolution.Problem.AGENT, r.problem().recovery());
        assertEquals(w.resolve("app"), r.dedicatedProject(), "unbound still names its project, whose binding is watched");
    }

    @Test
    void aBindingWithADuplicateKeyCannotBeRead() throws IOException {
        Path checkout = store("demo");
        dedicated("app", "demo");
        binding("app", bindingFor("app", "demo", checkout, w.resolve("app").toString()) + "store: demo\n");

        RootResolution r = resolve("app", "2.4.0");

        assertEquals("store_checkout_binding_invalid", r.problem().code());
        assertTrue(r.problem().message().contains("store-checkout.yaml cannot be read ("), r.problem().message());
        assertFalse(r.problem().message().contains("it needs store, path, and project"), r.problem().message());
    }

    @Test
    void aMapIsAPointerOnlyFrom240InThatReleasesWords() throws IOException {
        Path config = w.resolve("c.yaml");
        Files.writeString(config, "store:\n  id: demo\n  checkout: dedicated\n");

        RootResolver.Pointer before = RootResolver.readPointer(config, "2.3.0");
        RootResolver.Pointer from = RootResolver.readPointer(config, "2.4.0");

        assertEquals(RootResolver.NON_STRING, before.malformed());
        assertEquals("demo", from.value());
        assertEquals("dedicated", from.checkout());
        assertEquals("the store key must be a single store id string", RootResolver.pointerProblem(RootResolver.NON_STRING, "2.3.0"));
        assertEquals("the store key must be a store id, or a map with id and checkout",
                RootResolver.pointerProblem(RootResolver.NON_STRING, "2.4.0"));
        assertEquals("the store key must be a single store id string", RootResolver.pointerProblem(RootResolver.NON_STRING, null));
    }

    @Test
    void theUnboundHintIgnoresAStoreMetadataThatDoesNotParse() throws IOException {
        Path checkout = store("demo");
        Files.writeString(checkout.resolve(".openspec-store/store.yaml"), "id: [unclosed\n");
        register("demo", checkout);
        dedicated("app", "demo");

        String fix = resolve("app", "2.4.0").problem().fix();

        assertTrue(fix.contains("You can base it on the registered checkout at " + checkout + ", but"), fix);
    }

    @Test
    void aParentFolderDeclaringTheCheckoutIsTheProjectWhoseBindingCounts() throws IOException {
        Path checkout = store("demo");
        dedicated("mono", "demo");
        Files.createDirectories(w.resolve("mono/module/src"));
        binding("mono", bindingFor("mono", "demo", checkout, w.resolve("mono").toString()));

        RootResolution r = resolve("mono/module/src", "2.4.0");

        assertEquals(checkout, r.root());
        assertEquals(w.resolve("mono"), r.dedicatedProject(), "the declaring folder, not where resolution started");
        assertEquals(RootResolver.bindingFile(w.resolve("mono")), r.binding());
    }

    private RootResolution resolve(String cwd, String release) {
        return RootResolver.resolve(w.resolve(cwd), new RootResolver.Inputs(w.resolve("config/openspec/config.json"),
                CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", w.resolve("data").toString())::get, false, null),
                release));
    }

    private Path store(String id) throws IOException {
        Path store = w.resolve("stores").resolve(id);
        Files.createDirectories(store.resolve(".openspec-store"));
        Files.writeString(store.resolve(".openspec-store/store.yaml"), "version: 1\nid: " + id + "\n");
        Files.createDirectories(store.resolve("openspec/specs"));
        Files.writeString(store.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        return store;
    }

    private void register(String id, Path root) throws IOException {
        Path registry = w.resolve("data/openspec/stores/registry.yaml");
        Files.createDirectories(registry.getParent());
        String existing = Files.exists(registry) ? Files.readString(registry) : "version: 1\nstores:\n";
        Files.writeString(registry, existing + "  " + id + ":\n    backend:\n      type: git\n      local_path: "
                + root.toString().replace('\\', '/') + "\n");
    }

    private void pointer(String dir, String id) throws IOException {
        Files.createDirectories(w.resolve(dir).resolve("openspec"));
        Files.writeString(w.resolve(dir).resolve("openspec/config.yaml"), "store: " + id + "\n");
    }

    private void defaultStore(String id) throws IOException {
        writeGlobalConfig("{\"defaultStore\": \"" + id + "\"}");
    }

    private void writeGlobalConfig(String json) throws IOException {
        Path config = w.resolve("config/openspec/config.json");
        Files.createDirectories(config.getParent());
        Files.writeString(config, json);
    }

    /** The store key as the inspection reads it: accepted, refused, or nothing for no key or an unparseable config. */
    @Test
    void storeKeyReadsTheKeyAsTheReleaseDoes() {
        assertEquals(new RootResolver.StoreKey("demo", false), RootResolver.storeKey("store: demo\n", "2.4.1"));
        assertEquals(new RootResolver.StoreKey(null, true), RootResolver.storeKey("store: 42\n", "2.4.1"));
        assertEquals(new RootResolver.StoreKey(null, true), RootResolver.storeKey("store:\n  id: demo\n", "2.3.0"));
        assertEquals(new RootResolver.StoreKey("demo", false), RootResolver.storeKey("store:\n  id: demo\n", "2.4.0"));
        assertNull(RootResolver.storeKey("schema: spec-driven\n", "2.4.1"), "no key");
        assertNull(RootResolver.storeKey("store: demo\nstore: other\n", "2.4.1"),
                "a config the CLI can't parse is reported as unreadable, not as a refused pointer");
    }
}
