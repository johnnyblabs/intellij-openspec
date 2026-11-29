package com.johnnyblabs.openspec.util;

import java.nio.file.Path;

/** Test access to the real-CLI matrix's package lookup from other packages. */
public final class CliMatrixRealCliTestAccess {

    private CliMatrixRealCliTestAccess() {
    }

    /** The release's {@code bin/openspec.js} in the capture cache ({@code OSP_CAPTURE_CACHE}). */
    public static Path bin(String version) {
        return CliMatrixRealCliTest.bin(version);
    }
}
