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
package consulo.fileEditor;

import consulo.util.dataholder.Key;
import consulo.codeEditor.Editor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What {@link FileEditorManager#openFileAsync(consulo.virtualFileSystem.VirtualFile, FileEditorOpenOptions)} gives: the editors
 * of the file, each with its provider. Empty when the file was not opened.
 *
 * @author VISTALL
 * @since 2026-03-07
 */
public final class FileEditorOpenResult {
    /**
     * In the result of a navigation which opened a file in an editor.
     */
    public static final Key<FileEditorOpenResult> KEY = Key.create("file.editor.open.result");

    public static final FileEditorOpenResult EMPTY = new FileEditorOpenResult(List.of());

    private final List<FileEditorWithProvider> myEntries;

    public FileEditorOpenResult(List<FileEditorWithProvider> entries) {
        myEntries = entries;
    }

    public static FileEditorOpenResult of(FileEditor[] editors, FileEditorProvider[] providers) {
        if (editors.length == 0) {
            return EMPTY;
        }
        List<FileEditorWithProvider> list = new ArrayList<>(editors.length);
        for (int i = 0; i < editors.length; i++) {
            list.add(new FileEditorWithProvider(editors[i], providers[i]));
        }
        return new FileEditorOpenResult(List.copyOf(list));
    }

    public List<FileEditorWithProvider> getEntries() {
        return myEntries;
    }

    public boolean isEmpty() {
        return myEntries.isEmpty();
    }

    public @Nullable FileEditor getFirstEditor() {
        return myEntries.isEmpty() ? null : myEntries.get(0).fileEditor();
    }

    public List<FileEditor> getEditors() {
        List<FileEditor> editors = new ArrayList<>(myEntries.size());
        for (FileEditorWithProvider entry : myEntries) {
            editors.add(entry.fileEditor());
        }
        return editors;
    }

    /**
     * @return the editor of the text editor of the file, {@code null} when the file has none
     */
    public @Nullable Editor getTextEditor() {
        for (FileEditorWithProvider entry : myEntries) {
            if (entry.fileEditor() instanceof TextEditor textEditor) {
                return textEditor.getEditor();
            }
        }
        return null;
    }
}
