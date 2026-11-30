# Proposal

## Why

The built-in validator, which gives the verdict when no CLI runs, applies some of OpenSpec's rules on every release, where upstream introduced them at one release:

- **A requirement outside every delta section.** The plugin reports it on every release. Upstream reports nothing before 1.13.1, a WARNING on 1.13.1–1.16.0, and from 1.16.1 an ERROR under an unrecognized `## ... Requirement(s)` header. Upstream also reports one above the first `## ` section, which the plugin skips (`validator.js`).
- **`*`/`+` rename bullets** are read on every release; upstream reads them from 1.13.0 (`requirement-blocks.js`).
- **`skip_specs`** suppresses the no-deltas error on every release; upstream honors it from 1.7.0.
- **Unpaired renames** are an ERROR on every release; upstream reports them from 1.13.1.
- **`skip_specs`'s two errors are missing.** From 1.7.0, an honored marker beside any file under `specs/` is a conflict ERROR, and a marker in change metadata that isn't valid is an ERROR (and isn't honored).
- **Main spec Purpose checks are missing.** Every release stops a main spec with no Purpose, or an empty one, at one ERROR, and warns on a Purpose under 50 characters. From 1.11.0 it warns on a placeholder Purpose instead: the sentence `openspec archive` writes for a new capability, or a leading `TBD`/`TODO` (`purpose-placeholder.js`). From 1.13.2 a lowercase marker counts only before punctuation, and from 1.16.1 `## Purpose ##` is read as the Purpose (`markdown-parser.js`). The plugin checks none of these.

## What Changes

- Each rule follows the release the validator follows: the detected CLI, or the target with none.
- The orphan rule adds the above-the-first-section case.
- The validator gains the Purpose checks: too brief on every release, and the placeholder warning from 1.11.0 with each release's detection and OpenSpec's messages.
- The delta IDE inspection follows the same release for unpaired renames and bullets.
- Captures of 45 cases on 13 releases (1.6.0, 1.7.0, 1.10.0, 1.11.0, 1.12.0, 1.13.0, 1.13.1, 1.13.2, 1.14.0, 1.16.0, 1.16.1, 2.1.1, 2.2.0), default and `--strict`.
- Out of scope, tracked separately: the orphan finder's finer details by release (comment masking, closing `##` on section names), the 1.16.0 fence change, the 1.16.0 warning for delta text archive doesn't carry, the parser's stop on a missing `## Requirements`, the byte-order mark (1.7.0) and fence mask (1.3.1) in the spec parser, and an archive capture of `*` bullets on 1.12.0 and 1.13.0.

## Capabilities

### New Capabilities

### Modified Capabilities

- `validation`: the delta rules for rename bullets and `skip_specs` follow the release; new requirements for requirements outside delta sections and for main spec Purpose checks.

## Impact

- `validation/BuiltInValidator.java`, `services/SpecMerge.java` (the shared orphan and rename readers), a new Purpose-check port.
- New capture script cases and fixtures; contract tests per boundary.
- `docs/cli-parity.md`: the validator row and its known gap; the fixture README; the CHANGELOG.
