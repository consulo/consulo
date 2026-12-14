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
package consulo.it.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.FileEditorRequest;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.virtualFileSystem.VirtualFile;
import kava.beans.PropertyChangeListener;
import org.jspecify.annotations.Nullable;

/**
 * An editor provider of the test application for {@link HeadlessEditorVirtualFile}: it needs no lock to accept a file, and
 * hides the text editor, as the editors of diff, version control log and settings do.
 *
 * @author VISTALL
 * @since 2026-12-13
 */
@ExtensionImpl
public final class HeadlessFileEditorProvider implements FileEditorProvider<FileEditorRequest<HeadlessEditorVirtualFile>>, DumbAware {
    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<HeadlessEditorVirtualFile>> acceptAsync() {
        return FileEditorProvider.acceptFile(HeadlessEditorVirtualFile.class);
    }

    @RequiredUIAccess
    @Override
    public FileEditor create(FileEditorRequest<HeadlessEditorVirtualFile> request) {
        return new Editor(request.file());
    }

    @Override
    public String getEditorTypeId() {
        return "headless-test-editor";
    }

    public static final class Editor extends UserDataHolderBase implements FileEditor {
        private final HeadlessEditorVirtualFile myFile;

        private final Component myComponent;

        @RequiredUIAccess
        private Editor(HeadlessEditorVirtualFile file) {
            myFile = file;
            myComponent = Label.create(LocalizeValue.of(file.getName()));
        }

        @Override
        public Component getUIComponent() {
            return myComponent;
        }

        @Override
        public String getName() {
            return "Headless";
        }

        @Override
        public boolean isModified() {
            return false;
        }

        @Override
        public VirtualFile getFile() {
            return myFile;
        }

        @Override
        public void addPropertyChangeListener(PropertyChangeListener listener) {
        }

        @Override
        public void removePropertyChangeListener(PropertyChangeListener listener) {
        }

        @Override
        public void dispose() {
        }
    }
}
