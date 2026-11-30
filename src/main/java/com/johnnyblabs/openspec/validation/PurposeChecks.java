package com.johnnyblabs.openspec.validation;

import com.johnnyblabs.openspec.util.CodeFences;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A main spec's Purpose, checked as each OpenSpec release checks it:
 * <ul>
 *   <li><b>The section</b> ({@code parsers/markdown-parser.js} {@code parseSections}, {@code findSection}): the first
 *       heading, at any level, titled {@code Purpose} (any case), its text running to the next heading of the same or a
 *       higher level, trimmed. From 1.16.1 a heading's closing {@code #} sequence is dropped first, so
 *       {@code ## Purpose ##} counts. A missing or empty Purpose stops the spec's validation with one ERROR.</li>
 *   <li><b>Too brief</b> ({@code validator.js}): under {@code MIN_PURPOSE_LENGTH} (50) characters, a WARNING, on every
 *       release.</li>
 *   <li><b>A placeholder</b> ({@code validation/purpose-placeholder.js}), from 1.11.0, reported instead of too brief:
 *       the sentence {@code openspec archive} writes for a new capability anywhere in the Purpose, or a leading
 *       {@code TBD}/{@code TODO}. From 1.13.2 a lowercase marker counts only when punctuation or the end follows it.</li>
 * </ul>
 */
final class PurposeChecks {

    static final int MIN_LENGTH = com.johnnyblabs.openspec.services.SpecMerge.MIN_PURPOSE_LENGTH;
    static final String TOO_BRIEF = "Purpose section is too brief (less than 50 characters)";
    static final String PLACEHOLDER = "Purpose section is still a placeholder rather than a Purpose anyone wrote (the "
            + "sentence `openspec archive` writes for a new capability, or a `TBD`/`TODO` marker left in its place). "
            + "Replace it with what this capability is for, editing the main spec directly: a `## Purpose` in a delta is "
            + "read only when the capability is created, so it cannot replace this one.";
    static final String MISSING = "Spec must have a Purpose section. Missing required sections. Expected headers: "
            + "\"## Purpose\" and \"## Requirements\". Example:\n## Purpose\n[brief purpose]\n\n## Requirements\n"
            + "### Requirement: Clear requirement statement\nUsers SHALL ...\n\n#### Scenario: Descriptive name\n"
            + "- **WHEN** ...\n- **THEN** ...";

    /** The sentence the archive writes for a new capability: one copy, shared with the merge that writes it. */
    static final String PLACEHOLDER_PREFIX = com.johnnyblabs.openspec.services.SpecMerge.PURPOSE_PLACEHOLDER_PREFIX;
    static final String PLACEHOLDER_SUFFIX = com.johnnyblabs.openspec.services.SpecMerge.PURPOSE_PLACEHOLDER_SUFFIX;

    /** JavaScript's {@code \\s}, which {@code trim()} also strips: wider than Java's (no-break space, BOM, ...). */
    static final String JS_SPACE = "[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]";
    private static final Pattern HEADER = Pattern.compile("^(#{1,6})" + JS_SPACE + "+(.+)$");
    private static final Pattern HEADER_START = Pattern.compile("^(#{1,6})" + JS_SPACE + "+");
    private static final Pattern LEADING_SPACE = Pattern.compile("^" + JS_SPACE + "+");
    private static final Pattern TRAILING_SPACE = Pattern.compile(JS_SPACE + "+$");
    private static final Pattern CLOSING_SEQUENCE = Pattern.compile("[ \\t]+#+[ \\t]*$");
    private static final String WORD_END = "(?![\\p{L}\\p{N}\\p{M}_])";
    /** 1.11.0 to 1.13.1: a leading marker in any case. */
    private static final Pattern MARKER_ANY_CASE = Pattern.compile("^(?:TBD|TODO)" + WORD_END,
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** From 1.13.2: shouted, or followed by punctuation or the end. */
    private static final Pattern MARKER_SHOUTED = Pattern.compile("^(?:TBD|TODO)" + WORD_END);
    private static final Pattern MARKER_PUNCTUATED = Pattern.compile("^(?:TBD|TODO)" + WORD_END
            + "(?=[ \\t]*(?:\\z|\\n|[:\\-–—.,;()\\[\\]{}]))", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PURPOSE_HEADER = Pattern.compile("^ {0,3}##(?!#)[ \\t]+Purpose[ \\t]*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PURPOSE_HEADER_CLOSING = Pattern.compile("^ {0,3}##(?!#)[ \\t]+Purpose(?:[ \\t]+#+)?[ \\t]*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TOP_LEVEL_HEADER = Pattern.compile("^ {0,3}#{1,2}(?!#)[ \\t]+");

    private PurposeChecks() {
    }

    /** A Purpose finding: {@code line} is 1-based, or {@code 0} where OpenSpec reports none. */
    record Finding(ValidationIssue.Severity severity, String message, int line, String code) {
    }

    /**
     * The Purpose findings for main spec {@code raw}, following {@code release} ({@code null}: none of the
     * release-introduced rules). A {@link #MISSING} finding means OpenSpec stops the spec's validation there.
     */
    static List<Finding> check(String raw, @Nullable String release) {
        List<String> lines = Arrays.asList(normalize(raw).split("\n", -1));
        boolean[] fenced = CodeFences.mask(lines);
        String purpose = purposeContent(lines, fenced, release);
        if (purpose == null || purpose.isEmpty()) {
            return List.of(new Finding(ValidationIssue.Severity.ERROR, MISSING, 0, "spec-purpose-required"));
        }
        if (ValidationRelease.from(release, ValidationRelease.PURPOSE_PLACEHOLDER)) {
            String prose = trim(String.join("\n", unfenced(purpose)));
            boolean leading = leadingMarker(prose, release);
            if (leading || placeholderAt(prose) >= 0) {
                return List.of(new Finding(ValidationIssue.Severity.WARNING, PLACEHOLDER,
                        placeholderLine(lines, fenced, leading, release), "spec-purpose-placeholder"));
            }
        }
        if (purpose.length() < MIN_LENGTH) {
            return List.of(new Finding(ValidationIssue.Severity.WARNING, TOO_BRIEF, 0, "spec-purpose-too-brief"));
        }
        return List.of();
    }

    /** JavaScript's {@code String.prototype.trim}. */
    static String trim(String s) {
        return TRAILING_SPACE.matcher(LEADING_SPACE.matcher(s).replaceFirst("")).replaceFirst("");
    }

    static String normalize(String raw) {
        return raw.replaceFirst("^﻿", "").replaceAll("\r\n?", "\n");
    }

    /** The first Purpose section's content in document order, trimmed; {@code null} when there is none. */
    static @Nullable String purposeContent(List<String> lines, boolean[] fenced, @Nullable String release) {
        boolean closing = ValidationRelease.from(release, ValidationRelease.CLOSING_HEADING_HASHES);
        for (int i = 0; i < lines.size(); i++) {
            if (fenced[i]) continue;
            Matcher h = HEADER.matcher(lines.get(i));
            if (!h.find()) continue;
            String title = trim(closing ? CLOSING_SEQUENCE.matcher(h.group(2)).replaceFirst("") : h.group(2));
            if (!title.toLowerCase(Locale.ROOT).equals("purpose")) continue;
            int level = h.group(1).length();
            List<String> content = new ArrayList<>();
            for (int j = i + 1; j < lines.size(); j++) {
                Matcher next = fenced[j] ? null : HEADER_START.matcher(lines.get(j));
                if (next != null && next.find() && next.group(1).length() <= level) break;
                content.add(lines.get(j));
            }
            return trim(String.join("\n", content));
        }
        return null;
    }

    private static List<String> unfenced(String text) {
        List<String> lines = Arrays.asList(text.split("\n", -1));
        boolean[] fenced = CodeFences.mask(lines);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) if (!fenced[i]) out.add(lines.get(i));
        return out;
    }

    private static boolean leadingMarker(String prose, @Nullable String release) {
        if (!ValidationRelease.from(release, ValidationRelease.PURPOSE_MARKER_CASE)) {
            return MARKER_ANY_CASE.matcher(prose).find();
        }
        return MARKER_SHOUTED.matcher(prose).find() || MARKER_PUNCTUATED.matcher(prose).find();
    }

    /** Upstream's {@code generatedPlaceholderPrefixIndex}: a prefix before some suffix, or {@code -1}. */
    static int placeholderAt(String text) {
        int suffixAt = text.indexOf(PLACEHOLDER_SUFFIX);
        while (suffixAt != -1) {
            int prefixAt = text.lastIndexOf(PLACEHOLDER_PREFIX, suffixAt);
            if (prefixAt != -1) return prefixAt;
            suffixAt = text.indexOf(PLACEHOLDER_SUFFIX, suffixAt + 1);
        }
        return -1;
    }

    /** Upstream's {@code findPlaceholderLine}: the line under {@code ## Purpose} the finding points at, or 0. */
    private static int placeholderLine(List<String> lines, boolean[] fenced, boolean leading, @Nullable String release) {
        Pattern header = ValidationRelease.from(release, ValidationRelease.CLOSING_HEADING_HASHES)
                ? PURPOSE_HEADER_CLOSING : PURPOSE_HEADER;
        int headerIndex = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (!fenced[i] && header.matcher(lines.get(i)).find()) {
                headerIndex = i;
                break;
            }
        }
        if (headerIndex == -1) return 0;
        List<Integer> numbers = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (int i = headerIndex + 1; i < lines.size(); i++) {
            if (fenced[i]) continue;
            if (TOP_LEVEL_HEADER.matcher(lines.get(i)).find()) break;
            if (leading && !trim(lines.get(i)).isEmpty()) return i + 1;
            numbers.add(i + 1);
            texts.add(lines.get(i));
        }
        if (leading) return 0;
        String purpose = String.join("\n", texts);
        int prefixAt = placeholderAt(purpose);
        if (prefixAt < 0) return 0;
        int offset = purpose.substring(0, prefixAt).split("\n", -1).length - 1;
        return offset < numbers.size() ? numbers.get(offset) : 0;
    }
}
