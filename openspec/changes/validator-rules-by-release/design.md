# Design

## Context

`BuiltInValidator` gives the verdict when no CLI runs, and it follows a release (`ValidationRelease.followed`). Several rules already gate on it, such as the long-requirement rule from 1.14.1 and scenario steps from 1.16. The rules here don't gate yet. The orphan and rename readers live in `SpecMerge`, which the merge shares. The merge's own gates, such as the misplaced-section refusal from 1.16.1, already follow its release and stay as they are.

## Goals / Non-Goals

**Goals:**
- Each rule follows the followed release, proven by a capture on each side of its boundary.
- The Purpose checks are ported with each release's detection and messages.

**Non-Goals:**
- Other validator rules. The parity corpus and the existing contract tests hold those.

## Decisions

1. **Orphans.** `SpecMerge.orphans` also collects a requirement above the first `## ` section, with no section. That's harmless for the merge, whose refusal applies only under a Requirements-like header. The validator reports orphans from 1.13.1: an ERROR under such a header from 1.16.1, otherwise a WARNING, each with OpenSpec's message for its section or for "above the first `## ` section".
2. **Rename and removal bullets.** All three readers (`FROM:`, `TO:`, REMOVED entries) accept `*` and `+` from 1.13.0, and `-` only before (1.12.0 `requirement-blocks.js:230/247/248`). The merge follows its release the same way. An unpaired rename is reported from 1.13.1, by the validator and the IDE inspection alike.
3. **`skip_specs`** is read as upstream's `readBooleanMarker` reads it: `RetirementMarkers`, generalized to any marker key. From 1.7.0:
   - an honored marker suppresses the no-deltas error;
   - with any file under `specs/` it is a conflict ERROR;
   - a marker set in metadata that isn't valid is an ERROR with the reason where a capture pins it, and isn't honored, so the no-deltas error follows.

   Before 1.7.0 the key means nothing.
4. **Purpose checks** (`PurposeChecks`):
   - **The section** is found as `markdown-parser.js` finds it: the first heading titled `Purpose` at any level, its text running to the next heading of the same or a higher level. From 1.16.1 the closing `#`s are stripped first.
   - **A missing or empty Purpose** is the one ERROR OpenSpec reports for that spec, so the spec's other checks don't run.
   - **Too brief** means under 50 characters, on every release.
   - **The placeholder** check follows `findPurposePlaceholderIssue` in its three versions: 1.11.0, 1.13.2 (shouted, or punctuated lowercase) and 1.16.1 (the heading locator).

   The hashes of `purpose-placeholder.js` confirm those boundaries, and the minimum and both messages are unchanged in every `constants.js`.
5. **No release** (`null`, a CLI whose version can't be read) counts as the newest for these rules (`ValidationRelease.from`), as the merge counts it. Some of these rules make the validator laxer (bullets, `skip_specs`), so the older convention, where a missing release meant none of the newer rules, would make an unreadable version stricter than the target. A schema override the plugin can't check without a CLI counts as loadable, so `skip_specs` is honored rather than reported as invalid. From 1.8.0 the metadata schema includes `retire_capabilities`, so a non-boolean one fails a `skip_specs` marker from 1.8.0 only.
6. **Captures.** `scripts/capture-validator-rules.py` writes 45 cases on 13 releases, with default and `--strict` runs. `ValidatorRulesByReleaseContractTest` replays every delta and main spec on its release. `SkipSpecsByReleaseTest` replays the `skip_specs` cases on the platform.

## Risks / Trade-offs

- **The placeholder detection is subtle:** Unicode word ends, and case rules from 1.16.1. Captures for each case on each variant keep the port honest; a case the captures don't cover may differ.
