package com.johnnyblabs.openspec.validation;

/** Test access to {@link BuiltInValidatorRulesTest#withPurpose} from other packages. */
public final class BuiltInValidatorRulesTestAccess {
    private BuiltInValidatorRulesTestAccess() {
    }

    public static String withPurpose(String spec) {
        return BuiltInValidatorRulesTest.withPurpose(spec);
    }
}
