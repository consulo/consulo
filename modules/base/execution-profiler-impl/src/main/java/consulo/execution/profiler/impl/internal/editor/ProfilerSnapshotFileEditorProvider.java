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
package consulo.execution.profiler.impl.internal.editor;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.dumb.DumbAware;
import consulo.execution.profiler.impl.internal.snapshot.ProfilerDumpParserLookup;
import consulo.execution.profiler.impl.internal.snapshot.ProfilerSnapshotService;
import consulo.execution.profiler.impl.internal.view.ProfilerCaptureViewFactory;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorPolicy;
import consulo.fileEditor.FileEditorProvider;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;

/**
 * @author VISTALL
 * @since 2026-10-03
 */
@ExtensionImpl
public class ProfilerSnapshotFileEditorProvider implements FileEditorProvider<FileEditorRequest<VirtualFile>>, DumbAware {
    private final Application myApplication;

    @Inject
    public ProfilerSnapshotFileEditorProvider(Application application) {
        myApplication = application;
    }

    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<VirtualFile>> acceptAsync() {
        return FileEditorProvider.acceptIf(request -> {
            VirtualFile file = request.file();
            return !file.isDirectory()
                && file.isInLocalFileSystem()
                && ProfilerDumpParserLookup.hasExclusiveExtensionProvider(myApplication, file.getName()) ? request : null;
        });
    }

    @RequiredUIAccess
    @Override
    public FileEditor create(FileEditorRequest<VirtualFile> request) {
        Project project = request.project();
        VirtualFile file = request.file();
        return new ProfilerSnapshotFileEditor(
            project,
            myApplication,
            file,
            project.getInstance(ProfilerSnapshotService.class),
            project.getInstance(ProfilerCaptureViewFactory.class)
        );
    }

    @Override
    public String getEditorTypeId() {
        return "ProfilerSnapshotEditor";
    }

    @Override
    public FileEditorPolicy getPolicy() {
        return FileEditorPolicy.HIDE_DEFAULT_EDITOR;
    }
}
