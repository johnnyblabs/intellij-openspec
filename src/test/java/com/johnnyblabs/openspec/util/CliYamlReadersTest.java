package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.coordination.CoordinationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The readers that moved to {@link CliYaml} read a boolean word as the CLI does, as text. Each input is the captured
 * shape of its file (the 1.5.0 store registry, a store's metadata) with an id the CLI accepts and YAML 1.1 reads as
 * {@code true}: the CLI writes such an id bare ({@code stringify}), so it must read back as written.
 */
class CliYamlReadersTest {

    @Test
    void aStoreRegistryIdLikeABooleanIsItsName(@TempDir Path tmp) throws Exception {
        CoordinationPaths p = CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", tmp.toString())::get, false, "/home/test");
        Files.createDirectories(p.storesDir());
        Files.writeString(p.storeRegistryFile(), "version: 1\nstores:\n  on:\n    backend:\n      type: git\n"
                + "      local_path: /fixture/on\n");
        assertEquals("on", CoordinationService.readStoresFromDisk(p).getFirst().id());
    }
}
