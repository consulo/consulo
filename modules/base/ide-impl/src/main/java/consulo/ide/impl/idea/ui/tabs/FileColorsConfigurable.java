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

package consulo.ide.impl.idea.ui.tabs;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.ui.UISettings;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.Settings;
import consulo.configurable.StandardConfigurableIds;
import consulo.content.scope.NamedScope;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.ide.util.scopeChooser.ScopeChooserConfigurable;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.FileColorManager;
import consulo.language.editor.scope.NamedScopeManager;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Table;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.image.Image;
import consulo.ui.image.ImageEffects;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.StandardColors;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * @author spleaner
 * @author Konstantin Bulenkov
 */
@ExtensionImpl
public class FileColorsConfigurable implements SearchableConfigurable, Configurable.NoScroll, ProjectConfigurable {
    /**
     * A row of a table. Configurations may be equal, so the rows are told apart by identity.
     */
    private static final class Row {
        private FileColorConfiguration myConfiguration;

        private Row(FileColorConfiguration configuration) {
            myConfiguration = configuration;
        }
    }

    private final class ColorsTable {
        private final MutableFlatDataModel<Row> myRows = FlatDataModel.of(List.of());
        private final Table<Row> myTable = Table.create(myRows);
        private final Component myComponent;

        /**
         * @param moveText is the text of the action which gives the selected row to the other table
         */
        @RequiredUIAccess
        private ColorsTable(
            LocalizeValue title,
            LocalizeValue moveText,
            Image moveIcon,
            @RequiredUIAccess Consumer<Row> moveAction,
            Disposable uiDisposable
        ) {
            myTable.addColumn(IdeLocalize.fileColorsColumnScope(), row -> row.myConfiguration.getScopeName())
                .setRenderer((presentation, item, row) -> presentation.append(getScopeText(row.myConfiguration.getScopeName())));
            myTable.addColumn(IdeLocalize.fileColorsColumnColor(), row -> row.myConfiguration.getColorName())
                .setRenderer((presentation, item, row) -> {
                    String colorName = row.myConfiguration.getColorName();
                    presentation.withIcon(getColorIcon(myManager.getColorValue(colorName)));
                    presentation.append(
                        myManager.getColorNames().contains(colorName)
                            ? LocalizeValue.of(FileColorManagerImpl.getAlias(colorName))
                            : IdeLocalize.fileColorsColorCustom()
                    );
                });
            myTable.addDoubleClickListener(event -> {
                Row row = event.getValue();
                if (row != null) {
                    edit(row);
                }
            });

            EditAction<Row> editAction = new EditAction<>() {
                @RequiredUIAccess
                @Override
                protected void doEdit(Row row, AnActionEvent e) {
                    edit(row);
                }
            };
            editAction.registerCustomShortcutSet(CommonShortcuts.ENTER, myTable, uiDisposable);

            RemoveAction<Row> removeAction = new RemoveAction<>() {
                @RequiredUIAccess
                @Override
                protected void doRemove(Row row, AnActionEvent e) {
                    remove(row);
                    myTable.focus();
                }
            };
            removeAction.registerCustomShortcutSet(RemoveAction.SHORTCUTS, myTable, uiDisposable);

            Component decorated = ToolbarDecoratorBuilderFactory.getInstance()
                .create(myTable)
                .addOrReplaceAction(new AddAction<Row>() {
                    @RequiredUIAccess
                    @Override
                    protected void doAdd(AnActionEvent e) {
                        showDialog(null, configuration -> add(new Row(configuration)));
                    }
                })
                .addOrReplaceAction(removeAction)
                .addOrReplaceAction(editAction)
                .addExtraAction(new DumbAwareAction(moveText, LocalizeValue.empty(), moveIcon) {
                    @RequiredUIAccess
                    @Override
                    public void actionPerformed(AnActionEvent e) {
                        Row row = myTable.getSelectedItem();
                        if (row != null && myRows.indexOf(row) >= 0) {
                            remove(row);
                            moveAction.accept(row);
                        }
                    }
                })
                .build();
            myComponent = LabeledLayout.create(title, decorated, LabeledLayoutStyle.NO_INDENT);
        }

        @RequiredUIAccess
        private void edit(Row row) {
            showDialog(row.myConfiguration, configuration -> {
                row.myConfiguration = configuration;
                myRows.update(row);
            });
        }

        @RequiredUIAccess
        private void showDialog(@Nullable FileColorConfiguration edited, @RequiredUIAccess Consumer<FileColorConfiguration> consumer) {
            FileColorDialogDescriptor descriptor = new FileColorDialogDescriptor(myProject, myManager, edited);
            myProject.getApplication()
                .getInstance(DialogService.class)
                .build(myTable, descriptor)
                .showAsync()
                .whenComplete((value, error) -> {
                    FileColorConfiguration configuration = error == null ? descriptor.getConfiguration() : null;
                    if (configuration != null) {
                        consumer.accept(configuration);
                    }
                });
        }

        @RequiredUIAccess
        private void add(Row row) {
            myRows.add(row);
            select(row);
        }

        @RequiredUIAccess
        private void remove(Row row) {
            int index = myRows.indexOf(row);
            if (index < 0) {
                return;
            }

            myRows.remove(row);
            int size = myRows.getSize();
            if (size > 0) {
                select(myRows.get(Math.min(index, size - 1)));
            }
            else {
                myTable.deselectAll();
            }
        }

        @RequiredUIAccess
        private void select(Row row) {
            myTable.deselectAll();
            myTable.select(row);
            myTable.scrollTo(row);
        }

        private List<FileColorConfiguration> getConfigurations() {
            List<FileColorConfiguration> configurations = new ArrayList<>();
            myRows.forEach(row -> configurations.add(row.myConfiguration));
            return configurations;
        }

        @RequiredUIAccess
        private void setConfigurations(List<FileColorConfiguration> configurations) {
            List<Row> rows = new ArrayList<>();
            configurations.forEach(configuration -> rows.add(new Row(configuration)));
            myRows.replaceAll(rows);
        }
    }

    private final class UI {
        private final CheckBox myEnabledBox = CheckBox.create(IdeLocalize.fileColorsEnable());
        private final CheckBox myTabsBox = CheckBox.create(IdeLocalize.fileColorsUseInTabs());
        private final CheckBox myProjectViewBox = CheckBox.create(IdeLocalize.fileColorsUseInProjectView());
        private final ColorsTable myLocalTable;
        private final ColorsTable mySharedTable;
        private final DockLayout myLayout = DockLayout.create();

        @RequiredUIAccess
        private UI(Disposable uiDisposable) {
            myLocalTable = new ColorsTable(
                IdeLocalize.fileColorsLocal(),
                IdeLocalize.fileColorsShare(),
                PlatformIconGroup.actionsShow(),
                this::share,
                uiDisposable
            );
            mySharedTable = new ColorsTable(
                IdeLocalize.fileColorsShared(),
                IdeLocalize.fileColorsUnshare(),
                PlatformIconGroup.actionsCancel(),
                this::unshare,
                uiDisposable
            );

            HorizontalLayout options = HorizontalLayout.create();
            options.add(myEnabledBox);
            options.add(myTabsBox);
            options.add(myProjectViewBox);

            TwoComponentSplitLayout tables = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
            tables.setFirstComponent(myLocalTable.myComponent);
            tables.setSecondComponent(mySharedTable.myComponent);
            tables.setProportion(50);

            Label hint = Label.create(IdeLocalize.fileColorsHint());
            hint.setImage(PlatformIconGroup.generalInformation());

            DockLayout bottom = DockLayout.create();
            bottom.left(hint);
            bottom.right(Button.create(IdeLocalize.fileColorsManageScopes(), event -> openScopes()));

            myLayout.top(options);
            myLayout.center(tables);
            myLayout.bottom(bottom);
        }

        @RequiredUIAccess
        private void share(Row row) {
            mySharedTable.add(row);
        }

        @RequiredUIAccess
        private void unshare(Row row) {
            myLocalTable.add(row);
        }

        @RequiredUIAccess
        private void openScopes() {
            Settings settings = DataManager.getInstance().getDataContext(myLayout).getData(Settings.KEY);
            if (settings != null) {
                settings.select(ScopeChooserConfigurable.class);
            }
        }

        private boolean isModified() {
            return myEnabledBox.getValueOrError() != myManager.isEnabled()
                || myTabsBox.getValueOrError() != myManager.isEnabledForTabs()
                || myProjectViewBox.getValueOrError() != myManager.isEnabledForProjectView()
                || !myLocalTable.getConfigurations().equals(myManager.getLocalConfigurations())
                || !mySharedTable.getConfigurations().equals(myManager.getSharedConfigurations());
        }

        private void apply() {
            myManager.setEnabled(myEnabledBox.getValueOrError());
            myManager.setEnabledForTabs(myTabsBox.getValueOrError());
            myManager.setEnabledForProjectView(myProjectViewBox.getValueOrError());

            applyColors(myLocalTable, myManager.getLocalConfigurations(), false);
            applyColors(mySharedTable, myManager.getSharedConfigurations(), true);

            UISettings.getInstance().fireUISettingsChanged();
        }

        private void applyColors(ColorsTable table, List<FileColorConfiguration> oldConfigurations, boolean shared) {
            List<FileColorConfiguration> configurations = table.getConfigurations();
            if (!configurations.equals(oldConfigurations)) {
                myManager.getModel().setConfigurations(configurations, shared);
            }
        }

        @RequiredUIAccess
        private void reset() {
            myEnabledBox.setValue(myManager.isEnabled());
            myTabsBox.setValue(myManager.isEnabledForTabs());
            myProjectViewBox.setValue(myManager.isEnabledForProjectView());
            myLocalTable.setConfigurations(myManager.getLocalConfigurations());
            mySharedTable.setConfigurations(myManager.getSharedConfigurations());
        }
    }

    private final Project myProject;
    private final FileColorManagerImpl myManager;

    private @Nullable UI myUI;

    @Inject
    public FileColorsConfigurable(Project project, FileColorManager fileColorManager) {
        myProject = project;
        myManager = (FileColorManagerImpl) fileColorManager;
    }

    /**
     * @return the id itself for a scope which is not there any more
     */
    private LocalizeValue getScopeText(String scopeId) {
        NamedScope scope = NamedScopeManager.getScope(myProject, scopeId);
        return scope == null ? LocalizeValue.of(scopeId) : scope.getPresentableName();
    }

    /**
     * The colors are pale, so the icon has a border.
     */
    static Image getColorIcon(@Nullable ColorValue color) {
        int size = Image.DEFAULT_ICON_SIZE;
        if (color == null) {
            return Image.empty(size);
        }
        return ImageEffects.canvas(size, size, context -> {
            context.setFillStyle(StandardColors.GRAY);
            context.fillRect(0, 0, size, size);
            context.setFillStyle(color);
            context.fillRect(1, 1, size - 2, size - 2);
        });
    }

    @Override
    public String getId() {
        return "fileColors";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return IdeLocalize.fileColorsConfigurableName();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        UI ui = new UI(uiDisposable);
        myUI = ui;
        return ui.myLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return ui != null && ui.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui != null) {
            ui.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }
}
