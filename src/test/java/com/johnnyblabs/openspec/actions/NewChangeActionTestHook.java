package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.util.ChangeCreation;
import org.jetbrains.annotations.Nullable;

/** Reaches {@link OpenSpecNewChangeAction}'s package-private create and CLI seam from tests in other packages. */
public final class NewChangeActionTestHook {

    private NewChangeActionTestHook() {
    }

    public interface Cli extends OpenSpecNewChangeAction.Cli {
    }

    public static void setCli(@Nullable Cli cli) {
        OpenSpecNewChangeAction.setCliForTest(cli);
    }

    public static void create(Project project, String name, ChangeCreation creation) {
        OpenSpecNewChangeAction.create(project, name, creation);
    }
}
