// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.externalSystem.impl.internal.autolink;

import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.externalSystem.autolink.ExternalSystemUnlinkedProjectSettings;
import jakarta.inject.Singleton;

@Singleton
@ServiceImpl
@State(name = "UnlinkedProjectSettings", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public class UnlinkedProjectSettings implements ExternalSystemUnlinkedProjectSettings, PersistentStateComponent<UnlinkedProjectSettings.SettingsState> {
    public static class SettingsState {
        public boolean isEnabledAutoLink = true;
    }

    private SettingsState myState = new SettingsState();

    @Override
    public boolean isEnabledAutoLink() {
        return myState.isEnabledAutoLink;
    }

    @Override
    public void setEnabledAutoLink(boolean enabledAutoLink) {
        myState.isEnabledAutoLink = enabledAutoLink;
    }

    @Override
    public SettingsState getState() {
        return myState;
    }

    @Override
    public void loadState(SettingsState state) {
        myState = state;
    }
}
