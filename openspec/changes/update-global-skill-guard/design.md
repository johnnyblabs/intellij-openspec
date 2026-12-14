# Design

## Context

CLI 2.4.1's `update --dry-run --json` gives a `globalSkills` block beside the project plan. Captured behaviour (2.4.1, isolated HOME, `OPEN_SPEC_INTERACTIVE=0`):

| Setup | Dry run | Real `update` | Real `update --force` |
|---|---|---|---|
| global skills current | no `globalSkills` | exit 0 | — |
| profile gains a workflow | `write: definite`, all `clean`, note "Update will refresh these global skills:" | exit 0, writes them | — |
| a global SKILL.md edited | `write: possible`, `asks: true`, the file `edited`, note "These global changes need your approval in a terminal:" | **exit 1**, global skills unchanged | exit 0, edit discarded |
| project keeps its own skills, global stale | `write: possible`, all `clean`, `asks: true`, no `global-skills` note | exit 0, global skills untouched | — |
| first-time setup | adds `toolSelectionPending: true` | — | — |

A machine-scope `init --tools <id>` exits 1 on the same edited skill; `init --tools <id> --scope project` doesn't touch global skills and succeeds. On 2.4.0 the same edit gives no `globalSkills`, `asks: false`, and the real update overwrites the edit with exit 0.

Upstream's rule (`core/update.js`, `refreshGlobalSkills`): `needsApproval = !force && changes.some(edit !== 'clean')`; `write = preview || needsApproval ? 'possible' : 'definite'`.

## Decisions

### The guard is the CLI's own rule

Upstream computes `needsApproval` only on a direct refresh of the machine-wide skills, which is the plan that carries the `global-skills` note. A switch or setup preview (a project that keeps its own skills, or first-time setup) forces `write: possible`, skips the note, and lists the global skills as the alternative a terminal user could choose (`core/update-plan.js`: "A project preview describes an alternative to the local changes above"). Its real update leaves them alone and succeeds even when one is edited (the `switch-edited` capture).

So the preview treats a plan as guarded when it has the `global-skills` note and a `globalSkills` change whose `edit` is anything other than `clean`. An `edit` value a later release adds is guarded too, never let through. The note alone isn't enough: 2.4.0 gives it with no `globalSkills`.

### What Apply does with the global files, in words the plan supports

- Direct refresh, `definite`: the group says Apply updates these files.
- Direct refresh, guarded: Apply is not offered, because the CLI would refuse.
- No note: the group says these are what switching to global skills (or, with `toolSelectionPending`, setting them up) would change, and that Apply leaves the machine-wide skills unchanged. The wording follows upstream's "If you switch to global skills:" / "If you set up global skills:".

The row labels and the consent wording are the CLI's own: "contains edits" or "could not be verified", and "Discard these changes and update the global skills". An `unknown` file is not known to be edited, and a `delete` may remove a file the user added, so neither is called "your edits".

### Three exits from a guarded plan

- **Update in Terminal.** It opens the project terminal with `openspec update` ready to run, through `OpenSpecTerminalLauncher`. If the launcher can't open a terminal, the command goes to the clipboard as the cleanup flow already does. This is the CLI's own review, and the plugin doesn't run it.
- **Discard Edits….** The plugin runs the read-only `update --dry-run --force --json` and shows that plan in the same preview, in forced mode:
  - the heading uses the CLI's own words ("These files are shared across projects. They contain edits or could not be verified."), says `--force` also removes legacy files without asking, and the files are marked in the tree;
  - a checkbox reading "Discard these changes and update the global skills" is unchecked, and Apply (relabelled "Discard Edits and Update") stays disabled until it is ticked;
  - Cancel is the default button.

  Apply then runs `openspec update --force` with prompts off, once. `--force` does more than discard global edits (it also removes legacy artifacts without asking). The forced preview shows the forced plan in full, so the user consents to everything it lists. The first plan's file list is not reused for this.
- **Cancel** changes nothing.

The rule that the plugin never runs `--force` without `--dry-run` becomes: never without this preview and consent. The legacy cleanup flow's "no force on the user's behalf" still holds, since that flow never offers this path.

### `asks` without a guard

A plan can ask a terminal user something (the legacy cleanup, a tool-directory move, a scope choice) and still apply non-interactively. The preview shows one information line: a terminal run would ask before some of these steps, and Apply makes the choices listed here. It also offers Update in Terminal as an extra button, so a user who wants to answer the questions can. Apply stays the default unless a delete makes Cancel the default.

### Init

`ManageAiToolsDialog` already warns with the CLI's stderr when `init` fails. When that stderr carries the guard's "Global skills were left unchanged" line, the warning gains an action that opens the terminal with `openspec init`: the CLI advises running again in a terminal without `--tools`. The plugin offers no `--force` for `init`, and project-scope `init` is unaffected. The fragment is matched against a captured failure, not hand-written.

### Parsing

- `asks` is a boolean when present and false when absent.
- `globalSkills` is null when absent. When present it is an object with:
  - a string `write`;
  - a `changes` array of objects, each with string `path`, `action` and `edit`;
  - an optional boolean `toolSelectionPending`.

  Anything else fails the plan with the reader's usual "couldn't be read" message. Unknown `write`, `action` and `edit` values are kept as they are.

### Not captured

- **A guarded direct refresh that also has project changes.** From source, the real update writes the project first and then fails on the guard. The plugin never runs a guarded update, so this only affects what a terminal run does. No setup produced one without turning the plan into a switch preview.
- **2.2.0 to 2.4.0 overwrite an edited global skill without a plan field saying so.** That is upstream's behaviour; the preview shows its `global-skills` note as a warning, as before.

## Risks

- **A later release changes the guard's wording.** The init action depends on a stderr fragment, but missing it only removes the shortcut: the CLI's message still shows.
- **`--force` plans more than the user expects.** The forced preview lists it all, and the consent box sits beside the files whose edits are lost.
