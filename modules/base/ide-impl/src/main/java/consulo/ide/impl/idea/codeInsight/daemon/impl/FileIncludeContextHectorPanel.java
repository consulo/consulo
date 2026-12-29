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

package consulo.ide.impl.idea.codeInsight.daemon.impl;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.dumb.IndexNotReadyException;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.HectorComponentPanel;
import consulo.language.psi.include.FileIncludeManager;
import consulo.localize.LocalizeValue;
import consulo.module.content.ProjectFileIndex;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.util.LabeledBuilder;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The files the file of the popup is included into.
 *
 * @author mike
 */
public class FileIncludeContextHectorPanel extends HectorComponentPanel {
    private static final int MAX_PATH_LENGTH = 45;

    private record IncludingFile(VirtualFile file, String path) {
    }

    private final Project myProject;
    private final VirtualFile myFile;
    private final FileIncludeManager myIncludeManager;
    private final ProjectFileIndex myFileIndex;

    private @Nullable Disposable myLoading;

    public FileIncludeContextHectorPanel(
        Project project,
        VirtualFile file,
        FileIncludeManager includeManager,
        ProjectFileIndex fileIndex
    ) {
        myProject = project;
        myFile = file;
        myIncludeManager = includeManager;
        myFileIndex = fileIndex;
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        // most files are not included anywhere, nothing is shown until it is known that this one is
        DockLayout layout = DockLayout.create(Space.NONE);
        layout.setVisible(false);

        cancelLoading();
        Disposable loading = Disposable.newDisposable("FileIncludeContextHectorPanel");
        Disposer.register(parentDisposable, loading);
        myLoading = loading;

        DisposableCoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            loading,
            () -> Coroutine
                .first(ReadLock.<Object, List<IncludingFile>>apply(ignored -> findIncludingFiles()))
                .then(UIAction.<List<IncludingFile>, Object>apply(files -> {
                    if (myLoading == loading) {
                        cancelLoading();
                        show(layout, files);
                    }
                    return null;
                }))
        );
        return layout;
    }

    @RequiredReadAction
    private List<IncludingFile> findIncludingFiles() {
        if (!myFile.isValid() || DumbService.isDumb(myProject)) {
            return List.of();
        }

        try {
            return Arrays.stream(myIncludeManager.getIncludingFiles(myFile, false))
                .map(file -> new IncludingFile(file, getPath(file)))
                .sorted(Comparator.comparing(IncludingFile::path))
                .toList();
        }
        catch (IndexNotReadyException e) {
            return List.of();
        }
    }

    @RequiredReadAction
    private String getPath(VirtualFile file) {
        VirtualFile root = myFileIndex.getSourceRootForFile(file);
        if (root == null) {
            root = myFileIndex.getContentRootForFile(file);
        }
        String path = root == null ? null : VirtualFileUtil.getRelativePath(file, root, '/');
        return path == null ? file.getPresentableUrl() : path;
    }

    @RequiredUIAccess
    private static void show(DockLayout layout, List<IncludingFile> files) {
        if (files.isEmpty()) {
            return;
        }

        ComboBox<IncludingFile> filesBox = ComboBox.create(files);
        filesBox.setTextRenderer(
            file -> file == null
                ? LocalizeValue.empty()
                : LocalizeValue.of(StringUtil.shortenPathWithEllipsis(file.path(), MAX_PATH_LENGTH))
        );
        filesBox.setValue(files.getFirst(), false);

        layout.center(LabeledBuilder.filled(CodeEditorLocalize.hectorIncludedIntoLabel(), filesBox));
        layout.setVisible(true);
    }

    private void cancelLoading() {
        Disposable loading = myLoading;
        if (loading != null) {
            myLoading = null;
            Disposer.dispose(loading);
        }
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return false;
    }

    @RequiredUIAccess
    @Override
    public void apply() {
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        cancelLoading();
    }
}
