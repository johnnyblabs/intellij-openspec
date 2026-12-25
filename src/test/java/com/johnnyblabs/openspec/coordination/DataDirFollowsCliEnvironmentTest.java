package com.johnnyblabs.openspec.coordination;

import com.johnnyblabs.openspec.root.RootResolver;
import com.johnnyblabs.openspec.services.CliMachineEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The data dir is read from the environment the CLI is given ({@link CliMachineEnvironment#current}), the one its
 * config file is read from, not the IDE process's. A test JVM's two environments agree, so the CLI's is replaced here
 * by one the process doesn't have.
 */
class DataDirFollowsCliEnvironmentTest {

    @TempDir
    Path tmp;

    @AfterEach
    void restore() {
        CliMachineEnvironment.setCurrentForTest(null);
    }

    private void cliEnvironment(Map<String, String> env) {
        CliMachineEnvironment.setCurrentForTest(cwd -> new CliMachineEnvironment(env, false, tmp.resolve("home").toString(), cwd));
    }

    @Test
    void resolveAndTheRootResolversInputsReadTheClisEnvironment() {
        Path data = tmp.resolve("a");
        Path config = tmp.resolve("b");
        cliEnvironment(Map.of("XDG_DATA_HOME", data.toString(), "XDG_CONFIG_HOME", config.toString()));
        assertEquals(data.resolve("openspec"), CoordinationPaths.resolve().globalDataDir());
        Path project = tmp.resolve("project");
        RootResolver.Inputs inputs = RootResolver.Inputs.host("2.4.1", project);
        assertEquals(data.resolve("openspec"), inputs.dataPaths().globalDataDir());
        assertEquals(config.resolve("openspec"), inputs.globalConfigFile().getParent());
    }

    /** A relative data dir (an XDG_DATA_HOME of white space) resolves in the project the CLI runs in. */
    @Test
    void aRelativeDataDirResolvesInTheProject() {
        assumeFalse(java.io.File.separatorChar == '\\', "Java's Windows paths refuse a segment ending in a space");
        cliEnvironment(Map.of("XDG_DATA_HOME", " "));
        Path project = tmp.resolve("project");
        assertEquals(project.resolve(" ").resolve("openspec"), RootResolver.Inputs.host("2.4.1", project).dataPaths().globalDataDir());
        assertEquals(project.resolve(" ").resolve("openspec"), CoordinationPaths.resolve(project).globalDataDir());
    }
}
