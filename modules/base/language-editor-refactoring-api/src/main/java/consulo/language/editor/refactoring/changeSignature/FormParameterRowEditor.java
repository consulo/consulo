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
package consulo.language.editor.refactoring.changeSignature;

import consulo.document.Document;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilder;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.PsiCodeFragment;
import consulo.language.psi.PsiDocumentManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.Label;
import consulo.ui.StaticPosition;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.TableLayout;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A {@link ParameterRowEditor} laid out as rows of labeled fields. Each {@code add*} call puts a field to the right of
 * the previous one, {@link #nextRow()} starts a new row.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
public class FormParameterRowEditor implements ParameterRowEditor {
    private final Project myProject;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;
    private final TableLayout myLayout;
    private final List<Runnable> myCommitters = new ArrayList<>();
    private final List<Runnable> myChangeListeners = new ArrayList<>();
    private @Nullable HasFocus myPreferredFocusedComponent;
    private int myRow;
    private int myColumn;

    @RequiredUIAccess
    public FormParameterRowEditor(Project project) {
        myProject = project;
        myEditorBoxBuilderFactory = project.getApplication().getInstance(EditorBoxBuilderFactory.class);
        myLayout = TableLayout.create(StaticPosition.TOP);
    }

    /**
     * A field over the document of the fragment, so typing in it changes the fragment.
     */
    @RequiredUIAccess
    public EditorBox addCodeFragment(LocalizeValue label, PsiCodeFragment fragment, FileType fileType) {
        Document document = Objects.requireNonNull(PsiDocumentManager.getInstance(myProject).getDocument(fragment));
        EditorBox box = newEditorBox().document(document).fileType(fileType).build();
        box.addValueListener(event -> fireChanged());
        add(label, box);
        return box;
    }

    /**
     * A field over plain text, handed to the setter (trimmed) on commit.
     */
    @RequiredUIAccess
    public EditorBox addText(LocalizeValue label, String text, FileType fileType, Consumer<String> setter) {
        return addText(label, newEditorBox().text(text).fileType(fileType), setter);
    }

    @RequiredUIAccess
    public EditorBox addText(LocalizeValue label, EditorBoxBuilder builder, Consumer<String> setter) {
        EditorBox box = builder.build();
        box.addValueListener(event -> fireChanged());
        myCommitters.add(() -> {
            String value = box.getValue();
            setter.accept(value == null ? "" : value.trim());
        });
        add(label, box);
        return box;
    }

    @RequiredUIAccess
    public CheckBox addCheckBox(LocalizeValue label, boolean value, Consumer<Boolean> setter) {
        CheckBox checkBox = CheckBox.create(label, value);
        checkBox.addValueListener(event -> fireChanged());
        myCommitters.add(() -> setter.accept(checkBox.getValueOrError()));

        // an empty caption keeps the checkbox level with the fields of the labeled cells next to it
        DockLayout cell = DockLayout.create();
        cell.top(Label.create(LocalizeValue.of(" ")));
        cell.center(checkBox);
        addCell(cell);
        return checkBox;
    }

    /**
     * A labeled field the caller keeps in sync itself; call {@link #fireChanged()} when it changes.
     */
    @RequiredUIAccess
    public <C extends Component> C add(LocalizeValue label, C component) {
        Label labelComponent = Label.create(label);
        labelComponent.setTarget(component);

        DockLayout cell = DockLayout.create();
        cell.top(labelComponent);
        cell.center(component);
        addCell(cell);

        if (myPreferredFocusedComponent == null && component instanceof HasFocus focusable) {
            myPreferredFocusedComponent = focusable;
        }
        return component;
    }

    public void addCommitter(Runnable committer) {
        myCommitters.add(committer);
    }

    public void nextRow() {
        if (myColumn > 0) {
            myRow++;
            myColumn = 0;
        }
    }

    public void setPreferredFocusedComponent(@Nullable HasFocus component) {
        myPreferredFocusedComponent = component;
    }

    public EditorBoxBuilder newEditorBox() {
        return myEditorBoxBuilderFactory.create(myProject);
    }

    public void fireChanged() {
        for (Runnable listener : myChangeListeners) {
            listener.run();
        }
    }

    private void addCell(Component component) {
        myLayout.add(component, TableLayout.cell(myRow, myColumn).fill());
        myColumn++;
    }

    @Override
    public Component getComponent() {
        return myLayout;
    }

    @Override
    public @Nullable HasFocus getPreferredFocusedComponent() {
        return myPreferredFocusedComponent;
    }

    @Override
    @RequiredUIAccess
    public void commit() {
        for (Runnable committer : myCommitters) {
            committer.run();
        }
    }

    @Override
    public void addChangeListener(Runnable listener) {
        myChangeListeners.add(listener);
    }
}
