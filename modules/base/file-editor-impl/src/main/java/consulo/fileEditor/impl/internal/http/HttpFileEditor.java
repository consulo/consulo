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
package consulo.fileEditor.impl.internal.http;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditorLocation;
import consulo.fileEditor.FileEditorState;
import consulo.fileEditor.FileEditorStateLevel;
import consulo.fileEditor.TextEditor;
import consulo.fileEditor.highlight.BackgroundEditorHighlighter;
import consulo.fileEditor.structureView.StructureViewBuilder;
import consulo.fileEditor.text.TextEditorState;
import consulo.navigation.Navigatable;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.virtualFileSystem.http.HttpVirtualFile;
import kava.beans.PropertyChangeListener;
import org.jspecify.annotations.Nullable;

/**
 * @author nik
 */
public class HttpFileEditor implements TextEditor {
    private final UserDataHolderBase myUserDataHolder = new UserDataHolderBase();
    private final RemoteFilePanel myPanel;
    private final Project myProject;
    private @Nullable Editor myMockTextEditor;

    @RequiredUIAccess
    public HttpFileEditor(Project project, HttpVirtualFile virtualFile) {
        myProject = project;
        myPanel = new RemoteFilePanel(project, virtualFile);
    }

    @Override
    public Component getUIComponent() {
        return myPanel.getUIComponent();
    }

    @Override
    public @Nullable Component getPreferredFocusedUIComponent() {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor == null ? null : textEditor.getPreferredFocusedUIComponent();
    }

    @Override
    public String getName() {
        return "Http";
    }

    @Override
    public Editor getEditor() {
        TextEditor fileEditor = myPanel.getFileEditor();
        if (fileEditor != null) {
            return fileEditor.getEditor();
        }
        if (myMockTextEditor == null) {
            EditorFactory factory = EditorFactory.getInstance();
            myMockTextEditor = factory.createViewer(factory.createDocument(""), myProject);
        }
        return myMockTextEditor;
    }

    @Override
    public FileEditorState getState(FileEditorStateLevel level) {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor == null ? new TextEditorState() : textEditor.getState(level);
    }

    @Override
    public void setState(FileEditorState state) {
        TextEditor textEditor = myPanel.getFileEditor();
        if (textEditor != null) {
            textEditor.setState(state);
        }
    }

    @Override
    public boolean isModified() {
        return false;
    }

    @Override
    @RequiredUIAccess
    public void selectNotify() {
        myPanel.selectNotify();
    }

    @Override
    @RequiredUIAccess
    public void deselectNotify() {
        myPanel.deselectNotify();
    }

    @Override
    public void addPropertyChangeListener(PropertyChangeListener listener) {
        myPanel.addPropertyChangeListener(listener);
    }

    @Override
    public void removePropertyChangeListener(PropertyChangeListener listener) {
        myPanel.removePropertyChangeListener(listener);
    }

    @Override
    public @Nullable BackgroundEditorHighlighter getBackgroundHighlighter() {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor == null ? null : textEditor.getBackgroundHighlighter();
    }

    @Override
    public boolean canNavigateTo(Navigatable navigatable) {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor != null && textEditor.canNavigateTo(navigatable);
    }

    @Override
    public void navigateTo(Navigatable navigatable) {
        TextEditor textEditor = myPanel.getFileEditor();
        if (textEditor != null) {
            textEditor.navigateTo(navigatable);
        }
    }

    @Override
    public <T> @Nullable T getUserData(Key<T> key) {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor == null ? myUserDataHolder.getUserData(key) : textEditor.getUserData(key);
    }

    @Override
    public <T> void putUserData(Key<T> key, @Nullable T value) {
        TextEditor textEditor = myPanel.getFileEditor();
        if (textEditor != null) {
            textEditor.putUserData(key, value);
        }
        else {
            myUserDataHolder.putUserData(key, value);
        }
    }

    @Override
    public @Nullable FileEditorLocation getCurrentLocation() {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor == null ? null : textEditor.getCurrentLocation();
    }

    @Override
    public @Nullable StructureViewBuilder getStructureViewBuilder() {
        TextEditor textEditor = myPanel.getFileEditor();
        return textEditor == null ? null : textEditor.getStructureViewBuilder();
    }

    @Override
    public void dispose() {
        if (myMockTextEditor != null) {
            EditorFactory.getInstance().releaseEditor(myMockTextEditor);
        }
        Disposer.dispose(myPanel);
    }
}
