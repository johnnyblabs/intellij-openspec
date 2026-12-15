package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The time a download may take, from upstream's Git limits ({@code dist/core/presets/git.js}, 2.4.0 and 2.4.1): each
 * Git command 120 s, five for an HTTPS repo, and six for any other, which first asks Git for its SSH command. An
 * offline capture can't measure these, so they are read from the source.
 */
class PresetDownloadsTest {

    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";

    private static long limitOf(String repo) {
        String config = "presets:\n  - repo: \"" + repo + "\"\n    sha: \"" + SHA + "\"\n    use: [team]\n";
        return PresetDownloads.pending(config, Path.of("no-such-data")).get(0).limitMs();
    }

    @Test
    void anHttpsDownloadIsFiveGitCommandsAndAnyOtherSix() {
        assertEquals(5 * 120_000L, limitOf("https://example.com/acme/presets.git"));
        assertEquals(6 * 120_000L, limitOf("ssh://git@example.com/acme/presets.git"));
        assertEquals(6 * 120_000L, limitOf("git@example.com:acme/presets.git"));
    }

    @Test
    void aLinkWithoutARepoOrAFullShaIsNotADownload() {
        assertEquals(0, PresetDownloads.pending("presets:\n  - path: ./local\n    use: [team]\n",
                Path.of("no-such-data")).size());
        assertEquals(0, PresetDownloads.pending("presets:\n  - repo: \"  \"\n    sha: \"" + SHA + "\"\n",
                Path.of("no-such-data")).size());
        assertEquals(0, PresetDownloads.pending("presets:\n  - repo: 42\n    sha: \"" + SHA + "\"\n",
                Path.of("no-such-data")).size());
        assertEquals(0, PresetDownloads.pending("presets: [unclosed", Path.of("no-such-data")).size());
    }
}
