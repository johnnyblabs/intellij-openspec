package com.johnnyblabs.openspec.coordination;

import com.johnnyblabs.openspec.services.CliMachineEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Both platform legs of the data-dir rule from a single JVM. The rule is upstream's {@code getGlobalDataDir}, whose
 * string each release's own run gives in {@code GlobalDataDirContractTest}; here each branch is pinned by name, the
 * string compared on every host (a Windows string isn't a path on macOS or Linux), and on the host whose platform it is
 * also as the {@link Path} {@link CoordinationPaths} reads.
 */
class CoordinationPathsCrossPlatformTest {

    private static final String LOCAL_APP_DATA = "C:\\Users\\Me\\AppData\\Local";
    private static final boolean WINDOWS_HOST = java.io.File.separatorChar == '\\';

    private static String dataDir(Map<String, String> env, boolean windows, String home) {
        return new CliMachineEnvironment(env, windows, home, null).globalDataDirString();
    }

    @Test
    void windowsWithLocalAppDataResolvesUnderOpenspec() {
        assertEquals(LOCAL_APP_DATA + "\\openspec", dataDir(Map.of("LOCALAPPDATA", LOCAL_APP_DATA), true, "C:\\Users\\Me"));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsSeparatorsAreBackslashesOnWindowsHost() {
        // On the Windows matrix leg the string is a path: the registry the plugin reads is fully backslash-delimited.
        Map<String, String> env = new HashMap<>();
        env.put("LOCALAPPDATA", LOCAL_APP_DATA);
        CoordinationPaths p = CoordinationPaths.resolve(env::get, true, "C:\\Users\\Me");
        assertEquals(Path.of(LOCAL_APP_DATA, "openspec"), p.globalDataDir());
        String reg = p.storeRegistryFile().toString();
        assertTrue(reg.endsWith("openspec\\stores\\registry.yaml"), reg);
        assertFalse(reg.contains("/"), reg);
    }

    @Test
    void xdgOverridesWindowsBranch() {
        // A POSIX-looking value is joined by path.win32: its slashes become backslashes.
        assertEquals("\\xdg\\data\\openspec",
                dataDir(Map.of("XDG_DATA_HOME", "/xdg/data", "LOCALAPPDATA", LOCAL_APP_DATA), true, "C:\\Users\\Me"));
    }

    /** Upstream tests {@code if (xdgDataHome)}: only an empty value is unset, and white space is used as given. */
    @Test
    void anEmptyXdgIsUnsetAndWhiteSpaceIsUsed() {
        assertEquals(LOCAL_APP_DATA + "\\openspec",
                dataDir(Map.of("XDG_DATA_HOME", "", "LOCALAPPDATA", LOCAL_APP_DATA), true, "C:\\Users\\Me"));
        assertEquals("   \\openspec",
                dataDir(Map.of("XDG_DATA_HOME", "   ", "LOCALAPPDATA", LOCAL_APP_DATA), true, "C:\\Users\\Me"));
        assertEquals("   /openspec", dataDir(Map.of("XDG_DATA_HOME", "   "), false, "/home/test"));
    }

    /** Upstream: with no {@code LOCALAPPDATA} (or an empty one), the profile's {@code AppData\Local}. */
    @Test
    void windowsWithoutLocalAppDataUsesTheProfilesAppData() {
        assertEquals("C:\\Users\\Me\\AppData\\Local\\openspec", dataDir(Map.of(), true, "C:\\Users\\Me"));
        assertEquals("C:\\Users\\Me\\AppData\\Local\\openspec", dataDir(Map.of("LOCALAPPDATA", ""), true, "C:\\Users\\Me"));
        assertEquals(" \\openspec", dataDir(Map.of("LOCALAPPDATA", " "), true, "C:\\Users\\Me"));
    }

    /** An empty home (and the test form's {@code null}) joins to a relative folder, resolved where the CLI runs. */
    @Test
    void anEmptyHomeGivesARelativeFolder() {
        assertEquals(".local/share/openspec", dataDir(Map.of(), false, ""));
        assertEquals("AppData\\Local\\openspec", dataDir(Map.of(), true, ""));
        CoordinationPaths p = CoordinationPaths.resolve(new HashMap<String, String>()::get, false, null);
        assertEquals(Path.of("").toAbsolutePath().resolve(".local").resolve("share").resolve("openspec"), p.globalDataDir());
    }

    @Test
    void realHomeUsesUnixShare() {
        assertEquals("/home/test/.local/share/openspec", dataDir(Map.of(), false, "/home/test"));
        assertEquals("/home/test/.local/share/openspec", dataDir(Map.of("LOCALAPPDATA", "/lad"), false, "/home/test"));
        if (!WINDOWS_HOST) {
            assertEquals(Path.of("/home/test/.local/share/openspec"),
                    CoordinationPaths.resolve(new HashMap<String, String>()::get, false, "/home/test").globalDataDir());
        }
    }

    @Test
    void storesAndWorksetsResolveUnderDataDirOnEitherLeg() {
        Map<String, String> env = new HashMap<>();
        env.put("LOCALAPPDATA", LOCAL_APP_DATA);
        assertChildrenOfDataDir(CoordinationPaths.resolve(env::get, true, "C:\\Users\\Me"));
        assertChildrenOfDataDir(CoordinationPaths.resolve(new HashMap<String, String>()::get, false, "/home/test"));
    }

    /** A data dir this platform can't hold as a path is read where nothing is, never the IDE's own folder. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void anUnusableDataDirIsReadWhereNothingIs() {
        Map<String, String> env = new HashMap<>();
        env.put("LOCALAPPDATA", " ");
        Path dir = CoordinationPaths.resolve(env::get, true, "C:\\Users\\Me").globalDataDir();
        assertEquals(CoordinationPaths.UNREADABLE, dir.getParent().getFileName().toString());
    }

    /**
     * A data dir no platform can hold as a path (a NUL) is read where nothing is: under the folder the CLI runs in when
     * one is known, else the IDE's, and never at the CLI's own name for it.
     */
    @Test
    void aDataDirThatIsNoPathIsReadWhereNothingIs() {
        Map<String, String> env = Map.of("XDG_DATA_HOME", "a\u0000b");
        Path project = Path.of("").toAbsolutePath().resolve("project");
        assertEquals(project.resolve(CoordinationPaths.UNREADABLE).resolve("openspec"),
                CoordinationPaths.of(new CliMachineEnvironment(env, false, "/home/test", project)).globalDataDir());
        assertEquals(Path.of("").toAbsolutePath().resolve(CoordinationPaths.UNREADABLE).resolve("openspec"),
                CoordinationPaths.resolve(env::get, false, "/home/test").globalDataDir());
    }

    /** The test form passes LOCALAPPDATA on: off Windows its string is one name, so the name itself is compared. */
    @Test
    void theTestFormReadsLocalAppData() {
        Map<String, String> env = Map.of("LOCALAPPDATA", "D:\\lad");
        Path dir = CoordinationPaths.resolve(env::get, true, "C:\\Users\\Me").globalDataDir();
        if (WINDOWS_HOST) assertEquals(Path.of("D:\\lad\\openspec"), dir);
        else assertEquals("D:\\lad\\openspec", dir.getFileName().toString());
    }

    private static void assertChildrenOfDataDir(CoordinationPaths p) {
        Path data = p.globalDataDir();
        assertEquals(data.resolve(CoordinationPaths.STORES_DIR_NAME), p.storesDir());
        assertEquals(data.resolve(CoordinationPaths.WORKSETS_DIR_NAME), p.worksetsDir());
        assertEquals(data, p.storesDir().getParent());
        assertEquals(data, p.worksetsDir().getParent());
        assertEquals(CoordinationPaths.REGISTRY_FILE_NAME, p.storeRegistryFile().getFileName().toString());
        assertEquals(CoordinationPaths.WORKSETS_FILE_NAME, p.worksetsFile().getFileName().toString());
    }
}
