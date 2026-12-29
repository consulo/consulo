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
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Length;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.versionBrowser.ChangeBrowserSettings;
import consulo.versionControlSystem.versionBrowser.ChangesBrowserSettingsEditor;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * The criteria the committed changes are searched by, as the version control system shows them.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
public final class CommittedChangesFilterDialogDescriptor<S extends ChangeBrowserSettings> extends DialogDescriptor {
    private final ChangesBrowserSettingsEditor<S> myEditor;
    private final Label myErrorLabel = Label.create();

    private boolean myValid;

    @RequiredUIAccess
    private CommittedChangesFilterDialogDescriptor(ChangesBrowserSettingsEditor<S> editor, S settings) {
        super(VcsLocalize.browseChangesFilterTitle());
        myEditor = editor;
        myEditor.setSettings(settings);
        myEditor.addChangeListener(this::update);
        myErrorLabel.setForegroundColor(ComponentColors.ERROR_FOREGROUND);
        update();
    }

    /**
     * Answers the settings as they were edited.
     */
    @RequiredUIAccess
    public static <S extends ChangeBrowserSettings> CompletableFuture<S> showAsync(
        Project project,
        ChangesBrowserSettingsEditor<S> editor,
        S settings
    ) {
        return project.getApplication()
            .getInstance(DialogService.class)
            .build(project, new CommittedChangesFilterDialogDescriptor<>(editor, settings))
            .showAsync()
            .thenApply(value -> editor.getSettings());
    }

    @Override
    public String getDimensionServiceKey() {
        return "AbstractVcsHelper.FilterDialog." + myEditor.getDimensionServiceKey();
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        VerticalLayout layout = VerticalLayout.create(Space.MEDIUM);
        // a date with its time has to be readable
        layout.setMinWidth(Length.ofFont(24));
        layout.add(myEditor.getComponent());
        layout.add(myErrorLabel);
        return layout;
    }

    @RequiredUIAccess
    private void update() {
        LocalizeValue error = myEditor.validateInput();
        myValid = error.isEmpty();
        // the line keeps its height, the dialog does not grow with an error
        myErrorLabel.setText(error.isEmpty() ? LocalizeValue.space() : error);
        updateOkButtonState();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myValid;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        LocalizeValue error = value == getOkValue() ? myEditor.validateInput() : LocalizeValue.empty();
        if (error.isEmpty()) {
            return true;
        }

        MessageBoxes.okError(error).title(getTitle()).showAsync(window);
        return false;
    }
}
