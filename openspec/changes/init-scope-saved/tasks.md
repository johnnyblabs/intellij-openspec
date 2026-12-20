## 1. Capture

- [x] 1.1 Add an `init-records` group to `scripts/capture-skills-scope.py` on 2.4.0 and 2.4.1: `init --scope project` with a tool (no config, comments, already `project`, an alias to `project`, an anchored `project`, an anchored `global`, `global`, an unknown value, `config.yml` only, both files, a read-only config, a store pointer, a store pointer with `specs/`), `--tools none`, the scope through `OPENSPEC_SKILLS_SCOPE` only, and a plain `init` against a saved project setting (machine skills, a saved `global` in the environment or the global config, `config.yml`)

## 2. Give the scope without recording it

- [x] 2.1 An `init` that gives the project scope through `OPENSPEC_SKILLS_SCOPE` only, for Initialize, Add and Configure; Install keeps `--scope project`

## 3. Follow the saved setting

- [x] 3.1 Read the project's recorded `skillsScope` as the CLI does (`config.yaml`, else `config.yml`; exactly `project`)
- [x] 3.2 From 2.4.1, a recorded project setting counts as the project keeping its skills in `installsForMachine` and `addArgs`; correct `SavedSkillsScope` and `OpenSpecConfig`

## 4. Install says it

- [x] 4.1 Predict whether Install's run records the setting (2.4.1+, not already `project` with aliases resolved, not a store pointer without `specs/` or `changes/`) and which file
- [x] 4.2 The notice in the Install tool list
- [x] 4.3 The CLI's saved, couldn't-save or skipped line in Install's result, with Open config file on the save, and the config refreshed in the IDE

## 5. Tests and docs

- [x] 5.1 Contract tests on the captures: the prediction and the reported line against each case, and where a plain `init` installs against a saved setting
- [x] 5.2 Unit tests of the commands, the reader and the wording
- [x] 5.3 Mutations through `scripts/mutation-check.py`
- [x] 5.4 `docs/cli-parity.md` port row, `CHANGELOG.md`, the uiSmoke Install journey asserts the notice

## Notes

- Install's notice is not shown when `init` won't save: an anchored or aliased value, a config that isn't a mapping, can't be written, or whose real path is outside the project, and a store pointer. One case still shows it: a writable config in a folder that can't be written. There `init` prints "Could not save" after the run, and the result shows that line as a warning. The plugin doesn't predict the folder's permissions.
