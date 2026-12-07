package local.acp.diagnostics;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.ProjectActivity;
import com.intellij.util.concurrency.AppExecutorUtil;
import kotlin.Unit;
import kotlin.coroutines.Continuation;

/** Check the report lease on project open, even if nobody opens the queue tool window. */
public final class ReportCacheActivity implements ProjectActivity, com.intellij.openapi.project.DumbAware {
    @Override public Object execute(Project project, Continuation<? super Unit> continuation) {
        project.getService(ProjectReportStore.class).activate(AppExecutorUtil.getAppScheduledExecutorService());
        return Unit.INSTANCE;
    }
}
