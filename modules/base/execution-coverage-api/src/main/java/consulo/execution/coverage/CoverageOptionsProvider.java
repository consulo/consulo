package consulo.execution.coverage;

import com.dslplatform.json.CompiledJson;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.project.Project;
import jakarta.inject.Singleton;

/**
 * @author anna
 * @since 2011-04-28
 */
@Singleton
@State(name = "CoverageOptionsProvider", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class CoverageOptionsProvider implements PersistentStateComponent<CoverageOptionsProvider.State> {
    /**
     * What to do with a new suite while another one is active.
     */
    public static final int REPLACE_SUITE = 0;
    public static final int ADD_SUITE = 1;
    public static final int IGNORE_SUITE = 2;
    public static final int ASK_ON_NEW_SUITE = 3;

    private State myState = new State();

    public static CoverageOptionsProvider getInstance(Project project) {
        return project.getInstance(CoverageOptionsProvider.class);
    }

    public int getOptionToReplace() {
        return myState.myAddOrReplace;
    }

    public void setOptionsToReplace(int addOrReplace) {
        myState.myAddOrReplace = addOrReplace;
    }

    public boolean activateViewOnRun() {
        return myState.myActivateViewOnRun;
    }

    public void setActivateViewOnRun(boolean state) {
        myState.myActivateViewOnRun = state;
    }

    @Override
    public State getState() {
        return myState;
    }

    @Override
    public void loadState(State state) {
        myState.myAddOrReplace = state.myAddOrReplace;
        myState.myActivateViewOnRun = state.myActivateViewOnRun;
    }

    @CompiledJson
    public static class State {
        public int myAddOrReplace = ASK_ON_NEW_SUITE;
        public boolean myActivateViewOnRun = true;
    }
}
