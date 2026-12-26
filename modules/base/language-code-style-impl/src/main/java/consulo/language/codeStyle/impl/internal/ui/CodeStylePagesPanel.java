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
package consulo.language.codeStyle.impl.internal.ui;

import consulo.disposer.Disposable;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStylePage;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.Tab;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TabbedLayout;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pages of a language, made of its {@link CodeStyleDescription}. The fields change the shown values directly.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class CodeStylePagesPanel implements PseudoComponent {
    private final TabbedLayout myTabs;
    private final List<CodeStylePropertyField<?>> myFields = new ArrayList<>();
    private final Map<Tab, CodeStylePreview> myPreviews = new HashMap<>();

    private @Nullable Tab myShownTab;
    private @Nullable CodeStyleValues myValues;

    @RequiredUIAccess
    public CodeStylePagesPanel(Project project, CodeStyleDescription description, Disposable uiDisposable) {
        myTabs = TabbedLayout.create();
        for (CodeStylePage page : description.getPages()) {
            CodeStylePreview preview = createPreview(project, page, uiDisposable);
            Tab tab = myTabs.addTab(page.getType().title(), createPage(page, preview));
            if (preview != null) {
                myPreviews.put(tab, preview);
            }
            if (myShownTab == null) {
                myShownTab = tab;
            }
        }
        myTabs.addSelectListener(event -> {
            myShownTab = event.getTab();
            updatePreview();
        });
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myTabs;
    }

    /**
     * @param values what the fields show and change
     */
    @RequiredUIAccess
    public void show(CodeStyleValues values) {
        myValues = values;
        update();
    }

    @RequiredUIAccess
    private void update() {
        CodeStyleValues values = myValues;
        if (values == null) {
            return;
        }
        // a value may be the one of another field, or disable it
        for (CodeStylePropertyField<?> field : myFields) {
            field.update(values);
        }
        updatePreview();
    }

    /**
     * Only the page which is shown, the others follow when they are.
     */
    @RequiredUIAccess
    private void updatePreview() {
        CodeStylePreview preview = myShownTab == null ? null : myPreviews.get(myShownTab);
        if (preview != null && myValues != null) {
            preview.update(myValues);
        }
    }

    @RequiredUIAccess
    private static @Nullable CodeStylePreview createPreview(Project project, CodeStylePage page, Disposable uiDisposable) {
        FileType fileType = page.getSampleFileType();
        return fileType == null ? null : new CodeStylePreview(project, page, fileType, uiDisposable);
    }

    @RequiredUIAccess
    private Component createPage(CodeStylePage page, @Nullable CodeStylePreview preview) {
        VerticalLayout sections = VerticalLayout.create(Space.LARGE);
        FormBuilder form = null;
        for (CodeStylePage.Section section : page.getSections()) {
            List<CodeStylePage.Row> rows = section.getRows();
            if (isLedByChoice(section)) {
                // these sections follow each other in one form, so all their fields are in one column
                if (form == null) {
                    form = FormBuilder.create();
                }
                addToForm(form, rows.getFirst(), false);
                for (CodeStylePage.Row row : rows.subList(1, rows.size())) {
                    addToForm(form, row, true);
                }
                continue;
            }

            if (form != null) {
                sections.add(form.build());
                form = null;
            }
            Component component = createRows(rows);
            LocalizeValue title = section.getTitle();
            sections.add(title.isEmpty() ? component : LabeledLayout.create(title, component));
        }
        if (form != null) {
            sections.add(form.build());
        }
        sections.paddingBuilder().allSet(Space.LARGE).apply();

        Component options = ScrollableLayout.create(sections);
        if (preview == null) {
            return options;
        }

        return TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL)
            .withProportion(50)
            .withFirstComponent(options)
            .withSecondComponent(preview.getComponent());
    }

    /**
     * @return whether the section is named after its first choice, the other rows belong to it then
     */
    private static boolean isLedByChoice(CodeStylePage.Section section) {
        if (section.getRows().isEmpty()) {
            return false;
        }
        CodeStylePage.Row first = section.getRows().getFirst();
        return first.property().getKind() == CodeStyleProperty.Kind.CHOICE && first.title().equals(section.getTitle());
    }

    @RequiredUIAccess
    private void addToForm(FormBuilder form, CodeStylePage.Row row, boolean indented) {
        CodeStylePropertyField<?> field = CodeStylePropertyField.create(row.property(), row.title(), this::update);
        if (field == null) {
            return;
        }

        myFields.add(field);
        if (row.property().getKind() == CodeStyleProperty.Kind.BOOLEAN) {
            // a check box has its text itself, it only keeps the column
            form.addLabeled(LocalizeValue.empty(), field.getComponent());
            return;
        }

        Label label = Label.create(withColon(row.title()));
        if (indented) {
            label.paddingBuilder().leftSet(Space.X_LARGE).apply();
        }
        // the form sets a padding of its own
        form.addLabeled(DockLayout.create(Space.NONE).left(label), field.getComponent());
    }

    /**
     * Check boxes first, below them a form with one column of labels.
     */
    @RequiredUIAccess
    private Component createRows(List<CodeStylePage.Row> rows) {
        VerticalLayout checkBoxes = VerticalLayout.create(Space.MEDIUM);
        FormBuilder form = FormBuilder.create();
        boolean hasCheckBoxes = false;
        boolean hasForm = false;
        for (CodeStylePage.Row row : rows) {
            if (row.property().getKind() == CodeStyleProperty.Kind.BOOLEAN) {
                CodeStylePropertyField<?> field = CodeStylePropertyField.create(row.property(), row.title(), this::update);
                if (field == null) {
                    continue;
                }

                myFields.add(field);
                Component component = field.getComponent();
                if (row.level() > 0) {
                    component.paddingBuilder().leftSet(Space.X_LARGE).apply();
                }
                checkBoxes.add(component);
                hasCheckBoxes = true;
            }
            else {
                addToForm(form, row, row.level() > 0);
                hasForm = true;
            }
        }

        if (!hasForm) {
            return checkBoxes;
        }
        Component formComponent = form.build();
        if (!hasCheckBoxes) {
            return formComponent;
        }
        return DockLayout.create(Space.MEDIUM).top(checkBoxes).center(formComponent);
    }

    private static LocalizeValue withColon(LocalizeValue title) {
        return title.map(text -> text.endsWith(":") ? text : text + ":");
    }
}
