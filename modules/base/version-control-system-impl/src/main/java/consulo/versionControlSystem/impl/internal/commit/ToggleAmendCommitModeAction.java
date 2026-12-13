// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.commit;

import consulo.annotation.component.ActionImpl;
import consulo.application.dumb.DumbAware;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionUpdateThread;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CheckboxAction;
import consulo.ui.ex.action.Presentation;
import consulo.ui.layout.HorizontalLayout;
import consulo.util.dataholder.Key;
import consulo.versionControlSystem.VcsDataKeys;
import consulo.versionControlSystem.commit.AmendCommitHandler;
import consulo.versionControlSystem.commit.CommitToAmend;
import consulo.versionControlSystem.commit.CommitWorkflowHandler;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

@ActionImpl(id = "Vcs.ToggleAmendCommitMode")
public class ToggleAmendCommitModeAction extends CheckboxAction implements DumbAware {
    private static final Key<AmendCommitHandler> AMEND_COMMIT_HANDLER = Key.create("vcs.amend.commit.handler");
    private static final Key<ToggleAmendPanel> TOGGLE_AMEND_PANEL = Key.create("vcs.amend.commit.toggle.panel");

    public ToggleAmendCommitModeAction() {
        super(VcsLocalize.checkboxAmend());
    }

    @Override
    public ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.EDT;
    }

    @RequiredUIAccess
    @Override
    public void update(AnActionEvent e) {
        AmendCommitHandler amendCommitHandler = getAmendCommitHandler(e);
        Presentation presentation = e.getPresentation();
        presentation.setDescription(LocalizeValue.empty()); // prevents default tooltip on `checkBox`
        presentation.setText(VcsLocalize.checkboxAmend());
        presentation.setVisible(amendCommitHandler != null && amendCommitHandler.isAmendCommitModeSupported());
        presentation.setEnabled(presentation.isVisible() && amendCommitHandler != null && amendCommitHandler.isAmendCommitModeTogglingEnabled());
        presentation.putClientProperty(AMEND_COMMIT_HANDLER, amendCommitHandler);

        super.update(e);

        ToggleAmendPanel panel = presentation.getClientProperty(TOGGLE_AMEND_PANEL);
        if (panel != null) {
            panel.updateFrom(presentation, isSelected(e));
        }
    }

    @Override
    public boolean isSelected(AnActionEvent e) {
        AmendCommitHandler handler = getAmendCommitHandler(e);
        CommitToAmend mode = handler == null ? null : handler.getCommitToAmend();
        return mode != null && !(mode instanceof CommitToAmend.None);
    }

    @RequiredUIAccess
    @Override
    public void setSelected(AnActionEvent e, boolean state) {
        AmendCommitHandler handler = getAmendCommitHandler(e);
        if (handler == null) {
            return;
        }

        if (state) {
            if (!(handler.getCommitToAmend() instanceof CommitToAmend.None)) {
                throw new IllegalStateException("Check failed.");
            }
            handler.setCommitToAmend(CommitToAmend.Last.Unknown.INSTANCE);
        }
        else {
            handler.setCommitToAmend(CommitToAmend.None.INSTANCE);
        }
    }

    private static @Nullable AmendCommitHandler getAmendCommitHandler(AnActionEvent e) {
        CommitWorkflowHandler workflowHandler = e.getData(VcsDataKeys.COMMIT_WORKFLOW_HANDLER);
        return workflowHandler == null ? null : workflowHandler.getAmendCommitHandler();
    }

    @RequiredUIAccess
    @Override
    public Component createCustomComponent(Presentation presentation, String place) {
        CheckBox checkBox = createCheckBox(presentation, place);
        AmendCommitHandler amendHandler = presentation.getClientProperty(AMEND_COMMIT_HANDLER);
        boolean isAmendSpecificCommitSupported = amendHandler != null && amendHandler.isAmendSpecificCommitSupported();
        if (!isAmendSpecificCommitSupported) {
            return checkBox;
        }

        ToggleAmendPanel panel = new ToggleAmendPanel(checkBox, amendHandler);
        presentation.putClientProperty(TOGGLE_AMEND_PANEL, panel);
        return panel.getComponent();
    }

    private static class ToggleAmendPanel {
        private final CheckBox myCheckBox;
        private final AmendCommitModeDropDownLink myLinkLabel;
        private final HorizontalLayout myComponent;

        @RequiredUIAccess
        private ToggleAmendPanel(CheckBox checkBox, AmendCommitHandler amendHandler) {
            myCheckBox = checkBox;
            myLinkLabel = new AmendCommitModeDropDownLink(amendHandler);

            myComponent = HorizontalLayout.create(Space.X_SMALL);
            myComponent.add(checkBox);
            myComponent.add(myLinkLabel.getComponent());
        }

        private Component getComponent() {
            return myComponent;
        }

        @RequiredUIAccess
        private void updateFrom(Presentation presentation, boolean selected) {
            AmendCommitHandler amendHandler = presentation.getClientProperty(AMEND_COMMIT_HANDLER);
            boolean isAmendSpecificCommitSupported = amendHandler != null && amendHandler.isAmendSpecificCommitSupported();
            myCheckBox.setValue(selected);
            myCheckBox.setEnabled(presentation.isEnabled());
            myComponent.setVisible(presentation.isVisible());
            myComponent.setEnabled(presentation.isEnabled());
            myLinkLabel.getComponent().setVisible(isAmendSpecificCommitSupported);
            myLinkLabel.update();
        }
    }
}
