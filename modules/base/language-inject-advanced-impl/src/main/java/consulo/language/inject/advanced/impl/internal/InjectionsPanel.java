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
package consulo.language.inject.advanced.impl.internal;

import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserFactory;
import consulo.fileChooser.FileSaverDescriptor;
import consulo.language.Language;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.Configuration;
import consulo.language.inject.advanced.InjectedLanguage;
import consulo.language.inject.advanced.InjectionEditorService;
import consulo.language.inject.advanced.InjectionPlace;
import consulo.language.inject.advanced.InjectionTemplate;
import consulo.language.inject.advanced.InjectorUtils;
import consulo.language.inject.advanced.LanguageInjectionSupport;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.UIAccess;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails.Modifier;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.ShortcutSet;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.ComponentColors;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.archive.ArchiveFileType;
import consulo.virtualFileSystem.fileType.FileType;
import org.jdom.Document;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The table of the injections with its actions.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class InjectionsPanel {
    private static final Logger LOG = Logger.getInstance(InjectionsPanel.class);

    private static final int CHECK_COLUMN_WIDTH = 32;
    private static final String CONFIGURATION_EXTENSION = "xml";

    private class PageAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final BooleanSupplier myEnabled;
        private final Runnable myRunnable;

        private PageAction(LocalizeValue text, @Nullable Image icon, BooleanSupplier enabled, @RequiredUIAccess Runnable runnable) {
            super(text, LocalizeValue.empty(), icon);
            myEnabled = enabled;
            myRunnable = runnable;
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!myEditing && myEnabled.getAsBoolean());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            syncSelection();
            // a shortcut works without an update of the action
            if (!myEditing && myEnabled.getAsBoolean()) {
                myRunnable.run();
            }
        }
    }

    private final class ShowAddPopupAction extends PageAction {
        private final ActionGroup myGroup;

        private ShowAddPopupAction(ActionGroup group) {
            super(CommonLocalize.buttonAdd(), null, () -> true, () -> {
            });
            myGroup = group;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            JBPopupFactory.getInstance()
                .createActionGroupPopup(null, myGroup, e.getDataContext(), JBPopupFactory.ActionSelectionAid.SPEEDSEARCH, true)
                .showBy(myToolbar.getUIComponent(), null);
        }
    }

    private final class MoveAction extends PageAction {
        private MoveAction() {
            super(
                LanguageInjectAdvancedLocalize.actionInjectionsMakeGlobal(),
                PlatformIconGroup.actionsImport(),
                () -> myModel.isMovedToGlobal(mySelected) != null,
                InjectionsPanel.this::moveSelected
            );
        }

        @Override
        public void update(AnActionEvent e) {
            super.update(e);
            e.getPresentation().setText(
                Boolean.FALSE.equals(myModel.isMovedToGlobal(mySelected))
                    ? LanguageInjectAdvancedLocalize.actionInjectionsMoveToProject()
                    : LanguageInjectAdvancedLocalize.actionInjectionsMakeGlobal()
            );
        }
    }

    private final Project myProject;
    private final InjectionEditorService myEditorService;
    private final InjectionsModel myModel;

    private final MutableFlatDataModel<InjectionsModel.Item> myItems = FlatDataModel.of(List.of());
    private final Table<InjectionsModel.Item> myTable = Table.create(myItems);
    private final ActionToolbar myToolbar;
    private final Label myCountLabel = Label.create();
    private final DockLayout myLayout = DockLayout.create(Space.SMALL);

    // actions are updated in the background too
    private volatile List<InjectionsModel.Item> mySelected = List.of();
    private volatile boolean myEditing;
    private volatile boolean myDisposed;

    @RequiredUIAccess
    InjectionsPanel(Project project, InjectionEditorService editorService, InjectionsModel model, Disposable uiDisposable) {
        myProject = project;
        myEditorService = editorService;
        myModel = model;

        Disposer.register(uiDisposable, () -> myDisposed = true);

        setupTable();

        myToolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.UNKNOWN, createActions(uiDisposable), ActionToolbar.Style.HORIZONTAL);
        myToolbar.setTargetUIComponent(myTable);

        myCountLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);

        myLayout.top(myToolbar.getUIComponent());
        myLayout.center(ScrollableLayout.create(myTable));
        myLayout.bottom(DockLayout.create(Space.NONE).right(myCountLabel));

        showItems(List.of());
    }

    Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    private void setupTable() {
        myTable.setAllowMultipleSelect(true);
        myTable.setSpeedSearchConverter(item -> {
            BaseInjection injection = item.getInjection();
            return injection.getSupportId() + " " + injection.getInjectedLanguageId() + " " + injection.getDisplayName();
        });

        myTable.addColumn(LocalizeValue.empty(), item -> item.getInjection().isEnabled())
            .setWidth(CHECK_COLUMN_WIDTH)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new TableItemEditor<>() {
                @RequiredUIAccess
                @Override
                public ValueComponent<Boolean> createComponent(InjectionsModel.Item item) {
                    return CheckBox.create(LocalizeValue.empty(), item.getInjection().isEnabled());
                }

                @RequiredUIAccess
                @Override
                public void commit(InjectionsModel.Item item, @Nullable Boolean value) {
                    item.getInjection().setPlaceEnabled(null, Boolean.TRUE.equals(value));
                    updateCount();
                }
            });

        myTable.addColumn(LanguageInjectAdvancedLocalize.columnInjectionName(), item -> item)
            .setRenderer((presentation, tableItem) -> {
                InjectionsModel.Item item = tableItem.getValue();
                if (item == null) {
                    return;
                }
                BaseInjection injection = item.getInjection();
                presentation.append(injection.getSupportId() + ": ", TextAttribute.GRAYED);
                LanguageInjectionSupport support = InjectorUtils.findInjectionSupport(injection.getSupportId());
                if (support == null) {
                    presentation.append(StringUtil.notNullize(injection.getDisplayName()));
                }
                else {
                    support.setupPresentation(injection, presentation);
                }
            })
            .setSortable(Comparator.<InjectionsModel.Item, String>comparing(item -> item.getInjection().getSupportId())
                .thenComparing(item -> StringUtil.notNullize(item.getInjection().getDisplayName())));

        myTable.addColumn(LanguageInjectAdvancedLocalize.columnInjectionLanguage(), item -> item.getInjection().getInjectedLanguageId())
            .setRenderer((presentation, tableItem) -> {
                String languageId = tableItem.getValue();
                Language language = InjectedLanguage.findLanguageById(languageId);
                FileType fileType = language == null ? null : language.getAssociatedFileType();
                if (fileType != null) {
                    presentation.withIcon(fileType.getIcon());
                }
                presentation.append(language == null ? LocalizeValue.ofNullable(languageId) : language.getDisplayName());
            })
            .setSortable(Comparator.naturalOrder());

        if (myModel.hasProjectScope()) {
            myTable.addColumn(LanguageInjectAdvancedLocalize.columnInjectionScope(), item -> getScopeName(item).get())
                .setRenderer((presentation, tableItem) ->
                    presentation.append(StringUtil.notNullize(tableItem.getValue()), TextAttribute.GRAYED)
                )
                .setSortable(Comparator.naturalOrder());
        }

        myTable.addSelectListener(event -> syncSelection());
        myTable.addDoubleClickListener(event -> {
            syncSelection();
            editSelected();
        });
    }

    private static LocalizeValue getScopeName(InjectionsModel.Item item) {
        if (item.isBundled()) {
            return LanguageInjectAdvancedLocalize.scopeBundled();
        }
        return item.isGlobal() ? LanguageInjectAdvancedLocalize.scopeGlobal() : LanguageInjectAdvancedLocalize.scopeProject();
    }

    @RequiredUIAccess
    private ActionGroup createActions(Disposable uiDisposable) {
        createAction(LocalizeValue.empty(), null, CommonShortcuts.ENTER, uiDisposable, this::isSingleSelected, this::editSelected);
        createAction(
            LocalizeValue.empty(),
            null,
            new CustomShortcutSet(KeyCode.SPACE),
            uiDisposable,
            () -> !mySelected.isEmpty(),
            this::toggleSelected
        );

        AddGroup addGroup = new AddGroup();
        new ShowAddPopupAction(addGroup).registerCustomShortcutSet(CommonShortcuts.INSERT, myTable, uiDisposable);

        ActionGroup.Builder builder = ActionGroup.newImmutableBuilder()
            .add(addGroup)
            .add(createAction(
                CommonLocalize.buttonRemove(),
                PlatformIconGroup.generalRemove(),
                CommonShortcuts.getDelete(),
                uiDisposable,
                () -> mySelected.stream().anyMatch(item -> !item.isBundled()),
                this::removeSelected
            ))
            .add(createAction(
                CommonLocalize.buttonEdit(),
                PlatformIconGroup.actionsEdit(),
                null,
                uiDisposable,
                this::isSingleSelected,
                this::editSelected
            ))
            .add(createAction(
                LanguageInjectAdvancedLocalize.actionInjectionsDuplicate(),
                PlatformIconGroup.actionsCopy(),
                null,
                uiDisposable,
                this::isSingleSelected,
                this::copySelected
            ))
            .addSeparator()
            .add(createAction(
                LanguageInjectAdvancedLocalize.actionInjectionsEnable(),
                PlatformIconGroup.actionsSelectall(),
                null,
                uiDisposable,
                () -> !mySelected.isEmpty(),
                () -> setSelectedEnabled(true)
            ))
            .add(createAction(
                LanguageInjectAdvancedLocalize.actionInjectionsDisable(),
                PlatformIconGroup.actionsUnselectall(),
                null,
                uiDisposable,
                () -> !mySelected.isEmpty(),
                () -> setSelectedEnabled(false)
            ))
            .addSeparator();
        if (myModel.hasProjectScope()) {
            MoveAction moveAction = new MoveAction();
            moveAction.registerCustomShortcutSet(
                new CustomShortcutSet(KeyStroke.pressed(KeyCode.SPACE, Modifier.SHIFT)),
                myTable,
                uiDisposable
            );
            builder.add(moveAction);
            builder.addSeparator();
        }
        builder.add(createAction(
            LanguageInjectAdvancedLocalize.actionInjectionsImport(),
            PlatformIconGroup.actionsInstall(),
            null,
            uiDisposable,
            () -> true,
            this::chooseImport
        ));
        builder.add(createAction(
            LanguageInjectAdvancedLocalize.actionInjectionsExport(),
            PlatformIconGroup.actionsExport(),
            null,
            uiDisposable,
            () -> !mySelected.isEmpty(),
            this::exportSelected
        ));
        return builder.build();
    }

    /**
     * What can be added, a popup when there is more than one kind.
     */
    private final class AddGroup extends ActionGroup {
        private final AnAction[] myActions;

        private AddGroup() {
            super(CommonLocalize.buttonAdd(), true);
            getTemplatePresentation().setIcon(PlatformIconGroup.generalAdd());

            List<InjectionTemplate> templates = new ArrayList<>();
            for (LanguageInjectionSupport support : InjectorUtils.getActiveInjectionSupports()) {
                templates.addAll(support.getTemplates());
            }
            templates.sort(Comparator.comparing(template -> template.name().get()));
            myActions = templates.stream()
                .map(template -> new PageAction(template.name(), template.icon(), () -> true, () -> addNew(template)))
                .toArray(AnAction[]::new);
        }

        @Override
        public AnAction[] getChildren(@Nullable AnActionEvent e) {
            return myActions;
        }

        @Override
        public boolean isDumbAware() {
            return true;
        }
    }

    private AnAction createAction(
        LocalizeValue text,
        @Nullable Image icon,
        @Nullable ShortcutSet shortcutSet,
        Disposable uiDisposable,
        BooleanSupplier enabled,
        @RequiredUIAccess Runnable runnable
    ) {
        AnAction action = new PageAction(text, icon, enabled, runnable);
        if (shortcutSet != null) {
            action.registerCustomShortcutSet(shortcutSet, myTable, uiDisposable);
        }
        return action;
    }

    private boolean isSingleSelected() {
        return mySelected.size() == 1;
    }

    private void syncSelection() {
        mySelected = List.copyOf(myTable.getSelectedItems());
    }

    @RequiredUIAccess
    private void showItems(List<InjectionsModel.Item> selected) {
        myItems.replaceAll(InjectionsModel.sorted(myModel.getItems()));
        myTable.selectItems(selected);
        if (!selected.isEmpty()) {
            myTable.scrollTo(selected.getFirst());
        }
        syncSelection();
        updateCount();
    }

    @RequiredUIAccess
    private void updateCount() {
        List<InjectionsModel.Item> items = myModel.getItems();
        int placeCount = 0;
        int enabledCount = 0;
        for (InjectionsModel.Item item : items) {
            for (InjectionPlace place : item.getInjection().getInjectionPlaces()) {
                placeCount++;
                if (place.isEnabled()) {
                    enabledCount++;
                }
            }
        }
        myCountLabel.setText(
            items.isEmpty()
                ? LanguageInjectAdvancedLocalize.labelInjectionsNone()
                : LanguageInjectAdvancedLocalize.labelInjectionsCount(items.size(), enabledCount, placeCount)
        );
    }

    @RequiredUIAccess
    private void addNew(InjectionTemplate template) {
        edit(template.factory().get(), true, injection -> showItems(List.of(myModel.add(injection))));
    }

    /**
     * Something is read in the background before and after the dialog, the page keeps still until then.
     */
    @RequiredUIAccess
    private void edit(BaseInjection injection, boolean isNew, @RequiredUIAccess Consumer<BaseInjection> consumer) {
        if (myEditing) {
            return;
        }
        myEditing = true;
        myEditorService.edit(myLayout, myProject, injection, isNew, () -> myDisposed).whenComplete((edited, error) -> {
            myEditing = false;
            if (error == null && !myDisposed) {
                consumer.accept(edited);
            }
        });
    }

    @RequiredUIAccess
    private void editSelected() {
        List<InjectionsModel.Item> selected = mySelected;
        if (selected.size() != 1) {
            return;
        }

        InjectionsModel.Item item = selected.getFirst();
        edit(item.getInjection(), false, injection -> showItems(List.of(myModel.replace(item, injection))));
    }

    @RequiredUIAccess
    private void copySelected() {
        showItems(List.of(myModel.add(mySelected.getFirst().getInjection().copy())));
    }

    @RequiredUIAccess
    private void removeSelected() {
        List<InjectionsModel.Item> selected = mySelected;
        List<InjectionsModel.Item> before = InjectionsModel.sorted(myModel.getItems());
        int index = before.indexOf(selected.getFirst());
        myModel.remove(selected);

        List<InjectionsModel.Item> after = InjectionsModel.sorted(myModel.getItems());
        showItems(after.isEmpty() ? List.of() : List.of(after.get(Math.min(Math.max(index, 0), after.size() - 1))));
    }

    @RequiredUIAccess
    private void moveSelected() {
        showItems(myModel.move(mySelected));
    }

    @RequiredUIAccess
    private void toggleSelected() {
        setSelectedEnabled(mySelected.stream().noneMatch(item -> item.getInjection().isEnabled()));
    }

    @RequiredUIAccess
    private void setSelectedEnabled(boolean enabled) {
        List<InjectionsModel.Item> selected = mySelected;
        for (InjectionsModel.Item item : selected) {
            item.getInjection().setPlaceEnabled(null, enabled);
        }
        showItems(selected);
    }

    @RequiredUIAccess
    private void chooseImport() {
        FileChooserDescriptor descriptor = new FileChooserDescriptor(true, false, true, false, true, false) {
            @RequiredUIAccess
            @Override
            public boolean isFileVisible(VirtualFile file, boolean showHiddenFiles) {
                return super.isFileVisible(file, showHiddenFiles)
                    && (file.isDirectory()
                    || CONFIGURATION_EXTENSION.equals(file.getExtension())
                    || file.getFileType() instanceof ArchiveFileType);
            }

            @RequiredUIAccess
            @Override
            public boolean isFileSelectable(VirtualFile file) {
                return CONFIGURATION_EXTENSION.equalsIgnoreCase(file.getExtension());
            }
        };
        descriptor.setTitle(LanguageInjectAdvancedLocalize.dialogTitleInjectionsImport().get());
        descriptor.setDescription(LanguageInjectAdvancedLocalize.dialogTextInjectionsImport().get());

        UIAccess uiAccess = UIAccess.current();
        FileChooser.chooseFile(descriptor, myProject, null).whenCompleteAsync((file, error) -> {
            if (file != null) {
                importFrom(file);
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void importFrom(VirtualFile file) {
        Configuration configuration;
        try (InputStream stream = file.getInputStream()) {
            configuration = Configuration.load(stream);
        }
        catch (Exception e) {
            LOG.warn("Cannot import injections from " + file.getPath(), e);
            MessageBoxes.okError(LanguageInjectAdvancedLocalize.messageInjectionsImportFailed(e.toString())).showAsync(myLayout);
            return;
        }

        if (configuration == null) {
            MessageBoxes.okWarning(LanguageInjectAdvancedLocalize.messageInjectionsImportNothing()).showAsync(myLayout);
            return;
        }

        int count = myModel.importFrom(configuration);
        showItems(List.of());
        MessageBoxes.okInfo(LanguageInjectAdvancedLocalize.messageInjectionsImported(count)).showAsync(myLayout);
    }

    @RequiredUIAccess
    private void exportSelected() {
        List<BaseInjection> injections = new ArrayList<>();
        for (InjectionsModel.Item item : mySelected) {
            injections.add(item.getInjection().copy());
        }

        UIAccess uiAccess = UIAccess.current();
        FileSaverDescriptor descriptor =
            new FileSaverDescriptor(LanguageInjectAdvancedLocalize.dialogTitleInjectionsExport().get(), "", CONFIGURATION_EXTENSION);
        FileChooserFactory.getInstance()
            .newSaverBuilder(descriptor)
            .project(myProject)
            .showAsync()
            .whenCompleteAsync((path, chooseError) -> {
                if (path == null) {
                    return;
                }

                Configuration configuration = new Configuration();
                configuration.setInjections(injections);
                try {
                    JDOMUtil.writeDocument(new Document(configuration.getState()), path.toFile(), "\n");
                }
                catch (Exception e) {
                    LOG.warn("Cannot export injections to " + path, e);
                    MessageBoxes.okError(LanguageInjectAdvancedLocalize.messageInjectionsExportFailed(e.toString())).showAsync(myLayout);
                }
            }, uiAccess);
    }

    boolean isModified() {
        return myEditing || myModel.isModified();
    }

    @RequiredUIAccess
    void apply() throws ConfigurationException {
        if (myEditing) {
            throw new ConfigurationException(LanguageInjectAdvancedLocalize.messageInjectionsStillEditing());
        }
        myModel.apply();
        showItems(List.of());
    }

    @RequiredUIAccess
    void reset() {
        myModel.reset();
        showItems(List.of());
    }
}
