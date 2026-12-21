package com.johnnyblabs.openspec.model;

import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OpenSpecConfig {
    private String schema;
    private String version;
    private Map<String, String> profile;
    private String context;
    private Map<String, List<String>> rules;
    private @Nullable SkillsScope skillsScope;

    /**
     * The team's recorded skills scope ({@code skillsScope:}, CLI 2.1+). {@code openspec update} writes it when a team
     * keeps project skills, and from 2.4.1 so does {@code openspec init --scope project} with a tool, which the plugin
     * runs only for Install into this project. The plugin's own code reads it and never writes it, so there is no
     * setter.
     */
    public enum SkillsScope {
        PROJECT, GLOBAL;

        /** {@code project} or {@code global}, as 2.1 accepts them; anything else is no recorded choice. */
        static @Nullable SkillsScope parse(@Nullable Object value) {
            if ("project".equals(value)) return PROJECT;
            if ("global".equals(value)) return GLOBAL;
            return null;
        }
    }

    public OpenSpecConfig() {
    }

    @SuppressWarnings("unchecked")
    public static OpenSpecConfig fromMap(Map<String, Object> map) {
        OpenSpecConfig config = new OpenSpecConfig();
        if (map == null) return config;

        Object schemaVal = map.get("schema");
        if (schemaVal instanceof String s) config.setSchema(s);

        Object versionVal = map.get("version");
        if (versionVal instanceof String s) config.setVersion(s);

        Object contextVal = map.get("context");
        if (contextVal instanceof String s) config.setContext(s);

        // 2.1 warns about any other value and keeps the rest of the config, so this never fails the load.
        config.skillsScope = SkillsScope.parse(map.get("skillsScope"));

        Object profileVal = map.get("profile");
        if (profileVal instanceof Map<?, ?> m) {
            Map<String, String> profile = new LinkedHashMap<>();
            m.forEach((k, v) -> {
                if (k instanceof String key && v instanceof String val) {
                    profile.put(key, val);
                }
            });
            config.setProfile(profile);
        }

        config.setRules(rules(map.get("rules")));

        return config;
    }

    public String getSchema() {
        return schema;
    }

    public void setSchema(String schema) {
        this.schema = schema;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public Map<String, String> getProfile() {
        return profile != null ? profile : Collections.emptyMap();
    }

    public void setProfile(Map<String, String> profile) {
        this.profile = profile;
    }

    public String getContext() {
        return context != null ? context : "";
    }

    public void setContext(String context) {
        this.context = context;
    }

    /** The recorded skills scope, or {@code null} when the config records none (or an invalid one). */
    public @Nullable SkillsScope getSkillsScope() {
        return skillsScope;
    }

    /** Each artifact id's rules, as {@link #rules(Object)} reads them. */
    public Map<String, List<String>> getRules() {
        return rules != null ? rules : Collections.emptyMap();
    }

    public void setRules(Map<String, List<String>> rules) {
        this.rules = rules;
    }

    /**
     * The config's {@code rules:} as every release reads it ({@code readProjectConfig} in {@code project-config.js}):
     * a mapping from artifact id to a list of strings. An artifact whose value isn't a list of strings loses all its
     * rules, empty strings are dropped, and an artifact left with none is left out. Anything but a mapping is no rules.
     * Keys are JavaScript object keys ({@link #jsKey}), so integer-like keys come first, ascending, then the rest in the
     * config's order ({@code config-yaml/rules-odd-keys}). A key that is a list or mapping is left out: the CLI turns it
     * into text such as {@code [ x, y ]}, which names no artifact.
     */
    static Map<String, List<String>> rules(Object value) {
        Map<String, List<String>> rules = new LinkedHashMap<>();
        if (!(value instanceof Map<?, ?> m)) return rules;
        m.forEach((k, v) -> {
            String key = jsKey(k);
            if (key == null || !(v instanceof List<?> list)) return;
            List<String> kept = new ArrayList<>();
            for (Object rule : list) {
                if (!(rule instanceof String s)) return;
                if (!s.isEmpty()) kept.add(s);
            }
            if (!kept.isEmpty()) rules.put(key, List.copyOf(kept));
        });
        Map<String, List<String>> ordered = new LinkedHashMap<>();
        rules.keySet().stream().filter(OpenSpecConfig::isArrayIndex).sorted(java.util.Comparator.comparingLong(Long::parseLong))
                .forEach(k -> ordered.put(k, rules.get(k)));
        rules.forEach(ordered::putIfAbsent);
        return ordered;
    }

    /** A key as a JavaScript object holds it: {@code ~} is {@code ""}, {@code -0} is {@code "0"}, {@code 1.50} is {@code "1.5"}; null for a collection. */
    static @Nullable String jsKey(Object key) {
        if (key == null) return "";
        if (key instanceof String s) return s;
        if (key instanceof Boolean b) return b.toString();
        if (key instanceof Number n) return jsNumber(n);
        return null;
    }

    /** JavaScript's {@code String(number)} (ECMA-262 Number::toString) for a YAML number. */
    static String jsNumber(Number n) {
        return jsNumber(n.doubleValue()); // a JavaScript number is a double
    }

    private static String jsNumber(double d) {
        if (Double.isNaN(d)) return "NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
        if (d == 0) return "0";
        String sign = d < 0 ? "-" : "";
        java.math.BigDecimal exact = new java.math.BigDecimal(Double.toString(Math.abs(d))).stripTrailingZeros();
        String digits = exact.unscaledValue().toString();
        int k = digits.length();
        int point = k - exact.scale(); // the decimal point's place after the first digit run: value = 0.digits × 10^point
        if (k <= point && point <= 21) return sign + digits + "0".repeat(point - k);
        if (0 < point && point <= 21) return sign + digits.substring(0, point) + "." + digits.substring(point);
        if (-6 < point && point <= 0) return sign + "0." + "0".repeat(-point) + digits;
        int e = point - 1;
        String exp = (e < 0 ? "-" : "+") + Math.abs(e);
        return sign + digits.charAt(0) + (k == 1 ? "" : "." + digits.substring(1)) + "e" + exp;
    }

    /** A canonical array index, which a JavaScript object lists first. */
    private static boolean isArrayIndex(String key) {
        if (key.isEmpty() || key.length() > 10 || (key.length() > 1 && key.charAt(0) == '0')) return false;
        for (int i = 0; i < key.length(); i++) if (key.charAt(i) < '0' || key.charAt(i) > '9') return false;
        return Long.parseLong(key) < 4294967295L;
    }
}
