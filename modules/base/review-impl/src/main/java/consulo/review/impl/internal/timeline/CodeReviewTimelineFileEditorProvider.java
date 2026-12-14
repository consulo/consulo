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
package consulo.review.impl.internal.timeline;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorPolicy;
import consulo.fileEditor.FileEditorProvider;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

/**
 * @author VISTALL
 * @since 2026-10-18
 */
@ExtensionImpl
public class CodeReviewTimelineFileEditorProvider implements FileEditorProvider<FileEditorRequest<CodeReviewTimelineVirtualFile>>, DumbAware {
    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<CodeReviewTimelineVirtualFile>> acceptAsync() {
        return FileEditorProvider.acceptFile(CodeReviewTimelineVirtualFile.class);
    }

    @RequiredUIAccess
    @Override
    public FileEditor create(FileEditorRequest<CodeReviewTimelineVirtualFile> request) {
        return new CodeReviewTimelineFileEditor(request.project(), request.file());
    }

    @Override
    public String getEditorTypeId() {
        return "CodeReviewTimelineEditor";
    }

    @Override
    public FileEditorPolicy getPolicy() {
        return FileEditorPolicy.HIDE_DEFAULT_EDITOR;
    }
}
