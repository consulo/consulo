/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

package consulo.ide.impl.idea.packageDependencies.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.HelpManager;
import consulo.application.ReadAction;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.component.ProcessCanceledException;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.usages.impl.UsageViewInternal;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.HorizontalAlignment;
import consulo.ui.Label;
import consulo.ui.LabelOptions;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.usage.Usage;
import consulo.usage.UsageInfo;
import consulo.usage.UsageInfoToUsageConverter;
import consulo.usage.UsageTarget;
import consulo.usage.UsageViewManager;
import consulo.usage.UsageViewPresentation;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;

/**
 * Shows usages, or a text while there are none. The usages are searched in background, the last search wins.
 *
 * @author max
 */
public abstract class UsagesPanel implements Disposable, UiDataProvider {
    protected static final Logger LOG = Logger.getInstance(UsagesPanel.class);

    private static final int MAX_USAGES_TO_EXPAND = 100;

    /**
     * @param primaryElements what the usages belong to
     */
    public record FoundUsages(PsiElement[] primaryElements, UsageInfo[] usages) {
    }

    protected final Project myProject;
    private final DockLayout myLayout = DockLayout.create(Space.NONE);

    private @Nullable Component myCurrentComponent;
    private @Nullable UsageViewInternal myCurrentUsageView;
    private int myRequest;
    private boolean myDisposed;

    public UsagesPanel(Project project) {
        myProject = project;
        myLayout.putUserData(UiDataProvider.KEY, this);
    }

    public Component getUIComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    public void setToInitialPosition() {
        myRequest++;
        setToText(LocalizeValue.of(getInitialPositionText()));
    }

    public abstract String getInitialPositionText();

    public abstract String getCodeUsagesString();

    /**
     * @param search runs in background, and again if a write action interrupts it
     */
    @RequiredUIAccess
    protected void searchUsages(@RequiredReadAction Callable<FoundUsages> search) {
        int request = ++myRequest;
        setToText(AnalysisScopeLocalize.packageDependenciesProgressText());
        ReadAction.nonBlocking(() -> {
                FoundUsages found = search.call();
                return UsageInfoToUsageConverter.convert(found.primaryElements(), found.usages());
            })
            .expireWith(this)
            .coalesceBy(this)
            .submitDefault()
            .onSuccess(usages -> myProject.getUIAccess().give(() -> {
                if (request == myRequest && !myDisposed) {
                    showUsages(usages);
                }
            }))
            .onError(error -> {
                // another search has replaced this one
                if (error instanceof CancellationException || error instanceof ProcessCanceledException) {
                    return;
                }
                LOG.error(error);
                myProject.getUIAccess().give(() -> {
                    if (request == myRequest && !myDisposed) {
                        setToText(AnalysisScopeLocalize.usageViewCanceled());
                    }
                });
            });
    }

    @RequiredUIAccess
    private void showUsages(Usage[] usages) {
        UsageViewPresentation presentation = new UsageViewPresentation();
        presentation.setCodeUsagesString(getCodeUsagesString());
        UsageViewInternal usageView = (UsageViewInternal) UsageViewManager.getInstance(myProject)
            .createUsageView(UsageTarget.EMPTY_ARRAY, Usage.EMPTY_ARRAY, presentation, null);
        setToComponent(usageView.getUIComponent());
        myCurrentUsageView = usageView;
        usageView.appendUsagesInBulk(Arrays.asList(usages))
            // the groups can be opened only when the usages are in the tree
            .thenRunAsync(usageView::drainQueuedUsageNodes, AppExecutorUtil.getAppExecutorService())
            .thenRunAsync(() -> {
                if (usageView.isDisposed()) {
                    return;
                }
                if (usages.length <= MAX_USAGES_TO_EXPAND) {
                    usageView.expandAll();
                }
                else {
                    usageView.expandRoot();
                }
            }, myProject.getUIAccess());
    }

    @RequiredUIAccess
    private void setToText(LocalizeValue text) {
        setToComponent(Label.create(text, LabelOptions.builder().horizontalAlignment(HorizontalAlignment.CENTER).build()));
    }

    @RequiredUIAccess
    private void setToComponent(Component component) {
        if (myCurrentComponent != null) {
            myLayout.remove(myCurrentComponent);
        }
        myCurrentComponent = component;
        myLayout.center(component);
        disposeUsageView();
    }

    private void disposeUsageView() {
        UsageViewInternal usageView = myCurrentUsageView;
        if (usageView != null) {
            myCurrentUsageView = null;
            Disposer.dispose(usageView);
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
        disposeUsageView();
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        sink.set(HelpManager.HELP_ID, "ideaInterface.find");
    }
}
