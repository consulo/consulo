/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.fileEditor.impl.internal.http;

import consulo.application.ReadAction;
import consulo.application.util.DebouncedUpdates;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditorRequest;
import consulo.fileEditor.TextEditor;
import consulo.fileEditor.text.TextEditorProvider;
import consulo.fileEditor.text.TextEditorRequest;
import consulo.http.HttpProxySettingService;
import consulo.http.localize.HttpLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.ProgressBar;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarContexts;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.SwipeLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.collection.Lists;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.http.HttpVirtualFile;
import consulo.virtualFileSystem.http.RemoteFileInfo;
import consulo.virtualFileSystem.http.RemoteFileState;
import consulo.virtualFileSystem.http.event.FileDownloadingListener;
import kava.beans.PropertyChangeEvent;
import kava.beans.PropertyChangeListener;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Shows the progress while the file is downloaded, then the file in a text editor, or what went wrong.
 *
 * @author nik
 */
class RemoteFilePanel implements PropertyChangeListener, Disposable {
    private static final String TOOLBAR_PLACE = "RemoteFileEditorToolbar";

    private static final String ERROR_CARD = "error";
    private static final String DOWNLOADING_CARD = "downloading";
    private static final String EDITOR_CARD = "editor";

    private static final int PROGRESS_UPDATE_DELAY = 300;

    private final Project myProject;
    private final HttpVirtualFile myVirtualFile;
    private final MyDownloadingListener myDownloadingListener = new MyDownloadingListener();
    private final DebouncedUpdates<RemoteFilePanel> myProgressUpdates;
    private final List<PropertyChangeListener> myListeners = Lists.newLockFreeCopyOnWriteList();

    private final DockLayout myMainPanel = DockLayout.create();
    private final SwipeLayout myContentPanel = SwipeLayout.create();
    private final DockLayout myEditorPanel = DockLayout.create();
    private final Label myProgressLabel = Label.create(HttpLocalize.downloadingFileStarted());
    private final ProgressBar myProgressBar = ProgressBar.create();
    private final Label myErrorLabel = Label.create();

    private volatile LocalizeValue myProgressText = HttpLocalize.downloadingFileStarted();
    private volatile boolean myProgressIndeterminate;
    private volatile double myProgressFraction;
    private volatile boolean myDisposed;

    private @Nullable TextEditor myFileEditor;

    @RequiredUIAccess
    RemoteFilePanel(Project project, HttpVirtualFile virtualFile) {
        myProject = project;
        myVirtualFile = virtualFile;
        myProgressUpdates =
            new DebouncedUpdates<>(this, "downloading progress updates", PROGRESS_UPDATE_DELAY, false, ignored -> updateOnUI(this::updateProgress));

        RemoteFileInfo remoteFileInfo = virtualFile.getFileInfo();

        myContentPanel.register(DOWNLOADING_CARD, createDownloadingPanel(remoteFileInfo));
        myContentPanel.register(ERROR_CARD, createErrorPanel(remoteFileInfo));
        myContentPanel.register(EDITOR_CARD, myEditorPanel);

        myMainPanel.top(createHeader());
        myMainPanel.center(myContentPanel);

        remoteFileInfo.addDownloadingListener(myDownloadingListener);
        showCard(DOWNLOADING_CARD);
        remoteFileInfo.startDownloading();
        if (remoteFileInfo.getState() == RemoteFileState.DOWNLOADED) {
            switchEditor();
        }
        else {
            LocalizeValue errorMessage = remoteFileInfo.getErrorMessage();
            if (errorMessage.isNotEmpty()) {
                showError(errorMessage);
            }
        }
    }

    @RequiredUIAccess
    private Component createHeader() {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        group.add(new RefreshRemoteFileAction(myVirtualFile));
        myProject.getApplication().getExtensionPoint(RemoteFileEditorActionProvider.class)
            .forEach(provider -> group.addAll(provider.createToolbarActions(myProject, myVirtualFile)));

        ActionToolbar toolbar =
            ActionToolbarFactory.getInstance().createActionToolbar(TOOLBAR_PLACE, group.build(), ActionToolbar.Style.HORIZONTAL);
        toolbar.setDataContextProvider(ActionToolbarContexts.forTargetComponent(myMainPanel));

        TextBox urlField = TextBox.create(myVirtualFile.getUrl());
        urlField.setEditable(false);
        return DockLayout.create(Space.SMALL).left(toolbar.getUIComponent()).center(urlField);
    }

    @RequiredUIAccess
    private VerticalLayout createDownloadingPanel(RemoteFileInfo remoteFileInfo) {
        myProgressBar.setMinimum(0);
        myProgressBar.setMaximum(100);

        VerticalLayout layout = VerticalLayout.create(Space.MEDIUM);
        layout.add(myProgressLabel);
        layout.add(
            DockLayout.create(Space.MEDIUM)
                .center(myProgressBar)
                .right(Button.create(CommonLocalize.buttonCancel(), event -> remoteFileInfo.cancelDownloading()))
        );
        layout.paddingBuilder().allSet(Space.MEDIUM).apply();
        return layout;
    }

    @RequiredUIAccess
    private VerticalLayout createErrorPanel(RemoteFileInfo remoteFileInfo) {
        myErrorLabel.setImage(PlatformIconGroup.generalError());

        HorizontalLayout buttons = HorizontalLayout.create(Space.MEDIUM);
        buttons.add(Button.create(HttpLocalize.downloadingFileTryAgainButton(), event -> {
            showCard(DOWNLOADING_CARD);
            remoteFileInfo.restartDownloading();
        }));
        buttons.add(Button.create(
            HttpLocalize.downloadingFileChangeHttpProxySettings(),
            event -> myProject.getApplication().getInstance(HttpProxySettingService.class).showSettings(myProject)
        ));

        VerticalLayout layout = VerticalLayout.create(Space.MEDIUM);
        layout.add(myErrorLabel);
        layout.add(buttons);
        layout.paddingBuilder().allSet(Space.MEDIUM).apply();
        return layout;
    }

    @RequiredUIAccess
    private void showCard(String name) {
        myContentPanel.swipeLeftTo(name);
    }

    @RequiredUIAccess
    private void showError(LocalizeValue message) {
        myErrorLabel.setText(message);
        showCard(ERROR_CARD);
    }

    @RequiredUIAccess
    private void updateProgress() {
        myProgressLabel.setText(myProgressText);
        myProgressBar.setIndeterminate(myProgressIndeterminate);
        myProgressBar.setValue((int) Math.round(100 * myProgressFraction));
    }

    private void updateOnUI(@RequiredUIAccess Runnable action) {
        myProject.getUIAccess().give(() -> {
            if (!myDisposed) {
                action.run();
            }
        });
    }

    private void switchEditor() {
        ReadAction.nonBlocking(() -> TextEditorProvider.loadDocument(new FileEditorRequest<>(myProject, myVirtualFile)))
            .expireWith(this)
            .submitDefault()
            .onSuccess(request -> {
                if (request != null) {
                    updateOnUI(() -> showEditor(request));
                }
            });
    }

    @RequiredUIAccess
    private void showEditor(TextEditorRequest request) {
        TextEditor previous = myFileEditor;

        TextEditor textEditor = (TextEditor) TextEditorProvider.getInstance().create(request);
        textEditor.addPropertyChangeListener(this);
        myEditorPanel.removeAll();
        myEditorPanel.center(textEditor.getUIComponent());
        myFileEditor = textEditor;
        showCard(EDITOR_CARD);

        if (previous != null) {
            Disposer.dispose(previous);
        }
    }

    @Nullable TextEditor getFileEditor() {
        return myFileEditor;
    }

    Component getUIComponent() {
        return myMainPanel;
    }

    @RequiredUIAccess
    void selectNotify() {
        if (myFileEditor != null) {
            myFileEditor.selectNotify();
        }
    }

    @RequiredUIAccess
    void deselectNotify() {
        if (myFileEditor != null) {
            myFileEditor.deselectNotify();
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
        myVirtualFile.getFileInfo().removeDownloadingListener(myDownloadingListener);
        if (myFileEditor != null) {
            Disposer.dispose(myFileEditor);
        }
    }

    void addPropertyChangeListener(PropertyChangeListener listener) {
        myListeners.add(listener);
    }

    void removePropertyChangeListener(PropertyChangeListener listener) {
        myListeners.remove(listener);
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        for (PropertyChangeListener listener : myListeners) {
            listener.propertyChange(event);
        }
    }

    private class MyDownloadingListener implements FileDownloadingListener {
        @Override
        public void fileDownloaded(VirtualFile localFile) {
            switchEditor();
        }

        @Override
        public void downloadingCancelled() {
            updateOnUI(() -> {
                if (myFileEditor != null) {
                    showCard(EDITOR_CARD);
                }
                else {
                    showError(HttpLocalize.downloadingFileCancelled());
                }
            });
        }

        @Override
        public void downloadingStarted() {
            updateOnUI(() -> showCard(DOWNLOADING_CARD));
        }

        @Override
        public void errorOccurred(LocalizeValue errorMessage) {
            updateOnUI(() -> showError(errorMessage));
        }

        @Override
        public void progressMessageChanged(boolean indeterminate, LocalizeValue message) {
            myProgressIndeterminate = indeterminate;
            myProgressText = message;
            myProgressUpdates.queue(RemoteFilePanel.this);
        }

        @Override
        public void progressFractionChanged(double fraction) {
            myProgressFraction = fraction;
            myProgressUpdates.queue(RemoteFilePanel.this);
        }
    }
}
