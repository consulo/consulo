/*
 * Copyright 2000-2017 JetBrains s.r.o.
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

/*
 * Copyright 2013-2027 consulo.io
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
package consulo.usage;

import consulo.language.psi.PsiDocumentManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.HorizontalAlignment;
import consulo.ui.Label;
import consulo.ui.LabelOptions;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.style.ComponentColors;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Shows a component for the selected usages, or a text while there is none.
 */
public abstract class UsageContextPanelBase implements UsageContextPanel {
    protected final Project myProject;
    protected final UsageViewPresentation myPresentation;
    protected volatile boolean isDisposed;

    private final UIAccess myUIAccess;
    private final DockLayout myLayout;
    private final Label myEmptyLabel;
    private Component myContent;
    private int myUpdateCount;

    @RequiredUIAccess
    protected UsageContextPanelBase(Project project, UsageViewPresentation presentation) {
        myProject = project;
        myPresentation = presentation;
        myUIAccess = UIAccess.current();

        myEmptyLabel = Label.create(
            UsageLocalize.selectTheUsageToPreview(),
            LabelOptions.builder().horizontalAlignment(HorizontalAlignment.CENTER).build()
        );
        myEmptyLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);

        myLayout = DockLayout.create(Space.NONE);
        myLayout.center(myEmptyLabel);
        myContent = myEmptyLabel;
    }

    @Override
    public final Component getUIComponent() {
        return myLayout;
    }

    @Override
    @RequiredUIAccess
    public final void updateLayout(@Nullable List<? extends UsageInfo> infos) {
        if (isDisposed) {
            return;
        }

        int updateCount = ++myUpdateCount;
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(myProject);
        if (!documentManager.hasUncommitedDocuments()) {
            updateLayoutLater(infos);
            return;
        }

        documentManager.performLaterWhenAllCommitted(() -> myUIAccess.give(() -> {
            // the newest selection only
            if (updateCount == myUpdateCount) {
                updateLayout(infos);
            }
        }));
    }

    /**
     * The documents are committed here.
     */
    @RequiredUIAccess
    protected abstract void updateLayoutLater(@Nullable List<? extends UsageInfo> infos);

    @RequiredUIAccess
    protected final void showContent(Component content) {
        if (myContent != content) {
            myLayout.remove(myContent);
            myLayout.center(content);
            myContent = content;
        }
    }

    @RequiredUIAccess
    protected final void showEmptyText(LocalizeValue text) {
        myEmptyLabel.setText(text);
        showContent(myEmptyLabel);
    }

    @Override
    public void dispose() {
        isDisposed = true;
    }
}
