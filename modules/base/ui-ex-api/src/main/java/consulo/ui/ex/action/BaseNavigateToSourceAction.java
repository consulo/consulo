/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package consulo.ui.ex.action;

import consulo.component.ComponentManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.application.dumb.DumbAware;
import consulo.dataContext.DataContext;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigatableWithText;
import consulo.navigation.internal.NavigateWithDelegate;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.OpenSourceUtil;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

public abstract class BaseNavigateToSourceAction extends AnAction implements DumbAware, AnActionWithAsyncUpdate {
    private final boolean myFocusEditor;

    protected BaseNavigateToSourceAction(boolean focusEditor) {
        myFocusEditor = focusEditor;
    }

    protected BaseNavigateToSourceAction(LocalizeValue text, LocalizeValue description, boolean focusEditor) {
        super(text, description);
        myFocusEditor = focusEditor;
    }

    protected BaseNavigateToSourceAction(
        LocalizeValue text,
        LocalizeValue description,
        @Nullable Image icon,
        boolean focusEditor
    ) {
        super(text, description, icon);
        myFocusEditor = focusEditor;
    }

    /**
     * @return the project the action works in; the navigation is shown as its progress when it takes long
     */
    protected @Nullable ComponentManager getProject(DataContext dataContext) {
        return null;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        DataContext dataContext = e.getDataContext();
        OpenSourceUtil.navigate(getProject(dataContext), myFocusEditor, getNavigatables(dataContext));
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(
            e,
            presentation -> presentation.setEnabledAndVisible(true),
            presentation -> updateInReadAction(e)
        ).toCoroutine();
    }

    public void updateInReadAction(AnActionEvent e) {
        boolean inPopup = ActionPlaces.isPopupPlace(e.getPlace());
        Navigatable target = ReadAction.compute(() -> findTargetForUpdate(e.getDataContext()));
        boolean enabled = target != null;
//        FIXME [VISTALL] we need this?
//        if (inPopup && !(this instanceof OpenModuleSettingsAction) && OpenModuleSettingsAction.isModuleInProjectViewPopup(e)) {
//            e.getPresentation().setVisible(false);
//            return;
//        }
        //as myFocusEditor is always ignored - Main Menu|View always contains 2 actions with the same name and actually same behaviour
        e.getPresentation().setVisible((enabled || !inPopup) && (myFocusEditor || !(target instanceof NavigatableWithText)));
        e.getPresentation().setEnabled(enabled);

        LocalizeValue navigateActionText = myFocusEditor && target instanceof NavigatableWithText navigatableWithText
            ? navigatableWithText.getNavigateActionText(true)
            : LocalizeValue.empty();
        e.getPresentation().setText(navigateActionText.orIfEmpty(() -> getTemplatePresentation().getTextValue()));
    }

    @RequiredReadAction
    private @Nullable Navigatable findTargetForUpdate(DataContext dataContext) {
        Navigatable[] navigatables = getNavigatables(dataContext);
        if (navigatables == null) {
            return null;
        }

        for (Navigatable navigatable : navigatables) {
            if (navigatable.calcNavigateOptions().canNavigate()) {
                return navigatable instanceof NavigateWithDelegate delegate ? delegate.getDelegate() : navigatable;
            }
        }
        return null;
    }

    protected @Nullable Navigatable[] getNavigatables(DataContext dataContext) {
        return dataContext.getData(Navigatable.KEY_OF_ARRAY);
    }
}
