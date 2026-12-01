# Tasks

## 1. Code

- [x] 1.1 `BulkArchiveDialog`: a comparator by `created` (oldest first), with a value that isn't `YYYY-MM-DD` or no metadata counted as no date, the undated changes last, and ties by name. `archiveAll` processes the clear rows in that order.
- [x] 1.2 `BulkArchiveDialog`: a static `conflictText` builds the warning: "Conflicts: cap (a, b); cap2 (c, d)" and, on a second line, "Will apply a, then b (oldest first).", listing each conflicting change once in the comparator's order. The label is HTML, with the whole text also in its tooltip.
- [x] 1.3 `OpenSpecBulkArchiveAction.update`: enabled with one or more active changes, still gated on the `bulk-archive` workflow.

## 2. Tests

- [x] 2.1 `BulkArchiveDialogModalityTest`, with the recording archiver: changes listed out of date order are synced and archived oldest first; ties and missing dates (no `created`, a malformed or timestamp `created`, no metadata) go in name order, the undated last, with names whose list order differs from name order; a blocked change is still left out.
- [x] 2.2 `BulkArchiveOrderOnDiskTest` (a real disk, since the sync writes with java.nio), no-CLI path: two changes modify the same requirement, listed newest first; the main spec ends with the newer change's text.
- [x] 2.3 `BulkArchiveDialogTest`: `conflictText` for changes listed newest first names the older one first; two capabilities are separated by "; "; names are escaped. `BulkArchiveDialogModalityTest` shows the dialog's label and tooltip carry that text.
- [x] 2.4 `OpenSpecBulkArchiveActionTest` (new, Mockito): enabled with one or two active changes; disabled with none, and with `bulk-archive` outside the profile.
- [x] 2.5 `BulkArchiveTemplateContractTest`: extend `scripts/capture-bulk-archive-template.py` to capture the order lines (`order.txt`) and add 1.3.0; re-capture; check every captured release says "1+ works", "chronological order (older first, newer overwrites)" and dates changes by "(created ".
- [x] 2.6 Mutations through `scripts/mutation-check.py`, all to be killed: the comparator reversed; the sort dropped; missing dates first; the date-format check dropped; the null-metadata guard dropped; the tie-break reversed; the conflict line from the list order; the enable threshold back to 2. Also: the label not using `conflictText`, the HTML escaping dropped, the tooltip dropped, the workflow gate bypassed. All 12 killed.

## 3. Docs and checks

- [x] 3.1 `docs/cli-parity.md`: the order (dating by `created` and its precision, name order for ties and missing dates, as plugin rules) and the one-change rows, and the implementation check as a deliberate difference. `docs/feature-reference.md`: the Bulk Archive row. The fixture README's bulk-archive section. A CHANGELOG entry under Fixed.
- [x] 3.2 `./gradlew build` and `openspec validate --all --strict` on the branch.

## Workflow follow-up

- The PR touches `dialogs/`, so it waits for the maintainer's uiSmoke run.
