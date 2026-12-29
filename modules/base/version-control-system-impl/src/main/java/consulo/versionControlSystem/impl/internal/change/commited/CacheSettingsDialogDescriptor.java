/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.versionControlSystem.impl.internal.change.commited;

import consulo.disposer.Disposable;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.DockLayout;
import consulo.ui.util.FormBuilder;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * How much of the history is cached, and how often it is refreshed.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class CacheSettingsDialogDescriptor extends DialogDescriptor {
    private final CommittedChangesCache myCache;
    private final boolean myCountSupported;

    // the number of the changes, or of the days when not all systems can count them
    private final IntBox myInitialBox;
    private final CheckBox myRefreshCheckBox;
    private final IntBox myRefreshBox;

    @RequiredUIAccess
    private CacheSettingsDialogDescriptor(Project project) {
        super(VcsLocalize.cacheSettingsDialogTitle());
        myCache = CommittedChangesCache.getInstance(project);
        myCountSupported = myCache.isMaxCountSupportedForProject();

        CommittedChangesCache.State state = myCache.getState();
        myInitialBox = myCountSupported
            ? IntBox.create(state.getInitialCount()).withRange(1, 100000).withStep(10)
            : IntBox.create(state.getInitialDays()).withRange(1, 720).withStep(10);
        myRefreshCheckBox = CheckBox.create(VcsLocalize.changesRefreshChangesEvery(), state.isRefreshEnabled());
        myRefreshBox = IntBox.create(state.getRefreshInterval()).withRange(1, 60 * 24);

        myRefreshBox.setEnabled(state.isRefreshEnabled());
        myRefreshCheckBox.addValueListener(event -> myRefreshBox.setEnabled(Boolean.TRUE.equals(event.getValue())));
        myInitialBox.addValueListener(event -> updateOkButtonState());
        myRefreshBox.addValueListener(event -> updateOkButtonState());
    }

    /**
     * The settings are stored when the future completes, it fails when the dialog was cancelled.
     */
    @RequiredUIAccess
    static CompletableFuture<DialogValue> showAsync(Project project) {
        return project.getApplication()
            .getInstance(DialogService.class)
            .build(project, new CacheSettingsDialogDescriptor(project))
            .showAsync();
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        return FormBuilder.create()
            .addLabeled(
                myCountSupported ? VcsLocalize.changesChangelistsToCacheInitially() : VcsLocalize.changesDaysOfHistoryToCacheInitially(),
                myInitialBox
            )
            .addLabeled(
                myRefreshCheckBox,
                DockLayout.create(Space.SMALL).center(myRefreshBox).right(Label.create(VcsLocalize.changesMinutes()))
            )
            .build();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myInitialBox.getValue() != null && myRefreshBox.getValue() != null;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        if (value == getOkValue()) {
            save();
        }
        return true;
    }

    @RequiredUIAccess
    private void save() {
        CommittedChangesCache.State oldState = myCache.getState();
        int initial = myInitialBox.getValueOrError();

        CommittedChangesCache.State state = new CommittedChangesCache.State();
        state.setInitialCount(myCountSupported ? initial : oldState.getInitialCount());
        state.setInitialDays(myCountSupported ? oldState.getInitialDays() : initial);
        state.setRefreshInterval(myRefreshBox.getValueOrError());
        state.setRefreshEnabled(myRefreshCheckBox.getValueOrError());
        myCache.loadState(state);
    }
}
