/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.platform.PlatformOperatingSystem;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.ex.action.*;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.impl.internal.action.QuickListsManager;
import consulo.ui.ex.impl.internal.keymap.ActionShortcutRestrictions;
import consulo.ui.ex.impl.internal.keymap.ActionsTreeUtil;
import consulo.ui.ex.impl.internal.keymap.KeyboardSettingsExternalizable;
import consulo.ui.ex.impl.internal.keymap.KeymapGroupImpl;
import consulo.ui.ex.impl.internal.keymap.KeymapImpl;
import consulo.ui.ex.impl.internal.keymap.KeymapListener;
import consulo.ui.ex.impl.internal.keymap.KeymapManagerImpl;
import consulo.ui.ex.impl.internal.keymap.ShortcutRestrictions;
import consulo.ui.ex.impl.internal.keymap.SystemShortcuts;
import consulo.ui.ex.internal.ActionToolbarsHolder;
import consulo.ui.ex.internal.KeyMapSetting;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.KeymapManager;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.ComponentColors;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ThreeState;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@ExtensionImpl
public class KeymapPanel implements SearchableConfigurable, Configurable.NoScroll, KeymapListener, ApplicationConfigurable {
    private static final Logger LOG = Logger.getInstance(KeymapPanel.class);

    private static final int UPDATE_DELAY = 300;

    /**
     * A keymap of the page. Keymaps are compared by their content, which changes while they are edited here, so the list
     * holds them by identity.
     */
    private static final class KeymapItem {
        private final KeymapImpl myKeymap;

        private KeymapItem(KeymapImpl keymap) {
            myKeymap = keymap;
        }
    }

    private class UI {
        private final Disposable myDisposable;

        private final MutableFlatDataModel<KeymapItem> myKeymaps = FlatDataModel.of(List.of());
        private final ComboBox<KeymapItem> myKeymapBox = ComboBox.create(myKeymaps);
        private final Label myBaseKeymapLabel = Label.create();

        private final Button myCopyButton;
        private final Button myRenameButton;
        private final Button myResetButton;
        private final Button myDeleteButton;

        private final TriStateCheckBox myUseUnicodeShortcutsBox;
        private final CheckBox myDoublePressShortcutsBox;
        private final @Nullable CheckBox myNonEnglishLayoutBox;

        private final ActionsTreePanel myActionsPanel;
        private final UnifiedActionsTree myActionsTree;

        private final DockLayout myRootLayout = DockLayout.create();

        private @Nullable Future<?> myQueuedUpdate;

        @RequiredUIAccess
        private UI(Disposable disposable) {
            myDisposable = disposable;

            myKeymapBox.setTextRenderer(item -> item == null ? LocalizeValue.empty() : getPresentableName(item.myKeymap));
            myKeymapBox.addValueListener(event -> keymapSelected());

            myCopyButton = Button.create(KeyMapLocalize.copyKeymapButton(), event -> copyKeymap());
            myRenameButton = Button.create(KeyMapLocalize.renameKeymapButton(), event -> renameKeymap());
            myResetButton = Button.create(CommonLocalize.buttonReset(), event -> resetKeymap());
            myDeleteButton = Button.create(KeyMapLocalize.deleteKeymapButton(), event -> deleteKeymap());

            myUseUnicodeShortcutsBox = TriStateCheckBox.create(KeyMapLocalize.useUnicodeCharactersInShortcuts());
            myDoublePressShortcutsBox = CheckBox.create(KeyMapLocalize.enableDoublePressHandler());

            String layoutLanguage = KeyboardSettingsExternalizable.getSupportedLayoutLanguageName();
            myNonEnglishLayoutBox =
                layoutLanguage == null ? null : CheckBox.create(KeyMapLocalize.useNonEnglishKeyboardLayoutSupport(layoutLanguage));

            EditShortcutAction editAction = new EditShortcutAction();
            myActionsPanel = new ActionsTreePanel(this::isUseUnicodeShortcuts, disposable, editAction);
            myActionsTree = myActionsPanel.getActionsTree();
            myUseUnicodeShortcutsBox.addValueListener(event -> myActionsTree.updatePresentation());

            myBaseKeymapLabel.setForegroundColor(ComponentColors.INFO_FOREGROUND);

            Label keymapLabel = Label.create(KeyMapLocalize.keymapsBorderFactoryTitle());
            keymapLabel.setTarget(myKeymapBox);

            HorizontalLayout keymapRow = HorizontalLayout.create(Space.MEDIUM);
            keymapRow.add(keymapLabel);
            keymapRow.add(myKeymapBox);
            keymapRow.add(myCopyButton);
            keymapRow.add(myRenameButton);
            keymapRow.add(myResetButton);
            keymapRow.add(myDeleteButton);
            keymapRow.add(myBaseKeymapLabel);

            keymapRow.paddingBuilder().bottomSet(Space.MEDIUM).apply();

            VerticalLayout bottomLayout = VerticalLayout.create();
            bottomLayout.add(myUseUnicodeShortcutsBox);
            bottomLayout.add(myDoublePressShortcutsBox);
            if (myNonEnglishLayoutBox != null) {
                bottomLayout.add(myNonEnglishLayoutBox);
            }

            Tree<?> tree = myActionsTree.getTree();
            editAction.registerCustomShortcutSet(CommonShortcuts.ENTER, tree, myDisposable);
            tree.addDoubleClickListener(event -> showEditPopup(tree, event.getInputDetails()));
            tree.addContextMenuListener(this::showContextMenu);

            myRootLayout.top(keymapRow);
            myRootLayout.center(myActionsPanel.getComponent());
            myRootLayout.bottom(bottomLayout);
        }

        /**
         * A quick list is renamed with every letter typed in its name, and the tree is built once for all of them.
         */
        @RequiredUIAccess
        private void queueUpdate() {
            Future<?> queuedUpdate = myQueuedUpdate;
            if (queuedUpdate != null) {
                queuedUpdate.cancel(false);
            }
            myQueuedUpdate = UIAccess.current().getScheduler().schedule(
                () -> {
                    if (myUI == this) {
                        updateSelectedKeymap();
                    }
                },
                UPDATE_DELAY,
                TimeUnit.MILLISECONDS
            );
        }

        private boolean isUseUnicodeShortcuts() {
            return switch (myUseUnicodeShortcutsBox.getValue()) {
                case YES -> true;
                case NO -> false;
                case UNSURE -> {
                    PlatformOperatingSystem os = Platform.current().os();
                    yield os.isMac() || os.isHaiku();
                }
            };
        }

        @RequiredUIAccess
        private void showContextMenu(ContextMenuEvent event) {
            String actionId = myActionsTree.getSelectedActionId();
            if (actionId == null) {
                return;
            }

            InputDetails details = event.getInputDetails();
            ActionPopupMenu menu = ActionManager.getInstance().createActionPopupMenu(ActionPlaces.UNKNOWN, createEditGroup(actionId));
            menu.setTargetComponent(myActionsTree.getTree());
            menu.show(event.getComponent(), details.getX(), details.getY());
        }

        @RequiredUIAccess
        private void showEditPopup(Component component, @Nullable InputDetails details) {
            String actionId = myActionsTree.getSelectedActionId();
            if (actionId == null) {
                return;
            }

            DataContext dataContext = DataManager.getInstance().getDataContext(myActionsTree.getTree());
            ListPopup popup = JBPopupFactory.getInstance().createActionGroupPopup(
                KeyMapLocalize.editShortcutsPopupTitle().get(),
                createEditGroup(actionId),
                dataContext,
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                true
            );
            if (details instanceof MouseInputDetails) {
                popup.showBy(component, details);
            }
            else {
                popup.showInBestPositionFor(dataContext);
            }
        }
    }

    private class EditShortcutAction extends LegacyDumbAwareAction {
        private EditShortcutAction() {
            super(
                KeyMapLocalize.editShortcutActionText(),
                KeyMapLocalize.editShortcutActionDescription(),
                PlatformIconGroup.actionsEdit()
            );
        }

        @RequiredUIAccess
        @Override
        public void update(AnActionEvent e) {
            UI ui = myUI;
            e.getPresentation().setEnabled(ui != null && ui.myActionsTree.getSelectedActionId() != null);
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            UI ui = myUI;
            if (ui != null) {
                ui.showEditPopup(ui.myActionsTree.getTree(), e.getInputDetails());
            }
        }
    }

    @FunctionalInterface
    private interface ShortcutDialogFactory {
        @RequiredUIAccess
        ShortcutDialogDescriptor create(Keymap keymap, KeymapGroupImpl mainGroup);
    }

    private final Application myApplication;
    private final Provider<KeyMapSetting> myKeyMapSettingProvider;

    private QuickList[] myQuickLists = QuickListsManager.getInstance().getAllQuickLists();

    private @Nullable UI myUI;

    @Inject
    public KeymapPanel(Application application, Provider<KeyMapSetting> keyMapSettingProvider) {
        myApplication = application;
        myKeyMapSettingProvider = keyMapSettingProvider;
    }

    /**
     * Not implemented, the callers are in place for the time a shortcut can be assigned from outside of the page.
     */
    public static void addKeyboardShortcut(
        String actionId,
        ShortcutRestrictions restrictions,
        Keymap keymapSelected,
        java.awt.Component parent,
        QuickList... quickLists
    ) {
        addKeyboardShortcut(actionId, restrictions, keymapSelected, parent, null, null, quickLists);
    }

    /**
     * Not implemented, the callers are in place for the time a shortcut can be assigned from outside of the page.
     */
    public static void addKeyboardShortcut(
        String actionId,
        ShortcutRestrictions restrictions,
        Keymap keymapSelected,
        java.awt.Component parent,
        @Nullable KeyboardShortcut selectedShortcut,
        @Nullable SystemShortcuts systemShortcuts,
        QuickList... quickLists
    ) {
    }

    private static LocalizeValue getPresentableName(Keymap keymap) {
        String name = keymap.getPresentableName();
        return name == null ? KeyMapLocalize.keymapNonamePresentableName() : LocalizeValue.of(name);
    }

    @RequiredUIAccess
    @Override
    public void quickListRenamed(QuickList oldQuickList, QuickList newQuickList) {
        String oldActionId = oldQuickList.getActionId();
        String newActionId = newQuickList.getActionId();
        for (KeymapImpl keymap : getKeymaps()) {
            for (Shortcut shortcut : keymap.getShortcuts(oldActionId)) {
                keymap.removeShortcut(oldActionId, shortcut);
                keymap.addShortcut(newActionId, shortcut);
            }
        }

        myQuickLists = Arrays.stream(myQuickLists)
            .map(quickList -> quickList.getActionId().equals(oldActionId) ? newQuickList : quickList)
            .toArray(QuickList[]::new);

        UI ui = myUI;
        if (ui != null) {
            ui.queueUpdate();
        }
    }

    @RequiredUIAccess
    @Override
    public void processCurrentKeymapChanged(QuickList[] ids) {
        myQuickLists = ids;
        updateSelectedKeymap();
    }

    @Override
    public Runnable enableSearch(String option) {
        return () -> {
            UI ui = myUI;
            if (ui != null) {
                ui.myActionsPanel.filterByText(option);
            }
        };
    }

    @RequiredUIAccess
    public void selectAction(String actionId) {
        UI ui = myUI;
        if (ui != null) {
            ui.myActionsTree.selectAction(actionId);
        }
    }

    private List<KeymapImpl> getKeymaps() {
        UI ui = myUI;
        if (ui == null) {
            return List.of();
        }

        List<KeymapImpl> result = new ArrayList<>(ui.myKeymaps.getSize());
        for (KeymapItem item : ui.myKeymaps) {
            result.add(item.myKeymap);
        }
        return result;
    }

    private @Nullable KeymapImpl getSelectedKeymap() {
        UI ui = myUI;
        KeymapItem item = ui == null ? null : ui.myKeymapBox.getValue();
        return item == null ? null : item.myKeymap;
    }

    @RequiredUIAccess
    private void keymapSelected() {
        if (getSelectedKeymap() != null) {
            updateSelectedKeymap();
        }
    }

    /**
     * Shows the selected keymap anew, after another one was selected or this one was changed.
     */
    @RequiredUIAccess
    private void updateSelectedKeymap() {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        KeymapImpl keymap = getSelectedKeymap();
        boolean modifiable = keymap != null && keymap.canModify();
        Keymap parent = modifiable ? keymap.getParent() : null;

        ui.myCopyButton.setEnabled(keymap != null);
        ui.myRenameButton.setEnabled(modifiable);
        ui.myDeleteButton.setEnabled(modifiable);
        ui.myResetButton.setEnabled(parent != null && keymap.getOwnActionIds().length > 0);
        ui.myBaseKeymapLabel.setText(
            parent == null ? LocalizeValue.empty() : KeyMapLocalize.basedOnKeymapLabel(getPresentableName(parent))
        );

        ui.myActionsTree.reset(keymap == null ? new KeymapImpl() : keymap, myQuickLists);
    }

    private String createCopyName(Keymap keymap) {
        Set<String> names = new HashSet<>();
        for (Keymap existing : getKeymaps()) {
            names.add(existing.getPresentableName());
        }

        String name = KeyMapLocalize.newKeymapName(keymap.getPresentableName()).get();
        for (int i = 0; names.contains(name); i++) {
            name = KeyMapLocalize.newIndexedKeymapName(keymap.getPresentableName(), i).get();
        }
        return name;
    }

    @RequiredUIAccess
    private @Nullable KeymapImpl copyKeymap() {
        UI ui = myUI;
        KeymapItem selected = ui == null ? null : ui.myKeymapBox.getValue();
        if (selected == null) {
            return null;
        }

        KeymapImpl copy = selected.myKeymap.deriveKeymap();
        copy.setName(createCopyName(selected.myKeymap));
        copy.setCanModify(true);

        KeymapItem item = new KeymapItem(copy);
        ui.myKeymaps.add(item, ui.myKeymaps.indexOf(selected) + 1);
        ui.myKeymapBox.setValue(item, false);
        updateSelectedKeymap();
        return copy;
    }

    @RequiredUIAccess
    private void renameKeymap() {
        UI ui = myUI;
        KeymapItem selected = ui == null ? null : ui.myKeymapBox.getValue();
        if (selected == null || !selected.myKeymap.canModify()) {
            return;
        }

        InputBoxBuilder.text()
            .title(KeyMapLocalize.renameKeymapDialogTitle())
            .text(KeyMapLocalize.renameKeymapDialogMessage())
            .value(StringUtil.notNullize(selected.myKeymap.getName()))
            .showAsync(ui.myRootLayout)
            .whenCompleteAsync((name, error) -> {
                if (error == null && myUI == ui && !StringUtil.isEmptyOrSpaces(name)) {
                    selected.myKeymap.setName(name);
                    ui.myKeymaps.update(selected);
                    ui.myKeymapBox.setValue(selected, false);
                }
            }, UIAccess.current());
    }

    @RequiredUIAccess
    private void deleteKeymap() {
        UI ui = myUI;
        KeymapItem selected = ui == null ? null : ui.myKeymapBox.getValue();
        if (selected == null || !selected.myKeymap.canModify()) {
            return;
        }

        MessageBoxes.yesNo()
            .asWarning()
            .title(KeyMapLocalize.deleteKeymapDialogTitle())
            .text(KeyMapLocalize.deleteKeymapDialogMessage())
            .showAsync(ui.myRootLayout)
            .whenCompleteAsync((confirmed, error) -> {
                if (myUI != ui || !Boolean.TRUE.equals(confirmed)) {
                    return;
                }

                KeymapItem toSelect = findItemToFallBackTo(ui, selected.myKeymap);
                ui.myKeymaps.remove(selected);
                ui.myKeymapBox.setValue(toSelect, false);
                updateSelectedKeymap();
            }, UIAccess.current());
    }

    /**
     * The keymap the deleted one is based on, or the default one of the platform when that is gone.
     */
    private static @Nullable KeymapItem findItemToFallBackTo(UI ui, Keymap deleted) {
        Keymap parent = deleted.getParent();
        Keymap defaultKeymap = KeymapManager.getInstance().getDefaultKeymap();
        KeymapItem result = null;
        for (KeymapItem item : ui.myKeymaps) {
            if (item.myKeymap == deleted) {
                continue;
            }
            String name = item.myKeymap.getName();
            if (parent != null && Objects.equals(name, parent.getName())) {
                return item;
            }
            if (result == null || defaultKeymap != null && Objects.equals(name, defaultKeymap.getName())) {
                result = item;
            }
        }
        return result;
    }

    @RequiredUIAccess
    private void resetKeymap() {
        KeymapImpl keymap = getSelectedKeymap();
        if (keymap != null) {
            keymap.clearOwnActionsIds();
            updateSelectedKeymap();
        }
    }

    private static <T extends Shortcut> @Nullable T findFirst(Shortcut[] shortcuts, Class<T> type) {
        for (Shortcut shortcut : shortcuts) {
            if (type.isInstance(shortcut)) {
                return type.cast(shortcut);
            }
        }
        return null;
    }

    @RequiredUIAccess
    private ActionGroup createEditGroup(String actionId) {
        KeymapImpl keymap = getSelectedKeymap();
        Shortcut[] shortcuts = keymap == null ? Shortcut.EMPTY_ARRAY : keymap.getShortcuts(actionId);
        ShortcutRestrictions restrictions = ActionShortcutRestrictions.getInstance().getForActionId(actionId);

        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        if (restrictions.allowKeyboardShortcut) {
            group.add(new DumbAwareAction(KeyMapLocalize.addKeyboardShortcutActionText()) {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    addShortcut(actionId, (selected, mainGroup) -> new KeyboardShortcutDialogDescriptor(
                        selected,
                        actionId,
                        mainGroup,
                        findFirst(shortcuts, KeyboardShortcut.class)
                    ));
                }
            });
        }

        if (restrictions.allowMouseShortcut) {
            group.add(new DumbAwareAction(KeyMapLocalize.addMouseShortcutActionText()) {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    addShortcut(actionId, (selected, mainGroup) -> new MouseShortcutDialogDescriptor(
                        selected,
                        actionId,
                        mainGroup,
                        findFirst(shortcuts, MouseShortcut.class),
                        restrictions.allowMouseDoubleClick
                    ));
                }
            });
        }

        if (restrictions.allowAbbreviation) {
            group.add(new DumbAwareAction(KeyMapLocalize.addAbbreviationActionText()) {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    addAbbreviation(actionId);
                }
            });
        }

        group.addSeparator();

        for (Shortcut shortcut : shortcuts) {
            group.add(new DumbAwareAction(KeyMapLocalize.removeShortcutActionText(KeymapUtil.getShortcutText(shortcut))) {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    removeShortcut(actionId, shortcut);
                }
            });
        }

        for (String abbreviation : AbbreviationManager.getInstance().getAbbreviations(actionId)) {
            group.add(new DumbAwareAction(KeyMapLocalize.removeAbbreviationActionText(abbreviation)) {
                @RequiredUIAccess
                @Override
                public void actionPerformed(AnActionEvent e) {
                    AbbreviationManager.getInstance().remove(abbreviation, actionId);
                }
            });
        }
        return group.build();
    }

    @RequiredUIAccess
    private void addShortcut(String actionId, ShortcutDialogFactory dialogFactory) {
        UI ui = myUI;
        KeymapImpl keymap = getSelectedKeymap();
        if (ui == null || keymap == null) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        Project project = DataManager.getInstance().getDataContext(ui.myRootLayout).getData(Project.KEY);
        // without the current filter, since any action may have the shortcut
        ActionsTreeUtil.createMainGroupAsync(project, keymap, myQuickLists)
            .whenCompleteAsync((mainGroup, error) -> {
                if (error != null) {
                    LOG.error("Failed to build the action tree", error);
                }
                else if (myUI == ui) {
                    showShortcutDialog(ui, actionId, dialogFactory.create(keymap, mainGroup));
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void showShortcutDialog(UI ui, String actionId, ShortcutDialogDescriptor descriptor) {
        UIAccess uiAccess = UIAccess.current();
        myApplication.getInstance(DialogService.class)
            .build(ui.myRootLayout, descriptor)
            .showAsync()
            .whenCompleteAsync((value, error) -> {
                Shortcut shortcut = descriptor.getShortcut();
                if (error == null && value != null && shortcut != null && myUI == ui) {
                    resolveConflicts(ui, actionId, shortcut);
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void resolveConflicts(UI ui, String actionId, Shortcut shortcut) {
        KeymapImpl keymap = getSelectedKeymap();
        if (keymap == null) {
            return;
        }

        Map<String, List<Shortcut>> conflicts = ShortcutDialogDescriptor.findConflicts(keymap, actionId, shortcut);
        if (conflicts.isEmpty()) {
            assignShortcut(actionId, shortcut, Map.of());
            return;
        }

        MessageBoxBuilder<ThreeState> builder = MessageBoxBuilder.create();
        builder.asWarning();
        builder.title(KeyMapLocalize.conflictShortcutDialogTitle());
        builder.text(KeyMapLocalize.conflictShortcutDialogMessage());
        builder.button(MessageButtonRole.YES, KeyMapLocalize.conflictShortcutDialogRemoveButton(), ThreeState.YES);
        builder.asDefaultButton();
        builder.button(MessageButtonRole.NO, KeyMapLocalize.conflictShortcutDialogLeaveButton(), ThreeState.NO);
        builder.button(MessageButtonRole.CANCEL, KeyMapLocalize.conflictShortcutDialogCancelButton(), ThreeState.UNSURE);
        builder.asExitButton();
        builder.showAsync(ui.myRootLayout).whenCompleteAsync((answer, error) -> {
            if (error == null && myUI == ui && (answer == ThreeState.YES || answer == ThreeState.NO)) {
                assignShortcut(actionId, shortcut, answer == ThreeState.YES ? conflicts : Map.of());
            }
        }, UIAccess.current());
    }

    @RequiredUIAccess
    private void assignShortcut(String actionId, Shortcut shortcut, Map<String, List<Shortcut>> toRemove) {
        KeymapImpl keymap = getModifiableKeymap();
        if (keymap == null) {
            return;
        }

        for (Map.Entry<String, List<Shortcut>> entry : toRemove.entrySet()) {
            for (Shortcut conflict : entry.getValue()) {
                keymap.removeShortcut(entry.getKey(), conflict);
            }
        }

        if (!Arrays.asList(keymap.getShortcuts(actionId)).contains(shortcut)) {
            keymap.addShortcut(actionId, shortcut);
            if (StringUtil.startsWithChar(actionId, '$')) {
                keymap.addShortcut(KeyMapLocalize.editorShortcut(actionId.substring(1)).get(), shortcut);
            }
        }
        updateSelectedKeymap();
    }

    @RequiredUIAccess
    private void removeShortcut(String actionId, Shortcut shortcut) {
        KeymapImpl keymap = getModifiableKeymap();
        if (keymap == null) {
            return;
        }

        keymap.removeShortcut(actionId, shortcut);
        if (StringUtil.startsWithChar(actionId, '$')) {
            keymap.removeShortcut(KeyMapLocalize.editorShortcut(actionId.substring(1)).get(), shortcut);
        }
        updateSelectedKeymap();
    }

    @RequiredUIAccess
    private void addAbbreviation(String actionId) {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        InputBoxBuilder.text()
            .title(KeyMapLocalize.addAbbreviationDialogTitle())
            .text(KeyMapLocalize.addAbbreviationDialogMessage())
            .showAsync(ui.myRootLayout)
            .whenCompleteAsync((abbreviation, error) -> {
                if (error == null && !StringUtil.isEmptyOrSpaces(abbreviation)) {
                    AbbreviationManager.getInstance().register(abbreviation, actionId);
                }
            }, UIAccess.current());
    }

    /**
     * The selected keymap, or a copy of it when it is one of the bundled ones, which stay as they are.
     */
    @RequiredUIAccess
    private @Nullable KeymapImpl getModifiableKeymap() {
        KeymapImpl keymap = getSelectedKeymap();
        return keymap == null || keymap.canModify() ? keymap : copyKeymap();
    }

    @Override
    public String getId() {
        return "preferences.keymap";
    }

    @Override
    public @Nullable String getParentId() {
        return null;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return KeyMapLocalize.keymapDisplayName();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        UI ui = myUI;
        if (ui == null) {
            Disposable uiDisposable = Disposable.newDisposable("Keymap settings");
            Disposer.register(parentDisposable, uiDisposable);
            ui = new UI(uiDisposable);
            myUI = ui;
            myApplication.getMessageBus().connect(uiDisposable).subscribe(KeymapListener.class, this);
        }
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedUIComponent() {
        UI ui = myUI;
        return ui == null ? null : ui.myActionsPanel.getFilterBox();
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        KeyMapSetting setting = myKeyMapSettingProvider.get();
        ui.myUseUnicodeShortcutsBox.setValue(toThreeState(setting.isUseUnicodeShortcuts()), false);
        ui.myDoublePressShortcutsBox.setValue(setting.isEnabledDoublePressShortcuts());
        if (ui.myNonEnglishLayoutBox != null) {
            ui.myNonEnglishLayoutBox.setValue(KeyboardSettingsExternalizable.getInstance().isNonEnglishKeyboardSupportEnabled());
        }

        KeymapManager keymapManager = KeymapManager.getInstance();
        List<KeymapItem> items = new ArrayList<>();
        KeymapItem active = null;
        for (Keymap keymap : keymapManager.getAllKeymaps()) {
            KeymapImpl keymapImpl = (KeymapImpl) keymap;
            KeymapItem item = new KeymapItem(keymapImpl.canModify() ? keymapImpl.copy(true) : keymapImpl);
            items.add(item);
            if (Objects.equals(keymapManager.getActiveKeymap(), keymap)) {
                active = item;
            }
        }

        if (items.isEmpty()) {
            KeymapImpl keymap = new KeymapImpl();
            keymap.setName(KeyMapLocalize.keymapNoName().get());
            items.add(new KeymapItem(keymap));
        }

        ui.myKeymaps.replaceAll(items);
        ui.myKeymapBox.setValue(active == null ? items.get(0) : active, false);
        updateSelectedKeymap();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        List<KeymapImpl> keymaps = getKeymaps();
        checkNames(keymaps);

        KeyMapSetting setting = myKeyMapSettingProvider.get();
        setting.setUseUnicodeShortcuts(fromThreeState(ui.myUseUnicodeShortcutsBox.getValue()));
        setting.setEnabledDoublePressShortcuts(ui.myDoublePressShortcutsBox.getValue());
        if (ui.myNonEnglishLayoutBox != null) {
            KeyboardSettingsExternalizable.getInstance().setNonEnglishKeyboardSupportEnabled(ui.myNonEnglishLayoutBox.getValue());
        }

        KeymapImpl selected = getSelectedKeymap();
        Keymap active = selected;
        KeymapManagerImpl keymapManager = (KeymapManagerImpl) KeymapManager.getInstance();
        keymapManager.removeAllKeymapsExceptUnmodifiable();
        for (KeymapImpl keymap : keymaps) {
            if (keymap.canModify()) {
                // the page goes on editing its own keymap, which must not reach the one in use before the next apply
                KeymapImpl toAdd = keymap.copy(true);
                keymapManager.addKeymap(toAdd);
                if (keymap == selected) {
                    active = toAdd;
                }
            }
        }
        keymapManager.setActiveKeymap(active);
        ActionToolbarsHolder.updateAllToolbarsImmediately();
    }

    private static void checkNames(List<KeymapImpl> keymaps) throws ConfigurationException {
        Set<String> names = new HashSet<>();
        for (KeymapImpl keymap : keymaps) {
            String name = keymap.getName();
            if (StringUtil.isEmptyOrSpaces(name)) {
                throw new ConfigurationException(KeyMapLocalize.configurationAllKeymapsShouldHaveNonEmptyNamesErrorMessage());
            }
            if (!names.add(name)) {
                throw new ConfigurationException(KeyMapLocalize.configurationAllKeymapsShouldHaveUniqueNamesErrorMessage());
            }
        }
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        if (ui == null) {
            return false;
        }

        KeymapManager keymapManager = KeymapManager.getInstance();
        if (!Objects.equals(getSelectedKeymap(), keymapManager.getActiveKeymap())) {
            return true;
        }

        KeyMapSetting setting = myKeyMapSettingProvider.get();
        if (ui.myUseUnicodeShortcutsBox.getValue() != toThreeState(setting.isUseUnicodeShortcuts())
            || ui.myDoublePressShortcutsBox.getValue() != setting.isEnabledDoublePressShortcuts()) {
            return true;
        }

        if (ui.myNonEnglishLayoutBox != null
            && ui.myNonEnglishLayoutBox.getValue() != KeyboardSettingsExternalizable.getInstance().isNonEnglishKeyboardSupportEnabled()) {
            return true;
        }

        return !hasSameContent(getKeymaps(), Arrays.asList(keymapManager.getAllKeymaps()));
    }

    /**
     * A copy stands next to the keymap it was made of here, and at the end of the list of the manager.
     */
    private static boolean hasSameContent(List<? extends Keymap> left, List<? extends Keymap> right) {
        return left.size() == right.size() && left.containsAll(right);
    }

    private static ThreeState toThreeState(@Nullable Boolean value) {
        return value == null ? ThreeState.UNSURE : ThreeState.fromBoolean(value);
    }

    private static @Nullable Boolean fromThreeState(ThreeState value) {
        return switch (value) {
            case YES -> Boolean.TRUE;
            case NO -> Boolean.FALSE;
            case UNSURE -> null;
        };
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        UI ui = myUI;
        myUI = null;
        if (ui != null) {
            Disposer.dispose(ui.myDisposable);
        }
    }
}
