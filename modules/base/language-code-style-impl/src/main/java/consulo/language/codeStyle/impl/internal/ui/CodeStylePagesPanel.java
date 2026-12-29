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
import consulo.ui.StaticPosition;
import consulo.ui.Tab;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TabbedLayout;
import consulo.ui.layout.TableLayout;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.ui.util.LabeledBuilder;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pages of a language, made of its {@link CodeStyleDescription}. The fields change the shown values directly.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class CodeStylePagesPanel implements PseudoComponent {
    private static final int OPTIONS_PROPORTION = 40;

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
     * Adds a tab whose content has no properties.
     */
    @RequiredUIAccess
    public void addTab(LocalizeValue title, Component component) {
        myTabs.addTab(title, component);
    }

    /**
     * Does nothing if there is no such tab.
     */
    @RequiredUIAccess
    public void selectTab(LocalizeValue title) {
        myTabs.forEachTab((tab, component) -> {
            if (tab.getTitle().get().equals(title.get())) {
                tab.select();
            }
        });
    }

    /**
     * @param values what the fields show and change
     */
    @RequiredUIAccess
    public void show(CodeStyleValues values) {
        myValues = values;
        update();
    }

    /**
     * @return why something the user has typed is not a value, {@code null} if everything is
     */
    @RequiredUIAccess
    public @Nullable LocalizeValue findProblem() {
        for (CodeStylePropertyField<?> field : myFields) {
            LocalizeValue problem = field.getProblem();
            if (problem != null) {
                return problem;
            }
        }
        return null;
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
            List<CodeStylePage.Row<?>> rows = section.getRows();
            CodeStylePage.Row<?> leader = findLeader(section);
            boolean hasOwnFields = rows.stream().anyMatch(row -> row.field() != null);
            // from the first section with a leader on all sections are in one form, so their fields are in one column
            if (!hasOwnFields && section.getGrids().isEmpty() && (form != null || leader != null)) {
                if (form == null) {
                    form = FormBuilder.create();
                }
                addSectionToForm(form, section, leader);
                continue;
            }

            if (form != null) {
                sections.add(form.build());
                form = null;
            }
            Component component = createRows(section);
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
            // the same on every page, the sample needs more room than the options, which can be scrolled
            .withProportion(OPTIONS_PROPORTION)
            .withFirstComponent(options)
            .withSecondComponent(preview.getComponent());
    }

    /**
     * @return the choice which the section is named after, the other rows belong to it
     */
    private static CodeStylePage.@Nullable Row<?> findLeader(CodeStylePage.Section section) {
        for (CodeStylePage.Row<?> row : section.getRows()) {
            if (row.property().getKind() == CodeStyleProperty.Kind.CHOICE && row.title().equals(section.getTitle())) {
                return row;
            }
        }
        return null;
    }

    @RequiredUIAccess
    private void addSectionToForm(FormBuilder form, CodeStylePage.Section section, CodeStylePage.@Nullable Row<?> leader) {
        List<CodeStylePage.Row<?>> rows = new ArrayList<>(section.getRows());
        if (leader != null) {
            rows.remove(leader);
            addToForm(form, leader, false);
        }
        else if (!section.getTitle().isEmpty() && !rows.isEmpty()) {
            CodeStylePage.Row<?> first = rows.getFirst();
            boolean besideTitle = first.property().getKind() == CodeStyleProperty.Kind.BOOLEAN;
            form.addLabeled(
                withColon(CodeStylePropertyField.plain(section.getTitle())),
                besideTitle ? createField(first).getComponent() : Label.create(LocalizeValue.empty())
            );
            if (besideTitle) {
                rows.remove(first);
            }
        }

        for (CodeStylePage.Row<?> row : rows) {
            addToForm(form, row, true);
        }
    }

    @RequiredUIAccess
    private void addToForm(FormBuilder form, CodeStylePage.Row<?> row, boolean indented) {
        CodeStylePropertyField<?> field = createField(row);
        if (row.property().getKind() == CodeStyleProperty.Kind.BOOLEAN) {
            // a check box has its text itself, it only keeps the column
            form.addLabeled(LocalizeValue.empty(), field.getComponent());
            return;
        }

        Label label = Label.create(withColon(CodeStylePropertyField.plain(row.title())));
        if (indented) {
            label.paddingBuilder().leftSet(Space.X_LARGE).apply();
        }
        // the form sets a padding of its own
        form.addLabeled(DockLayout.create(Space.NONE).left(label), field.getComponent());
    }

    /**
     * Check boxes first, below them the grids and the other properties, each with its field at the right edge.
     */
    @RequiredUIAccess
    private Component createRows(CodeStylePage.Section section) {
        Set<CodeStyleProperty<?>> inGrids = new HashSet<>();
        for (CodeStylePage.Grid grid : section.getGrids()) {
            grid.getLines().forEach(line -> inGrids.addAll(line.properties()));
        }

        VerticalLayout checkBoxes = VerticalLayout.create(Space.MEDIUM);
        VerticalLayout fields = VerticalLayout.create(Space.MEDIUM);
        boolean hasCheckBoxes = false;
        boolean hasFields = false;
        VerticalLayout ownFields = VerticalLayout.create(Space.MEDIUM);
        boolean hasOwnFields = false;
        for (CodeStylePage.Row<?> row : section.getRows()) {
            if (inGrids.contains(row.property())) {
                continue;
            }

            if (row.field() != null) {
                ownFields.add(createField(row).getComponent());
                hasOwnFields = true;
            }
            else if (row.property().getKind() == CodeStyleProperty.Kind.BOOLEAN) {
                Component component = createField(row).getComponent();
                if (row.level() > 0) {
                    component.paddingBuilder().leftSet(Space.X_LARGE).apply();
                }
                checkBoxes.add(component);
                hasCheckBoxes = true;
            }
            else {
                fields.add(createFieldRow(row));
                hasFields = true;
            }
        }

        VerticalLayout result = VerticalLayout.create(Space.MEDIUM);
        if (hasCheckBoxes) {
            result.add(checkBoxes);
        }
        for (CodeStylePage.Grid grid : section.getGrids()) {
            result.add(createGrid(grid));
        }
        if (hasFields) {
            result.add(fields);
        }
        if (hasOwnFields) {
            result.add(ownFields);
        }
        return result;
    }

    /**
     * A number or a choice is as wide as it needs to be, only a list of texts takes the whole width.
     */
    @RequiredUIAccess
    private Component createFieldRow(CodeStylePage.Row<?> row) {
        Component field = createField(row).getComponent();
        LocalizeValue title = withColon(CodeStylePropertyField.plain(row.title()));
        Component component = row.property().getKind() == CodeStyleProperty.Kind.LIST
            ? LabeledBuilder.filled(title, field)
            : LabeledBuilder.sided(title, field);
        if (row.level() > 0) {
            component.paddingBuilder().leftSet(Space.X_LARGE).apply();
        }
        return component;
    }

    @RequiredUIAccess
    private Component createGrid(CodeStylePage.Grid grid) {
        TableLayout table = TableLayout.create(StaticPosition.TOP);
        table.add(Label.create(LocalizeValue.empty()), TableLayout.cell(0, 0));
        int column = 1;
        for (LocalizeValue title : grid.getColumns()) {
            table.add(Label.create(CodeStylePropertyField.plain(title)), TableLayout.cell(0, column++).fill());
        }

        int row = 1;
        for (CodeStylePage.Grid.Line line : grid.getLines()) {
            table.add(Label.create(withColon(CodeStylePropertyField.plain(line.title()))), TableLayout.cell(row, 0));
            column = 1;
            for (CodeStyleProperty<?> property : line.properties()) {
                CodeStylePropertyField<?> field = createField(new CodeStylePage.Row<>(property, property.getTitle(), 0, null));
                table.add(field.getComponent(), TableLayout.cell(row, column++).fill());
            }
            row++;
        }
        return table;
    }

    @RequiredUIAccess
    private CodeStylePropertyField<?> createField(CodeStylePage.Row<?> row) {
        CodeStylePropertyField<?> field = CodeStylePropertyField.create(row, this::update);
        myFields.add(field);
        return field;
    }

    private static LocalizeValue withColon(LocalizeValue title) {
        return title.map(text -> text.endsWith(":") ? text : text + ":");
    }
}
