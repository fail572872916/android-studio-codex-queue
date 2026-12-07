package local.acp.diagnostics;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.components.StoragePathMacros;

/** Project-private workspace state; never stored in a shared project settings file. */
@State(name = "CodexQueueWorkspace", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public final class QueueWorkspaceState implements PersistentStateComponent<QueueSnapshot> {
    private QueueSnapshot snapshot = new QueueSnapshot();

    @Override public synchronized QueueSnapshot getState() { return snapshot.copy(); }

    @Override public synchronized void loadState(QueueSnapshot state) { snapshot = state.copy(); }

    synchronized boolean update(QueueSnapshot state) {
        if (snapshot.equals(state)) return false;
        snapshot = state.copy();
        return true;
    }
}
