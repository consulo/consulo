// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.commit;

import consulo.application.progress.ProgressManager;
import consulo.disposer.Disposable;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.proxy.EventDispatcher;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsConfiguration;
import consulo.versionControlSystem.VcsException;
import consulo.versionControlSystem.change.CommitContext;
import consulo.versionControlSystem.checkin.CheckinEnvironment;
import consulo.versionControlSystem.commit.AmendCommitAware;
import consulo.versionControlSystem.commit.AmendCommitHandler;
import consulo.versionControlSystem.commit.AmendCommitModeListener;
import consulo.versionControlSystem.commit.CommitToAmend;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.root.VcsRoot;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public class AmendCommitHandlerImpl implements AmendCommitHandler {
    private static final Key<AmendData> AMEND_DATA_KEY = Key.create("Vcs.Commit.AmendData");

    private record AmendData(String beforeAmendMessage, String amendMessage) {
    }

    private static final Logger LOG = Logger.getInstance(AmendCommitHandlerImpl.class);

    private final UnifiedCommitWorkflowHandler myWorkflowHandler;
    private final EventDispatcher<AmendCommitModeListener> myAmendCommitEventDispatcher = EventDispatcher.create(AmendCommitModeListener.class);

    private final ProjectLevelVcsManager myVcsManager;

    private @Nullable String myInitialMessage;

    private boolean myAmendCommitModeTogglingEnabled = true;

    public AmendCommitHandlerImpl(UnifiedCommitWorkflowHandler workflowHandler) {
        myWorkflowHandler = workflowHandler;
        myVcsManager = ProjectLevelVcsManager.getInstance(getProject());
    }

    private UnifiedCommitWorkflow getWorkflow() {
        return myWorkflowHandler.getWorkflow();
    }

    protected CommitContext getCommitContext() {
        return getWorkflow().getCommitContext();
    }

    @Override
    public Project getProject() {
        return getWorkflow().getProject();
    }

    public @Nullable String getInitialMessage() {
        return myInitialMessage;
    }

    public void setInitialMessage(@Nullable String initialMessage) {
        myInitialMessage = initialMessage;
    }

    @Override
    public CommitToAmend getCommitToAmend() {
        return getCommitContext().getCommitToAmend();
    }

    @RequiredUIAccess
    @Override
    public void setCommitToAmend(CommitToAmend commitToAmend) {
        if (!Objects.equals(getCommitContext().getCommitToAmend(), commitToAmend)) {
            getCommitContext().setCommitToAmend(commitToAmend);
            amendCommitModeToggled();
        }
    }

    @RequiredUIAccess
    protected void amendCommitModeToggled() {
        fireAmendCommitModeToggled();

        if (getCommitToAmend() instanceof CommitToAmend.Last) {
            setAmendMessage();
        }
        else {
            restoreBeforeAmendMessage();
        }
        myWorkflowHandler.updateDefaultCommitActionName();
    }

    protected void fireAmendCommitModeToggled() {
        myAmendCommitEventDispatcher.getMulticaster().amendCommitModeToggled();
    }

    @Override
    public boolean isAmendCommitModeTogglingEnabled() {
        return myAmendCommitModeTogglingEnabled;
    }

    @Override
    public void setAmendCommitModeTogglingEnabled(boolean enabled) {
        myAmendCommitModeTogglingEnabled = enabled;
    }

    @Override
    public boolean isAmendCommitModeSupported() {
        if (!getWorkflow().isDefaultCommitEnabled()) {
            return false;
        }
        for (AmendCommitAware amendAware : getAmendCommitAwareCheckinEnvironments()) {
            if (amendAware.isAmendCommitSupported()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isAmendSpecificCommitSupported() {
        if (!isAmendCommitModeSupported()) {
            return false;
        }
        for (AmendCommitAware amendAware : getAmendCommitAwareCheckinEnvironments()) {
            if (amendAware.isAmendSpecificCommitSupported()) {
                return true;
            }
        }
        return false;
    }

    private List<AmendCommitAware> getAmendCommitAwareCheckinEnvironments() {
        List<AmendCommitAware> result = new ArrayList<>();
        for (AbstractVcs vcs : getWorkflow().getVcses()) {
            if (vcs.getCheckinEnvironment() instanceof AmendCommitAware amendAware) {
                result.add(amendAware);
            }
        }
        return result;
    }

    @Override
    public void addAmendCommitModeListener(AmendCommitModeListener listener, Disposable parent) {
        myAmendCommitEventDispatcher.addListener(listener, parent);
    }

    @Override
    public CompletableFuture<List<CommitToAmend.Resolved>> getAmendSpecificCommitTargets() {
        VcsRoot singleRoot = getSingleRoot();
        AbstractVcs vcs = singleRoot == null ? null : singleRoot.getVcs();
        if (singleRoot != null && vcs != null && vcs.getCheckinEnvironment() instanceof AmendCommitAware amendAware) {
            return amendAware.getAmendSpecificCommitTargets(singleRoot.getPath());
        }
        return CompletableFuture.completedFuture(List.of());
    }

    @RequiredUIAccess
    private void setAmendMessage() {
        String beforeAmendMessage = myWorkflowHandler.getCommitMessage();

        // if initial message set - only update commit message if user hasn't changed it
        if (myInitialMessage == null || beforeAmendMessage.equals(myInitialMessage)) {
            Collection<VcsRoot> roots = resolveAmendRoots();
            List<String> messages = new LoadCommitMessagesTask(getProject(), roots).load();
            if (messages == null) {
                return;
            }

            String amendMessage = String.join("\n", new LinkedHashSet<>(messages));
            if (!StringUtil.isEmptyOrSpaces(amendMessage)) {
                setAmendMessage(beforeAmendMessage, amendMessage);
            }
        }
    }

    private Collection<VcsRoot> resolveAmendRoots() {
        VcsRoot singleRoot = getSingleRoot();
        if (singleRoot != null) {
            return List.of(singleRoot);
        }

        Set<VcsRoot> roots = new LinkedHashSet<>();
        for (FilePath path : myWorkflowHandler.getUi().getIncludedPaths()) {
            VcsRoot root = myVcsManager.getVcsRootObjectFor(path);
            if (root != null) {
                roots.add(root);
            }
        }
        return roots;
    }

    protected @Nullable VcsRoot getSingleRoot() {
        VcsRoot[] roots = myVcsManager.getAllVcsRoots();
        return roots.length == 1 ? roots[0] : null;
    }

    @RequiredUIAccess
    protected void setAmendMessage(String beforeAmendMessage, String amendMessage) {
        if (!StringUtil.equalsIgnoreWhitespaces(beforeAmendMessage, amendMessage)) {
            VcsConfiguration.getInstance(getProject()).saveCommitMessage(beforeAmendMessage);
            setCommitMessageAndFocus(amendMessage);

            getCommitContext().putUserData(AMEND_DATA_KEY, new AmendData(beforeAmendMessage, amendMessage));
        }
    }

    @RequiredUIAccess
    protected void restoreBeforeAmendMessage() {
        AmendData amendData = getCommitContext().getUserData(AMEND_DATA_KEY);
        if (amendData == null) {
            return;
        }
        getCommitContext().putUserData(AMEND_DATA_KEY, null);

        // only restore if user hasn't changed commit message
        if (amendData.amendMessage().equals(myWorkflowHandler.getCommitMessage())) {
            setCommitMessageAndFocus(amendData.beforeAmendMessage());
        }
    }

    @RequiredUIAccess
    private void setCommitMessageAndFocus(String message) {
        myWorkflowHandler.setCommitMessage(message);
        myWorkflowHandler.getUi().focusCommitMessage();
    }

    private static class LoadCommitMessagesTask {
        private final Project myProject;
        private final Collection<VcsRoot> myRoots;

        LoadCommitMessagesTask(Project project, Collection<VcsRoot> roots) {
            myProject = project;
            myRoots = roots;
        }

        @RequiredUIAccess
        @Nullable List<String> load() {
            try {
                return ProgressManager.getInstance().runProcessWithProgressSynchronously(
                    this::compute,
                    VcsLocalize.amendCommitLoadMessageTaskTitle(),
                    true,
                    myProject
                );
            }
            catch (VcsException e) {
                MessageBoxes.okError(VcsLocalize.amendCommitLoadMessageErrorText(StringUtil.capitalize(StringUtil.notNullize(e.getMessage()))))
                    .title(VcsLocalize.amendCommitLoadMessageErrorTitle())
                    .showAsync();
                LOG.info(e);
                return null;
            }
        }

        private List<String> compute() throws VcsException {
            List<String> messages = new ArrayList<>();
            for (VcsRoot vcsRoot : myRoots) {
                AbstractVcs vcs = vcsRoot.getVcs();
                CheckinEnvironment checkinEnvironment = vcs == null ? null : vcs.getCheckinEnvironment();
                if (!(checkinEnvironment instanceof AmendCommitAware amendAware)) {
                    continue;
                }
                String message = amendAware.getLastCommitMessage(vcsRoot.getPath());
                if (message != null) {
                    messages.add(message);
                }
            }
            return messages;
        }
    }
}
