/*
 * Copyright 2013-2021 consulo.io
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
package consulo.ide.impl.idea.ide.actions;

import consulo.navigation.NavigationRunner;
import consulo.fileEditor.internal.FileEditorProviderManagerEx;
import consulo.annotation.component.ActionImpl;
import consulo.codeEditor.Editor;
import consulo.fileEditor.*;
import consulo.fileEditor.internal.FileEditorManagerEx;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.navigation.Navigatable;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.util.lang.ObjectUtil;
import consulo.virtualFileSystem.VirtualFile;

import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * from kotlin
 */
@ActionImpl(id = "OpenInRightSplit")
public class OpenInRightSplitAction extends LegacyDumbAwareAction {
    public OpenInRightSplitAction() {
        super(
            ActionLocalize.actionOpeninrightsplitText(),
            ActionLocalize.actionOpeninrightsplitDescription(),
            PlatformIconGroup.actionsSplitvertically()
        );
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        VirtualFile file = e.getRequiredData(VirtualFile.KEY);
        Navigatable element = ObjectUtil.tryCast(e.getData(PsiElement.KEY), Navigatable.class);

        VirtualFile[] files = e.getData(VirtualFile.KEY_OF_ARRAY);
        UIAccess uiAccess = UIAccess.current();

        openInRightSplit(project, file, element, true).whenCompleteAsync((editorWindow, error) -> {
            if (error != null || element != null || editorWindow == null || editorWindow.isDisposed() || project.isDisposed()) {
                return;
            }

            if (files != null && files.length > 1) {
                for (VirtualFile virtualFile : files) {
                    FileEditorManagerEx fileEditorManager = FileEditorManagerEx.getInstanceEx(project);
                    fileEditorManager.openFileAsync(virtualFile, FileEditorOpenOptions.open(true).withWindow(editorWindow));
                }
            }
        }, uiAccess);
    }

    @Override
    public void update(AnActionEvent e) {
        String place = e.getPlace();
        if (!e.hasData(Project.KEY) || e.hasData(FileEditor.KEY) || e.hasData(Editor.KEY)
            || ActionPlaces.EDITOR_TAB_POPUP.equals(place)
            || ActionPlaces.EDITOR_POPUP.equals(place)) {
            e.getPresentation().setEnabledAndVisible(false);
            return;
        }

        VirtualFile contextFile = e.getData(VirtualFile.KEY);
        e.getPresentation().setEnabledAndVisible(
            contextFile != null && !contextFile.isDirectory() && !FileEditorManager.forbidSplitFor(contextFile)
        );
    }

    /**
     * Asks in background whether anything opens the file, then opens it in the right split on the UI thread. Gives
     * {@code null} when the file was not opened in a split: the element, if any, is navigated to instead.
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable FileEditorWindow> openInRightSplit(
        Project project,
        VirtualFile file,
        @Nullable Navigatable element,
        boolean requestFocus
    ) {
        UIAccess uiAccess = UIAccess.current();
        return FileEditorProviderManagerEx.getInstanceEx()
            .findProviders(project, file)
            .thenComposeAsync(providers -> openInRightSplit(project, file, requestFocus, !providers.isEmpty()), uiAccess)
            .whenCompleteAsync((editorWindow, error) -> {
                // the element is navigated to when the file is shown in the split
                if (error != null || element == null || project.isDisposed()) {
                    return;
                }
                if (editorWindow == null || !(element instanceof PsiFile)) {
                    NavigationRunner.navigate(project, element, requestFocus);
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    @SuppressWarnings("NullAway")
    private static CompletableFuture<@Nullable FileEditorWindow> openInRightSplit(
        Project project,
        VirtualFile file,
        boolean requestFocus,
        boolean canOpen
    ) {
        if (project.isDisposed() || !canOpen || !file.isValid()) {
            return CompletableFuture.completedFuture(null);
        }
        return FileEditorManagerEx.getInstanceEx(project).getSplitters().openInRightSplitAsync(file, requestFocus);
    }
}
