// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.versionControlSystem.impl.internal.commit;

import consulo.codeEditor.EditorEx;
import consulo.colorScheme.EditorColorsManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.language.editor.ui.EditorBox;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.ToggleAction;
import consulo.ui.layout.DockLayout;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.checkin.CheckinHandler;
import consulo.versionControlSystem.checkin.CommitProblem;
import consulo.versionControlSystem.commit.AmendCommitHandler;
import consulo.versionControlSystem.commit.CommitToAmend;
import consulo.versionControlSystem.impl.internal.ChangelistsLocalLineStatusTracker;
import consulo.versionControlSystem.lineStatus.LocalRange;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

public class CommitChunkPanel implements UnifiedCommitWorkflowUi {
    private final ChangelistsLocalLineStatusTracker myTracker;
    private final Supplier<LocalRange> myRangeProvider;
    private @Nullable AmendCommitHandler myAmendCommitHandler;
    private final Project myProject;

    private final List<CommitExecutorListener> myExecutorListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> myExecutionStartedListeners = new CopyOnWriteArrayList<>();

    private final EditorBox myCommitMessage;
    private final UnifiedCommitStatus myCommitProgressUi;
    private final DockLayout myCenterPanel;
    private final DockLayout myRightWrapper;
    private final DockLayout myBottomWrapper;
    private final DockLayout myComponent;
    private final ActionToolbar myActionToolbar;

    private int myForcedWidth = Spec.DEFAULT_WIDTH;
    private boolean myActionsAtBottom;

    @RequiredUIAccess
    public CommitChunkPanel(ChangelistsLocalLineStatusTracker tracker, Supplier<LocalRange> rangeProvider) {
        myTracker = tracker;
        myRangeProvider = rangeProvider;
        myProject = tracker.getProject();

        myCommitMessage = CommitMessageImpl.createCommitTextEditor(myProject, false)
            .placeholder(VcsLocalize.commitFromGutterPlaceholder())
            .customize(CommitChunkPanel::adjustEditorSettings)
            .build();
        CommitMessageImpl.setChangesSupplier(myCommitMessage, this::getIncludedChanges);

        myCommitProgressUi = new UnifiedCommitStatus(myProject);

        myComponent = DockLayout.create(Space.NONE);

        AnAction commitAction = new CommitAction();
        commitAction.registerCustomShortcutSet(CommonShortcuts.CTRL_ENTER, myCommitMessage);

        AnAction amendCommitToggle = new AmendCommitToggleAction();
        AnAction toggleAmendCommitMode = ActionManager.getInstance().getAction("Vcs.ToggleAmendCommitMode");
        if (toggleAmendCommitMode != null) {
            amendCommitToggle.registerCustomShortcutSet(toggleAmendCommitMode.getShortcutSet(), myComponent);
        }

        myActionToolbar = buildActions(amendCommitToggle, commitAction);

        // layout
        myRightWrapper = DockLayout.create(Space.NONE);
        myBottomWrapper = DockLayout.create(Space.NONE);
        myRightWrapper.center(myActionToolbar.getUIComponent());

        DockLayout bottomPanel = DockLayout.create(Space.NONE);
        bottomPanel.right(myBottomWrapper);

        myCenterPanel = DockLayout.create(Space.NONE);
        myCenterPanel.center(myCommitMessage);
        myCenterPanel.right(myRightWrapper);
        myCenterPanel.bottom(bottomPanel);

        myComponent.center(myCenterPanel);
        myComponent.bottom(myCommitProgressUi.getComponent());
        myComponent.paddingBuilder().leftSet(Spec.PANEL_LEFT_GAP).apply();

        myCommitMessage.setWidth(myForcedWidth);

        setupResizing(myCommitMessage);
        setupDocumentLengthTracker(myCommitMessage);
    }

    public Component getComponent() {
        return myComponent;
    }

    public void setAmendCommitHandler(AmendCommitHandler amendCommitHandler) {
        myAmendCommitHandler = amendCommitHandler;
    }

    public void addExecutorListener(CommitExecutorListener listener, Disposable parent) {
        myExecutorListeners.add(listener);
        Disposer.register(parent, () -> myExecutorListeners.remove(listener));
    }

    public void addExecutionStartedListener(Runnable listener, Disposable parent) {
        myExecutionStartedListeners.add(listener);
        Disposer.register(parent, () -> myExecutionStartedListeners.remove(listener));
    }

    private void setupDocumentLengthTracker(EditorBox message) {
        message.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                int length = event.getDocument().getTextLength();
                int lineCount = event.getDocument().getLineCount();
                process(length, lineCount);
            }

            @RequiredUIAccess
            private void process(int length, int lineCount) {
                boolean actionsAtBottom = length > Spec.INLINED_ACTIONS_TEXT_LIMIT || lineCount > 1;
                if (actionsAtBottom == myActionsAtBottom) {
                    return;
                }
                myActionsAtBottom = actionsAtBottom;

                Component toolbarComponent = myActionToolbar.getUIComponent();
                if (actionsAtBottom) {
                    myRightWrapper.remove(toolbarComponent);
                    myBottomWrapper.center(toolbarComponent);
                }
                else {
                    myBottomWrapper.remove(toolbarComponent);
                    myRightWrapper.center(toolbarComponent);
                }
            }
        });
    }

    @RequiredUIAccess
    private ActionToolbar buildActions(AnAction amendCommitToggle, AnAction commitAction) {
        DefaultActionGroup actionGroup = new DefaultActionGroup(List.of(amendCommitToggle, AnSeparator.create(), commitAction));
        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar("CommitChange", actionGroup, ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(myCommitMessage);
        return toolbar;
    }

    @Override
    public LocalChangeList getChangeList() {
        ChangeListManager changeListManager = ChangeListManager.getInstance(myProject);
        LocalChangeList changeList = changeListManager.getChangeList(myRangeProvider.get().getChangelistId());
        return changeList != null ? changeList : changeListManager.getDefaultChangeList();
    }

    @Override
    public List<Change> getIncludedChanges() {
        LocalChangeList changeList = ChangeListManager.getInstance(myProject).getChangeList(myRangeProvider.get().getChangelistId());
        if (changeList == null) {
            return List.of();
        }

        VirtualFile file = myTracker.getVirtualFile();
        return changeList.getChanges().stream().filter(it -> Objects.equals(it.getVirtualFile(), file)).toList();
    }

    @RequiredUIAccess
    private void setupResizing(EditorBox commitMessage) {
        commitMessage.addFocusListener(event -> resizeInput(Spec.MAX_WIDTH));
    }

    @RequiredUIAccess
    private void resizeInput(int newWidth) {
        if (myForcedWidth == newWidth) {
            return;
        }
        myForcedWidth = newWidth;
        myCommitMessage.setWidth(newWidth);
    }

    @Override
    public List<VirtualFile> getIncludedUnversionedFiles() {
        return List.of();
    }

    @Override
    public List<Change> getDisplayedChanges() {
        return List.of();
    }

    @RequiredUIAccess
    @Override
    public void includeChanges(Collection<Change> changes) {
    }

    @RequiredUIAccess
    @Override
    public CompletableFuture<?> refreshChangesBeforeCommit() {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public String getCommitMessage() {
        String value = myCommitMessage.getValue();
        return value == null ? "" : value;
    }

    @RequiredUIAccess
    @Override
    public void setCommitMessage(String commitMessage) {
        myCommitMessage.setValue(commitMessage);
    }

    @RequiredUIAccess
    @Override
    public void focusCommitMessage() {
        myCommitMessage.focus();
    }

    @RequiredUIAccess
    @Override
    public void setDefaultCommitActionName(LocalizeValue defaultCommitActionName) {
    }

    @RequiredUIAccess
    @Override
    public void updateDefaultCommitActionEnabled() {
    }

    @RequiredUIAccess
    @Override
    public void startBeforeCommitChecks() {
        myCommitProgressUi.showRunning();
        for (Runnable listener : myExecutionStartedListeners) {
            listener.run();
        }
    }

    @RequiredUIAccess
    @Override
    public void endBeforeCommitChecks(CheckinHandler.ReturnResult result, @Nullable CommitProblem problem) {
        if (problem != null) {
            myCommitProgressUi.showProblem(VcsLocalize.commitPanelChecksFailed(problem.getText()), problem);
        }
        else {
            myCommitProgressUi.hide();
        }
    }

    @RequiredUIAccess
    @Override
    public void deactivate(boolean committed) {
        myCommitProgressUi.hide();
        if (committed) {
            setCommitMessage("");
        }
    }

    @RequiredUIAccess
    public void resetSize() {
        resizeInput(Spec.DEFAULT_WIDTH);
    }

    private static void adjustEditorSettings(EditorEx editor) {
        editor.setBackgroundColor(EditorColorsManager.getInstance().getGlobalScheme().getDefaultBackground());
        editor.getSettings().setShowIntentionBulb(false);
    }

    private static final class Spec {
        static final Space PANEL_LEFT_GAP = Space.LARGE;

        static final int DEFAULT_WIDTH = 255;

        static final int MAX_WIDTH = 660;

        // actions will be moved to the bottom after a message reaches this limit
        static final int INLINED_ACTIONS_TEXT_LIMIT = 50;
    }

    private class AmendCommitToggleAction extends ToggleAction {
        private AmendCommitToggleAction() {
            super(VcsLocalize.checkboxAmend(), LocalizeValue.empty(), PlatformIconGroup.vcsAmendinline());
        }

        @Override
        public void update(AnActionEvent e) {
            super.update(e);
            AmendCommitHandler amendCommitHandler = myAmendCommitHandler;
            e.getPresentation().setVisible(amendCommitHandler != null && amendCommitHandler.isAmendCommitModeSupported());
            e.getPresentation().setEnabled(
                myComponent.isVisible() && amendCommitHandler != null && amendCommitHandler.isAmendCommitModeTogglingEnabled()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            AmendCommitHandler amendCommitHandler = myAmendCommitHandler;
            return amendCommitHandler != null && amendCommitHandler.getCommitToAmend() instanceof CommitToAmend.Last;
        }

        @RequiredUIAccess
        @Override
        public void setSelected(AnActionEvent e, boolean state) {
            AmendCommitHandler amendCommitHandler = myAmendCommitHandler;
            if (amendCommitHandler != null) {
                amendCommitHandler.setCommitToAmend(state ? CommitToAmend.Last.Unknown.INSTANCE : CommitToAmend.None.INSTANCE);
            }
        }
    }

    private class CommitAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private CommitAction() {
            super(VcsLocalize.commitFromGutterPlaceholder(), LocalizeValue.empty(), PlatformIconGroup.actionsCommit());
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!getCommitMessage().isBlank());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            for (CommitExecutorListener listener : myExecutorListeners) {
                listener.executorCalled(null);
            }
        }
    }
}
