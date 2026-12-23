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
package consulo.language.editor.refactoring.ui;

import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilder;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.EditorComboBox;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.fileType.FileType;

import java.util.List;

/**
 * The name field of the refactoring dialogs: an editor box with the first suggested name, which drops the other
 * suggestions down.
 */
public final class NameSuggestionsBox {
    private NameSuggestionsBox() {
    }

    /**
     * A plain editor box for one suggestion or none, a combo box for more.
     */
    @RequiredUIAccess
    public static EditorBox create(Project project, String[] suggestions, FileType fileType) {
        if (suggestions.length > 1) {
            return createComboBox(project, List.of(suggestions), fileType);
        }
        EditorBox box = builder(project, suggestions.length == 0 ? "" : suggestions[0], fileType).build();
        box.selectAll();
        return box;
    }

    /**
     * A combo box even for one suggestion, for a field whose suggestions change later
     * ({@link EditorComboBox#setItems(List)}).
     */
    @RequiredUIAccess
    public static EditorComboBox createComboBox(Project project, List<String> suggestions, FileType fileType) {
        EditorComboBox comboBox = builder(project, suggestions.isEmpty() ? "" : suggestions.get(0), fileType).buildComboBox();
        comboBox.setItems(suggestions);
        comboBox.selectAll();
        return comboBox;
    }

    private static EditorBoxBuilder builder(Project project, String text, FileType fileType) {
        return project.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(project)
            .text(text)
            .fileType(fileType);
    }
}
