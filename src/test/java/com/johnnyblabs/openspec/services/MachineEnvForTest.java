package com.johnnyblabs.openspec.services;

import java.nio.file.Path;
import java.util.Map;

/** A CLI environment for tests: nothing from the real one, only the home (and config home) a test gives. */
public final class MachineEnvForTest {

    private MachineEnvForTest() {
    }

    /** An empty environment on macOS or Linux whose home is {@code home}. */
    public static CliMachineEnvironment at(Path home) {
        return new CliMachineEnvironment(Map.of(), false, home.toString(), null);
    }

    /** The same, with the CLI running in {@code project}: its working directory, which the project markers read. */
    public static CliMachineEnvironment in(Path home, Path project) {
        return new CliMachineEnvironment(Map.of(), false, home.toString(), project);
    }

    /** The same with {@code XDG_CONFIG_HOME} set to {@code configHome}. */
    public static CliMachineEnvironment at(Path home, Path configHome) {
        return new CliMachineEnvironment(Map.of("XDG_CONFIG_HOME", configHome.toString()), false, home.toString(), null);
    }
}
