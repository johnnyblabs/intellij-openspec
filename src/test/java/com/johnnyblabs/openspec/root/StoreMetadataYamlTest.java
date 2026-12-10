package com.johnnyblabs.openspec.root;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A store's metadata is read with the CLI's YAML rules: an id such as {@code on}, which the CLI accepts and writes
 * bare, is the store's name, not the boolean YAML 1.1 reads, so the identity check passes.
 */
class StoreMetadataYamlTest {

    @Test
    void aStoreIdLikeABooleanMatchesItsName(@TempDir Path store) throws Exception {
        Files.createDirectories(store.resolve(RootResolver.STORE_METADATA).getParent());
        Files.writeString(store.resolve(RootResolver.STORE_METADATA), "version: 1\nid: on\n");
        RootResolution.Problem problem = RootResolver.inspectStore("on", store);
        assertTrue(problem == null || !Set.of("invalid_store_metadata", "store_identity_mismatch").contains(problem.code()),
                String.valueOf(problem));
    }
}
