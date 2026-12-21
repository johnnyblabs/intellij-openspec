# Design

## Context

Plugin v2.3.0 targets CLI 2.3.0. CLI 2.4.1 was compared with 2.3.0 by running both packages from the capture cache under isolated home and XDG directories, and by diffing the fixture trees this release cycle captured on 2.3.0, 2.4.0 and 2.4.1.

- **Identical apart from version stamps:**
  - validation verdicts, default and strict, on the 1.6, 1.16 and 2.x parity corpora and on this repository's own tree;
  - the workflow set and invocations, the tool registry, and every shared detection verdict;
  - upstream's released-file set (`RELEASED_GENERATED_FINGERPRINTS`, 2867 fingerprints, same digest), and `engines.node >=22.20.0`;
  - task counts outside presets.
- **New in 2.4.0, each followed by a change of this cycle:** linked presets and a change's `preset:`; a `store:` map with a shared or dedicated checkout; the update's `asks` field.
- **New in 2.4.1, each followed by a change of this cycle:** `skillsScope: project` saved by `init`; the update's `globalSkills` plan and its refusal, without a terminal, to overwrite machine-wide skills that hold edits.
- **Changed: skill texts.** 2.4.0 rewrites the project check every workflow skill includes. 2.4.1 adds the router reference `references/project-config.md` and rewords explore. Updating a 2.3.0 project with 2.4.x rewrites every core skill, the router's `SKILL.md` and `answers.md`. Updating a 2.4.0 project with 2.4.1 rewrites explore and the router.
- **Help:** `instructions` and `new change` gain `--preset` (already in `CliFlags` from 2.4.0); `store bind`/`unbind` are new and not run by the plugin.

No validator rule moves.

## Goals / Non-Goals

**Goals:** target 2.4.1 with every release from 1.3.0 still supported and proven by the captured matrix; keep the update preview honest about texts 2.3.0 and 2.4.0 wrote; move this repository and the public surfaces to 2.4.

**Non-Goals:** findings that predate the bump or need their own capture: Apply's fallback to the target's task rules when a detected CLI's run fails, the profile switch's plain `update` under the machine-wide guard, and per-tool Update's hand-off wording. Each is tracked separately.

## Decisions

### D1. Captures from the cache

The update-migration script gains `*-from-2.3.0` cases (unedited, unedited with `skillsScope: project` saved, an edited shared skill, an edited router `SKILL.md`, an edited `answers.md`) captured on 2.4.0 and 2.4.1, and `*-from-2.4.0` cases (unedited, an edited shared skill) captured on 2.4.1. A difference from the expected plan is a signal to investigate, never a fixture to edit.

### D2. No new code for the new cases

`UpdateMigration` already judges them: the shipped 2.x and router fingerprints hold 2.3.0's and 2.4.0's texts. **Contract:** each unedited case names no file at risk; each edited one names exactly the edited file, as an update. "Unedited" means no file is named at risk: the preview still shows the machine-wide group and the terminal note 2.4.1's plan reports, unless the project saved `skillsScope: project`, in which case 2.4 doesn't ask and plans no machine-wide skills (`router-from-2.3.0-scope-recorded`).

### D3. Target version and guards

`openspecTargetVersion=2.4.1`, held by `TargetVersionSingleSourceTest`. 2.4.0 and 2.4.1 join every per-release floor, and `CliVersionAtLeastTest` gains an ordering pair against 2.3.10 and 2.10.0. `SkillLocator.NEWEST`, the no-CLI skill rules, moves to 2.4.1.

### D4. What changes with no CLI

Moving the target past 2.4.0 turns on, with no CLI installed, what earlier changes gated on 2.4:
- the built-in validator and the config editor accept a change that names a preset in place of a schema, and report one whose preset is empty, unreadable or not linked as an error (`change-preset-unusable`), which Sync Specs refuses; a retire marker with neither reads "schema or preset is required";
- task counts and Explore follow a change's preset;
- a `store:` map is followed, and a bound dedicated checkout is the root;
- an unreadable CLI version counts as 2.4.1, so New Change offers presets and passes `--preset`.

Tests that pinned 2.3.0 as the target now read it from the build (`TaskProgressContractTest`), and the store resolver has a no-CLI case. The CHANGELOG says so.

### D5. This repository

CLI 2.4.1 is installed and `openspec update` refreshes the managed skills in their own commit. The custom skills are untouched, and `openspec/config.yaml` is unchanged.
