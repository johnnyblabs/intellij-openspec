package com.johnnyblabs.openspec.dialogs;

import java.util.ArrayList;
import java.util.List;

/**
 * Which Bulk Archive rows are ready, how their artifacts and tasks read, and the question asked before archiving
 * incomplete ones, as OpenSpec's bulk-archive workflow has them: ready is done artifacts and done tasks (step 6), an
 * incomplete change is warned about as "add-verify-skill: 1 incomplete artifact, 3 incomplete tasks", and the question
 * offers "Archive all N changes", "Archive only N ready changes (skip incomplete)" or "Cancel" (step 7).
 *
 * <p>Plugin rules the workflow doesn't state: a change with no tasks counts as done (the CLI's archive raises no task
 * warning at zero), and a change whose status is unreadable or still loading counts as incomplete (the workflow stops
 * the whole batch from 1.13.2).
 */
final class BulkArchiveReadiness {

    /** The question's outcomes. */
    enum Choice { ALL, READY_ONLY, CANCEL }

    /** At most this many incomplete changes are listed in the question; the rest are counted. */
    static final int LISTED = 8;

    static final String SKIPPED = "Skipped: incomplete";

    private BulkArchiveReadiness() {
    }

    static boolean statusKnown(BulkArchiveDialog.ChangeRow row) {
        return row.loaded && row.artifactsTotal >= 0 && row.tasksTotal >= 0;
    }

    /**
     * Every artifact done, and every task done or no tasks. A status that is loading or unreadable leaves
     * {@code allComplete} false, and an unreadable tasks file leaves {@code tasksTotal} at -1, which no count equals.
     */
    static boolean ready(BulkArchiveDialog.ChangeRow row) {
        return row.allComplete && row.tasksDone == row.tasksTotal;
    }

    static String artifactsCell(BulkArchiveDialog.ChangeRow row) {
        if (!row.loaded) return "loading...";
        return row.artifactsTotal < 0 ? "?" : row.artifactsDone + "/" + row.artifactsTotal;
    }

    static String tasksCell(BulkArchiveDialog.ChangeRow row) {
        if (!row.loaded) return "loading...";
        if (row.tasksTotal < 0) return "?";
        return row.tasksTotal == 0 ? "No tasks" : row.tasksDone + "/" + row.tasksTotal;
    }

    /** What is incomplete, in the workflow's words ("1 incomplete artifact, 3 incomplete tasks"). */
    static String incompleteText(BulkArchiveDialog.ChangeRow row) {
        if (!row.loaded) return "status still loading";
        if (!statusKnown(row)) return "status couldn't be read";
        List<String> parts = new ArrayList<>();
        int artifacts = row.artifactsTotal - row.artifactsDone;
        if (artifacts > 0) {
            parts.add(count(artifacts, "incomplete artifact"));
        } else if (!row.allComplete) {
            parts.add("artifacts not complete"); // the status says incomplete, though no artifact is listed as open
        }
        int tasks = row.tasksTotal - row.tasksDone;
        if (tasks > 0) parts.add(count(tasks, "incomplete task"));
        return String.join(", ", parts);
    }

    /** One warning line, as the workflow's status table writes it. */
    static String warningLine(String change, BulkArchiveDialog.ChangeRow row) {
        return change + ": " + incompleteText(row);
    }

    private static String count(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }

    static String title(int selected) {
        return "Archive " + count(selected, "Change") + "?";
    }

    /** The question's text: each incomplete change and what is incomplete, then what archiving them means. */
    static String message(List<BulkArchiveDialog.ChangeRow> incomplete, int selected) {
        StringBuilder sb = new StringBuilder();
        sb.append(incomplete.size()).append(" of the ").append(count(selected, "selected change"))
                .append(incomplete.size() == 1 ? " is" : " are").append(" incomplete:\n\n");
        for (int i = 0; i < incomplete.size() && i < LISTED; i++) {
            BulkArchiveDialog.ChangeRow row = incomplete.get(i);
            sb.append("  ").append(warningLine(row.change.getName(), row)).append('\n');
        }
        if (incomplete.size() > LISTED) {
            sb.append("  and ").append(incomplete.size() - LISTED).append(" more\n");
        }
        sb.append("\nIncomplete changes are archived as they are.");
        if (incomplete.stream().anyMatch(r -> r.tasksTotal > r.tasksDone)) {
            sb.append(" Changes with open tasks are archived even though OpenSpec would otherwise stop and ask.");
        }
        return sb.toString();
    }

    /** Archive All N, Archive K Ready (Skip Incomplete) when K > 0, and Cancel, which is last and the default. */
    static String[] options(int selected, int ready) {
        String all = "Archive All " + selected;
        return ready > 0
                ? new String[]{all, "Archive " + ready + " Ready (Skip Incomplete)", "Cancel"}
                : new String[]{all, "Cancel"};
    }

    /** The choice for the button index the question returned (-1 when closed with Esc). */
    static Choice choice(int index, int ready) {
        if (index == 0) return Choice.ALL;
        if (index == 1 && ready > 0) return Choice.READY_ONLY;
        return Choice.CANCEL;
    }
}
